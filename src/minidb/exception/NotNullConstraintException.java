package minidb.exception;

public class NotNullConstraintException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    public NotNullConstraintException(String table, String column) {
        super(String.format("для обязательного столбца %s.%s не задано значение", table, column));
    }
}
