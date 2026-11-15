package minidb.core;

import java.util.Arrays;

import minidb.exception.TypeMismatchException;
import minidb.type.IntValue;
import minidb.type.Value;

public final class Row {

    private final Schema schema;

    private final Value[] values;

    private final int primaryKey;

    public Row(Schema schema, Value[] values) {
        if (values.length != schema.columnCount()) {
            throw new TypeMismatchException(String.format("запись таблицы %s должна содержать %d значений, получено %d", schema.name(), schema.columnCount(), values.length));
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) {
                throw new TypeMismatchException("не задано значение столбца " + schema.columns().get(i).name());
            }
            if (values[i].type() != schema.columns().get(i).type()) {
                throw new TypeMismatchException(String.format("столбец %s.%s ожидает %s, получено %s", schema.name(), schema.columns().get(i).name(), schema.columns().get(i).type().sqlName(), values[i].type().sqlName()));
            }
        }
        Value key = values[schema.primaryKeyIndex()];
        if (!(key instanceof IntValue)) {
            throw new TypeMismatchException("первичный ключ должен быть целым числом");
        }
        this.schema = schema;
        this.values = values.clone();
        this.primaryKey = ((IntValue) key).value();
    }


    public Schema schema() {
        return schema;
    }

    public int primaryKey() {
        return primaryKey;
    }

    public Value get(int index) {
        return values[index];
    }

    public Value get(String column) {
        return values[schema.indexOf(column)];
    }

    public Value[] values() {
        return values.clone();
    }

    public int columnCount() {
        return values.length;
    }

    public Row with(int index, Value value) {
        Value[] copy = values.clone();
        copy[index] = value;
        return new Row(schema, copy);
    }


    public boolean sameContent(Row other) {
        return other != null && schema.equals(other.schema) && Arrays.equals(values, other.values);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Row)) {
            return false;
        }
        Row row = (Row) other;
        return schema.name().equals(row.schema.name()) && primaryKey == row.primaryKey;
    }

    @Override
    public int hashCode() {
        return 31 * schema.name().hashCode() + primaryKey;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(values[i].literal());
        }
        return sb.append(')').toString();
    }
}
