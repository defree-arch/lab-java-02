package minidb.core;

import java.io.Closeable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import minidb.dao.SchemaRepository;
import minidb.exception.DbException;
import minidb.exception.IndexException;
import minidb.exception.ReferentialIntegrityException;
import minidb.exception.SchemaException;
import minidb.exception.TableNotFoundException;
import minidb.index.Index;
import minidb.index.IndexManager;
import minidb.storage.AtomicFiles;
import minidb.storage.CatalogStore;
import minidb.storage.RecordFile;
import minidb.type.BooleanValue;
import minidb.type.DateValue;
import minidb.type.DoubleValue;
import minidb.type.IntValue;
import minidb.type.StringValue;
import minidb.type.Value;
import minidb.type.ValueType;

/**
 * База данных: фасад над каталогом, таблицами и индексами.
 *
 * <p>При открытии базы данных {@link #open()} последовательно выполняются:
 * чтение каталога {@code catalog.db}, загрузка журналов таблиц, загрузка и
 * проверка индексов (при необходимости индексы пересобираются по данным).
 * Если каталог пуст, создаётся демонстрационная схема {@code cars} и
 * {@code sales}, связанная внешним ключом.</p>
 *
 * <p>Метод {@link #close()} выполняет контрольную точку: компактификацию
 * журналов, сохранение индексов и каталога.</p>
 */
public final class Database implements SchemaRepository, Closeable {

    private final Path root;

    private final Path dataDir;

    private final Catalog catalog = new Catalog();

    private final CatalogStore catalogStore;

    private final IndexManager indexManager;

    private final Map<String, Table> tables = new LinkedHashMap<String, Table>();

    private final List<String> startupLog = new ArrayList<String>();

    private boolean open;

    
    public Database(Path root) {
        this.root = root;
        this.dataDir = root.resolve("data");
        this.catalogStore = new CatalogStore(dataDir);
        this.indexManager = new IndexManager(dataDir, catalog);
    }

    public void open() {
        AtomicFiles.ensureDirectory(dataDir);
        Catalog stored = catalogStore.load();
        for (Schema schema : stored.schemas()) {
            catalog.addSchema(schema);
        }
        for (IndexDef def : stored.indexes()) {
            catalog.addIndex(def);
        }
        if (catalog.tableCount() == 0) {
            startupLog.add("каталог пуст — создаётся демонстрационная схема cars/sales");
            bootstrapSchema();
        } else {
            for (Schema schema : catalog.schemas()) {
                openTable(schema);
            }
            boolean catalogChanged = false;
            for (Schema schema : catalog.schemas()) {
                catalogChanged |= ensureAutomaticIndexes(schema);
            }
            if (catalogChanged) {
                catalogStore.save(catalog);
            }
            startupLog.addAll(indexManager.loadAll(tables.values()));
        }
        open = true;
    }

    private void bootstrapSchema() {
        createTable(Schema.of("cars",
                Column.pk("id"),
                Column.required("brand", ValueType.STRING),
                Column.of("model", ValueType.STRING),
                Column.of("price", ValueType.DOUBLE),
                Column.of("produced", ValueType.DATE),
                Column.of("available", ValueType.BOOLEAN)));
        createTable(Schema.of("sales",
                Column.pk("id"),
                Column.reference("car_id", ValueType.INT, "cars", "id").asRequired(),
                Column.of("buyer", ValueType.STRING),
                Column.of("sale_date", ValueType.DATE),
                Column.of("price", ValueType.DOUBLE)));
        Table cars = tables.get("cars");
        cars.insert(new Row(cars.schema(), new Value[]{
            new IntValue(1), new StringValue("Toyota"), new StringValue("Camry"), new DoubleValue(25000.0),
            new DateValue(java.time.LocalDate.of(2023, 4, 12)), new BooleanValue(true)}));
        cars.insert(new Row(cars.schema(), new Value[]{
            new IntValue(2), new StringValue("BMW"), new StringValue("320i"), new DoubleValue(41000.0),
            new DateValue(java.time.LocalDate.of(2024, 2, 1)), new BooleanValue(true)}));
        cars.insert(new Row(cars.schema(), new Value[]{
            new IntValue(3), new StringValue("Lada"), new StringValue("Vesta"), new DoubleValue(12000.0),
            new DateValue(java.time.LocalDate.of(2022, 9, 30)), new BooleanValue(false)}));
        Table sales = tables.get("sales");
        sales.insert(new Row(sales.schema(), new Value[]{
            new IntValue(1), new IntValue(1), new StringValue("Иванов И.И."),
            new DateValue(java.time.LocalDate.of(2024, 3, 15)), new DoubleValue(24500.0)}));
        sales.insert(new Row(sales.schema(), new Value[]{
            new IntValue(2), new IntValue(2), new StringValue("Петров П.П."),
            new DateValue(java.time.LocalDate.of(2024, 6, 2)), new DoubleValue(40500.0)}));
        flush();
        catalogStore.save(catalog);
        indexManager.saveAll();
        startupLog.add("созданы таблицы cars (3 записи) и sales (2 записи)");
    }

