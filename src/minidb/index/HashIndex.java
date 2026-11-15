package minidb.index;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import minidb.core.IndexDef;
import minidb.type.Value;
import minidb.type.ValueType;

public final class HashIndex extends AbstractIndex {

    private final Map<Value, LinkedHashSet<Integer>> buckets = new HashMap<Value, LinkedHashSet<Integer>>();

    public HashIndex(IndexDef definition, ValueType keyType) {
        super(definition, keyType, false);
    }

    @Override
    public void put(Value key, int primaryKey) {
        Value normalized = normalize(key);
        LinkedHashSet<Integer> bucket = buckets.get(normalized);
        if (bucket == null) {
            bucket = new LinkedHashSet<Integer>();
            buckets.put(normalized, bucket);
            countKeyAdded();
        }
        if (bucket.add(primaryKey)) {
            countEntryAdded();
        }
    }

    @Override
    public boolean remove(Value key, int primaryKey) {
        Value normalized = normalize(key);
        LinkedHashSet<Integer> bucket = buckets.get(normalized);
        if (bucket == null) {
            return false;
        }
        if (!bucket.remove(primaryKey)) {
            return false;
        }
        countEntryRemoved();
        if (bucket.isEmpty()) {
            buckets.remove(normalized);
            countKeyRemoved();
        }
        return true;
    }

    @Override
    public Set<Integer> lookup(Value key) {
        LinkedHashSet<Integer> bucket = buckets.get(normalize(key));
        return bucket == null ? Collections.<Integer>emptySet() : Collections.unmodifiableSet(bucket);
    }

    @Override
    public Set<Integer> range(Value from, boolean fromInclusive, Value to, boolean toInclusive) {
        throw new UnsupportedOperationException("хеш-индекс не поддерживает диапазонные условия (индекс " + definition().name() + ")");
    }

    @Override
    protected Set<Value> keyValues() {
        return buckets.keySet();
    }

    @Override
    protected java.util.Collection<java.util.LinkedHashSet<Integer>> bucketValues() {
        return buckets.values();
    }

    @Override
    protected void clearStructure() {
        buckets.clear();
    }
}
