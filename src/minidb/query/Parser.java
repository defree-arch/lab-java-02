package minidb.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import minidb.core.IndexKind;
import minidb.exception.ParseException;
import minidb.query.ast.ColumnDefinition;
import minidb.query.ast.ColumnRef;
import minidb.query.ast.Comparison;
import minidb.query.ast.CreateIndexStatement;
import minidb.query.ast.CreateTableStatement;
import minidb.query.ast.DeleteStatement;
import minidb.query.ast.DropIndexStatement;
import minidb.query.ast.DropTableStatement;
import minidb.query.ast.ExplainStatement;
import minidb.query.ast.Expression;
import minidb.query.ast.InsertStatement;
import minidb.query.ast.Literal;
import minidb.query.ast.LogicalExpression;
import minidb.query.ast.NotExpression;
import minidb.query.ast.SelectStatement;
import minidb.query.ast.Statement;
import minidb.query.ast.UpdateStatement;

public final class Parser {

    private static final Set<String> NOT_A_NAME = new HashSet<String>(Arrays.asList(
            "AND", "OR", "NOT", "WHERE", "FROM", "SET", "VALUES", "INTO", "ON", "USING",
            "PRIMARY", "KEY", "REFERENCES", "IF", "EXISTS", "LIMIT", "SELECT", "INSERT",
            "UPDATE", "DELETE", "CREATE", "DROP", "TABLE", "INDEX", "EXPLAIN"));

    private final String sql;

    private final List<Token> tokens;

    private int index;

    public Parser(String sql) {
        this.sql = sql == null ? "" : sql;
        this.tokens = new Lexer(this.sql).tokenize();
    }

    public Statement parseStatement() {
        Statement statement = parse();
        if (current().isPunct(";")) {
            next();
        }
        Token end = current();
        if (end.type() != TokenType.EOF) {
            throw new ParseException("неожиданный фрагмент после конца запроса: " + end.text(), sql, end.position());
        }
        return statement;
    }

    public List<Statement> parseAll() {
        List<Statement> statements = new ArrayList<Statement>();
        while (true) {
            while (current().isPunct(";")) {
                next();
            }
            if (current().type() == TokenType.EOF) {
                return statements;
            }
            statements.add(parseStatement());
        }
    }

    private Statement parse() {
        Token token = current();
        if (token.isKeyword("EXPLAIN")) {
            next();
            return new ExplainStatement(parse());
        }
        if (token.isKeyword("CREATE")) {
            return parseCreate();
        }
        if (token.isKeyword("DROP")) {
            return parseDrop();
        }
        if (token.isKeyword("INSERT")) {
            return parseInsert();
        }
        if (token.isKeyword("SELECT")) {
            return parseSelect();
        }
        if (token.isKeyword("UPDATE")) {
            return parseUpdate();
        }
        if (token.isKeyword("DELETE")) {
            return parseDelete();
        }
        throw new ParseException("не удалось распознать начало запроса: " + (token.type() == TokenType.EOF ? "конец текста" : token.text()), sql, token.position());
    }

    private Statement parseCreate() {
        next();
        if (current().isKeyword("TABLE")) {
            return parseCreateTable();
        }
        if (current().isKeyword("INDEX")) {
            return parseCreateIndex();
        }
        throw new ParseException("после CREATE ожидается TABLE или INDEX", sql, current().position());
    }

    private Statement parseCreateTable() {
        next();
        boolean ifNotExists = false;
        if (acceptKeyword("IF")) {
            expectKeyword("NOT");
            expectKeyword("EXISTS");
            ifNotExists = true;
        }
        String table = identifier();
        expectPunct("(");
        List<ColumnDefinition> columns = new ArrayList<ColumnDefinition>();
        while (true) {
            columns.add(parseColumnDefinition());
            if (!acceptPunct(",")) {
                break;
            }
        }
        expectPunct(")");
        if (columns.isEmpty()) {
            throw new ParseException("таблица " + table + " должна содержать хотя бы один столбец", sql, current().position());
        }
        return new CreateTableStatement(table, ifNotExists, columns);
    }

