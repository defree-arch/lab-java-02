package minidb.query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import minidb.type.Value;
import minidb.type.ValueType;

public final class QueryResult {

    private final String statementType;

    private final String message;

    private final List<String> columns;

    private final List<ValueType> types;

    private final List<Value[]> rows;

    private final int affected;

    private final String plan;

    private final int accessedRows;

    private final long elapsedNanos;

    private QueryResult(String statementType, String message, List<String> columns, List<ValueType> types,
                        List<Value[]> rows, int affected, String plan, int accessedRows, long elapsedNanos) {
        this.statementType = statementType;
        this.message = message;
        this.columns = columns;
        this.types = types;
        this.rows = rows;
        this.affected = affected;
        this.plan = plan;
        this.accessedRows = accessedRows;
        this.elapsedNanos = elapsedNanos;
    }

    public static QueryResult message(String statementType, String message) {
        return new QueryResult(statementType, message, null, null, null, 0, null, 0, 0);
    }

    public static QueryResult affected(String statementType, String message, int affected) {
        return new QueryResult(statementType, message, null, null, null, affected, null, 0, 0);
    }

    public static QueryResult table(String statementType, List<String> columns, List<ValueType> types,
                                    List<Value[]> rows, String plan, int accessedRows) {
        return new QueryResult(statementType, null, Collections.unmodifiableList(new ArrayList<String>(columns)),
                Collections.unmodifiableList(new ArrayList<ValueType>(types)),
                Collections.unmodifiableList(new ArrayList<Value[]>(rows)), 0, plan, accessedRows, 0);
    }

    
    public static QueryResult plan(String statementType, String plan) {
        return new QueryResult(statementType, null, null, null, null, 0, plan, 0, 0);
    }

    public QueryResult withElapsed(long nanos) {
        return new QueryResult(statementType, message, columns, types, rows, affected, plan, accessedRows, nanos);
    }

    public String statementType() {
        return statementType;
    }

    public String message() {
        return message;
    }

    public List<String> columns() {
        return columns;
    }

    public List<ValueType> types() {
        return types;
    }

    public List<Value[]> rows() {
        return rows;
    }

    public int affected() {
        return affected;
    }

    public String planDescription() {
        return plan;
    }

    public int accessedRows() {
        return accessedRows;
    }

    public double elapsedMillis() {
        return elapsedNanos / 1000000.0;
    }

    public boolean isTabular() {
        return columns != null;
    }
}
