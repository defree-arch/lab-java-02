package minidb.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import minidb.exception.ColumnNotFoundException;
import minidb.exception.SchemaException;
import minidb.type.ValueType;


public final class Schema {

    private final String name;

    private final List<Column> columns;

    private final Map<String, Integer> indexByName;

    private final int primaryKeyIndex;

    public Schema(String name, List<Column> columns) {
        if (columns == null || columns.isEmpty()) {
            throw new SchemaException("таблица " + name + " должна содержать хотя бы один столбец");
        }
        this.name = name.toLowerCase(Locale.ROOT);
        this.columns = Collections.unmodifiableList(new ArrayList<Column>(columns));
        Map<String, Integer> index = new HashMap<String, Integer>();
        int pk = -1;
        for (int i = 0; i < this.columns.size(); i++) {
            Column column = this.columns.get(i);
            if (index.put(column.name(), i) != null) {
                throw new SchemaException(String.format("в таблице %s столбец %s объявлен дважды", name, column.name()));
            }
            if (column.isPrimaryKey()) {
                if (pk >= 0) {
                    throw new SchemaException("в таблице " + name + " объявлено более одного первичного ключа");
                }
                if (column.type() != ValueType.INT) {
                    throw new SchemaException("первичный ключ " + name + "." + column.name() + " должен иметь тип INT");
                }
                pk = i;
            }
        }
        if (pk < 0) {
            throw new SchemaException("в таблице " + name + " не объявлен первичный ключ (PRIMARY KEY)");
        }
        this.indexByName = Collections.unmodifiableMap(index);
        this.primaryKeyIndex = pk;
    }

    public static Schema of(String name, Column... columns) {
        List<Column> list = new ArrayList<Column>();
        Collections.addAll(list, columns);
        return new Schema(name, list);
    }

    public String name() {
        return name;
    }

    public List<Column> columns() {
        return columns;
    }

    public int columnCount() {
        return columns.size();
    }

    public int primaryKeyIndex() {
        return primaryKeyIndex;
    }

    public Column primaryKey() {
        return columns.get(primaryKeyIndex);
    }

    public int indexOf(String column) {
        Integer i = column == null ? null : indexByName.get(column.toLowerCase(Locale.ROOT));
        if (i == null) {
            throw new ColumnNotFoundException(name, String.valueOf(column));
        }
        return i;
    }

    public boolean hasColumn(String column) {
        return column != null && indexByName.containsKey(column.toLowerCase(Locale.ROOT));
    }

    public Column column(String column) {
        return columns.get(indexOf(column));
    }

    public List<Column> foreignKeyColumns() {
        List<Column> result = new ArrayList<Column>();
        for (Column column : columns) {
            if (column.hasReference()) {
                result.add(column);
            }
        }
        return result;
    }

    @Override
    public String toString() {
        return name + columns;
    }
}