    private ColumnDefinition parseColumnDefinition() {
        String name = identifier();
        String typeName = expectTypeName();
        if (acceptPunct("(")) {
            if (current().isNumber()) {
                next();
            }
            expectPunct(")");
        }
        boolean primaryKey = false;
        boolean notNull = false;
        String referencedTable = null;
        String referencedColumn = null;
        while (true) {
            if (acceptKeyword("PRIMARY")) {
                expectKeyword("KEY");
                primaryKey = true;
                continue;
            }
            if (acceptKeyword("NOT")) {
                expectKeyword("NULL");
                notNull = true;
                continue;
            }
            if (acceptKeyword("REFERENCES")) {
                referencedTable = identifier();
                expectPunct("(");
                referencedColumn = identifier();
                expectPunct(")");
                continue;
            }
            break;
        }
        return new ColumnDefinition(name, typeName, primaryKey, notNull, referencedTable, referencedColumn);
    }

    private Statement parseCreateIndex() {
        next();
        boolean ifNotExists = false;
        if (acceptKeyword("IF")) {
            expectKeyword("NOT");
            expectKeyword("EXISTS");
            ifNotExists = true;
        }
        String name = identifier();
        expectKeyword("ON");
        String table = identifier();
        expectPunct("(");
        String column = identifier();
        expectPunct(")");
        IndexKind kind = IndexKind.TREE;
        if (acceptKeyword("USING")) {
            kind = IndexKind.fromSqlName(expectTypeName());
        }
        return new CreateIndexStatement(name, ifNotExists, table, column, kind);
    }

    private Statement parseDrop() {
        next();
        if (acceptKeyword("TABLE")) {
            boolean ifExists = false;
            if (acceptKeyword("IF")) {
                expectKeyword("EXISTS");
                ifExists = true;
            }
            return new DropTableStatement(identifier(), ifExists);
        }
        if (acceptKeyword("INDEX")) {
            boolean ifExists = false;
            if (acceptKeyword("IF")) {
                expectKeyword("EXISTS");
                ifExists = true;
            }
            return new DropIndexStatement(identifier(), ifExists);
        }
        throw new ParseException("после DROP ожидается TABLE или INDEX", sql, current().position());
    }

    private Statement parseInsert() {
        next();
        expectKeyword("INTO");
        String table = identifier();
        List<String> columns = new ArrayList<String>();
        if (acceptPunct("(")) {
            do {
                columns.add(identifier());
            } while (acceptPunct(","));
            expectPunct(")");
        }
        expectKeyword("VALUES");
        List<List<Expression>> rows = new ArrayList<List<Expression>>();
        do {
            expectPunct("(");
            List<Expression> tuple = new ArrayList<Expression>();
            do {
                tuple.add(parseLiteral());
            } while (acceptPunct(","));
            expectPunct(")");
            rows.add(tuple);
        } while (acceptPunct(","));
        return new InsertStatement(table, columns, rows);
    }

    private Statement parseSelect() {
        next();
        boolean star = false;
        boolean countStar = false;
        List<String> columns = new ArrayList<String>();
        if (acceptPunct("*")) {
            star = true;
        } else if (acceptKeyword("COUNT")) {
            expectPunct("(");
            expectPunct("*");
            expectPunct(")");
            countStar = true;
        } else {
            do {
                columns.add(strictIdentifier());
            } while (acceptPunct(","));
        }
        expectKeyword("FROM");
        String table = identifier();
        Expression where = null;
        if (acceptKeyword("WHERE")) {
            where = parseExpression();
        }
        int limit = 0;
        if (acceptKeyword("LIMIT")) {
            Token number = current();
            if (!number.isNumber()) {
                throw new ParseException("после LIMIT ожидается число", sql, number.position());
            }
            next();
            try {
                limit = Integer.parseInt(number.text());
            } catch (NumberFormatException e) {
                throw new ParseException("некорректное значение LIMIT: " + number.text(), sql, number.position());
            }
        }
        return new SelectStatement(table, star, countStar, columns, where, limit);
    }

    private Statement parseUpdate() {
        next();
        String table = identifier();
        expectKeyword("SET");
        Map<String, Expression> assignments = new LinkedHashMap<String, Expression>();
        do {
            String column = identifier();
            Token operator = current();
            if (!operator.isOperator("=")) {
                throw new ParseException("после имени столбца ожидается знак =", sql, operator.position());
            }
            next();
            Expression value = parseLiteral();
            if (assignments.put(column, value) != null) {
                throw new ParseException("столбец " + column + " указан в SET более одного раза", sql, operator.position());
            }
        } while (acceptPunct(","));
        Expression where = null;
        if (acceptKeyword("WHERE")) {
            where = parseExpression();
        }
        return new UpdateStatement(table, assignments, where);
    }

