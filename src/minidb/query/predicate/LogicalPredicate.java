package minidb.query.predicate;

import java.util.ArrayList;
import java.util.List;

import minidb.core.Row;

public final class LogicalPredicate implements Predicate {

    public enum Kind {

        AND,
        OR,
        NOT,
        TRUE
    }

    private final Kind kind;

    private final Predicate left;

    private final Predicate right;

    private LogicalPredicate(Kind kind, Predicate left, Predicate right) {
        this.kind = kind;
        this.left = left;
        this.right = right;
    }

    public static LogicalPredicate and(Predicate left, Predicate right) {
        return new LogicalPredicate(Kind.AND, left, right);
    }

    public static LogicalPredicate or(Predicate left, Predicate right) {
        return new LogicalPredicate(Kind.OR, left, right);
    }

    public static LogicalPredicate not(Predicate predicate) {
        return new LogicalPredicate(Kind.NOT, predicate, null);
    }

    public static LogicalPredicate alwaysTrue() {
        return new LogicalPredicate(Kind.TRUE, null, null);
    }

    @Override
    public boolean test(Row row) {
        switch (kind) {
            case AND:
                return left.test(row) && right.test(row);
            case OR:
                return left.test(row) || right.test(row);
            case NOT:
                return !left.test(row);
            default:
                return true;
        }
    }

    @Override
    public boolean isAlwaysTrue() {
        return kind == Kind.TRUE;
    }

    public Kind kind() {
        return kind;
    }

    public Predicate left() {
        return left;
    }

    public Predicate right() {
        return right;
    }
    
    public List<FieldPredicate> conjuncts() {
        List<FieldPredicate> result = new ArrayList<FieldPredicate>();
        collectConjuncts(this, result);
        return result;
    }

    private static void collectConjuncts(Predicate predicate, List<FieldPredicate> result) {
        if (predicate instanceof FieldPredicate) {
            result.add((FieldPredicate) predicate);
            return;
        }
        if (predicate instanceof LogicalPredicate) {
            LogicalPredicate logical = (LogicalPredicate) predicate;
            if (logical.kind() == Kind.AND) {
                collectConjuncts(logical.left(), result);
                collectConjuncts(logical.right(), result);
            }
        }
    }

    @Override
    public String toString() {
        switch (kind) {
            case AND:
                return "(" + left + " AND " + right + ")";
            case OR:
                return "(" + left + " OR " + right + ")";
            case NOT:
                return "NOT (" + left + ")";
            default:
                return "TRUE";
        }
    }
}
