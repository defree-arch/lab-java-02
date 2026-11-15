package minidb.core;

public enum IndexKind {

    HASH("HASH"),

    TREE("TREE");

    private final String sqlName;

    IndexKind(String sqlName) {
        this.sqlName = sqlName;
    }

    public String sqlName() {
        return sqlName;
    }

    public static IndexKind fromSqlName(String name) {
        if (name == null) {
            return TREE;
        }
        String normalized = name.trim().toUpperCase(java.util.Locale.ROOT);
        if ("HASH".equals(normalized) || "HASH-INDEX".equals(normalized)) {
            return HASH;
        }
        if ("TREE".equals(normalized) || "BTREE".equals(normalized) || "B-TREE".equals(normalized)) {
            return TREE;
        }
        throw new minidb.exception.SchemaException("неизвестный способ организации индекса: " + name);
    }
}
