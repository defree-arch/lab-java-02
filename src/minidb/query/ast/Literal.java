package minidb.query.ast;

public final class Literal extends Expression {

    private final String text;

    private final boolean string;

    private final int position;

    public Literal(String text, boolean string, int position) {
        this.text = text;
        this.string = string;
        this.position = position;
    }

    public String text() {
        return text;
    }

    public boolean isString() {
        return string;
    }

    public int position() {
        return position;
    }

    @Override
    public String toString() {
        return string ? "'" + text + "'" : text;
    }
}
