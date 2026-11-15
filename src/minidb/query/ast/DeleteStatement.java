package minidb.query.ast;

public final class DeleteStatement extends Statement {

    private final String table;

    private final Expression where;

    public DeleteStatement(String table, Expression where) {
        this.table = table;
        this.where = where;
    }

    public String table() {
        return table;
    }

    public Expression where() {
        return where;
    }

    @Override
    public String type() {
        return "DELETE";
    }
}
