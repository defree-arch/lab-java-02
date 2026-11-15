package minidb.exception;

public class TypeMismatchException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    public TypeMismatchException(String message) {
        super(message);
    }

    public static TypeMismatchException of(String value, String target, String reason) {
        return new TypeMismatchException(String.format("значение %s не может быть приведено к типу %s: %s", value, target, reason));
    }
}