    private Statement parseDelete() {
        next();
        expectKeyword("FROM");
        String table = identifier();
        Expression where = null;
        if (acceptKeyword("WHERE")) {
            where = parseExpression();
        }
        return new DeleteStatement(table, where);
    }

    private Expression parseExpression() {
        Expression expression = parseAnd();
        while (acceptKeyword("OR")) {
            expression = new LogicalExpression(LogicalExpression.Kind.OR, expression, parseAnd());
        }
        return expression;
    }

    private Expression parseAnd() {
        Expression expression = parseNot();
        while (acceptKeyword("AND")) {
            expression = new LogicalExpression(LogicalExpression.Kind.AND, expression, parseNot());
        }
        return expression;
    }

    private Expression parseNot() {
        if (acceptKeyword("NOT")) {
            return new NotExpression(parseNot());
        }
        return parsePrimary();
    }

    private Expression parsePrimary() {
        if (acceptPunct("(")) {
            Expression expression = parseExpression();
            expectPunct(")");
            return expression;
        }
        return parseComparison();
    }

    private Expression parseComparison() {
        Expression left = parseOperand();
        Token operator = current();
        if (operator.type() != TokenType.OPERATOR) {
            throw new ParseException("ожидается оператор сравнения (=, <>, <, <=, >, >=), получено: " + describe(operator), sql, operator.position());
        }
        next();
        Expression right = parseOperand();
        return new Comparison(left, Operator.parse(operator.text()), right);
    }

    private Expression parseOperand() {
        Token token = current();
        if (token.type() == TokenType.NUMBER || token.type() == TokenType.STRING || token.isTrue() || token.isFalse()) {
            return parseLiteral();
        }
        if (!canStartName(token)) {
            throw new ParseException("ожидается имя столбца или литерал, получено: " + describe(token), sql, token.position());
        }
        int position = token.position();
        String name = identifier();
        if (acceptPunct(".")) {
            name = identifier();
        }
        return new ColumnRef(name, position);
    }

    private Expression parseLiteral() {
        Token token = current();
        if (token.type() == TokenType.NUMBER || token.type() == TokenType.STRING) {
            next();
            return new Literal(token.text(), token.isString(), token.position());
        }
        if (token.isTrue() || token.isFalse()) {
            next();
            return new Literal(token.text(), false, token.position());
        }
        throw new ParseException("ожидается литерал (число, строка в апострофах, TRUE или FALSE), получено: " + describe(token), sql, token.position());
    }

    private boolean canStartName(Token token) {
        if (token.type() == TokenType.IDENT) {
            return true;
        }
        if (token.type() != TokenType.KEYWORD) {
            return false;
        }
        return !NOT_A_NAME.contains(token.text().toUpperCase(Locale.ROOT));
    }

    private String describe(Token token) {
        return token.type() == TokenType.EOF ? "конец текста" : "'" + token.text() + "'";
    }

    private Token current() {
        return tokens.get(index);
    }

    private void next() {
        if (index < tokens.size() - 1) {
            index++;
        }
    }

    private boolean acceptKeyword(String keyword) {
        if (current().isKeyword(keyword)) {
            next();
            return true;
        }
        return false;
    }

    private void expectKeyword(String keyword) {
        if (!acceptKeyword(keyword)) {
            throw new ParseException("ожидается ключевое слово " + keyword + ", получено: " + describe(current()), sql, current().position());
        }
    }

    private boolean acceptPunct(String punct) {
        if (current().isPunct(punct)) {
            next();
            return true;
        }
        return false;
    }

    private void expectPunct(String punct) {
        if (!acceptPunct(punct)) {
            throw new ParseException("ожидается '" + punct + "', получено: " + describe(current()), sql, current().position());
        }
    }

    private String identifier() {
        Token token = current();
        if (token.type() != TokenType.IDENT && token.type() != TokenType.KEYWORD) {
            throw new ParseException("ожидается имя, получено: " + describe(token), sql, token.position());
        }
        next();
        return token.text().toLowerCase(Locale.ROOT);
    }

    private String strictIdentifier() {
        Token token = current();
        if (token.type() != TokenType.IDENT) {
            throw new ParseException("ожидается имя столбца, получено: " + describe(token), sql, token.position());
        }
        next();
        return token.text().toLowerCase(Locale.ROOT);
    }

    private String expectTypeName() {
        Token token = current();
        if (token.type() != TokenType.IDENT && token.type() != TokenType.KEYWORD) {
            throw new ParseException("ожидается имя типа данных, получено: " + describe(token), sql, token.position());
        }
        next();
        return token.text();
    }
}
