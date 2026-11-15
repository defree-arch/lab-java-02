package minidb.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import minidb.exception.ParseException;

public final class Lexer {

    private static final Set<String> KEYWORDS = new HashSet<String>(Arrays.asList(
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
            "CREATE", "TABLE", "DROP", "INDEX", "ON", "USING", "PRIMARY", "KEY", "NOT", "NULL",
            "AND", "OR", "IF", "EXISTS", "TRUE", "FALSE", "COUNT", "LIMIT", "EXPLAIN", "UNIQUE", "REFERENCES"));

    private final String source;

    private int position;

    public Lexer(String source) {
        this.source = source == null ? "" : source;
    }

    public List<Token> tokenize() {
        List<Token> tokens = new ArrayList<Token>();
        Token token;
        do {
            token = next();
            tokens.add(token);
        } while (token.type() != TokenType.EOF);
        return tokens;
    }

    private Token next() {
        skipWhitespaceAndComments();
        if (position >= source.length()) {
            return new Token(TokenType.EOF, "", position);
        }
        char c = source.charAt(position);
        if (Character.isLetter(c) || c == '_') {
            return identifier();
        }
        if (Character.isDigit(c) || (c == '-' && position + 1 < source.length() && Character.isDigit(source.charAt(position + 1)))) {
            return number();
        }
        if (c == '\'') {
            return string();
        }
        if (c == '(' || c == ')' || c == ',' || c == ';' || c == '*' || c == '.') {
            Token token = new Token(TokenType.PUNCT, String.valueOf(c), position);
            position++;
            return token;
        }
        if (c == '=' || c == '<' || c == '>' || c == '!') {
            return operator();
        }
        throw new ParseException("недопустимый символ '" + c + "'", source, position);
    }

    private void skipWhitespaceAndComments() {
        while (position < source.length()) {
            char c = source.charAt(position);
            if (Character.isWhitespace(c)) {
                position++;
                continue;
            }
            if (c == '-' && position + 1 < source.length() && source.charAt(position + 1) == '-') {
                while (position < source.length() && source.charAt(position) != '\n') {
                    position++;
                }
                continue;
            }
            break;
        }
    }

    private Token identifier() {
        int start = position;
        while (position < source.length()) {
            char c = source.charAt(position);
            if (Character.isLetterOrDigit(c) || c == '_') {
                position++;
            } else {
                break;
            }
        }
        String text = source.substring(start, position);
        TokenType type = KEYWORDS.contains(text.toUpperCase(Locale.ROOT)) ? TokenType.KEYWORD : TokenType.IDENT;
        return new Token(type, text, start);
    }

    private Token number() {
        int start = position;
        boolean dotSeen = false;
        if (source.charAt(position) == '-') {
            position++;
        }
        while (position < source.length()) {
            char c = source.charAt(position);
            if (Character.isDigit(c)) {
                position++;
            } else if (c == '.' && !dotSeen && position + 1 < source.length() && Character.isDigit(source.charAt(position + 1))) {
                dotSeen = true;
                position++;
            } else {
                break;
            }
        }
        return new Token(TokenType.NUMBER, source.substring(start, position), start);
    }

    private Token string() {
        int start = position;
        position++;
        StringBuilder value = new StringBuilder();
        while (true) {
            if (position >= source.length()) {
                throw new ParseException("не закрыт строковый литерал", source, start);
            }
            char c = source.charAt(position);
            if (c == '\'') {
                if (position + 1 < source.length() && source.charAt(position + 1) == '\'') {
                    value.append('\'');
                    position += 2;
                    continue;
                }
                position++;
                return new Token(TokenType.STRING, value.toString(), start);
            }
            value.append(c);
            position++;
        }
    }

    private Token operator() {
        int start = position;
        char first = source.charAt(position);
        if (position + 1 < source.length()) {
            char second = source.charAt(position + 1);
            String pair = "" + first + second;
            if ("<>".equals(pair) || "<=".equals(pair) || ">=".equals(pair) || "!=".equals(pair)) {
                position += 2;
                return new Token(TokenType.OPERATOR, pair, start);
            }
        }
        if (first == '=' || first == '<' || first == '>') {
            position++;
            return new Token(TokenType.OPERATOR, String.valueOf(first), start);
        }
        throw new ParseException("недопустимый символ '" + first + "'", source, start);
    }
}
