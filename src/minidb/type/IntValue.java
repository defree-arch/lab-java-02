package minidb.type;

public final class IntValue extends NumericValue {

    private final int value;

    public IntValue(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    @Override
    public double doubleValue() {
        return value;
    }

    @Override
    public ValueType type() {
        return ValueType.INT;
    }

    @Override
    public String literal() {
        return Integer.toString(value);
    }

    @Override
    protected int compareSame(Value other) {
        return Integer.compare(value, ((IntValue) other).value);
    }
}
