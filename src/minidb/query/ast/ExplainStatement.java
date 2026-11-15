package minidb.query.ast;

public final class ExplainStatement extends Statement {

    private final Statement statement;

    public ExplainStatement(Statement statement) {
        this.statement = statement;
    }

    public Statement statement() {
        return statement;
    }

    @Override
    public String type() {
        return "EXPLAIN";
    }
}
