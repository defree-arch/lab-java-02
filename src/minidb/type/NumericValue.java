package minidb.type;

public abstract class NumericValue extends Value {

    public abstract double doubleValue();

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof NumericValue && Double.compare(doubleValue(), ((NumericValue) other).doubleValue()) == 0;
    }

    @Override
    public int hashCode() {
        return Double.hashCode(doubleValue());
    }
}
