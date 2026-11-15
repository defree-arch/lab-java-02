package minidb.query.ast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class InsertStatement extends Statement {

    private final String table;

    private final List<String> columns;

    private final List<List<Expression>> rows;

    public InsertStatement(String table, List<String> columns, List<List<Expression>> rows) {
        this.table = table;
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.rows = Collections.unmodifiableList(rows);
    }

    public String table() {
        return table;
    }

    public List<String> columns() {
        return columns;
    }

    public List<List<Expression>> rows() {
        return rows;
    }

    @Override
    public String type() {
        return "INSERT";
    }
}
