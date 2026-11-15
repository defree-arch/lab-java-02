package minidb.exception;

public class TableNotFoundException extends DbException {

    private static final long serialVersionUID = 1L;

    public TableNotFoundException(String table) {
        super("таблица не найдена: " + table);
    }
}
