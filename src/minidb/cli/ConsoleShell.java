package minidb.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;

import minidb.core.Database;
import minidb.core.Table;
import minidb.exception.DbException;
import minidb.index.Index;
import minidb.query.QueryExecutor;
import minidb.query.QueryResult;
import minidb.query.SqlScript;


public final class ConsoleShell {

    private static final String PROMPT = "minidb> ";

    private static final String CONTINUATION = "     -> ";

    private final Database database;

    private final QueryExecutor executor;

    private final BufferedReader input;

    private final PrintStream out;

    private final boolean echo;

    private boolean timing = true;


    public ConsoleShell(Database database, InputStream input, PrintStream out, boolean echo, Charset charset) {
        this.database = database;
        this.executor = new QueryExecutor(database);
        this.input = new BufferedReader(new InputStreamReader(input, charset));
        this.out = out;
        this.echo = echo;
    }

    public void printBanner() {
        out.println("  Мини-СУБД (лабораторная работа №2), версия 1.0");
        out.println("  Java " + System.getProperty("java.version") + ", каталог данных: " + database.dataDirectory());
        for (String line : database.startupLog()) {
            out.println("  * " + line);
        }
        out.print(database.summary());
        out.println("  Введите \\h для справки по командам, \\q для выхода.");
        out.println("  Запросы завершаются точкой с запятой.");
    }

    public void runInteractive() {
        StringBuilder buffer = new StringBuilder();
        while (true) {
            out.print(buffer.length() == 0 ? PROMPT : CONTINUATION);
            out.flush();
            String line;
            try {
                line = input.readLine();
            } catch (IOException e) {
                out.println("Ошибка чтения ввода: " + e.getMessage());
                return;
            }
            if (line == null) {
                out.println();
                out.println("Завершение работы, сохранение данных...");
                return;
            }
            String trimmed = line.trim();
            if (buffer.length() == 0) {
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (trimmed.startsWith("\\") || trimmed.equalsIgnoreCase("exit") || trimmed.equalsIgnoreCase("quit")
                        || trimmed.equalsIgnoreCase("help") || trimmed.equalsIgnoreCase("tables")) {
                    if (!handleCommand(trimmed)) {
                        return;
                    }
                    continue;
                }
            }
            buffer.append(line).append('\n');
            if (!consume(buffer)) {
                return;
            }
        }
    }

    private boolean consume(StringBuilder buffer) {
        while (true) {
            int end = findStatementEnd(buffer.toString());
            if (end < 0) {
                return true;
            }
            String sql = buffer.substring(0, end).trim();
            buffer.delete(0, end);
            if (!sql.isEmpty()) {
                executeStatement(sql);
            }
        }
    }

