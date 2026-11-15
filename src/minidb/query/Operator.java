package minidb.query;

import minidb.exception.ParseException;

public enum Operator {

    EQ("="),
    NE("<>"),
    LT("<"),
    LE("<="),
    GT(">"),
    GE(">=");

    private final String sql;

    Operator(String sql) {
        this.sql = sql;
    }

    public String sql() {
        return sql;
    }

    public boolean test(int comparison) {
        switch (this) {
            case EQ:
                return comparison == 0;
            case NE:
                return comparison != 0;
            case LT:
                return comparison < 0;
            case LE:
                return comparison <= 0;
            case GT:
                return comparison > 0;
            default:
                return comparison >= 0;
        }
    }

    public boolean isEquality() {
        return this == EQ;
    }

    public boolean isRange() {
        return this == LT || this == LE || this == GT || this == GE;
    }

    public Operator reverse() {
        switch (this) {
            case LT:
                return GT;
            case LE:
                return GE;
            case GT:
                return LT;
            case GE:
                return LE;
            default:
                return this;
        }
    }

    public static Operator parse(String text) {
        if ("=".equals(text) || "==".equals(text)) {
            return EQ;
        }
        if ("<>".equals(text) || "!=".equals(text)) {
            return NE;
        }
        if ("<".equals(text)) {
            return LT;
        }
        if ("<=".equals(text)) {
            return LE;
        }
        if (">".equals(text)) {
            return GT;
        }
        if (">=".equals(text)) {
            return GE;
        }
        throw new ParseException("неизвестный оператор сравнения: " + text, text, 0);
    }
}
