package minidb.core;

import minidb.type.ValueType;

public final class Column {

    private final String name;

    private final ValueType type;

    private final boolean primaryKey;

    private final boolean notNull;

    private final String referencedTable;

    private final String referencedColumn;

    private Column(String name, ValueType type, boolean primaryKey, boolean notNull, String referencedTable, String referencedColumn) {
        this.name = name;
        this.type = type;
        this.primaryKey = primaryKey;
        this.notNull = notNull || primaryKey;
        this.referencedTable = referencedTable;
        this.referencedColumn = referencedColumn;
    }

    public static Column pk(String name) {
        return new Column(name, ValueType.INT, true, true, null, null);
    }

    public static Column required(String name, ValueType type) {
        return new Column(name, type, false, true, null, null);
    }

    public static Column of(String name, ValueType type) {
        return new Column(name, type, false, false, null, null);
    }

    public static Column reference(String name, ValueType type, String referencedTable, String referencedColumn) {
        return new Column(name, type, false, false, referencedTable, referencedColumn);
    }

    public Column asRequired() {
        return new Column(name, type, primaryKey, true, referencedTable, referencedColumn);
    }

    public String name() {
        return name;
    }

    public ValueType type() {
        return type;
    }

    public boolean isPrimaryKey() {
        return primaryKey;
    }

    public boolean isNotNull() {
        return notNull;
    }

    public boolean hasReference() {
        return referencedTable != null;
    }

    public String referencedTable() {
        return referencedTable;
    }

    public String referencedColumn() {
        return referencedColumn;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(name).append(' ').append(type.sqlName());
        if (primaryKey) {
            sb.append(" PRIMARY KEY");
        } else {
            if (notNull) {
                sb.append(" NOT NULL");
            }
            if (hasReference()) {
                sb.append(" REFERENCES ").append(referencedTable).append('(').append(referencedColumn).append(')');
            }
        }
        return sb.toString();
    }
}
