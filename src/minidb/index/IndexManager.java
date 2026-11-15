package minidb.index;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import minidb.core.Catalog;
import minidb.core.Column;
import minidb.core.IndexDef;
import minidb.core.Row;
import minidb.core.Schema;
import minidb.dao.IndexRepository;
import minidb.dao.RecordRepository;
import minidb.exception.IndexException;
import minidb.exception.StorageException;
import minidb.storage.AtomicFiles;
import minidb.type.Value;
import minidb.type.ValueType;

public final class IndexManager implements IndexRepository {

    private final Path indexDir;

    private final Catalog catalog;

    private final Map<String, Index> byName = new LinkedHashMap<String, Index>();

    public IndexManager(Path dataDir, Catalog catalog) {
        this.indexDir = dataDir.resolve("index");
        this.catalog = catalog;
        AtomicFiles.ensureDirectory(indexDir);
    }

    public Path directory() {
        return indexDir;
    }

    @Override
    public List<IndexDef> definitions() {
        return new ArrayList<IndexDef>(catalog.indexes());
    }

    @Override
    public Index byName(String name) {
        return name == null ? null : byName.get(name.toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public List<Index> forTable(String table) {
        List<Index> result = new ArrayList<Index>();
        if (table == null) {
            return result;
        }
        for (Index index : byName.values()) {
            if (index.definition().table().equalsIgnoreCase(table)) {
                result.add(index);
            }
        }
        return result;
    }

    @Override
    public Index forColumn(String table, String column) {
        for (Index index : byName.values()) {
            if (index.definition().matches(table, column)) {
                return index;
            }
        }
        return null;
    }

    public boolean hasIndexFor(String table, String column) {
        return forColumn(table, column) != null;
    }

    @Override
    public Index create(IndexDef def, ValueType keyType) {
        if (byName.containsKey(def.name())) {
            throw new IndexException("индекс с именем " + def.name() + " уже существует");
        }
        Index index = IndexFactory.create(def, keyType);
        catalog.addIndex(def);
        byName.put(def.name(), index);
        return index;
    }

    private Index register(IndexDef def, ValueType keyType) {
        Index index = IndexFactory.create(def, keyType);
        byName.put(def.name(), index);
        if (catalog.index(def.name()) == null) {
            catalog.addIndex(def);
        }
        return index;
    }

    @Override
    public void drop(String name) {
        Index index = byName.remove(name.toLowerCase(java.util.Locale.ROOT));
        if (index == null) {
            throw new IndexException("индекс не найден: " + name);
        }
        catalog.removeIndex(index.definition().name());
        AtomicFiles.delete(fileFor(index.definition().name()));
    }

    public void dropAllForTable(String table) {
        for (Index index : forTable(table)) {
            byName.remove(index.definition().name());
            catalog.removeIndex(index.definition().name());
            AtomicFiles.delete(fileFor(index.definition().name()));
        }
    }

    public void build(Index index, Iterable<Row> rows) {
        index.clear();
        int column = -1;
        for (Row row : rows) {
            if (column < 0) {
                column = row.schema().indexOf(index.definition().column());
            }
            index.put(row.get(column), row.primaryKey());
        }
    }

    public void save(Index index) {
        index.save(fileFor(index.definition().name()));
    }

    @Override
    public void saveAll() {
        for (Index index : byName.values()) {
            save(index);
        }
    }
    public List<String> loadAll(Collection<? extends RecordRepository> tables) {
        Map<String, RecordRepository> byTableName = new LinkedHashMap<String, RecordRepository>();
        for (RecordRepository table : tables) {
            byTableName.put(table.schema().name(), table);
        }
        List<String> report = new ArrayList<String>();
        List<IndexDef> orphaned = new ArrayList<IndexDef>();
        for (IndexDef def : definitions()) {
            RecordRepository table = byTableName.get(def.table());
            if (table == null) {
                orphaned.add(def);
                continue;
            }
            Schema schema = table.schema();
            if (!schema.hasColumn(def.column())) {
                orphaned.add(def);
                report.add("индекс " + def.name() + ": удалён, столбец " + def.column() + " отсутствует в схеме");
                continue;
            }
            ValueType keyType = schema.column(def.column()).type();
            Index index = register(def, keyType);
            Path file = fileFor(def.name());
            if (java.nio.file.Files.exists(file)) {
                try {
                    index.load(file);
                    if (validate(index, table)) {
                        report.add(String.format("индекс %s: загружен из файла (%d значений, %d записей)", def.name(), index.size(), index.entryCount()));
                        continue;
                    }
                    report.add("индекс " + def.name() + ": файл устарел, индекс пересобран по данным таблицы");
                } catch (StorageException e) {
                    report.add("индекс " + def.name() + ": файл повреждён (" + e.getMessage() + "), индекс пересобран");
                }
            } else {
                report.add("индекс " + def.name() + ": файл не найден, индекс пересобран по данным таблицы");
            }
            build(index, table);
            save(index);
        }
        for (IndexDef def : orphaned) {
            catalog.removeIndex(def.name());
        }
        return report;
    }

    public boolean validate(Index index, RecordRepository table) {
        if (index.entryCount() != table.size()) {
            return false;
        }
        String column = index.definition().column();
        for (Integer primaryKey : index) {
            Row row = table.findById(primaryKey);
            if (row == null) {
                return false;
            }
            Value value = row.get(column);
            if (!index.lookup(value).contains(primaryKey)) {
                return false;
            }
        }
        return true;
    }

    public void rebuild(RecordRepository table) {
        for (Index index : forTable(table.schema().name())) {
            build(index, table);
            save(index);
        }
    }

    public boolean isUnique(Schema schema, String column, Value value, int exceptKey) {
        Index index = forColumn(schema.name(), column);
        if (index == null) {
            return true;
        }
        for (Integer primaryKey : index.lookup(value)) {
            if (primaryKey != exceptKey) {
                return false;
            }
        }
        return true;
    }

    public void onInsert(Row row) {
        for (Index index : forTable(row.schema().name())) {
            Value value = row.get(row.schema().indexOf(index.definition().column()));
            index.put(value, row.primaryKey());
        }
    }

    public void onUpdate(Row oldRow, Row newRow) {
        for (Index index : forTable(newRow.schema().name())) {
            int column = newRow.schema().indexOf(index.definition().column());
            Value oldValue = oldRow.get(column);
            Value newValue = newRow.get(column);
            if (oldRow.primaryKey() == newRow.primaryKey() && oldValue.compareTo(newValue) == 0) {
                continue;
            }
            index.remove(oldValue, oldRow.primaryKey());
            index.put(newValue, newRow.primaryKey());
        }
    }

    public void onDelete(Row row) {
        for (Index index : forTable(row.schema().name())) {
            index.remove(row.get(row.schema().indexOf(index.definition().column())), row.primaryKey());
        }
    }

    public Path fileFor(String name) {
        return indexDir.resolve(name + ".idx");
    }

    public int count() {
        return byName.size();
    }

    public Collection<String> names() {
        return new ArrayList<String>(byName.keySet());
    }

    public List<String> reindexAll(Collection<? extends RecordRepository> tables) {
        List<String> report = new ArrayList<String>();
        for (RecordRepository table : tables) {
            for (Index index : forTable(table.schema().name())) {
                build(index, table);
                save(index);
                report.add(String.format("индекс %s пересобран: %d значений, %d записей", index.definition().name(), index.size(), index.entryCount()));
            }
        }
        return report;
    }

    public static ValueType keyTypeOf(Schema schema, String column) {
        Column c = schema.column(column);
        return c.type();
    }
}
