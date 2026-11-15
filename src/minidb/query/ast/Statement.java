package minidb.query.ast;

public abstract class Statement {

    public abstract String type();

    @Override
    public String toString() {
        return type();
    }
}
