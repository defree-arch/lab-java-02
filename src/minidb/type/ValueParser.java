package minidb.type;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import minidb.exception.TypeMismatchException;

public final class ValueParser {

    private static final DateTimeFormatter RU = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private ValueParser() {
    }

    
    public static Value parse(ValueType target, String raw, boolean quoted) {
        String text = raw == null ? "" : raw.trim();
        switch (target) {
            case INT:
                return parseInt(text, quoted);
            case DOUBLE:
                return parseDouble(text, quoted);
            case STRING:
                if (!quoted) {
                    throw new TypeMismatchException(String.format(
                            "значение %s не является строковым литералом: строки записываются в апострофах, например 'Toyota'", text));
                }
                return new StringValue(raw == null ? "" : raw);
            case DATE:
                return parseDate(text);
            case BOOLEAN:
                return parseBoolean(text, quoted);
            default:
                throw new TypeMismatchException("неизвестный целевой тип: " + target);
        }
    }

    private static Value parseInt(String text, boolean quoted) {
        try {
            return new IntValue(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            if (quoted && text.indexOf('.') >= 0) {
                throw TypeMismatchException.of("'" + text + "'", "INT", "дробное значение нельзя записать в целочисленный столбец");
            }
            throw TypeMismatchException.of(quoted ? "'" + text + "'" : text, "INT", "ожидается целое число от -2147483648 до 2147483647");
        }
    }

    private static Value parseDouble(String text, boolean quoted) {
        try {
            return new DoubleValue(Double.parseDouble(text));
        } catch (NumberFormatException e) {
            throw TypeMismatchException.of(quoted ? "'" + text + "'" : text, "DOUBLE", "ожидается число, например 25000.0");
        }
    }

    private static Value parseDate(String text) {
        try {
            return new DateValue(LocalDate.parse(text, ValueParser.ISO_FORMAT));
        } catch (RuntimeException ignored) {
            
        }
        try {
            return new DateValue(LocalDate.parse(text, RU));
        } catch (RuntimeException e) {
            throw TypeMismatchException.of("'" + text + "'", "DATE", "ожидается дата в формате ГГГГ-ММ-ДД");
        }
    }

    private static Value parseBoolean(String text, boolean quoted) {
        String normalized = text.toUpperCase(Locale.ROOT);
        if ("TRUE".equals(normalized) || "1".equals(normalized)) {
            return new BooleanValue(true);
        }
        if ("FALSE".equals(normalized) || "0".equals(normalized)) {
            return new BooleanValue(false);
        }
        throw TypeMismatchException.of(quoted ? "'" + text + "'" : text, "BOOLEAN", "ожидается TRUE или FALSE");
    }

    private static final DateTimeFormatter ISO_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
}
