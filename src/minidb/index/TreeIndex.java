package minidb.index;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

import minidb.core.IndexDef;
import minidb.type.Value;
import minidb.type.ValueType;

public final class TreeIndex extends AbstractIndex {

    private final NavigableMap<Value, LinkedHashSet<Integer>> buckets = new TreeMap<Value, LinkedHashSet<Integer>>();

    public TreeIndex(IndexDef definition, ValueType keyType) {
        super(definition, keyType, true);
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
        Set<Integer> result = new LinkedHashSet<Integer>();
        if (from == null && to == null) {
            return all();
        }
        NavigableMap<Value, LinkedHashSet<Integer>> tail = buckets;
        if (from != null) {
            tail = buckets.tailMap(normalize(from), fromInclusive);
        }
        for (Map.Entry<Value, LinkedHashSet<Integer>> entry : tail.entrySet()) {
            if (to != null) {
                int comparison = entry.getKey().compareTo(normalize(to));
                if (comparison > 0 || (comparison == 0 && !toInclusive)) {
                    break;
                }
            }
            result.addAll(entry.getValue());
        }
        return result;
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