    private int findStatementEnd(String text) {
        boolean inString = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\'') {
                inString = !inString;
            } else if (c == ';' && !inString) {
                return i + 1;
            }
        }
        return -1;
    }

    public void runScript(Path file) {
        String text;
        try {
            text = new String(Files.readAllBytes(file), Charset.forName("UTF-8"));
        } catch (IOException e) {
            out.println("Не удалось прочитать файл сценария " + file + ": " + e.getMessage());
            return;
        }
        out.println("   выполняется сценарий " + file + "    ");
        for (String sql : SqlScript.split(text)) {
            if (echo) {
                out.println();
                out.println(PROMPT + sql + ";");
            }
            executeStatement(sql);
        }
        out.println("   сценарий выполнен   ");
    }

    public boolean executeStatement(String sql) {
        try {
            QueryResult result = executor.execute(sql);
            printResult(result);
            return true;
        } catch (DbException e) {
            out.println("Ошибка: " + e.getMessage());
            return false;
        } catch (RuntimeException e) {
            out.println("Внутренняя ошибка: " + e);
            return false;
        }
    }

    private void printResult(QueryResult result) {
        if (result.isTabular()) {
            out.println(TablePrinter.render(result));
            out.println(String.format("(%d строк, %s, просмотрено записей: %d)%s",
                    result.rows().size(), time(result.elapsedMillis()), result.accessedRows(),
                    result.planDescription() == null ? "" : " [план: " + result.planDescription() + "]"));
        } else if (result.planDescription() != null) {
            out.println(result.planDescription());
        } else if (result.message() != null) {
            out.println(result.message() + (timing ? " (" + time(result.elapsedMillis()) + ")" : ""));
        }
    }

    private String time(double millis) {
        if (!timing) {
            return "время скрыто";
        }
        return String.format(java.util.Locale.ROOT, "%.2f мс", millis);
    }

    private boolean handleCommand(String line) {
        String command = line.trim();
        String lower = command.toLowerCase(java.util.Locale.ROOT);
        if (lower.equals("\\q") || lower.equals("exit") || lower.equals("quit") || lower.equals("\\quit")) {
            out.println("Завершение работы, сохранение данных...");
            return false;
        }
        if (lower.equals("\\h") || lower.equals("help") || lower.equals("\\?")) {
            printHelp();
            return true;
        }
        if (lower.equals("\\dt") || lower.equals("tables")) {
            printTables();
            return true;
        }
        if (lower.startsWith("\\d ") || lower.startsWith("describe ")) {
            String name = command.substring(command.indexOf(' ') + 1).trim();
            describeTable(name);
            return true;
        }
        if (lower.equals("\\di") || lower.equals("indexes")) {
            printIndexes();
            return true;
        }
        if (lower.startsWith("\\i ") || lower.startsWith("source ")) {
            String name = command.substring(command.indexOf(' ') + 1).trim();
            runScript(java.nio.file.Paths.get(name));
            return true;
        }
        if (lower.equals("\\save")) {
            long start = System.nanoTime();
            database.checkpoint();
            out.println(String.format("Данные сохранены на диск (%s)", time((System.nanoTime() - start) / 1000000.0)));
            return true;
        }
        if (lower.equals("\\compact") || lower.equals("\\vacuum")) {
            for (Table table : database.tables()) {
                table.compact();
            }
            out.println("Журналы таблиц компактифицированы: " + database.tables().size() + " шт.");
            return true;
        }
        if (lower.equals("\\reindex")) {
            long start = System.nanoTime();
            for (String message : database.indexes().reindexAll(database.tables())) {
                out.println("  " + message);
            }
            out.println(String.format("Индексы пересобраны (%s)", time((System.nanoTime() - start) / 1000000.0)));
            return true;
        }
        if (lower.equals("\\timing")) {
            timing = !timing;
            out.println("Вывод времени выполнения: " + (timing ? "включён" : "выключен"));
            return true;
        }
        if (lower.startsWith("\\sync")) {
            String argument = lower.length() > 5 ? lower.substring(5).trim() : "";
            if ("off".equals(argument)) {
                database.setSyncEnabled(false);
                out.println("Сброс данных на диск после каждого запроса ОТКЛЮЧЁН: изменения быстрее, но при аварии последние запросы могут быть потеряны");
            } else if ("on".equals(argument)) {
                database.setSyncEnabled(true);
                out.println("Сброс данных на диск после каждого запроса включён (режим по умолчанию)");
            } else {
                out.println("Режим сброса на диск: " + (database.isSyncEnabled() ? "включён" : "ОТКЛЮЧЁН") + " (\\sync on | \\sync off)");
            }
            return true;
        }
        if (lower.equals("\\status")) {
            out.print(database.summary());
            return true;
        }
        out.println("Неизвестная команда: " + command + " (\\h — справка)");
        return true;
    }

    private void printHelp() {
        out.println("Служебные команды:");
        out.println("  \\h, help                — эта справка");
        out.println("  \\dt, tables             — список таблиц с числом записей");
        out.println("  \\d <таблица>            — описание таблицы (столбцы, типы, индексы)");
        out.println("  \\di, indexes            — список индексов");
        out.println("  \\i <файл>               — выполнить сценарий из файла");
        out.println("  \\save                   — сохранить данные, индексы и каталог на диск");
        out.println("  \\compact                — компактифицировать журналы таблиц");
        out.println("  \\reindex                — пересобрать все индексы");
        out.println("  \\timing                 — включить/выключить вывод времени");
        out.println("  \\q, exit                — выход");
        out.println("Поддерживаемые запросы: " + QueryExecutor.supportedStatements());
        out.println("Примеры:");
        out.println("  INSERT INTO cars (id, brand, model, price, produced, available) VALUES (4, 'Audi', 'A6', 52000.0, '2024-05-17', TRUE);");
        out.println("  SELECT brand, price FROM cars WHERE price > 20000 ORDER BY price;  -- ORDER BY не поддерживается");
        out.println("  SELECT * FROM cars WHERE price > 20000;");
        out.println("  SELECT COUNT(*) FROM cars WHERE brand = 'Toyota';");
        out.println("  UPDATE cars SET price = 30000 WHERE id = 2;");
        out.println("  DELETE FROM cars WHERE brand = 'Toyota';");
        out.println("  CREATE INDEX idx_cars_brand ON cars (brand);");
        out.println("  EXPLAIN SELECT * FROM cars WHERE brand = 'Toyota';");
    }

    private void printTables() {
        out.print(database.summary());
    }

    private void describeTable(String name) {
        if (!database.hasTable(name)) {
            out.println("Таблица не найдена: " + name);
            return;
        }
        Table table = database.table(name);
        out.println("таблица " + table.schema().name() + ", записей: " + table.size() + ", файл: " + table.file());
        out.println("+----+------------------+-------------+---------------------------+");
        for (minidb.core.Column column : table.schema().columns()) {
            Index index = database.indexes().forColumn(table.schema().name(), column.name());
            out.println(String.format("| %-2s | %-16s | %-11s | %s",
                    column.isPrimaryKey() ? "PK" : "  ",
                    column.name(), column.type().sqlName(),
                    (index == null ? "без индекса" : "индекс " + index.definition().name() + " (" + index.definition().kind().sqlName() + ")")));
        }
        out.println("+----+------------------+-------------+---------------------------+");
    }

    private void printIndexes() {
        List<Index> indexes = new java.util.ArrayList<Index>();
        for (Table table : database.tables()) {
            indexes.addAll(database.indexes().forTable(table.schema().name()));
        }
        if (indexes.isEmpty()) {
            out.println("Индексов нет");
            return;
        }
        out.println("+----------------------+----------+----------------+--------+----------------+");
        out.println(String.format("| %-20s | %-8s | %-14s | %-6s | %-14s |", "индекс", "таблица", "столбец", "тип", "назначение"));
        out.println("+----------------------+----------+----------------+--------+----------------+");
        for (Index index : indexes) {
            out.println(String.format("| %-20s | %-8s | %-14s | %-6s | %-14s |",
                    index.definition().name(), index.definition().table(), index.definition().column(),
                    index.definition().kind().sqlName(), index.definition().isAutomatic() ? "служебный" : "пользовательский"));
        }
        out.println("+----------------------+----------+----------------+--------+----------------+");
        Iterator<Index> iterator = indexes.iterator();
        while (iterator.hasNext()) {
            Index index = iterator.next();
            out.println(String.format("  %s: значений — %d, ссылок на записи — %d",
                    index.definition().name(), index.size(), index.entryCount()));
        }
    }
}
