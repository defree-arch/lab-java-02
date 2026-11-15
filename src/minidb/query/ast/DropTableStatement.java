package minidb.query.ast;

public final class DropTableStatement extends Statement {

    private final String table;

    private final boolean ifExists;

    public DropTableStatement(String table, boolean ifExists) {
        this.table = table;
        this.ifExists = ifExists;
    }

    public String table() {
        return table;
    }

    public boolean isIfExists() {
        return ifExists;
    }

    @Override
    public String type() {
        return "DROP TABLE";
    }
}
