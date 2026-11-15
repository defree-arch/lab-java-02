package minidb.bench;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import minidb.core.Database;
import minidb.query.QueryExecutor;

public final class PerformanceBenchmark {

    private static final String[] MODELS = {"Standard", "Comfort", "Lux", "Sport", "Eco"};

    private final Path root;

    private final int rows;

    private final int queries;

    private long fillMillis;

    private long brandIndexBuildMillis;

    private long priceIndexBuildMillis;

    private long dataSizeKb;

    private long brandIndexSizeKb;

    private long priceIndexSizeKb;

    private String explainBrand = "";

    private String explainPrice = "";

    private String explainModel = "";

    private PerformanceBenchmark(Path root, int rows, int queries) {
        this.root = root;
        this.rows = rows;
        this.queries = queries;
    }


    public static void main(String[] args) {
        int rows = args.length > 0 ? Integer.parseInt(args[0]) : 100000;
        int queries = args.length > 1 ? Integer.parseInt(args[1]) : 100;
        Path root = Paths.get(args.length > 2 ? args[2] : "build/bench").toAbsolutePath();
        System.out.println("# Результаты замера производительности");
        System.out.println();
        System.out.println("Среда: Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name")
                + " " + System.getProperty("os.arch") + ", процессоров: " + Runtime.getRuntime().availableProcessors()
                + ", предел памяти JVM: " + (Runtime.getRuntime().maxMemory() / (1024 * 1024)) + " МБ.");
        System.out.println();
        System.out.println("Набор данных: таблица cars, " + rows + " записей: 50 значений brand (по " + (rows / 50)
                + " записей), 5 значений model, уникальные значения price от 1.0 до " + rows + ".0,"
                + " дата и логический признак; в каждой серии " + queries + " одинаковых запросов.");
        System.out.println();
        new PerformanceBenchmark(root, rows, queries).run();
    }

    private void run() {
        Database.deleteRecursively(root);
        Database database = new Database(root);
        database.open();
        final QueryExecutor executor = new QueryExecutor(database);
        executor.execute("DELETE FROM sales WHERE id > 0");
        executor.execute("DELETE FROM cars WHERE id > 0");

        progress("заполнение таблицы");
        fill(executor);

        final Random random = new Random(20240517L);
        final List<String> brandsForQueries = new ArrayList<String>();
        for (int i = 0; i < queries; i++) {
            brandsForQueries.add(String.format("brand%02d", random.nextInt(50)));
        }
        final List<Integer> thresholds = new ArrayList<Integer>();
        for (int percent : new int[]{90, 50, 10, 1, 0}) {
            thresholds.add(rows - Math.max(100, rows * percent / 100));
        }

        // ---- 1. выборка по brand без индекса
        progress("выборка по brand без индекса");
        Stats brandCountWithout = measure(queries, queries, new Runnable() {
            @Override
            public void run() {
                for (String brand : brandsForQueries) {
                    executor.execute("SELECT COUNT(*) FROM cars WHERE brand = '" + brand + "'");
                }
            }
        });
        Stats brandProjectionWithout = measure(queries / 4, queries / 4, new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < queries / 4; i++) {
                    executor.execute("SELECT id, brand, price FROM cars WHERE brand = '" + brandsForQueries.get(i) + "'");
                }
            }
        });

        progress("диапазоны по price без индекса");
        List<Stats> rangeWithout = new ArrayList<Stats>();
        for (final Integer threshold : thresholds) {
            rangeWithout.add(measure(queries / 4, queries / 4, new Runnable() {
                @Override
                public void run() {
                    for (int i = 0; i < queries / 4; i++) {
                        executor.execute("SELECT COUNT(*) FROM cars WHERE price > " + threshold + ".0");
                    }
                }
            }));
        }

        progress("построение индексов");
        brandIndexBuildMillis = millis(new Runnable() {
            @Override
            public void run() {
                executor.execute("CREATE INDEX idx_cars_brand ON cars (brand)");
            }
        });
        priceIndexBuildMillis = millis(new Runnable() {
            @Override
            public void run() {
                executor.execute("CREATE INDEX idx_cars_price ON cars (price) USING TREE");
            }
        });

        progress("выборка по brand с индексом");
        Stats brandCountWith = measure(queries, queries, new Runnable() {
            @Override
            public void run() {
                for (String brand : brandsForQueries) {
                    executor.execute("SELECT COUNT(*) FROM cars WHERE brand = '" + brand + "'");
                }
            }
        });
        Stats brandProjectionWith = measure(queries / 4, queries / 4, new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < queries / 4; i++) {
                    executor.execute("SELECT id, brand, price FROM cars WHERE brand = '" + brandsForQueries.get(i) + "'");
                }
            }
        });

        progress("диапазоны по price с индексом");
        List<Stats> rangeWith = new ArrayList<Stats>();
        for (final Integer threshold : thresholds) {
            rangeWith.add(measure(queries / 4, queries / 4, new Runnable() {
                @Override
                public void run() {
                    for (int i = 0; i < queries / 4; i++) {
                        executor.execute("SELECT COUNT(*) FROM cars WHERE price > " + threshold + ".0");
                    }
                }
            }));
        }
        Stats primaryKey = measure(queries, queries, new Runnable() {
            @Override
            public void run() {
                for (String brand : brandsForQueries) {
                    executor.execute("SELECT * FROM cars WHERE id = " + (Math.abs(brand.hashCode()) % rows + 1));
                }
            }
        });
        Stats noPredicate = measure(queries / 4, queries / 4, new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < queries / 4; i++) {
                    executor.execute("SELECT COUNT(*) FROM cars");
                }
            }
        });
        Stats emptyWrite = measure(20, 1, new Runnable() {
            @Override
            public void run() {
                executor.execute("DELETE FROM cars WHERE id = -1");
            }
        });

        progress("измерение стоимости сброса на диск");
        final List<String> updateKeys = new ArrayList<String>();
        for (int i = 0; i < 20; i++) {
            updateKeys.add(String.valueOf(rows / 2 + i));
        }
        Stats syncEnabled = measure(20, 1, new Runnable() {
            private int index;

            @Override
            public void run() {
                executor.execute("UPDATE cars SET available = FALSE WHERE id = " + updateKeys.get(index++ % updateKeys.size()));
            }
        });
        database.setSyncEnabled(false);
        Stats syncDisabled = measure(20, 1, new Runnable() {
            private int index;

            @Override
            public void run() {
                executor.execute("UPDATE cars SET available = FALSE WHERE id = " + updateKeys.get(index++ % updateKeys.size()));
            }
        });

        progress("изменение данных");
        int[] sizes = {100, 1000, 10000};
        int repeats = 2;
        int[] cursor = {rows - 500};
        List<List<Stats>> deleteWithout = new ArrayList<List<Stats>>();
        List<List<Stats>> deleteWith = new ArrayList<List<Stats>>();
        List<List<Stats>> updateWithout = new ArrayList<List<Stats>>();
        List<List<Stats>> updateWith = new ArrayList<List<Stats>>();
        for (int level = 0; level < sizes.length; level++) {
            deleteWithout.add(new ArrayList<Stats>());
            deleteWith.add(new ArrayList<Stats>());
            updateWithout.add(new ArrayList<Stats>());
            updateWith.add(new ArrayList<Stats>());
        }
        for (int repeat = 0; repeat < repeats; repeat++) {
            for (int level = 0; level < sizes.length; level++) {
                deleteWithout.get(level).add(deleteByPriceRange(executor, nextRange(sizes[level], cursor), false));
                deleteWith.get(level).add(deleteByPriceRange(executor, nextRange(sizes[level], cursor), true));
                updateWithout.get(level).add(updateByPriceRange(executor, nextRange(sizes[level], cursor), false));
                updateWith.get(level).add(updateByPriceRange(executor, nextRange(sizes[level], cursor), true));
            }
        }
        database.setSyncEnabled(true);

        progress("подготовка отчёта");
        explainBrand = executor.execute("EXPLAIN SELECT COUNT(*) FROM cars WHERE brand = 'brand10'").message();
        explainPrice = executor.execute("EXPLAIN SELECT COUNT(*) FROM cars WHERE price > " + (rows / 2) + ".0").message();
        explainModel = executor.execute("EXPLAIN SELECT COUNT(*) FROM cars WHERE model = 'Lux'").message();
        dataSizeKb = directorySize(database.dataDirectory());
        brandIndexSizeKb = fileSize(database.indexes().fileFor("idx_cars_brand"));
        priceIndexSizeKb = fileSize(database.indexes().fileFor("idx_cars_price"));
        database.close();

        progress("повторное открытие базы данных");
        double openTotal = 0;
        double checkpointTotal = 0;
        for (int i = 0; i < 3; i++) {
            Database reopened = new Database(root);
            long start = System.nanoTime();
            reopened.open();
            openTotal += (System.nanoTime() - start) / 1000000.0;
            start = System.nanoTime();
            reopened.checkpoint();
            checkpointTotal += (System.nanoTime() - start) / 1000000.0;
            reopened.close();
        }

        printReport(brandsForQueries, thresholds, brandCountWithout, brandCountWith, brandProjectionWithout, brandProjectionWith,
                rangeWithout, rangeWith, primaryKey, noPredicate, emptyWrite, syncEnabled, syncDisabled, sizes,
                deleteWithout, deleteWith, updateWithout, updateWith, openTotal / 3, checkpointTotal / 3);
        System.out.println();
        System.out.println("Каталог данных: " + root + " (для повторного запуска замеров его можно удалить)");
    }

    private static int[] nextRange(int size, int[] cursor) {
        int high = cursor[0];
        int low = high - size;
        cursor[0] = low;
        return new int[]{low, high};
    }

    private Stats deleteByPriceRange(QueryExecutor executor, final int[] range, boolean withIndex) {
        if (withIndex) {
            executor.execute("CREATE INDEX IF NOT EXISTS idx_cars_price ON cars (price) USING TREE");
        } else {
            executor.execute("DROP INDEX IF EXISTS idx_cars_price");
        }
        return measureOnce(new Runnable() {
            @Override
            public void run() {
                executor.execute("DELETE FROM cars WHERE price > " + range[0] + ".0 AND price <= " + range[1] + ".0");
            }
        });
    }

    private Stats updateByPriceRange(QueryExecutor executor, final int[] range, boolean withIndex) {
        if (!withIndex) {
            executor.execute("DROP INDEX IF EXISTS idx_cars_price");
        } else {
            executor.execute("CREATE INDEX IF NOT EXISTS idx_cars_price ON cars (price) USING TREE");
        }
        return measureOnce(new Runnable() {
            @Override
            public void run() {
                executor.execute("UPDATE cars SET available = FALSE WHERE price > " + range[0] + ".0 AND price <= " + range[1] + ".0");
            }
        });
    }

    private void fill(QueryExecutor executor) {
        StringBuilder sql = null;
        long start = System.nanoTime();
        for (int i = 1; i <= rows; i++) {
            if (sql == null) {
                sql = new StringBuilder("INSERT INTO cars VALUES ");
            } else {
                sql.append(',');
            }
            sql.append('(').append(i).append(", 'brand").append(String.format("%02d", i % 50)).append("', '")
                    .append(MODELS[i % MODELS.length]).append("', ").append(i).append(".0, '20")
                    .append(String.format("%02d", 10 + (i % 15))).append("-").append(String.format("%02d", 1 + (i % 12)))
                    .append("-").append(String.format("%02d", 1 + (i % 28))).append("', ")
                    .append(i % 2 == 0 ? "TRUE" : "FALSE").append(')');
            if (i % 500 == 0 || i == rows) {
                executor.execute(sql.toString());
                sql = null;
            }
        }
        fillMillis = (System.nanoTime() - start) / 1000000;
        progress("  заполнение завершено: " + fillMillis + " мс");
    }

    private Stats measure(int runs, int operationsPerRun, Runnable action) {
        for (int i = 0; i < Math.min(3, runs); i++) {
            action.run();
        }
        return time(action, runs, operationsPerRun);
    }

    private Stats measureOnce(Runnable action) {
        return time(action, 1, 1);
    }

    private long millis(Runnable action) {
        long start = System.nanoTime();
        action.run();
        return (System.nanoTime() - start) / 1000000;
    }

    private Stats time(Runnable action, int runs, int operationsPerRun) {
        double total = 0;
        double min = Double.MAX_VALUE;
        double max = 0;
        for (int i = 0; i < runs; i++) {
            long start = System.nanoTime();
            action.run();
            double millis = (System.nanoTime() - start) / 1000000.0;
            total += millis;
            min = Math.min(min, millis);
            max = Math.max(max, millis);
        }
        return new Stats(runs, total, min, max, operationsPerRun);
    }

    private static final class Stats {

        private final int runs;

        private final double totalMs;

        private final double minMs;

        private final double maxMs;

        private final int operationsPerRun;

        Stats(int runs, double totalMs, double minMs, double maxMs, int operationsPerRun) {
            this.runs = runs;
            this.totalMs = totalMs;
            this.minMs = minMs;
            this.maxMs = maxMs;
            this.operationsPerRun = operationsPerRun;
        }

        double averageMs() {
            return totalMs / runs;
        }

        double averagePerOperationMs() {
            return averageMs() / operationsPerRun;
        }

        double minPerOperationMs() {
            return minMs / operationsPerRun;
        }

        double maxPerOperationMs() {
            return maxMs / operationsPerRun;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%.3f мс", averagePerOperationMs());
        }
    }

    private void printReport(List<String> brandsForQueries, List<Integer> thresholds, Stats brandCountWithout, Stats brandCountWith,
                             Stats brandProjectionWithout, Stats brandProjectionWith, List<Stats> rangeWithout, List<Stats> rangeWith,
                             Stats primaryKey, Stats noPredicate, Stats emptyWrite, Stats syncEnabled, Stats syncDisabled, int[] sizes,
                             List<List<Stats>> deleteWithout, List<List<Stats>> deleteWith,
                             List<List<Stats>> updateWithout, List<List<Stats>> updateWith,
                             double openMs, double checkpointMs) {
        System.out.println("## 1. Заполнение базы и обслуживание файлов");
        System.out.println();
        System.out.println(String.format(Locale.ROOT,
                "- вставка %d записей пакетами по 500 строк: **%d мс** (%.0f записей/с), включая сброс данных на диск после каждого запроса",
                rows, fillMillis, rows / Math.max(0.001, fillMillis / 1000.0)));
        System.out.println(String.format(Locale.ROOT, "- построение индекса `idx_cars_brand` (brand): **%d мс**", brandIndexBuildMillis));
        System.out.println(String.format(Locale.ROOT, "- построение индекса `idx_cars_price` (price, TREE): **%d мс**", priceIndexBuildMillis));
        System.out.println(String.format(Locale.ROOT, "- открытие существующей базы (каталог, журналы, загрузка и проверка индексов): **%.0f мс**", openMs));
        System.out.println(String.format(Locale.ROOT, "- контрольная точка (компактификация журналов + сохранение индексов): **%.0f мс**", checkpointMs));
        System.out.println(String.format(Locale.ROOT, "- размеры файлов: cars.dat — %d КБ, idx_cars_brand.idx — %d КБ, idx_cars_price.idx — %d КБ",
                dataSizeKb, brandIndexSizeKb, priceIndexSizeKb));
        System.out.println();

        System.out.println("## 2. Выборка по равенству: индекс против полного просмотра");
        System.out.println();
        System.out.println("Условие `brand = '...'` даёт ≈" + (rows / 50) + " совпадений из " + rows + " записей (2 %)."
                + " В таблицах ниже — среднее время **одного** запроса.");
        System.out.println();
        System.out.println("| Запрос | Без индекса, мс | С индексом, мс | Отношение |");
        System.out.println("|---|---:|---:|---:|");
        comparisonRow("`SELECT COUNT(*) ... WHERE brand = ?`", brandCountWithout, brandCountWith);
        comparisonRow("`SELECT id, brand, price ... WHERE brand = ?` (≈" + (rows / 50) + " строк в ответе)", brandProjectionWithout, brandProjectionWith);
        System.out.println();
        System.out.println(String.format(Locale.ROOT,
                "- выборка по первичному ключу `WHERE id = ?` (служебный хеш-индекс `cars__pk`): %.3f мс на запрос;"
                        + " полный просмотр без условия `SELECT COUNT(*) FROM cars`: %.3f мс на запрос",
                primaryKey.averagePerOperationMs(), noPredicate.averagePerOperationMs()));
        System.out.println();
        System.out.println(String.format(Locale.ROOT,
                "- изменяющий запрос, который ничего не меняет (`DELETE FROM cars WHERE id = -1`): %.1f мс —"
                        + " минимальная стоимость любой операции изменения",
                emptyWrite.averageMs()));
        System.out.println();

        System.out.println("## 3. Диапазонный отбор `price > ?`: зависимость от селективности");
        System.out.println();
        System.out.println("| Доля отобранных записей | Без индекса, мс | С индексом (TREE), мс | Отношение |");
        System.out.println("|---|---:|---:|---:|");
        String[] labels = {"90 %", "50 %", "10 %", "1 %", "0,1 %"};
        for (int i = 0; i < thresholds.size(); i++) {
            comparisonRow("отобрано " + labels[i] + " (price > " + thresholds.get(i) + ".0)", rangeWithout.get(i), rangeWith.get(i));
        }
        System.out.println();
        System.out.println("Выигрыш индекса максимален при высокой селективности (малой доле отобранных записей)."
                + " Когда условие отбирает большую часть таблицы, доступ по индексу требует чтения записей по первичным ключам"
                + " «вразброс», и он проигрывает последовательному полному просмотру — планировщик такой случай пока не распознаёт"
                + " (в текущей реализации индекс выбирается всегда, если он подходит по столбцу и оператору).");
        System.out.println();

        System.out.println("## 4. Надёжность и её цена: сброс журнала на диск (fsync)");
        System.out.println();
        System.out.println("Изменение одной записи по первичному ключу (`UPDATE cars SET available = FALSE WHERE id = ?`):");
        System.out.println();
        System.out.println(String.format(Locale.ROOT, "- со сбросом данных на диск после каждого запроса (режим по умолчанию): **%.1f мс**",
                syncEnabled.averageMs()));
        System.out.println(String.format(Locale.ROOT, "- без сброса (`\\sync off`): **%.1f мс**", syncDisabled.averageMs()));
        System.out.println(String.format(Locale.ROOT, "- цена гарантии сохранности данных при аварии: **%.1f мс на изменяющий запрос**",
                syncEnabled.averageMs() - syncDisabled.averageMs()));
        System.out.println();
        System.out.println("Именно поэтому замеры изменения данных ниже выполнены с отключённым сбросом: иначе фиксированные"
                + " ~" + Math.round(syncEnabled.averageMs() - syncDisabled.averageMs()) + " мс на запрос полностью маскируют разницу в способе доступа.");
        System.out.println();

        System.out.println("## 5. Изменение данных: DELETE и UPDATE по диапазону price");
        System.out.println();
        System.out.println("Диапазоны значений price не пересекаются, условия «с индексом» и «без индекса» чередуются,"
                + " поэтому сравнение не зависит от порядка измерений. Сброс на диск отключён (см. раздел 4).");
        System.out.println();
        System.out.println("| Изменяемых записей | Операция | Без индекса, мс | С индексом (TREE), мс | Отношение |");
        System.out.println("|---:|---|---:|---:|---:|");
        for (int level = 0; level < sizes.length; level++) {
            singleRow(String.valueOf(sizes[level]), "`DELETE ... WHERE price > ? AND price <= ?`",
                    average(deleteWithout.get(level)), average(deleteWith.get(level)));
            singleRow(String.valueOf(sizes[level]), "`UPDATE cars SET available = ... WHERE price > ? AND price <= ?`",
                    average(updateWithout.get(level)), average(updateWith.get(level)));
        }
        System.out.println();
        System.out.println("Индекс ускоряет *поиск* изменяемых записей (см. раздел 3), но само изменение каждой записи"
                + " требует дописывания в журнал и сопровождения всех индексов, поэтому при большом числе изменяемых"
                + " записей общее время определяется их количеством, а не способом поиска.");
        System.out.println();

        System.out.println("## 6. Планы выполнения");
        System.out.println();
        System.out.println("```text");
        System.out.print(explainBrand);
        System.out.println();
        System.out.print(explainPrice);
        System.out.println();
        System.out.print(explainModel);
        System.out.println();
        System.out.println("```");
        System.out.println();
        System.out.println("Замеры выполнены по " + queries + " запросов в серии с тремя прогревочными сериями;"
                + " данные подготовлены генератором со случайным распределением условий (зерно фиксировано).");
    }

    private Stats average(List<Stats> stats) {
        double total = 0;
        double min = Double.MAX_VALUE;
        double max = 0;
        for (Stats stat : stats) {
            double value = stat.averageMs();
            total += value;
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        return new Stats(Math.max(1, stats.size()), total, min, max, 1);
    }

    private void comparisonRow(String label, Stats without, Stats with) {
        System.out.println(String.format(Locale.ROOT, "| %s | %.3f | %.3f | %s |",
                label, without.averagePerOperationMs(), with.averagePerOperationMs(),
                factor(without.averagePerOperationMs() / Math.max(0.000001, with.averagePerOperationMs()))));
    }

    private void singleRow(String size, String operation, Stats without, Stats with) {
        System.out.println(String.format(Locale.ROOT, "| %s | %s | %.2f | %.2f | %s |",
                size, operation, without.averageMs(), with.averageMs(),
                factor(without.averageMs() / Math.max(0.000001, with.averageMs()))));
    }

    private String factor(double ratio) {
        if (ratio >= 1) {
            return String.format(Locale.ROOT, "%.0f× быстрее", ratio);
        }
        return String.format(Locale.ROOT, "%.1f× медленнее", 1 / ratio);
    }

    private static void progress(String message) {
        System.err.println("  ... " + message);
    }

    private long directorySize(Path directory) {
        try {
            final long[] total = {0};
            Files.walk(directory).forEach(new java.util.function.Consumer<Path>() {
                @Override
                public void accept(Path path) {
                    if (Files.isRegularFile(path)) {
                        total[0] += fileSize(path);
                    }
                }
            });
            return total[0];
        } catch (java.io.IOException e) {
            return -1;
        }
    }

    private static long fileSize(Path path) {
        try {
            return Files.size(path) / 1024;
        } catch (java.io.IOException e) {
            return -1;
        }
    }
}
