package minidb.query.ast;

import minidb.core.IndexKind;

public final class CreateIndexStatement extends Statement {

    private final String name;

    private final boolean ifNotExists;

    private final String table;

    private final String column;

    private final IndexKind kind;

    public CreateIndexStatement(String name, boolean ifNotExists, String table, String column, IndexKind kind) {
        this.name = name;
        this.ifNotExists = ifNotExists;
        this.table = table;
        this.column = column;
        this.kind = kind;
    }

    public String name() {
        return name;
    }

    public boolean isIfNotExists() {
        return ifNotExists;
    }

    public String table() {
        return table;
    }

    public String column() {
        return column;
    }

    public IndexKind kind() {
        return kind;
    }

    @Override
    public String type() {
        return "CREATE INDEX";
    }
}
