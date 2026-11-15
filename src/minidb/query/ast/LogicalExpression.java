package minidb.query.ast;

public final class LogicalExpression extends Expression {

    public enum Kind {

        AND("AND"),

        OR("OR");

        private final String sql;

        Kind(String sql) {
            this.sql = sql;
        }

        public String sql() {
            return sql;
        }
    }

    private final Kind kind;

    private final Expression left;

    private final Expression right;

    public LogicalExpression(Kind kind, Expression left, Expression right) {
        this.kind = kind;
        this.left = left;
        this.right = right;
    }

    public Kind kind() {
        return kind;
    }

    public Expression left() {
        return left;
    }

    public Expression right() {
        return right;
    }

    @Override
    public String toString() {
        return "(" + left + " " + kind.sql() + " " + right + ")";
    }
}
