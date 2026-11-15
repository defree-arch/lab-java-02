package minidb.type;

import java.time.LocalDate;
import java.util.Locale;

import minidb.exception.SchemaException;
import minidb.exception.TypeMismatchException;

public enum ValueType {

    INT("INT"),
    DOUBLE("DOUBLE"),
    STRING("VARCHAR"),
    DATE("DATE"),
    BOOLEAN("BOOLEAN");

    private final String sqlName;

    ValueType(String sqlName) {
        this.sqlName = sqlName;
    }

    public String sqlName() {
        return sqlName;
    }

    public static ValueType fromSqlName(String name) {
        if (name == null) {
            throw new SchemaException("не задан тип данных столбца");
        }
        String normalized = name.toUpperCase(Locale.ROOT).trim();
        int parenthesis = normalized.indexOf('(');
        if (parenthesis > 0) {
            normalized = normalized.substring(0, parenthesis).trim();
        }
        switch (normalized) {
            case "INT":
            case "INTEGER":
            case "SMALLINT":
            case "BIGINT":
                return INT;
            case "DOUBLE":
            case "REAL":
            case "FLOAT":
            case "NUMERIC":
            case "DECIMAL":
                return DOUBLE;
            case "VARCHAR":
            case "CHAR":
            case "STRING":
            case "TEXT":
                return STRING;
            case "DATE":
            case "DATETIME":
                return DATE;
            case "BOOLEAN":
            case "BOOL":
                return BOOLEAN;
            default:
                throw new SchemaException("неизвестный тип данных: " + name);
        }
    }

    public Value defaultValue() {
        switch (this) {
            case INT:
                return new IntValue(0);
            case DOUBLE:
                return new DoubleValue(0.0);
            case STRING:
                return new StringValue("");
            case DATE:
                return new DateValue(LocalDate.ofEpochDay(0));
            default:
                return new BooleanValue(false);
        }
    }

    public boolean isNumeric() {
        return this == INT || this == DOUBLE;
    }

    public ValueType common(ValueType other) {
        if (this == other) {
            return this;
        }
        if (isNumeric() && other.isNumeric()) {
            return DOUBLE;
        }
        throw new TypeMismatchException(String.format("типы %s и %s несовместимы", sqlName, other.sqlName));
    }

    public Value coerce(Value value) {
        if (value.type() == this) {
            return value;
        }
        if (this == DOUBLE && value.type() == INT) {
            return new DoubleValue(((IntValue) value).value());
        }
        throw new TypeMismatchException(String.format("значение типа %s нельзя использовать как %s", value.type().sqlName(), sqlName));
    }
}
