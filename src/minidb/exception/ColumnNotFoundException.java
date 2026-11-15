package minidb.exception;

public class ColumnNotFoundException extends DbException {

    private static final long serialVersionUID = 1L;

    public ColumnNotFoundException(String table, String column) {
        super(String.format("в таблице %s нет столбца %s", table, column));
    }
}
