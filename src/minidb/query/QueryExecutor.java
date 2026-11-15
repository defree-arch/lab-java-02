package minidb.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import minidb.core.Column;
import minidb.core.Database;
import minidb.core.IndexDef;
import minidb.core.Row;
import minidb.core.Schema;
import minidb.core.Table;
import minidb.exception.DbException;
import minidb.exception.DuplicateKeyException;
import minidb.exception.IndexException;
import minidb.exception.NotNullConstraintException;
import minidb.exception.ReferentialIntegrityException;
import minidb.exception.SchemaException;
import minidb.exception.TableNotFoundException;
import minidb.index.Index;
import minidb.query.ast.ColumnDefinition;
import minidb.query.ast.CreateIndexStatement;
import minidb.query.ast.CreateTableStatement;
import minidb.query.ast.DeleteStatement;
import minidb.query.ast.DropIndexStatement;
import minidb.query.ast.DropTableStatement;
import minidb.query.ast.ExplainStatement;
import minidb.query.ast.Expression;
import minidb.query.ast.InsertStatement;
import minidb.query.ast.Literal;
import minidb.query.ast.SelectStatement;
import minidb.query.ast.Statement;
import minidb.query.ast.UpdateStatement;
import minidb.query.plan.Planner;
import minidb.query.plan.ScanPlan;
import minidb.query.predicate.Predicate;
import minidb.query.predicate.Predicates;
import minidb.type.IntValue;
import minidb.type.Value;
import minidb.type.ValueParser;
import minidb.type.ValueType;

public final class QueryExecutor {

    private final Database database;

    private final Planner planner;

    public QueryExecutor(Database database) {
        this.database = database;
        this.planner = new Planner(database.indexes());
    }

    public QueryResult execute(String sql) {
        return execute(new Parser(sql).parseStatement());
    }

    public QueryResult execute(Statement statement) {
        long start = System.nanoTime();
        QueryResult result = dispatch(statement);
        return result.withElapsed(System.nanoTime() - start);
    }

    private QueryResult dispatch(Statement statement) {
        if (statement instanceof InsertStatement) {
            return insert((InsertStatement) statement);
        }
        if (statement instanceof SelectStatement) {
            return select((SelectStatement) statement);
        }
        if (statement instanceof UpdateStatement) {
            return update((UpdateStatement) statement);
        }
        if (statement instanceof DeleteStatement) {
            return delete((DeleteStatement) statement);
        }
        if (statement instanceof CreateTableStatement) {
            return createTable((CreateTableStatement) statement);
        }
        if (statement instanceof DropTableStatement) {
            return dropTable((DropTableStatement) statement);
        }
        if (statement instanceof CreateIndexStatement) {
            return createIndex((CreateIndexStatement) statement);
        }
        if (statement instanceof DropIndexStatement) {
            return dropIndex((DropIndexStatement) statement);
        }
        if (statement instanceof ExplainStatement) {
            return explain((ExplainStatement) statement);
        }
        throw new DbException("неподдерживаемый вид запроса: " + statement.type());
    }

    // ---------------------------------------------------------------- INSERT

    private QueryResult insert(InsertStatement statement) {
        Table table = database.table(statement.table());
        Schema schema = table.schema();
        List<Column> columns = schema.columns();
        int[] targets = resolveTargets(schema, statement.columns());
        List<Row> prepared = new ArrayList<Row>();
        Set<Integer> keysInStatement = new HashSet<Integer>();
        for (List<Expression> tuple : statement.rows()) {
            if (tuple.size() != targets.length) {
                throw new DbException(String.format("в VALUES ожидалось %d значений, получено %d", targets.length, tuple.size()));
            }
            Value[] values = new Value[schema.columnCount()];
            boolean[] filled = new boolean[schema.columnCount()];
            for (int i = 0; i < targets.length; i++) {
                int columnIndex = targets[i];
                if (filled[columnIndex]) {
                    throw new DbException("столбец " + columns.get(columnIndex).name() + " указан в списке дважды");
                }
                values[columnIndex] = literalValue((Literal) tuple.get(i), columns.get(columnIndex));
                filled[columnIndex] = true;
            }
            for (int i = 0; i < values.length; i++) {
                if (!filled[i]) {
                    Column column = columns.get(i);
                    if (column.isNotNull()) {
                        throw new NotNullConstraintException(schema.name(), column.name());
                    }
                    values[i] = column.type().defaultValue();
                }
            }
            Row row = new Row(schema, values);
            if (table.findById(row.primaryKey()) != null || !keysInStatement.add(row.primaryKey())) {
                throw new DuplicateKeyException(schema.name(), row.primaryKey());
            }
            checkForeignKeys(schema, row);
            prepared.add(row);
        }
        for (Row row : prepared) {
            table.insert(row);
        }
        database.flush();
        return QueryResult.affected("INSERT", String.format("INSERT: добавлено записей — %d", prepared.size()), prepared.size());
    }

