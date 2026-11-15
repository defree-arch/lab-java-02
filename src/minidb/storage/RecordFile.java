package minidb.storage;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import minidb.core.Row;
import minidb.core.Schema;
import minidb.exception.StorageException;

public final class RecordFile {

    public static final int MAGIC = 0x4D4E4442;

    private static final byte OP_INSERT = 1;

    private static final byte OP_UPDATE = 2;

    private static final byte OP_DELETE = 3;

    private static final int MAX_ENTRY_SIZE = 64 * 1024 * 1024;

    private final Path path;

    private final Schema schema;

    private FileChannel channel;

    private DataOutputStream out;

    private boolean truncated;

    private long validLength;

    private long fileLength;

    public RecordFile(Path path, Schema schema) {
        this.path = path;
        this.schema = schema;
    }

    public Path path() {
        return path;
    }

    public boolean wasTruncated() {
        return truncated;
    }

    public static final class LoadResult {

        private final Map<Integer, Row> rows;

        private final boolean truncated;

        private final long validLength;

        private final long fileLength;

        LoadResult(Map<Integer, Row> rows, boolean truncated, long validLength, long fileLength) {
            this.rows = rows;
            this.truncated = truncated;
            this.validLength = validLength;
            this.fileLength = fileLength;
        }

        public Map<Integer, Row> rows() {
            return rows;
        }

        public boolean truncated() {
            return truncated;
        }

        public long validLength() {
            return validLength;
        }

        public long fileLength() {
            return fileLength;
        }

        public long lostBytes() {
            return fileLength - validLength;
        }
    }

