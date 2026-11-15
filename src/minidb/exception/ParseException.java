package minidb.exception;

public class ParseException extends DbException {

    private static final long serialVersionUID = 1L;

    private final String query;

    private final int position;

    public ParseException(String message, String query, int position) {
        super(String.format("%s (позиция %d в запросе: %s)", message, position, abbreviate(query)));
        this.query = query;
        this.position = position;
    }

    public String query() {
        return query;
    }

    public int position() {
        return position;
    }

    private static String abbreviate(String query) {
        if (query == null) {
            return "";
        }
        String flat = query.replaceAll("\\s+", " ").trim();
        return flat.length() <= 60 ? flat : flat.substring(0, 57) + "...";
    }
}
