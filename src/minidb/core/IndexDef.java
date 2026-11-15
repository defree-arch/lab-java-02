package minidb.core;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;


public final class IndexDef {

    private final String name;

    private final String table;

    private final String column;

    private final IndexKind kind;

    private final boolean automatic;

    private final boolean unique;

    public IndexDef(String name, String table, String column, IndexKind kind, boolean automatic, boolean unique) {
        this.name = name.toLowerCase(Locale.ROOT);
        this.table = table.toLowerCase(Locale.ROOT);
        this.column = column.toLowerCase(Locale.ROOT);
        this.kind = kind;
        this.automatic = automatic;
        this.unique = unique;
    }

    public static IndexDef userIndex(String name, String table, String column, IndexKind kind) {
        return new IndexDef(name, table, column, kind, false, false);
    }

    public String name() {
        return name;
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

    public boolean isAutomatic() {
        return automatic;
    }

    public boolean isUnique() {
        return unique;
    }

    public boolean matches(String tableName, String columnName) {
        return table.equalsIgnoreCase(tableName) && column.equalsIgnoreCase(columnName);
    }

    public static String primaryKeyIndexName(String table) {
        return table.toLowerCase(Locale.ROOT) + "__pk";
    }

    public static String foreignKeyIndexName(String table, String column) {
        return table.toLowerCase(Locale.ROOT) + "__" + column.toLowerCase(Locale.ROOT) + "__fk";
    }

    public static IndexDef forPrimaryKey(Schema schema) {
        return new IndexDef(primaryKeyIndexName(schema.name()), schema.name(), schema.primaryKey().name(), IndexKind.HASH, true, true);
    }

    public static IndexDef forForeignKey(Schema schema, String column) {
        return new IndexDef(foreignKeyIndexName(schema.name(), column), schema.name(), column, IndexKind.HASH, true, false);
    }

    public static IndexDef restore(String name, String table, String column, IndexKind kind, boolean automatic, boolean unique) {
        return new IndexDef(name, table, column, kind, automatic, unique);
    }

    @Override
    public String toString() {
        Map<String, String> parts = new LinkedHashMap<String, String>();
        parts.put("index", name);
        parts.put("table", table);
        parts.put("column", column);
        parts.put("kind", kind.sqlName());
        parts.put("mode", automatic ? "auto" : "user");
        return parts.toString();
    }
}