    public LoadResult load() {
        Map<Integer, Row> rows = new LinkedHashMap<Integer, Row>();
        truncated = false;
        validLength = 0;
        fileLength = 0;
        if (!Files.exists(path)) {
            return new LoadResult(rows, false, 0, 0);
        }
        try {
            fileLength = Files.size(path);
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
                int magic = in.readInt();
                int version = in.readInt();
                String table = ValueCodec.readString(in);
                if (magic != MAGIC) {
                    throw new StorageException("файл " + path + " повреждён: неверная сигнатура файла данных");
                }
                if (version > AtomicFiles.VERSION) {
                    throw new StorageException("файл " + path + " создан более новой версией СУБД");
                }
                if (!table.equalsIgnoreCase(schema.name())) {
                    throw new StorageException("файл " + path + " принадлежит таблице " + table + ", а ожидалась " + schema.name());
                }
                validLength = 4 + 4 + 4 + table.getBytes(ValueCodec.CHARSET).length;
                readEntries(in, rows);
            }
        } catch (EOFException e) {
            truncated = true;
        } catch (IOException e) {
            throw new StorageException("не удалось прочитать журнал " + path + ": " + e.getMessage(), e);
        }
        return new LoadResult(rows, truncated, validLength, fileLength);
    }

    private void readEntries(DataInputStream in, Map<Integer, Row> rows) throws IOException {
        while (true) {
            int length;
            try {
                length = in.readInt();
            } catch (EOFException end) {
                return;
            }
            if (length <= 0 || length > MAX_ENTRY_SIZE) {
                markTruncated();
                return;
            }
            int crc;
            try {
                crc = in.readInt();
            } catch (EOFException end) {
                markTruncated();
                return;
            }
            byte[] payload = new byte[length];
            try {
                in.readFully(payload);
            } catch (EOFException end) {
                markTruncated();
                return;
            }
            if (AtomicFiles.crc32(payload) != crc || !apply(payload, rows)) {
                markTruncated();
                return;
            }
            validLength += 8 + length;
        }
    }

    private void markTruncated() {
        truncated = true;
    }

    private boolean apply(byte[] payload, Map<Integer, Row> rows) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            byte op = in.readByte();
            if (op == OP_INSERT) {
                Row row = ValueCodec.readRow(in, schema);
                rows.put(row.primaryKey(), row);
                return true;
            }
            if (op == OP_DELETE) {
                rows.remove(in.readInt());
                return true;
            }
            if (op == OP_UPDATE) {
                int oldKey = in.readInt();
                Row row = ValueCodec.readRow(in, schema);
                rows.remove(oldKey);
                rows.put(row.primaryKey(), row);
                return true;
            }
            return false;
        } catch (IOException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void openForAppend() {
        try {
            AtomicFiles.ensureDirectory(path.getParent());
            channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
            if (truncated && validLength < channel.size()) {
                channel.truncate(validLength);
            }
            if (channel.size() == 0) {
                out = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(channel)));
                out.writeInt(MAGIC);
                out.writeInt(AtomicFiles.VERSION);
                ValueCodec.writeString(out, schema.name());
                out.flush();
                validLength = channel.size();
            } else {
                channel.position(channel.size());
                out = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(channel)));
            }
        } catch (IOException e) {
            throw new StorageException("не удалось открыть журнал " + path + ": " + e.getMessage(), e);
        }
    }

    public void appendInsert(final Row row) {
        append(OP_INSERT, new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream stream) throws IOException {
                ValueCodec.writeRow(stream, row);
            }
        });
    }

    public void appendUpdate(final int oldPrimaryKey, final Row row) {
        append(OP_UPDATE, new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream stream) throws IOException {
                stream.writeInt(oldPrimaryKey);
                ValueCodec.writeRow(stream, row);
            }
        });
    }

    public void appendDelete(final int primaryKey) {
        append(OP_DELETE, new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream stream) throws IOException {
                stream.writeInt(primaryKey);
            }
        });
    }

    private void append(byte op, AtomicFiles.BodyWriter writer) {
        byte[] payload = AtomicFiles.body(new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream stream) throws IOException {
                stream.writeByte(op);
                writer.write(stream);
            }
        });
        try {
            out.writeInt(payload.length);
            out.writeInt(AtomicFiles.crc32(payload));
            out.write(payload);
        } catch (IOException e) {
            throw new StorageException("не удалось дописать журнал " + path + ": " + e.getMessage(), e);
        }
    }

    public void force() {
        if (out == null) {
            return;
        }
        try {
            out.flush();
            channel.force(false);
        } catch (IOException e) {
            throw new StorageException("не удалось записать данные на диск (" + path + "): " + e.getMessage(), e);
        }
    }

    public void compact(Collection<Row> rows) {
        closeQuietly();
        Path tmp = AtomicFiles.tempFor(path);
        try {
            try (DataOutputStream stream = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)))) {
                stream.writeInt(MAGIC);
                stream.writeInt(AtomicFiles.VERSION);
                ValueCodec.writeString(stream, schema.name());
                for (Row row : rows) {
                    byte[] payload = AtomicFiles.body(new AtomicFiles.BodyWriter() {
                        @Override
                        public void write(DataOutputStream out) throws IOException {
                            out.writeByte(OP_INSERT);
                            ValueCodec.writeRow(out, row);
                        }
                    });
                    stream.writeInt(payload.length);
                    stream.writeInt(AtomicFiles.crc32(payload));
                    stream.write(payload);
                }
                stream.flush();
            }
            AtomicFiles.replace(tmp, path);
            truncated = false;
            validLength = Files.size(path);
        } catch (IOException e) {
            throw new StorageException("не удалось компактифицировать журнал " + path + ": " + e.getMessage(), e);
        }
        openForAppend();
    }

    public void close() {
        if (out == null) {
            return;
        }
        try {
            out.flush();
            channel.force(false);
        } catch (IOException e) {
            throw new StorageException("не удалось закрыть журнал " + path + ": " + e.getMessage(), e);
        } finally {
            closeQuietly();
        }
    }

    private void closeQuietly() {
        try {
            if (out != null) {
                out.close();
            }
        } catch (IOException ignored) {
        }
        try {
            if (channel != null && channel.isOpen()) {
                channel.close();
            }
        } catch (IOException ignored) {
        }
        out = null;
        channel = null;
    }

    public void deleteFile() {
        closeQuietly();
        AtomicFiles.delete(path);
    }
}