    private int[] resolveTargets(Schema schema, List<String> names) {
        if (names.isEmpty()) {
            int[] targets = new int[schema.columnCount()];
            for (int i = 0; i < targets.length; i++) {
                targets[i] = i;
            }
            return targets;
        }
        int[] targets = new int[names.size()];
        for (int i = 0; i < names.size(); i++) {
            targets[i] = schema.indexOf(names.get(i));
        }
        return targets;
    }

    private Value literalValue(Literal literal, Column column) {
        return ValueParser.parse(column.type(), literal.text(), literal.isString());
    }

    private void checkForeignKeys(Schema schema, Row row) {
        for (Column column : schema.foreignKeyColumns()) {
            Value value = row.get(column.name());
            if (!database.referencedValueExists(column.referencedTable(), column.referencedColumn(), value)) {
                throw new ReferentialIntegrityException(String.format(
                        "нарушен внешний ключ: %s.%s = %s — в таблице %s нет записи с таким значением %s",
                        schema.name(), column.name(), value.literal(), column.referencedTable(), column.referencedColumn()));
            }
        }
    }


    private QueryResult select(SelectStatement statement) {
        Table table = database.table(statement.table());
        Schema schema = table.schema();
        Predicate predicate = Predicates.build(statement.where(), schema);
        ScanPlan plan = planner.plan(table, predicate);
        if (statement.isCountStar()) {
            int count = 0;
            int accessed = 0;
            Iterator<Row> iterator = plan.open();
            while (iterator.hasNext()) {
                Row row = iterator.next();
                accessed++;
                if (predicate.test(row)) {
                    count++;
                }
                if (statement.limit() > 0 && count >= statement.limit()) {
                    break;
                }
            }
            List<Value[]> rows = new ArrayList<Value[]>();
            rows.add(new Value[]{new IntValue(count)});
            return QueryResult.table("SELECT", Collections.singletonList("COUNT(*)"), Collections.singletonList(ValueType.INT),
                    rows, plan.description(), accessed);
        }
        List<String> headers = new ArrayList<String>();
        List<ValueType> types = new ArrayList<ValueType>();
        int[] projection;
        if (statement.isStar()) {
            projection = new int[schema.columnCount()];
            for (int i = 0; i < projection.length; i++) {
                projection[i] = i;
                headers.add(schema.columns().get(i).name());
                types.add(schema.columns().get(i).type());
            }
        } else {
            projection = new int[statement.columns().size()];
            for (int i = 0; i < projection.length; i++) {
                String name = statement.columns().get(i);
                projection[i] = schema.indexOf(name);
                headers.add(schema.columns().get(projection[i]).name());
                types.add(schema.columns().get(projection[i]).type());
            }
        }
        List<Value[]> rows = new ArrayList<Value[]>();
        int accessed = 0;
        Iterator<Row> iterator = plan.open();
        while (iterator.hasNext()) {
            Row row = iterator.next();
            accessed++;
            if (!predicate.test(row)) {
                continue;
            }
            Value[] out = new Value[projection.length];
            for (int i = 0; i < projection.length; i++) {
                out[i] = row.get(projection[i]);
            }
            rows.add(out);
            if (statement.limit() > 0 && rows.size() >= statement.limit()) {
                break;
            }
        }
        return QueryResult.table("SELECT", headers, types, rows, plan.description(), accessed);
    }


