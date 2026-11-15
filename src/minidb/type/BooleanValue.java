package minidb.type;

public final class BooleanValue extends Value {

    private final boolean value;

    public BooleanValue(boolean value) {
        this.value = value;
    }

    public boolean value() {
        return value;
    }

    @Override
    public ValueType type() {
        return ValueType.BOOLEAN;
    }

    @Override
    public String literal() {
        return value ? "TRUE" : "FALSE";
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BooleanValue && value == ((BooleanValue) other).value;
    }

    @Override
    public int hashCode() {
        return Boolean.hashCode(value);
    }

    @Override
    protected int compareSame(Value other) {
        return Boolean.compare(value, ((BooleanValue) other).value);
    }
}
