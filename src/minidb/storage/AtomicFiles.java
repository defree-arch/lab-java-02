package minidb.storage;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;

import minidb.exception.StorageException;

public final class AtomicFiles {

    public static final int VERSION = 1;

    private static final int HEADER_SIZE = 16;

    private AtomicFiles() {
    }

    public interface BodyWriter {

        void write(DataOutputStream out) throws IOException;
    }

    public static byte[] body(BodyWriter writer) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            writer.write(out);
        } catch (IOException e) {
            throw new StorageException("не удалось сформировать содержимое файла: " + e.getMessage(), e);
        }
        return buffer.toByteArray();
    }

    public static void writeFramed(Path target, int magic, byte[] body) {
        Path tmp = tempFor(target);
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(magic);
                out.writeInt(VERSION);
                out.writeInt(body.length);
                out.writeInt(crc32(body));
                out.write(body);
                out.flush();
            }
            replace(tmp, target);
        } catch (IOException e) {
            throw new StorageException("не удалось записать файл " + target + ": " + e.getMessage(), e);
        }
    }

    public static byte[] readFramed(Path source, int magic) {
        if (!Files.exists(source)) {
            return null;
        }
        try {
            byte[] all = Files.readAllBytes(source);
            if (all.length < HEADER_SIZE) {
                throw new StorageException("файл " + source + " повреждён: слишком короткий заголовок");
            }
            DataInputStreamHolder holder = new DataInputStreamHolder(all);
            int actualMagic = holder.readInt();
            if (actualMagic != magic) {
                throw new StorageException("файл " + source + " не является файлом этого типа (сигнатура не совпадает)");
            }
            int version = holder.readInt();
            if (version > VERSION) {
                throw new StorageException("файл " + source + " создан более новой версией СУБД (версия формата " + version + ")");
            }
            int length = holder.readInt();
            int crc = holder.readInt();
            if (length < 0 || HEADER_SIZE + length > all.length) {
                throw new StorageException("файл " + source + " повреждён: неверная длина тела записи");
            }
            byte[] body = new byte[length];
            System.arraycopy(all, HEADER_SIZE, body, 0, length);
            if (crc32(body) != crc) {
                throw new StorageException("файл " + source + " повреждён: не совпала контрольная сумма");
            }
            return body;
        } catch (IOException e) {
            throw new StorageException("не удалось прочитать файл " + source + ": " + e.getMessage(), e);
        }
    }

    public static void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            throw new StorageException("не удалось удалить файл " + path + ": " + e.getMessage(), e);
        }
    }

    public static int crc32(byte[] body) {
        CRC32 crc = new CRC32();
        crc.update(body, 0, body.length);
        return (int) crc.getValue();
    }

    public static Path tempFor(Path target) {
        return target.resolveSibling(target.getFileName().toString() + ".tmp");
    }

    public static void replace(Path tmp, Path target) throws IOException {
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AccessDeniedException e) {
            throw new StorageException("не удалось заменить файл " + target + ": файл занят другим процессом "
                    + "(закройте консоль СУБД, работающую с этим каталогом данных)", e);
        }
    }

    public static void ensureDirectory(Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new StorageException("не удалось создать каталог " + dir + ": " + e.getMessage(), e);
        }
    }

    public static Path absolute(String path) {
        return Paths.get(path).toAbsolutePath();
    }
    
    private static final class DataInputStreamHolder {

        private final byte[] data;

        private int position;

        DataInputStreamHolder(byte[] data) {
            this.data = data;
        }

        int readInt() throws IOException {
            if (position + 4 > data.length) {
                throw new IOException("неожиданный конец файла");
            }
            int result = ((data[position] & 0xFF) << 24) | ((data[position + 1] & 0xFF) << 16) | ((data[position + 2] & 0xFF) << 8) | (data[position + 3] & 0xFF);
            position += 4;
            return result;
        }
    }
}
