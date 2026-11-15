package minidb.query.ast;

public final class NotExpression extends Expression {

    private final Expression expression;

    public NotExpression(Expression expression) {
        this.expression = expression;
    }

    public Expression expression() {
        return expression;
    }

    @Override
    public String toString() {
        return "NOT " + expression;
    }
}
