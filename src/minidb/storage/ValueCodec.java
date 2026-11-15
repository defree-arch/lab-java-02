package minidb.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import minidb.core.Column;
import minidb.core.Row;
import minidb.core.Schema;
import minidb.exception.StorageException;
import minidb.type.BooleanValue;
import minidb.type.DateValue;
import minidb.type.DoubleValue;
import minidb.type.IntValue;
import minidb.type.StringValue;
import minidb.type.Value;
import minidb.type.ValueType;

public final class ValueCodec {

    public static final Charset CHARSET = Charset.forName("UTF-8");

    private ValueCodec() {
    }

    public static void writeValue(DataOutputStream out, Value value) throws IOException {
        switch (value.type()) {
            case INT:
                out.writeInt(((IntValue) value).value());
                break;
            case DOUBLE:
                out.writeDouble(((DoubleValue) value).value());
                break;
            case STRING:
                writeString(out, ((StringValue) value).value());
                break;
            case DATE:
                out.writeInt((int) ((DateValue) value).value().toEpochDay());
                break;
            default:
                out.writeBoolean(((BooleanValue) value).value());
                break;
        }
    }

    public static Value readValue(DataInputStream in, ValueType type) throws IOException {
        switch (type) {
            case INT:
                return new IntValue(in.readInt());
            case DOUBLE:
                return new DoubleValue(in.readDouble());
            case STRING:
                return new StringValue(readString(in));
            case DATE:
                return new DateValue(LocalDate.ofEpochDay(in.readInt()));
            default:
                return new BooleanValue(in.readBoolean());
        }
    }

    public static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(CHARSET);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    public static String readString(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > 64 * 1024 * 1024) {
            throw new IOException("некорректная длина строки: " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, CHARSET);
    }

    public static void writeRow(DataOutputStream out, Row row) throws IOException {
        for (int i = 0; i < row.columnCount(); i++) {
            writeValue(out, row.get(i));
        }
    }

    public static Row readRow(DataInputStream in, Schema schema) throws IOException {
        Value[] values = new Value[schema.columnCount()];
        List<Column> columns = schema.columns();
        for (int i = 0; i < columns.size(); i++) {
            values[i] = readValue(in, columns.get(i).type());
        }
        return new Row(schema, values);
    }

    public static Row rowFromBytes(byte[] payload, Schema schema) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            return readRow(in, schema);
        } catch (IOException e) {
            throw new StorageException("не удалось разобрать запись таблицы " + schema.name() + ": " + e.getMessage(), e);
        }
    }

    public static byte[] rowToBytes(final Row row) {
        return AtomicFiles.body(new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream out) throws IOException {
                writeRow(out, row);
            }
        });
    }

    public static byte[] valuesToBytes(List<Value> values) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            for (Value value : values) {
                writeValue(out, value);
            }
        } catch (IOException e) {
            throw new StorageException("не удалось закодировать значения: " + e.getMessage(), e);
        }
        return buffer.toByteArray();
    }

    public static List<Value> newValueList(int capacity) {
        return new ArrayList<Value>(capacity);
    }
}
