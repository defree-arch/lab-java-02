package minidb.selftest;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import minidb.core.Database;
import minidb.core.Database;
import minidb.exception.DbException;
import minidb.query.QueryExecutor;
import minidb.query.QueryResult;
import minidb.type.Value;

public final class SelfTests {

    private static final List<String> FAILURES = new ArrayList<String>();

    private static int passed;

    private static Path base;

    private SelfTests() {
    }

    public static void main(String[] args) {
        base = Paths.get(args.length > 0 ? args[0] : "build/selftest").toAbsolutePath();
        System.out.println("Самотесты мини-СУБД, каталог: " + base);

        test("инициализация схемы при первом запуске", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("bootstrap");
                Database db = open(root);
                try {
                    check(db.hasTable("cars"), "таблица cars должна быть создана");
                    check(db.hasTable("sales"), "таблица sales должна быть создана");
                    check(db.table("cars").size() == 3, "в cars должно быть 3 демонстрационные записи");
                    check(db.indexes().byName("cars__pk") != null, "должен существовать индекс первичного ключа");
                    check(db.indexes().byName("sales__car_id__fk") != null, "должен существовать индекс внешнего ключа");
                } finally {
                    db.close();
                }
            }
        });

        test("разбор запросов INSERT/SELECT/UPDATE/DELETE/CREATE/DROP", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("parse");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    executor.execute("INSERT INTO cars VALUES (11, 'Toyota', 'Camry', 25000.0, '2023-04-12', TRUE)");
                    executor.execute("INSERT INTO cars (id, brand) VALUES (12, 'BMW')");
                    executor.execute("INSERT INTO cars (id, brand) VALUES (13, 'Kia'), (14, 'Ford')");
                    executor.execute("SELECT * FROM cars");
                    QueryResult result = executor.execute("SELECT brand, price FROM cars WHERE price > 20000 AND id > 10");
                    check(result.rows().size() == 1, "условие price > 20000 должно отобрать одну запись");
                    check(result.columns().equals(Arrays.asList("brand", "price")), "заголовки результата должны совпадать с проекцией");
                    QueryResult count = executor.execute("SELECT COUNT(*) FROM cars WHERE id > 10");
                    check(Integer.parseInt(count.rows().get(0)[0].display()) == 4, "COUNT(*) должен вернуть 4");
                    executor.execute("UPDATE cars SET price = 30000 WHERE id = 12");
                    check(executor.execute("SELECT * FROM cars WHERE id = 12").rows().get(0)[3].display().equals("30000.0"),
                            "цена должна обновиться");
                    executor.execute("DELETE FROM cars WHERE brand = 'Kia'");
                    check(executor.execute("SELECT COUNT(*) FROM cars WHERE id > 10").rows().get(0)[0].display().equals("3"),
                            "после DELETE должно остаться 3 записи");
                } finally {
                    db.close();
                }
            }
        });

        test("уникальность первичного ключа, в том числе внутри одного INSERT", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("pk");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    expectError(executor, "INSERT INTO cars VALUES (1, 'A', 'B', 1.0, '2024-01-01', TRUE)", "уникальность");
                    check(executor.execute("SELECT COUNT(*) FROM cars").rows().get(0)[0].display().equals("3"),
                            "число записей не должно измениться");
                    List<String> log = db.startupLog();
                    expectError(executor, "INSERT INTO cars (id, brand) VALUES (7, 'A'), (8, 'B'), (7, 'C')", "уникальность");
                    check(executor.execute("SELECT COUNT(*) FROM cars").rows().get(0)[0].display().equals("3"),
                            "запрос должен быть отменён целиком (атомарность запроса)");
                    check(!log.isEmpty(), "протокол запуска должен быть доступен");
                } finally {
                    db.close();
                }
            }
        });

        test("проверка типов и обязательных столбцов", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("types");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    expectError(executor, "INSERT INTO cars VALUES (10, 'A', 'B', 'дорого', '2024-01-01', TRUE)", "не может быть приведено");
                    expectError(executor, "INSERT INTO cars VALUES (10, 'A', 'B', 1.0, '2024-13-45', TRUE)", "дата");
                    expectError(executor, "INSERT INTO cars VALUES (10, 'A', 'B', 1.0, '2024-01-01', 'может быть')", "BOOLEAN");
                    expectError(executor, "INSERT INTO cars (price) VALUES (100.0)", "обязательного столбца");
                    expectError(executor, "INSERT INTO cars (id, brand, price) VALUES ('десять', 'A', 1.0)", "INT");
                    expectError(executor, "SELECT * FROM cars WHERE brand > 100", "строковым литералом");
                    executor.execute("INSERT INTO cars VALUES (10, 'A', 'B', 1.5, '17.05.2024', FALSE)");
                    check(executor.execute("SELECT produced FROM cars WHERE id = 10").rows().get(0)[0].display().equals("2024-05-17"),
                            "дата должна приниматься и в формате дд.мм.гггг");
                } finally {
                    db.close();
                }
            }
        });

        test("ссылочная целостность между cars и sales", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("fk");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    expectError(executor, "INSERT INTO sales (id, car_id) VALUES (10, 999)", "внешний ключ");
                    expectError(executor, "DELETE FROM cars WHERE id = 1", "ссылается");
                    expectError(executor, "UPDATE cars SET id = 100 WHERE id = 1", "ссылается");
                    expectError(executor, "DROP TABLE cars", "ссылается");
                    executor.execute("DELETE FROM sales WHERE id = 1");
                    executor.execute("DELETE FROM cars WHERE id = 1");
                    check(executor.execute("SELECT COUNT(*) FROM cars").rows().get(0)[0].display().equals("2"),
                            "после удаления зависимых записей удаление родителя должно проходить");
                    executor.execute("UPDATE cars SET price = 1.0 WHERE id = 2");
                } finally {
                    db.close();
                }
            }
        });

        test("условия WHERE: сравнения, AND, OR, NOT, скобки, даты", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("where");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE price > 20000") == 2, "price > 20000");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE price >= 25000 AND brand <> 'Lada'") == 2, "AND + <>");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE brand = 'Lada' OR brand = 'BMW'") == 2, "OR");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE NOT (brand = 'Lada')") == 2, "NOT");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE (brand = 'Lada' OR brand = 'BMW') AND price < 20000") == 1, "скобки");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE produced > '2023-01-01'") == 2, "сравнение дат");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE available = TRUE") == 2, "логический столбец");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE 20000 < price") == 2, "обратный порядок операндов");
                    check(count(executor, "SELECT COUNT(*) FROM cars WHERE cars.price = 12000.0") == 1, "имя таблицы перед столбцом");
                    check(count(executor, "SELECT COUNT(*) FROM cars LIMIT 1") == 1, "LIMIT");
                } finally {
                    db.close();
                }
            }
        });

        test("индекс используется только при подходящем условии", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("planner");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    executor.execute("CREATE INDEX idx_cars_brand ON cars (brand)");
                    check(plan(executor, "SELECT * FROM cars WHERE brand = 'Toyota'").contains("idx_cars_brand"),
                            "условие по индексированному столбцу должно использовать индекс");
                    check(plan(executor, "EXPLAIN SELECT * FROM cars WHERE brand = 'Toyota'").contains("idx_cars_brand"),
                            "EXPLAIN должен показывать индекс");
                    check(!plan(executor, "EXPLAIN SELECT * FROM cars WHERE model = 'Camry'").contains("доступ по индексу"),
                            "по неиндексированному столбцу должен быть полный просмотр");
                    check(!plan(executor, "EXPLAIN SELECT * FROM cars WHERE brand <> 'Toyota'").contains("доступ по индексу"),
                            "оператор <> индексом не обслуживается");
                    executor.execute("CREATE INDEX idx_cars_price ON cars (price) USING HASH");
                    check(!plan(executor, "EXPLAIN SELECT * FROM cars WHERE price > 20000").contains("доступ по индексу"),
                            "хеш-индекс не обслуживает диапазоны");
                    executor.execute("DROP INDEX idx_cars_price");
                    executor.execute("CREATE INDEX idx_cars_price ON cars (price) USING TREE");
                    check(plan(executor, "EXPLAIN SELECT * FROM cars WHERE price > 20000").contains("idx_cars_price"),
                            "дерево должно обслуживать диапазон");
                } finally {
                    db.close();
                }
            }
        });

        test("результаты доступа по индексу совпадают с полным просмотром", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("differential");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    executor.execute("DELETE FROM sales WHERE id > 0");
                    executor.execute("DELETE FROM cars WHERE id > 0");
                    Random random = new Random(20240517L);
                    int total = 800;
                    StringBuilder insert = new StringBuilder("INSERT INTO cars VALUES ");
                    for (int i = 1; i <= total; i++) {
                        if (i > 1) {
                            insert.append(',');
                        }
                        insert.append('(').append(i).append(", 'B").append(i % 17).append("', 'M")
                                .append(i % 5).append("', ").append((i % 100) * 17.5).append(", '2024-01-")
                                .append(String.format("%02d", (i % 28) + 1)).append("', ")
                                .append(i % 2 == 0 ? "TRUE" : "FALSE").append(')');
                    }
                    executor.execute(insert.toString());
                    List<String> predicates = Arrays.asList(
                            "brand = 'B3'", "brand = 'B11'", "price > 1000.0", "price <= 500.0",
                            "id > 700", "available = TRUE", "brand = 'B3' AND price > 500.0",
                            "produced < '2024-01-05'", "brand = 'B5' OR brand = 'B6'");
                    List<List<String>> withoutIndex = new ArrayList<List<String>>();
                    for (String predicate : predicates) {
                        withoutIndex.add(ids(executor, "SELECT id FROM cars WHERE " + predicate));
                    }
                    executor.execute("CREATE INDEX idx_cars_brand ON cars (brand) USING HASH");
                    executor.execute("CREATE INDEX idx_cars_price ON cars (price) USING TREE");
                    executor.execute("CREATE INDEX idx_cars_available ON cars (available) USING HASH");
                    executor.execute("CREATE INDEX idx_cars_produced ON cars (produced) USING TREE");
                    for (int i = 0; i < predicates.size(); i++) {
                        List<String> withIndex = ids(executor, "SELECT id FROM cars WHERE " + predicates.get(i));
                        List<String> expected = new ArrayList<String>(withoutIndex.get(i));
                        java.util.Collections.sort(expected);
                        List<String> actual = new ArrayList<String>(withIndex);
                        java.util.Collections.sort(actual);
                        check(expected.equals(actual),
                                "разные результаты для условия " + predicates.get(i) + ": без индекса " + expected.size()
                                        + ", с индексом " + actual.size());
                    }
                    check(random != null, "генератор данных использован");
                } finally {
                    db.close();
                }
            }
        });

        test("сохранение и загрузка индексов при перезапуске", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("index-persistence");
                Database db = open(root);
                QueryExecutor executor = new QueryExecutor(db);
                executor.execute("CREATE INDEX idx_cars_brand ON cars (brand)");
                db.close();

                Database reopened = open(root);
                try {
                    boolean loaded = false;
                    for (String line : reopened.startupLog()) {
                        if (line.contains("idx_cars_brand") && line.contains("загружен из файла")) {
                            loaded = true;
                        }
                    }
                    check(loaded, "индекс должен загружаться из файла: " + reopened.startupLog());
                    QueryResult result = new QueryExecutor(reopened).execute("SELECT * FROM cars WHERE brand = 'Toyota'");
                    check(result.rows().size() == 1, "после перезапуска выборка по индексу должна работать");
                    check(result.planDescription().contains("idx_cars_brand"), "должен использоваться индекс");
                } finally {
                    reopened.close();
                }
            }
        });

        test("пересборка индекса при повреждённом файле", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("index-rebuild");
                Database db = open(root);
                QueryExecutor executor = new QueryExecutor(db);
                executor.execute("CREATE INDEX idx_cars_brand ON cars (brand)");
                db.close();
                Path indexFile = root.resolve("data/index/idx_cars_brand.idx");
                try {
                    Files.write(indexFile, new byte[]{1, 2, 3, 4, 5}, StandardOpenOption.TRUNCATE_EXISTING);
                } catch (IOException e) {
                    throw new AssertionError("не удалось испортить файл индекса: " + e.getMessage());
                }
                Database reopened = open(root);
                try {
                    boolean rebuilt = false;
                    for (String line : reopened.startupLog()) {
                        if (line.contains("idx_cars_brand") && (line.contains("пересобран") || line.contains("повреждён"))) {
                            rebuilt = true;
                        }
                    }
                    check(rebuilt, "индекс должен быть пересобран: " + reopened.startupLog());
                    check(new QueryExecutor(reopened).execute("SELECT COUNT(*) FROM cars WHERE brand = 'Toyota'")
                            .rows().get(0)[0].display().equals("1"), "выборка после пересборки должна работать");
                } finally {
                    reopened.close();
                }
            }
        });

        test("восстановление после обрыва журнала таблицы", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("recovery");
                Database db = open(root);
                QueryExecutor executor = new QueryExecutor(db);
                executor.execute("DELETE FROM sales WHERE id > 0");
                executor.execute("DELETE FROM cars WHERE id > 0");
                for (int i = 1; i <= 4; i++) {
                    executor.execute("INSERT INTO cars VALUES (" + i + ", 'B" + i + "', 'Model" + i + "', " + (i * 1000) + ".0, '2024-01-01', TRUE)");
                }
                db.close();
                Path dataFile = root.resolve("data/cars.dat");
                try {
                    long size = Files.size(dataFile);
                    FileChannel channel = FileChannel.open(dataFile, StandardOpenOption.WRITE);
                    channel.truncate(size - 20);
                    channel.close();
                    Files.write(dataFile, new byte[]{0, 0, 0, 0, 0}, StandardOpenOption.APPEND);
                } catch (IOException e) {
                    throw new AssertionError("не удалось испортить файл данных: " + e.getMessage());
                }
                Database reopened = open(root);
                try {
                    check(reopened.table("cars").size() == 3, "должны восстановиться 3 целые записи, получено " + reopened.table("cars").size());
                    boolean reported = false;
                    for (String line : reopened.startupLog()) {
                        if (line.contains("cars") && line.contains("оборван")) {
                            reported = true;
                        }
                    }
                    check(reported, "протокол запуска должен сообщать об обрыве журнала: " + reopened.startupLog());
                    QueryResult result = new QueryExecutor(reopened).execute("SELECT COUNT(*) FROM cars WHERE id = 4");
                    check(result.rows().get(0)[0].display().equals("0"), "оборванная запись не должна восстанавливаться");
                    check(new QueryExecutor(reopened).execute("SELECT COUNT(*) FROM cars WHERE id = 3").rows().get(0)[0].display().equals("1"),
                            "целые записи должны остаться");
                } finally {
                    reopened.close();
                }
            }
        });

        test("сохранение данных на диск и обратное чтение", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("persistence");
                Database db = open(root);
                QueryExecutor executor = new QueryExecutor(db);
                executor.execute("DELETE FROM sales WHERE id > 0");
                executor.execute("DELETE FROM cars WHERE id > 0");
                executor.execute("INSERT INTO cars VALUES (1, 'Toyota', 'Camry', 25000.0, '2023-04-12', TRUE), (2, 'Audi', 'A6', 52000.0, '2024-05-17', FALSE)");
                executor.execute("INSERT INTO sales (id, car_id, buyer, sale_date, price) VALUES (1, 2, 'Сидоров С.С.', '2024-06-01', 51000.0)");
                long sizeBefore = size(root.resolve("data/cars.dat"));
                db.close();

                Database reopened = open(root);
                try {
                    QueryExecutor second = new QueryExecutor(reopened);
                    check(count(second, "SELECT COUNT(*) FROM cars") == 2, "записи cars должны восстановиться");
                    check(count(second, "SELECT COUNT(*) FROM sales") == 1, "записи sales должны восстановиться");
                    QueryResult row = second.execute("SELECT brand, price, produced, available FROM cars WHERE id = 2");
                    check(row.rows().get(0)[0].display().equals("Audi"), "строка должна совпасть");
                    check(row.rows().get(0)[1].display().equals("52000.0"), "вещественное значение должно совпасть");
                    check(row.rows().get(0)[2].display().equals("2024-05-17"), "дата должна совпасть");
                    check(row.rows().get(0)[3].display().equals("FALSE"), "логическое значение должно совпасть");
                    check(count(second, "SELECT COUNT(*) FROM sales WHERE buyer = 'Сидоров С.С.'") == 1,
                            "строки должны храниться в UTF-8 и читаться обратно");
                } finally {
                    reopened.close();
                }
                long sizeAfter = size(root.resolve("data/cars.dat"));
                check(sizeAfter > 0 && sizeBefore > 0, "файл данных должен существовать");
            }
        });

        test("DDL: CREATE TABLE, DROP TABLE, CREATE INDEX IF NOT EXISTS", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("ddl");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    executor.execute("CREATE TABLE parts (id INT PRIMARY KEY, name VARCHAR(30) NOT NULL, weight DOUBLE, made DATE, original BOOLEAN)");
                    executor.execute("CREATE TABLE part_sales (id INT PRIMARY KEY, part_id INT NOT NULL REFERENCES parts(id), amount INT)");
                    executor.execute("INSERT INTO parts VALUES (1, 'болт', 0.5, '2024-01-01', TRUE)");
                    executor.execute("INSERT INTO part_sales VALUES (1, 1, 100)");
                    expectError(executor, "INSERT INTO part_sales VALUES (2, 77, 5)", "внешний ключ");
                    expectError(executor, "DROP TABLE parts", "ссылается");
                    executor.execute("CREATE TABLE IF NOT EXISTS parts (id INT PRIMARY KEY)");
                    expectError(executor, "CREATE TABLE parts (id INT PRIMARY KEY)", "уже существует");
                    executor.execute("CREATE INDEX IF NOT EXISTS idx_parts_name ON parts (name)");
                    executor.execute("CREATE INDEX IF NOT EXISTS idx_parts_name ON parts (name)");
                    expectError(executor, "DROP INDEX parts__pk", "не может быть удалён");
                    expectError(executor, "CREATE INDEX idx_bad ON parts (weight, made)", "ожидается");
                    executor.execute("DROP TABLE part_sales");
                    executor.execute("DROP TABLE parts");
                    executor.execute("DROP TABLE IF EXISTS parts");
                    check(!db.hasTable("parts"), "таблица должна быть удалена");
                    expectError(executor, "DROP TABLE parts", "не найдена");
                } finally {
                    db.close();
                }
            }
        });

        test("жизненный цикл пользовательского индекса", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("index-lifecycle");
                Database db = open(root);
                try {
                    QueryExecutor executor = new QueryExecutor(db);
                    executor.execute("CREATE INDEX idx_cars_brand ON cars (brand) USING TREE");
                    expectError(executor, "CREATE INDEX idx_cars_brand ON cars (brand)", "уже существует");
                    expectError(executor, "CREATE INDEX idx_other ON cars (brand)", "уже построен");
                    QueryResult before = executor.execute("SELECT id FROM cars WHERE brand = 'BMW'");
                    executor.execute("INSERT INTO cars (id, brand) VALUES (5, 'BMW')");
                    check(executor.execute("SELECT COUNT(*) FROM cars WHERE brand = 'BMW'").rows().get(0)[0].display().equals("2"),
                            "индекс должен обновляться при вставке");
                    executor.execute("UPDATE cars SET brand = 'Audi' WHERE id = 5");
                    check(executor.execute("SELECT COUNT(*) FROM cars WHERE brand = 'BMW'").rows().get(0)[0].display().equals("1"),
                            "индекс должен обновляться при изменении");
                    check(executor.execute("SELECT COUNT(*) FROM cars WHERE brand = 'Audi'").rows().get(0)[0].display().equals("1"),
                            "новое значение должно попасть в индекс");
                    executor.execute("DELETE FROM cars WHERE id = 5");
                    check(executor.execute("SELECT COUNT(*) FROM cars WHERE brand = 'Audi'").rows().get(0)[0].display().equals("0"),
                            "индекс должен обновляться при удалении");
                    executor.execute("DROP INDEX idx_cars_brand");
                    check(db.indexes().byName("idx_cars_brand") == null, "индекс должен быть удалён");
                    check(before.rows().size() == 1, "базовая выборка должна работать");
                } finally {
                    db.close();
                }
            }
        });

        test("компактификация журнала сохраняет данные", new TestCase() {
            @Override
            public void run() {
                Path root = fresh("compact");
                Database db = open(root);
                QueryExecutor executor = new QueryExecutor(db);
                executor.execute("DELETE FROM sales WHERE id > 0");
                executor.execute("DELETE FROM cars WHERE id > 0");
                for (int i = 1; i <= 20; i++) {
                    executor.execute("INSERT INTO cars VALUES (" + i + ", 'B" + i + "', 'M', 100.0, '2024-01-01', TRUE)");
                }
                for (int i = 1; i <= 20; i++) {
                    executor.execute("UPDATE cars SET price = " + (i * 10) + ".0 WHERE id = " + i);
                }
                long before = size(root.resolve("data/cars.dat"));
                db.checkpoint();
                db.close();
                long after = size(root.resolve("data/cars.dat"));
                check(after < before, "после компактификации файл должен уменьшиться: " + before + " -> " + after);
                Database reopened = open(root);
                try {
                    check(new QueryExecutor(reopened).execute("SELECT COUNT(*) FROM cars").rows().get(0)[0].display().equals("20"),
                            "все записи должны сохраниться");
                    check(new QueryExecutor(reopened).execute("SELECT price FROM cars WHERE id = 5").rows().get(0)[0].display().equals("50.0"),
                            "изменения должны сохраниться");
                } finally {
                    reopened.close();
                }
            }
        });

        System.out.println();
        System.out.println("Всего проверок: " + (passed + FAILURES.size()) + ", успешно: " + passed + ", ошибок: " + FAILURES.size());
        if (!FAILURES.isEmpty()) {
            System.out.println("Не пройдены:");
            for (String failure : FAILURES) {
                System.out.println("  - " + failure);
            }
            System.exit(1);
        }
        deleteQuietly(base);
    }

    private interface TestCase {

        void run() throws Exception;
    }

    private static void test(String name, TestCase body) {
        long start = System.nanoTime();
        try {
            body.run();
            passed++;
            System.out.println(String.format("[OK]   %-70s %.1f мс", name, (System.nanoTime() - start) / 1000000.0));
        } catch (Throwable error) {
            FAILURES.add(name + ": " + error.getMessage());
            System.out.println(String.format("[СБОЙ] %-70s %s", name, error.getMessage()));
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static Path fresh(String name) {
        Path root = base.resolve(name);
        Database.deleteRecursively(root);
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new AssertionError("не удалось создать каталог " + root + ": " + e.getMessage());
        }
        return root;
    }

    private static Database open(Path root) {
        Database database = new Database(root);
        database.open();
        return database;
    }

    private static int count(QueryExecutor executor, String sql) {
        QueryResult result = executor.execute(sql);
        check(result.rows().size() == 1, "ожидалась одна строка результата для " + sql);
        return Integer.parseInt(result.rows().get(0)[0].display());
    }

    private static String plan(QueryExecutor executor, String sql) {
        QueryResult result = executor.execute(sql);
        return result.planDescription() == null ? String.valueOf(result.message()) : result.planDescription();
    }

    private static List<String> ids(QueryExecutor executor, String sql) {
        QueryResult result = executor.execute(sql);
        List<String> values = new ArrayList<String>();
        for (Value[] row : result.rows()) {
            values.add(row[0].display());
        }
        return values;
    }

    private static void expectError(QueryExecutor executor, String sql, String expectedFragment) {
        try {
            executor.execute(sql);
        } catch (DbException e) {
            if (!e.getMessage().contains(expectedFragment)) {
                throw new AssertionError("ожидалась ошибка со словами «" + expectedFragment + "», получено: " + e.getMessage());
            }
            return;
        } catch (RuntimeException e) {
            throw new AssertionError("неожиданная ошибка при выполнении " + sql + ": " + e);
        }
        throw new AssertionError("запрос должен был завершиться ошибкой: " + sql);
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            throw new AssertionError("не удалось получить размер " + file + ": " + e.getMessage());
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Database.deleteRecursively(path);
        } catch (RuntimeException ignored) {
        }
    }

    static Charset utf8() {
        return Charset.forName("UTF-8");
    }
}
