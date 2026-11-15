package minidb.query.ast;

public final class DropIndexStatement extends Statement {

    private final String name;

    private final boolean ifExists;

    
    public DropIndexStatement(String name, boolean ifExists) {
        this.name = name;
        this.ifExists = ifExists;
    }

    public String name() {
        return name;
    }

    public boolean isIfExists() {
        return ifExists;
    }

    @Override
    public String type() {
        return "DROP INDEX";
    }
}
