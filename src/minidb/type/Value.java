package minidb.type;

import minidb.exception.TypeMismatchException;

public abstract class Value implements Comparable<Value> {

    public abstract ValueType type();

    public abstract String literal();

    public String display() {
        return literal();
    }

    @Override
    public final int compareTo(Value other) {
        if (other == null) {
            throw new NullPointerException("сравнение с null не поддерживается");
        }
        if (this instanceof NumericValue && other instanceof NumericValue) {
            return Double.compare(((NumericValue) this).doubleValue(), ((NumericValue) other).doubleValue());
        }
        if (type() != other.type()) {
            throw new TypeMismatchException(String.format("нельзя сравнить значения типов %s и %s", type().sqlName(), other.type().sqlName()));
        }
        return compareSame(other);
    }

    protected abstract int compareSame(Value other);

    @Override
    public String toString() {
        return display();
    }
}
