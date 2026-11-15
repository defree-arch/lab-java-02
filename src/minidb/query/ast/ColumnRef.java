package minidb.query.ast;

public final class ColumnRef extends Expression {

    private final String column;

    private final int position;

    public ColumnRef(String column, int position) {
        this.column = column;
        this.position = position;
    }

    public String column() {
        return column;
    }

    public int position() {
        return position;
    }

    @Override
    public String toString() {
        return column;
    }
}
