package minidb.query.predicate;

import minidb.core.Row;
import minidb.query.Operator;
import minidb.type.Value;
import minidb.type.ValueType;

public final class FieldPredicate implements Predicate {

    private final String column;

    private final int columnIndex;

    private final ValueType type;

    private final Operator operator;

    private final Value value;

    public FieldPredicate(String column, int columnIndex, ValueType type, Operator operator, Value value) {
        this.column = column;
        this.columnIndex = columnIndex;
        this.type = type;
        this.operator = operator;
        this.value = value;
    }

    @Override
    public boolean test(Row row) {
        return operator.test(row.get(columnIndex).compareTo(value));
    }

    @Override
    public boolean isAlwaysTrue() {
        return false;
    }

    public String column() {
        return column;
    }

    public int columnIndex() {
        return columnIndex;
    }

    public ValueType type() {
        return type;
    }

    public Operator operator() {
        return operator;
    }

    public Value value() {
        return value;
    }

    @Override
    public String toString() {
        return column + " " + operator.sql() + " " + value.literal();
    }
}
