package minidb.exception;

public class ConstraintViolationException extends DbException {

    private static final long serialVersionUID = 1L;

    public ConstraintViolationException(String message) {
        super(message);
    }
}
