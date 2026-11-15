package minidb.type;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public final class DateValue extends Value {

    public static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final LocalDate value;

    public DateValue(LocalDate value) {
        if (value == null) {
            throw new IllegalArgumentException("значение даты не может быть null");
        }
        this.value = value;
    }

    public LocalDate value() {
        return value;
    }

    @Override
    public ValueType type() {
        return ValueType.DATE;
    }

    @Override
    public String literal() {
        return "'" + value.format(ISO) + "'";
    }

    @Override
    public String display() {
        return value.format(ISO);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DateValue && value.equals(((DateValue) other).value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    protected int compareSame(Value other) {
        return value.compareTo(((DateValue) other).value);
    }
}
