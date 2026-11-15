package minidb.query.ast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CreateTableStatement extends Statement {

    private final String table;

    private final boolean ifNotExists;

    private final List<ColumnDefinition> columns;

    public CreateTableStatement(String table, boolean ifNotExists, List<ColumnDefinition> columns) {
        this.table = table;
        this.ifNotExists = ifNotExists;
        this.columns = Collections.unmodifiableList(new ArrayList<ColumnDefinition>(columns));
    }

    public String table() {
        return table;
    }

    public boolean isIfNotExists() {
        return ifNotExists;
    }

    public List<ColumnDefinition> columns() {
        return columns;
    }

    @Override
    public String type() {
        return "CREATE TABLE";
    }
}
