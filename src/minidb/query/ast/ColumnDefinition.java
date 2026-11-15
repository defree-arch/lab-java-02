package minidb.query.ast;

public final class ColumnDefinition {

    private final String name;

    private final String typeName;

    private final boolean primaryKey;

    private final boolean notNull;

    private final String referencedTable;

    private final String referencedColumn;

    public ColumnDefinition(String name, String typeName, boolean primaryKey, boolean notNull, String referencedTable, String referencedColumn) {
        this.name = name;
        this.typeName = typeName;
        this.primaryKey = primaryKey;
        this.notNull = notNull;
        this.referencedTable = referencedTable;
        this.referencedColumn = referencedColumn;
    }

    public String name() {
        return name;
    }

    public String typeName() {
        return typeName;
    }

    public boolean isPrimaryKey() {
        return primaryKey;
    }

    public boolean isNotNull() {
        return notNull;
    }

    public String referencedTable() {
        return referencedTable;
    }

    public String referencedColumn() {
        return referencedColumn;
    }

    @Override
    public String toString() {
        return name + " " + typeName + (primaryKey ? " PRIMARY KEY" : "") + (notNull ? " NOT NULL" : "");
    }
}
