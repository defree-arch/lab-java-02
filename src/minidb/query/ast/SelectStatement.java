package minidb.query.ast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SelectStatement extends Statement {

    private final String table;

    private final boolean star;

    private final boolean countStar;

    private final List<String> columns;

    private final Expression where;

    private final int limit;

    public SelectStatement(String table, boolean star, boolean countStar, List<String> columns, Expression where, int limit) {
        this.table = table;
        this.star = star;
        this.countStar = countStar;
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.where = where;
        this.limit = limit;
    }

    public String table() {
        return table;
    }

    public boolean isStar() {
        return star;
    }

    public boolean isCountStar() {
        return countStar;
    }

    public List<String> columns() {
        return columns;
    }

    public Expression where() {
        return where;
    }

    public int limit() {
        return limit;
    }

    @Override
    public String type() {
        return "SELECT";
    }
}