    private QueryResult update(UpdateStatement statement) {
        Table table = database.table(statement.table());
        Schema schema = table.schema();
        if (statement.assignments().isEmpty()) {
            throw new DbException("в запросе UPDATE не указано ни одного столбца");
        }
        int[] targets = new int[statement.assignments().size()];
        Value[] newValues = new Value[statement.assignments().size()];
        int k = 0;
        for (Map.Entry<String, Expression> entry : statement.assignments().entrySet()) {
            int index = schema.indexOf(entry.getKey());
            targets[k] = index;
            newValues[k] = literalValue((Literal) entry.getValue(), schema.columns().get(index));
            k++;
        }
        Predicate predicate = Predicates.build(statement.where(), schema);
        ScanPlan plan = planner.plan(table, predicate);
        List<Row> affected = collect(plan, predicate);
        List<Row> updated = new ArrayList<Row>();
        Set<Integer> newKeys = new HashSet<Integer>();
        for (Row old : affected) {
            Value[] values = old.values();
            for (int i = 0; i < targets.length; i++) {
                values[targets[i]] = newValues[i];
            }
            Row candidate = new Row(schema, values);
            if (candidate.primaryKey() != old.primaryKey()) {
                if (table.findById(candidate.primaryKey()) != null || !newKeys.add(candidate.primaryKey())) {
                    throw new DuplicateKeyException(schema.name(), candidate.primaryKey());
                }
            }
            checkReferencedValues(schema, old, candidate);
            checkForeignKeys(schema, candidate);
            updated.add(candidate);
        }
        for (int i = 0; i < affected.size(); i++) {
            table.update(affected.get(i).primaryKey(), updated.get(i));
        }
        database.flush();
        return QueryResult.affected("UPDATE", String.format("UPDATE: изменено записей — %d", updated.size()), updated.size());
    }

    private void checkReferencedValues(Schema schema, Row old, Row candidate) {
        for (int i = 0; i < schema.columnCount(); i++) {
            if (old.get(i).equals(candidate.get(i))) {
                continue;
            }
            String column = schema.columns().get(i).name();
            if (database.referencingColumns(schema.name(), column).isEmpty()) {
                continue;
            }
            List<Row> children = database.childrenOf(schema.name(), column, old.get(i));
            if (!children.isEmpty()) {
                throw new ReferentialIntegrityException(String.format(
                        "нельзя изменить %s.%s = %s: на это значение ссылается таблица %s (например, id = %d)",
                        schema.name(), column, old.get(i).literal(), children.get(0).schema().name(), children.get(0).primaryKey()));
            }
        }
    }

    private QueryResult delete(DeleteStatement statement) {
        Table table = database.table(statement.table());
        Schema schema = table.schema();
        Predicate predicate = Predicates.build(statement.where(), schema);
        ScanPlan plan = planner.plan(table, predicate);
        List<Row> affected = collect(plan, predicate);
        for (Row row : affected) {
            for (Column column : schema.columns()) {
                if (database.referencingColumns(schema.name(), column.name()).isEmpty()) {
                    continue;
                }
                List<Row> children = database.childrenOf(schema.name(), column.name(), row.get(column.name()));
                if (!children.isEmpty()) {
                    throw new ReferentialIntegrityException(String.format(
                            "нельзя удалить запись %s с id = %d: на неё ссылается таблица %s (например, id = %d)",
                            schema.name(), row.primaryKey(), children.get(0).schema().name(), children.get(0).primaryKey()));
                }
            }
        }
        for (Row row : affected) {
            table.delete(row.primaryKey());
        }
        database.flush();
        return QueryResult.affected("DELETE", String.format("DELETE: удалено записей — %d", affected.size()), affected.size());
    }

    private List<Row> collect(ScanPlan plan, Predicate predicate) {
        List<Row> rows = new ArrayList<Row>();
        Iterator<Row> iterator = plan.open();
        while (iterator.hasNext()) {
            Row row = iterator.next();
            if (predicate.test(row)) {
                rows.add(row);
            }
        }
        return rows;
    }


