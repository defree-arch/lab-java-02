package minidb.query.predicate;

import java.util.List;

import minidb.core.Schema;
import minidb.exception.DbException;
import minidb.exception.TypeMismatchException;
import minidb.query.Operator;
import minidb.query.ast.ColumnRef;
import minidb.query.ast.Comparison;
import minidb.query.ast.Expression;
import minidb.query.ast.Literal;
import minidb.query.ast.LogicalExpression;
import minidb.query.ast.NotExpression;
import minidb.type.Value;
import minidb.type.ValueParser;
import minidb.type.ValueType;

public final class Predicates {

    private Predicates() {
    }

    public static Predicate alwaysTrue() {
        return LogicalPredicate.alwaysTrue();
    }

    
    public static Predicate build(Expression expression, Schema schema) {
        if (expression == null) {
            return alwaysTrue();
        }
        if (expression instanceof Comparison) {
            return comparison((Comparison) expression, schema);
        }
        if (expression instanceof LogicalExpression) {
            LogicalExpression logical = (LogicalExpression) expression;
            Predicate left = build(logical.left(), schema);
            Predicate right = build(logical.right(), schema);
            if (left.isAlwaysTrue() && right.isAlwaysTrue()) {
                return alwaysTrue();
            }
            if (left.isAlwaysTrue()) {
                return right;
            }
            if (right.isAlwaysTrue()) {
                return left;
            }
            return logical.kind() == LogicalExpression.Kind.AND ? LogicalPredicate.and(left, right) : LogicalPredicate.or(left, right);
        }
        if (expression instanceof NotExpression) {
            return LogicalPredicate.not(build(((NotExpression) expression).expression(), schema));
        }
        throw new DbException("в условии WHERE допустимы только сравнения столбцов с литералами");
    }

    private static Predicate comparison(Comparison comparison, Schema schema) {
        Expression left = comparison.left();
        Expression right = comparison.right();
        if (left instanceof ColumnRef && right instanceof Literal) {
            return field((ColumnRef) left, comparison.operator(), (Literal) right, schema);
        }
        if (left instanceof Literal && right instanceof ColumnRef) {
            return field((ColumnRef) right, comparison.operator().reverse(), (Literal) left, schema);
        }
        if (left instanceof ColumnRef && right instanceof ColumnRef) {
            throw new TypeMismatchException("сравнение двух столбцов не поддерживается: " + comparison);
        }
        throw new DbException("сравнивать можно столбец с литералом, а не: " + comparison);
    }

    private static Predicate field(ColumnRef columnRef, Operator operator, Literal literal, Schema schema) {
        if (!schema.hasColumn(columnRef.column())) {
            throw new minidb.exception.ColumnNotFoundException(schema.name(), columnRef.column());
        }
        int index = schema.indexOf(columnRef.column());
        ValueType type = schema.columns().get(index).type();
        Value value = ValueParser.parse(type, literal.text(), literal.isString());
        return new FieldPredicate(schema.columns().get(index).name(), index, type, operator, value);
    }

    public static List<FieldPredicate> conjuncts(Predicate predicate) {
        if (predicate instanceof LogicalPredicate) {
            return ((LogicalPredicate) predicate).conjuncts();
        }
        List<FieldPredicate> result = new java.util.ArrayList<FieldPredicate>();
        if (predicate instanceof FieldPredicate) {
            result.add((FieldPredicate) predicate);
        }
        return result;
    }
}
