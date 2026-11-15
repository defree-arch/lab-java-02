package minidb.query.ast;

import minidb.query.Operator;

public final class Comparison extends Expression {

    private final Expression left;

    private final Operator operator;

    private final Expression right;

    public Comparison(Expression left, Operator operator, Expression right) {
        this.left = left;
        this.operator = operator;
        this.right = right;
    }

    public Expression left() {
        return left;
    }

    public Operator operator() {
        return operator;
    }

    public Expression right() {
        return right;
    }

    @Override
    public String toString() {
        return left + " " + operator.sql() + " " + right;
    }
}