    private QueryResult createTable(CreateTableStatement statement) {
        if (database.hasTable(statement.table())) {
            if (statement.isIfNotExists()) {
                return QueryResult.message("CREATE TABLE", "CREATE TABLE: таблица " + statement.table() + " уже существует — запрос пропущен");
            }
            throw new SchemaException("таблица " + statement.table() + " уже существует");
        }
        List<Column> columns = new ArrayList<Column>();
        for (ColumnDefinition definition : statement.columns()) {
            ValueType type = ValueType.fromSqlName(definition.typeName());
            Column column;
            if (definition.isPrimaryKey()) {
                column = Column.pk(definition.name());
            } else if (definition.referencedTable() != null) {
                column = Column.reference(definition.name(), type, definition.referencedTable(), definition.referencedColumn());
                if (definition.isNotNull()) {
                    column = column.asRequired();
                }
            } else {
                column = definition.isNotNull() ? Column.required(definition.name(), type) : Column.of(definition.name(), type);
            }
            columns.add(column);
        }
        Schema schema = new Schema(statement.table(), columns);
        database.createTable(schema);
        List<String> indexNames = new ArrayList<String>();
        for (Index index : database.indexes().forTable(schema.name())) {
            indexNames.add(index.definition().name());
        }
        return QueryResult.message("CREATE TABLE", String.format("CREATE TABLE: создана таблица %s (%d столбцов); служебные индексы: %s",
                schema.name(), schema.columnCount(), indexNames));
    }

    private QueryResult dropTable(DropTableStatement statement) {
        if (!database.hasTable(statement.table())) {
            if (statement.isIfExists()) {
                return QueryResult.message("DROP TABLE", "DROP TABLE: таблицы " + statement.table() + " нет — запрос пропущен");
            }
            throw new TableNotFoundException(statement.table());
        }
        database.dropTable(statement.table());
        return QueryResult.message("DROP TABLE", "DROP TABLE: таблица " + statement.table() + " удалена вместе с данными и индексами");
    }

    private QueryResult createIndex(CreateIndexStatement statement) {
        if (database.indexes().byName(statement.name()) != null) {
            if (statement.isIfNotExists()) {
                return QueryResult.message("CREATE INDEX", "CREATE INDEX: индекс " + statement.name() + " уже существует — запрос пропущен");
            }
            throw new IndexException("индекс " + statement.name() + " уже существует");
        }
        database.table(statement.table()).schema().indexOf(statement.column());
        IndexDef definition = IndexDef.userIndex(statement.name(), statement.table(), statement.column(), statement.kind());
        Index index = database.createIndex(definition);
        StringBuilder message = new StringBuilder();
        message.append(String.format("CREATE INDEX: индекс %s построен по столбцу %s.%s (%s), значений — %d, записей — %d",
                index.definition().name(), definition.table(), definition.column(), definition.kind().sqlName(), index.size(), index.entryCount()));
        if (!index.supportsRange()) {
            message.append("; диапазонные условия этот индекс не обслуживает");
        }
        return QueryResult.message("CREATE INDEX", message.toString());
    }

    private QueryResult dropIndex(DropIndexStatement statement) {
        if (database.indexes().byName(statement.name()) == null) {
            if (statement.isIfExists()) {
                return QueryResult.message("DROP INDEX", "DROP INDEX: индекса " + statement.name() + " нет — запрос пропущен");
            }
            throw new IndexException("индекс не найден: " + statement.name());
        }
        database.dropIndex(statement.name());
        return QueryResult.message("DROP INDEX", "DROP INDEX: индекс " + statement.name() + " удалён");
    }

    private QueryResult explain(ExplainStatement statement) {
        Statement inner = statement.statement();
        Table table;
        Predicate predicate;
        if (inner instanceof SelectStatement) {
            table = database.table(((SelectStatement) inner).table());
            predicate = Predicates.build(((SelectStatement) inner).where(), table.schema());
        } else if (inner instanceof UpdateStatement) {
            table = database.table(((UpdateStatement) inner).table());
            predicate = Predicates.build(((UpdateStatement) inner).where(), table.schema());
        } else if (inner instanceof DeleteStatement) {
            table = database.table(((DeleteStatement) inner).table());
            predicate = Predicates.build(((DeleteStatement) inner).where(), table.schema());
        } else {
            return QueryResult.message("EXPLAIN", "EXPLAIN: для запросов типа " + inner.type() + " планирование доступа к записям не требуется");
        }
        StringBuilder text = new StringBuilder("EXPLAIN ").append(inner.type()).append('\n');
        for (String line : planner.explain(table, predicate)) {
            text.append("  ").append(line).append('\n');
        }
        return QueryResult.message("EXPLAIN", text.toString().trim());
    }

    public Planner planner() {
        return planner;
    }

    public static List<String> supportedStatements() {
        return Collections.unmodifiableList(Arrays.asList("INSERT", "SELECT", "UPDATE", "DELETE",
                "CREATE TABLE", "DROP TABLE", "CREATE INDEX", "DROP INDEX", "EXPLAIN"));
    }
}
