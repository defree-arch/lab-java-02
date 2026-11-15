package minidb.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import minidb.exception.SchemaException;
import minidb.exception.TableNotFoundException;

public final class Catalog {

    private final Map<String, Schema> schemas = new LinkedHashMap<String, Schema>();

    private final Map<String, IndexDef> indexes = new LinkedHashMap<String, IndexDef>();

    public void addSchema(Schema schema) {
        String key = schema.name().toLowerCase(Locale.ROOT);
        if (schemas.containsKey(key)) {
            throw new SchemaException("таблица уже существует: " + schema.name());
        }
        schemas.put(key, schema);
    }

    public Schema removeSchema(String table) {
        String key = table.toLowerCase(Locale.ROOT);
        Schema removed = schemas.remove(key);
        if (removed == null) {
            throw new TableNotFoundException(table);
        }
        List<String> toRemove = new ArrayList<String>();
        for (IndexDef def : indexes.values()) {
            if (def.table().equals(key)) {
                toRemove.add(def.name());
            }
        }
        for (String name : toRemove) {
            indexes.remove(name);
        }
        return removed;
    }

    public boolean hasTable(String table) {
        return table != null && schemas.containsKey(table.toLowerCase(Locale.ROOT));
    }

    public Schema schema(String table) {
        Schema schema = table == null ? null : schemas.get(table.toLowerCase(Locale.ROOT));
        if (schema == null) {
            throw new TableNotFoundException(String.valueOf(table));
        }
        return schema;
    }

    public Collection<Schema> schemas() {
        return Collections.unmodifiableCollection(schemas.values());
    }

    public void addIndex(IndexDef def) {
        if (indexes.containsKey(def.name())) {
            throw new minidb.exception.IndexException("индекс уже существует: " + def.name());
        }
        indexes.put(def.name(), def);
    }

    public IndexDef removeIndex(String name) {
        IndexDef removed = indexes.remove(name.toLowerCase(Locale.ROOT));
        if (removed == null) {
            throw new minidb.exception.IndexException("индекс не найден: " + name);
        }
        return removed;
    }

    public IndexDef index(String name) {
        return name == null ? null : indexes.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<IndexDef> indexes() {
        return Collections.unmodifiableCollection(indexes.values());
    }

    public List<IndexDef> indexesOf(String table) {
        List<IndexDef> result = new ArrayList<IndexDef>();
        for (IndexDef def : indexes.values()) {
            if (def.table().equalsIgnoreCase(table)) {
                result.add(def);
            }
        }
        return result;
    }

    public int tableCount() {
        return schemas.size();
    }
}
