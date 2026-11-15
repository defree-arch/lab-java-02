package minidb.exception;


public class ReferentialIntegrityException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;


    public ReferentialIntegrityException(String message) {
        super(message);
    }
}
