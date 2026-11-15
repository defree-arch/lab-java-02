package minidb.index;

import java.nio.file.Path;
import java.util.Iterator;
import java.util.Set;

import minidb.core.IndexDef;
import minidb.type.Value;
import minidb.type.ValueType;

public interface Index extends Iterable<Integer> {

    IndexDef definition();

    ValueType keyType();

    void put(Value key, int primaryKey);

    boolean remove(Value key, int primaryKey);

    Set<Integer> lookup(Value key);

    Set<Integer> range(Value from, boolean fromInclusive, Value to, boolean toInclusive);

    boolean supportsRange();

    int size();

    int entryCount();

    boolean isEmpty();

    void clear();

    void save(Path file);

    void load(Path file);

    @Override
    Iterator<Integer> iterator();
}
