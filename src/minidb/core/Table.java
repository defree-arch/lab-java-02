package minidb.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import minidb.dao.RecordRepository;
import minidb.exception.DbException;
import minidb.exception.DuplicateKeyException;
import minidb.index.IndexManager;
import minidb.storage.RecordFile;


public class Table implements RecordRepository {

    private final Schema schema;

    private final RecordFile file;

    private final IndexManager indexManager;

    private final LinkedHashMap<Integer, Row> rows = new LinkedHashMap<Integer, Row>();

    private RecordFile.LoadResult loadResult;

    public Table(Schema schema, Path dataDir, IndexManager indexManager) {
        this.schema = schema;
        this.indexManager = indexManager;
        this.file = new RecordFile(dataDir.resolve(schema.name() + ".dat"), schema);
    }

    @Override
    public Schema schema() {
        return schema;
    }

    public RecordFile.LoadResult load() {
        loadResult = file.load();
        rows.clear();
        rows.putAll(loadResult.rows());
        file.openForAppend();
        return loadResult;
    }

    public RecordFile.LoadResult loadResult() {
        return loadResult;
    }

    public boolean wasRecovered() {
        return loadResult != null && loadResult.truncated();
    }

    @Override
    public void insert(Row row) {
        if (!row.schema().name().equals(schema.name())) {
            throw new DbException("запись принадлежит таблице " + row.schema().name() + ", а вставляется в " + schema.name());
        }
        if (rows.containsKey(row.primaryKey())) {
            throw new DuplicateKeyException(schema.name(), row.primaryKey());
        }
        rows.put(row.primaryKey(), row);
        file.appendInsert(row);
        indexManager.onInsert(row);
    }

    @Override
    public Row update(int primaryKey, Row row) {
        Row old = rows.get(primaryKey);
        if (old == null) {
            throw new DbException(String.format("в таблице %s нет записи с id = %d", schema.name(), primaryKey));
        }
        if (row.primaryKey() != primaryKey && rows.containsKey(row.primaryKey())) {
            throw new DuplicateKeyException(schema.name(), row.primaryKey());
        }
        if (row.primaryKey() != primaryKey) {
            rows.remove(primaryKey);
        }
        rows.put(row.primaryKey(), row);
        file.appendUpdate(primaryKey, row);
        indexManager.onUpdate(old, row);
        return old;
    }

    @Override
    public boolean delete(int primaryKey) {
        Row old = rows.remove(primaryKey);
        if (old == null) {
            return false;
        }
        file.appendDelete(primaryKey);
        indexManager.onDelete(old);
        return true;
    }

    @Override
    public Row findById(int primaryKey) {
        return rows.get(primaryKey);
    }

    @Override
    public int size() {
        return rows.size();
    }

    @Override
    public Iterator<Row> iterator() {
        return rows.values().iterator();
    }

    public Collection<Row> rows() {
        return new ArrayList<Row>(rows.values());
    }

    public List<String> indexedColumns() {
        List<String> result = new ArrayList<String>();
        for (minidb.index.Index index : indexManager.forTable(schema.name())) {
            result.add(index.definition().column());
        }
        return result;
    }

    public IndexManager indexes() {
        return indexManager;
    }

    public void flush() {
        file.force();
    }

    public void compact() {
        file.compact(rows());
    }

    public void close() {
        file.close();
    }

    public void drop() {
        file.deleteFile();
    }

    public Path file() {
        return file.path();
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("таблица ").append(schema.name()).append(" — записей: ").append(size()).append('\n');
        for (Column column : schema.columns()) {
            sb.append("  ").append(column).append(indexManager.hasIndexFor(schema.name(), column.name()) ? "  [индекс]" : "").append('\n');
        }
        return sb.toString();
    }

    Map<String, Integer> columnIndexes() {
        Map<String, Integer> map = new LinkedHashMap<String, Integer>();
        List<Column> columns = schema.columns();
        for (int i = 0; i < columns.size(); i++) {
            map.put(columns.get(i).name(), i);
        }
        return map;
    }

    @Override
    public String toString() {
        return "Table{" + schema.name() + ", rows=" + rows.size() + "}";
    }
}