    private void openTable(Schema schema) {
        Table table = new Table(schema, dataDir, indexManager);
        RecordFile.LoadResult result = table.load();
        tables.put(schema.name(), table);
        if (result.truncated()) {
            startupLog.add(String.format("таблица %s: журнал был оборван (потеряно %d из %d байт), восстановлено %d записей",
                    schema.name(), result.lostBytes(), result.fileLength(), result.rows().size()));
        } else {
            startupLog.add(String.format("таблица %s: загружено %d записей", schema.name(), result.rows().size()));
        }
    }

    private boolean ensureAutomaticIndexes(Schema schema) {
        boolean changed = false;
        IndexDef pkDef = IndexDef.forPrimaryKey(schema);
        if (catalog.index(pkDef.name()) == null) {
            indexManager.create(pkDef, ValueType.INT);
            changed = true;
        }
        for (Column column : schema.foreignKeyColumns()) {
            IndexDef fkDef = IndexDef.forForeignKey(schema, column.name());
            if (catalog.index(fkDef.name()) == null) {
                indexManager.create(fkDef, column.type());
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public void createTable(Schema schema) {
        if (catalog.hasTable(schema.name())) {
            throw new SchemaException("таблица " + schema.name() + " уже существует");
        }
        for (Column column : schema.foreignKeyColumns()) {
            if (!catalog.hasTable(column.referencedTable())) {
                throw new SchemaException(String.format("внешний ключ %s.%s ссылается на несуществующую таблицу %s",
                        schema.name(), column.name(), column.referencedTable()));
            }
            Column target = catalog.schema(column.referencedTable()).column(column.referencedColumn());
            if (target.type() != column.type()) {
                throw new SchemaException(String.format("тип внешнего ключа %s.%s (%s) не совпадает с типом %s.%s (%s)",
                        schema.name(), column.name(), column.type().sqlName(),
                        column.referencedTable(), column.referencedColumn(), target.type().sqlName()));
            }
        }
        catalog.addSchema(schema);
        Table table = new Table(schema, dataDir, indexManager);
        table.load();
        tables.put(schema.name(), table);
        ensureAutomaticIndexes(schema);
        catalogStore.save(catalog);
    }

    @Override
    public void dropTable(String table) {
        Schema schema = catalog.schema(table);
        for (Table child : tables.values()) {
            if (child.schema().name().equals(schema.name())) {
                continue;
            }
            for (Column fk : child.schema().foreignKeyColumns()) {
                if (fk.referencedTable().equalsIgnoreCase(schema.name())) {
                    throw new ReferentialIntegrityException(String.format("нельзя удалить таблицу %s: на неё ссылается столбец %s.%s",
                            schema.name(), child.schema().name(), fk.name()));
                }
            }
        }
        Table removed = tables.remove(schema.name());
        if (removed != null) {
            removed.close();
            removed.drop();
        }
        indexManager.dropAllForTable(schema.name());
        catalog.removeSchema(schema.name());
        catalogStore.save(catalog);
        startupLog.add("таблица " + schema.name() + " удалена");
    }

    public Index createIndex(IndexDef def) {
        Table table = table(def.table());
        Column column = table.schema().column(def.column());
        if (indexManager.forColumn(def.table(), def.column()) != null) {
            throw new IndexException(String.format("по столбцу %s.%s индекс уже построен", def.table(), def.column()));
        }
        Index index = indexManager.create(def, column.type());
        indexManager.build(index, table);
        indexManager.save(index);
        catalogStore.save(catalog);
        return index;
    }

    public void dropIndex(String name) {
        IndexDef def = catalog.index(name);
        if (def == null) {
            throw new IndexException("индекс не найден: " + name);
        }
        if (def.isAutomatic()) {
            throw new IndexException("индекс " + name + " создан СУБД автоматически и не может быть удалён");
        }
        indexManager.drop(name);
        catalogStore.save(catalog);
    }

    public List<Row> childrenOf(String table, String column, Value value) {
        List<Row> result = new ArrayList<Row>();
        for (Table child : tables.values()) {
            Schema schema = child.schema();
            for (Column fk : schema.foreignKeyColumns()) {
                if (!fk.referencedTable().equalsIgnoreCase(table) || !fk.referencedColumn().equalsIgnoreCase(column)) {
                    continue;
                }
                Value lookup = fk.type().coerce(value);
                Index index = indexManager.forColumn(schema.name(), fk.name());
                if (index != null) {
                    for (Integer primaryKey : index.lookup(lookup)) {
                        Row row = child.findById(primaryKey);
                        if (row != null) {
                            result.add(row);
                        }
                    }
                } else {
                    for (Row row : child) {
                        if (row.get(fk.name()).compareTo(lookup) == 0) {
                            result.add(row);
                        }
                    }
                }
            }
        }
        return result;
    }

    public boolean referencedValueExists(String table, String column, Value value) {
        if (value == null) {
            return false;
        }
        Table parent = table(table);
        Index index = indexManager.forColumn(table, column);
        if (index != null) {
            return !index.lookup(value).isEmpty();
        }
        for (Row row : parent) {
            if (row.get(column).compareTo(value) == 0) {
                return true;
            }
        }
        return false;
    }

    public List<Column> referencingColumns(String table, String column) {
        List<Column> result = new ArrayList<Column>();
        for (Table child : tables.values()) {
            for (Column fk : child.schema().foreignKeyColumns()) {
                if (fk.referencedTable().equalsIgnoreCase(table) && fk.referencedColumn().equalsIgnoreCase(column)) {
                    result.add(fk);
                }
            }
        }
        return result;
    }

    @Override
    public boolean hasTable(String table) {
        return catalog.hasTable(table);
    }

    @Override
    public Schema schema(String table) {
        return catalog.schema(table);
    }

    @Override
    public Collection<Schema> schemas() {
        return catalog.schemas();
    }

    public Table table(String name) {
        Table table = name == null ? null : tables.get(name.toLowerCase(java.util.Locale.ROOT));
        if (table == null) {
            throw new TableNotFoundException(String.valueOf(name));
        }
        return table;
    }

    public Collection<Table> tables() {
        return new ArrayList<Table>(tables.values());
    }

    public IndexManager indexes() {
        return indexManager;
    }

    public Catalog catalog() {
        return catalog;
    }

    public Path dataDirectory() {
        return dataDir;
    }

    public Path root() {
        return root;
    }

    public List<String> startupLog() {
        return new ArrayList<String>(startupLog);
    }

    private boolean syncEnabled = true;

    public void setSyncEnabled(boolean enabled) {
        this.syncEnabled = enabled;
    }

    public boolean isSyncEnabled() {
        return syncEnabled;
    }

    public void flush() {
        if (!syncEnabled) {
            return;
        }
        for (Table table : tables.values()) {
            table.flush();
        }
    }

    public void checkpoint() {
        for (Table table : tables.values()) {
            table.flush();
            table.compact();
        }
        indexManager.saveAll();
        catalogStore.save(catalog);
    }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append("каталог данных: ").append(dataDir).append('\n');
        sb.append("таблиц: ").append(tables.size()).append(", индексов: ").append(indexManager.count()).append('\n');
        for (Table table : tables.values()) {
            sb.append(String.format("  %-10s записей: %-6d столбцов: %-3d индексов: %d%n",
                    table.schema().name(), table.size(), table.schema().columnCount(), indexManager.forTable(table.schema().name()).size()));
        }
        return sb.toString();
    }

    public Index index(String name) {
        Index index = indexManager.byName(name);
        if (index == null) {
            throw new IndexException("индекс не найден: " + name);
        }
        return index;
    }

    public boolean isOpen() {
        return open;
    }

    @Override
    public void close() {
        if (!open) {
            return;
        }
        checkpoint();
        for (Table table : tables.values()) {
            table.close();
        }
        open = false;
    }

    public static void deleteRecursively(Path root) {
        if (!java.nio.file.Files.exists(root)) {
            return;
        }
        try {
            List<Path> paths = new ArrayList<Path>();
            java.nio.file.Files.walk(root).forEach(paths::add);
            java.util.Collections.sort(paths, java.util.Collections.reverseOrder());
            for (Path path : paths) {
                java.nio.file.Files.deleteIfExists(path);
            }
        } catch (java.io.IOException e) {
            throw new DbException("не удалось очистить каталог " + root + ": " + e.getMessage(), e);
        }
    }
}
