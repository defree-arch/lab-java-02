package minidb.exception;

public class DuplicateKeyException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    private final String table;

    private final int key;

    public DuplicateKeyException(String table, int key) {
        super(String.format("нарушена уникальность первичного ключа: в таблице %s уже есть запись с id = %d", table, key));
        this.table = table;
        this.key = key;
    }

    public String table() {
        return table;
    }

    public int key() {
        return key;
    }
}
