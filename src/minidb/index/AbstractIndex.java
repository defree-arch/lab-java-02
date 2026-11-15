package minidb.index;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import minidb.core.IndexDef;
import minidb.core.IndexKind;
import minidb.exception.StorageException;
import minidb.storage.AtomicFiles;
import minidb.storage.ValueCodec;
import minidb.type.Value;
import minidb.type.ValueType;

public abstract class AbstractIndex implements Index {

    public static final int MAGIC = 0x4D4E4449;

    private final IndexDef definition;

    private final ValueType keyType;

    private final boolean rangeCapable;

    private int keyCount;

    private int entryCount;

    protected AbstractIndex(IndexDef definition, ValueType keyType, boolean rangeCapable) {
        this.definition = definition;
        this.keyType = keyType;
        this.rangeCapable = rangeCapable;
    }

    @Override
    public final IndexDef definition() {
        return definition;
    }

    @Override
    public final ValueType keyType() {
        return keyType;
    }

    @Override
    public final boolean supportsRange() {
        return rangeCapable;
    }

    @Override
    public final int size() {
        return keyCount;
    }

    @Override
    public final int entryCount() {
        return entryCount;
    }

    @Override
    public final boolean isEmpty() {
        return entryCount == 0;
    }

    @Override
    public final Iterator<Integer> iterator() {
        return all().iterator();
    }

    public Set<Integer> all() {
        Set<Integer> keys = new LinkedHashSet<Integer>();
        for (Set<Integer> bucket : bucketValues()) {
            keys.addAll(bucket);
        }
        return keys;
    }

    protected final Value normalize(Value key) {
        return key == null ? null : keyType.coerce(key);
    }

    protected final void countKeyAdded() {
        keyCount++;
    }

    protected final void countKeyRemoved() {
        keyCount--;
    }

    protected final void countEntryAdded() {
        entryCount++;
    }

    protected final void countEntryRemoved() {
        entryCount--;
    }

    protected final void resetCounters(int keys, int entries) {
        this.keyCount = keys;
        this.entryCount = entries;
    }

    protected abstract Set<Value> keyValues();

    protected abstract Iterable<? extends Set<Integer>> bucketValues();

    protected Set<Value> sortedKeys() {
        List<Value> keys = new ArrayList<Value>(keyValues());
        Collections.sort(keys, new Comparator<Value>() {
            @Override
            public int compare(Value first, Value second) {
                return first.compareTo(second);
            }
        });
        return new LinkedHashSet<Value>(keys);
    }

    @Override
    public final void clear() {
        clearStructure();
        resetCounters(0, 0);
    }

    protected abstract void clearStructure();

    @Override
    public final void save(Path file) {
        final AbstractIndex self = this;
        byte[] body = AtomicFiles.body(new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream out) throws IOException {
                ValueCodec.writeString(out, definition.name());
                ValueCodec.writeString(out, definition.table());
                ValueCodec.writeString(out, definition.column());
                out.writeInt(definition.kind().ordinal());
                out.writeInt(self.size());
                out.writeInt(self.entryCount());
                for (Value key : sortedKeys()) {
                    ValueCodec.writeValue(out, key);
                    Set<Integer> bucket = lookup(key);
                    out.writeInt(bucket.size());
                    for (Integer primaryKey : bucket) {
                        out.writeInt(primaryKey);
                    }
                }
            }
        });
        AtomicFiles.writeFramed(file, MAGIC, body);
    }

    @Override
    public final void load(Path file) {
        byte[] body = AtomicFiles.readFramed(file, MAGIC);
        if (body == null) {
            throw new StorageException("файл индекса не найден: " + file);
        }
        clearStructure();
        int keys = 0;
        int entries = 0;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(body))) {
            String name = ValueCodec.readString(in);
            String table = ValueCodec.readString(in);
            String column = ValueCodec.readString(in);
            int kindOrdinal = in.readInt();
            int declaredKeys = in.readInt();
            int declaredEntries = in.readInt();
            IndexKind kind = IndexKind.values()[Math.max(0, Math.min(kindOrdinal, IndexKind.values().length - 1))];
            if (!name.equals(definition.name()) || !table.equals(definition.table()) || !column.equals(definition.column()) || kind != definition.kind()) {
                throw new StorageException("файл " + file + " не соответствует описанию индекса " + definition.name());
            }
            for (int i = 0; i < declaredKeys; i++) {
                Value key = ValueCodec.readValue(in, keyType);
                int count = in.readInt();
                if (count <= 0) {
                    throw new IOException("пустой список записей для значения индекса");
                }
                keys++;
                for (int j = 0; j < count; j++) {
                    put(key, in.readInt());
                    entries++;
                }
            }
            if (keys != declaredKeys || entries != declaredEntries) {
                throw new StorageException("файл индекса " + file + " повреждён: не совпало число записей");
            }
        } catch (IOException e) {
            throw new StorageException("не удалось прочитать индекс " + file + ": " + e.getMessage(), e);
        }
    }
}
