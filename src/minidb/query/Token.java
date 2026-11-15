package minidb.query;

public final class Token {

    private final TokenType type;

    private final String text;

    private final int position;

    public Token(TokenType type, String text, int position) {
        this.type = type;
        this.text = text;
        this.position = position;
    }

    public TokenType type() {
        return type;
    }

    public String text() {
        return text;
    }

    public int position() {
        return position;
    }

    public boolean isKeyword(String keyword) {
        return type == TokenType.KEYWORD && text.equalsIgnoreCase(keyword);
    }

    public boolean isWord(String keyword) {
        return (type == TokenType.KEYWORD || type == TokenType.IDENT) && text.equalsIgnoreCase(keyword);
    }

    public boolean isPunct(String punct) {
        return type == TokenType.PUNCT && text.equals(punct);
    }

    public boolean isOperator(String operator) {
        return type == TokenType.OPERATOR && text.equals(operator);
    }

    public boolean isNumber() {
        return type == TokenType.NUMBER;
    }

    public boolean isString() {
        return type == TokenType.STRING;
    }

    public boolean isTrue() {
        return isKeyword("TRUE");
    }

    public boolean isFalse() {
        return isKeyword("FALSE");
    }

    @Override
    public String toString() {
        return type + "(" + text + ")";
    }
}
