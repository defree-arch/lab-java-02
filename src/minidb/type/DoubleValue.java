package minidb.type;

public final class DoubleValue extends NumericValue {

    private final double value;

    public DoubleValue(double value) {
        this.value = value;
    }

    public double value() {
        return value;
    }

    @Override
    public double doubleValue() {
        return value;
    }

    @Override
    public ValueType type() {
        return ValueType.DOUBLE;
    }

    @Override
    public String literal() {
        return format(value);
    }

    public static String format(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return String.valueOf((long) value) + ".0";
        }
        return String.valueOf(value);
    }

    @Override
    protected int compareSame(Value other) {
        return Double.compare(value, ((DoubleValue) other).value);
    }
}
