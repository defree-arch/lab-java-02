package minidb.type;

public final class StringValue extends Value {

    private final String value;

    
    public StringValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("строковое значение не может быть null");
        }
        this.value = value;
    }

    public String value() {
        return value;
    }

    @Override
    public ValueType type() {
        return ValueType.STRING;
    }

    @Override
    public String literal() {
        return "'" + value.replace("'", "''") + "'";
    }

    @Override
    public String display() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof StringValue && value.equals(((StringValue) other).value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    protected int compareSame(Value other) {
        return value.compareTo(((StringValue) other).value);
    }
}
