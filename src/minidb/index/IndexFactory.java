package minidb.index;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import minidb.core.IndexDef;
import minidb.type.Value;

public final class IndexFactory {

    private IndexFactory() {
    }

    public static Index create(IndexDef definition, minidb.type.ValueType keyType) {
        switch (definition.kind()) {
            case HASH:
                return new HashIndex(definition, keyType);
            default:
                return new TreeIndex(definition, keyType);
        }
    }

    public static Comparator<Value> valueComparator() {
        return new Comparator<Value>() {
            @Override
            public int compare(Value first, Value second) {
                return first.compareTo(second);
            }
        };
    }

    public static List<Value> sorted(List<Value> keys) {
        List<Value> copy = new ArrayList<Value>(keys);
        Collections.sort(copy, valueComparator());
        return copy;
    }
}
