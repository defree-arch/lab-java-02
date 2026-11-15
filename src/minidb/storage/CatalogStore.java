package minidb.storage;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import minidb.core.Catalog;
import minidb.core.Column;
import minidb.core.IndexDef;
import minidb.core.IndexKind;
import minidb.core.Schema;
import minidb.exception.StorageException;
import minidb.type.ValueType;


public final class CatalogStore {

    public static final int MAGIC = 0x4D4E4443;

    private final Path file;

    public CatalogStore(Path dataDir) {
        this.file = dataDir.resolve("catalog.db");
    }

    public Path path() {
        return file;
    }

    public void save(final Catalog catalog) {
        byte[] body = AtomicFiles.body(new AtomicFiles.BodyWriter() {
            @Override
            public void write(DataOutputStream out) throws IOException {
                List<Schema> schemas = new ArrayList<Schema>(catalog.schemas());
                out.writeInt(schemas.size());
                for (Schema schema : schemas) {
                    writeSchema(out, schema);
                }
                List<IndexDef> indexes = new ArrayList<IndexDef>(catalog.indexes());
                out.writeInt(indexes.size());
                for (IndexDef def : indexes) {
                    writeIndex(out, def);
                }
            }
        });
        AtomicFiles.writeFramed(file, MAGIC, body);
    }

    public Catalog load() {
        Catalog catalog = new Catalog();
        byte[] body = AtomicFiles.readFramed(file, MAGIC);
        if (body == null) {
            return catalog;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(body))) {
            int tableCount = in.readInt();
            for (int i = 0; i < tableCount; i++) {
                catalog.addSchema(readSchema(in));
            }
            int indexCount = in.readInt();
            for (int i = 0; i < indexCount; i++) {
                catalog.addIndex(readIndex(in));
            }
        } catch (IOException e) {
            throw new StorageException("не удалось разобрать каталог " + file + ": " + e.getMessage(), e);
        }
        return catalog;
    }

    private void writeSchema(DataOutputStream out, Schema schema) throws IOException {
        ValueCodec.writeString(out, schema.name());
        out.writeInt(schema.columnCount());
        for (Column column : schema.columns()) {
            ValueCodec.writeString(out, column.name());
            ValueCodec.writeString(out, column.type().sqlName());
            int flags = 0;
            if (column.isPrimaryKey()) {
                flags |= 1;
            }
            if (column.isNotNull()) {
                flags |= 2;
            }
            if (column.hasReference()) {
                flags |= 4;
            }
            out.writeInt(flags);
            ValueCodec.writeString(out, column.hasReference() ? column.referencedTable() : "");
            ValueCodec.writeString(out, column.hasReference() ? column.referencedColumn() : "");
        }
    }

    private Schema readSchema(DataInputStream in) throws IOException {
        String table = ValueCodec.readString(in);
        int columnCount = in.readInt();
        List<Column> columns = new ArrayList<Column>(columnCount);
        for (int i = 0; i < columnCount; i++) {
            String name = ValueCodec.readString(in);
            ValueType type = ValueType.fromSqlName(ValueCodec.readString(in));
            int flags = in.readInt();
            String refTable = ValueCodec.readString(in);
            String refColumn = ValueCodec.readString(in);
            boolean primaryKey = (flags & 1) != 0;
            boolean notNull = (flags & 2) != 0;
            boolean reference = (flags & 4) != 0;
            Column column;
            if (primaryKey) {
                column = Column.pk(name);
            } else if (reference) {
                column = Column.reference(name, type, refTable, refColumn);
                column = notNull ? column.asRequired() : column;
            } else {
                column = notNull ? Column.required(name, type) : Column.of(name, type);
            }
            columns.add(column);
        }
        return new Schema(table, columns);
    }

    private void writeIndex(DataOutputStream out, IndexDef def) throws IOException {
        ValueCodec.writeString(out, def.name());
        ValueCodec.writeString(out, def.table());
        ValueCodec.writeString(out, def.column());
        out.writeInt(def.kind().ordinal());
        int flags = 0;
        if (def.isAutomatic()) {
            flags |= 1;
        }
        if (def.isUnique()) {
            flags |= 2;
        }
        out.writeInt(flags);
    }

    private IndexDef readIndex(DataInputStream in) throws IOException {
        String name = ValueCodec.readString(in);
        String table = ValueCodec.readString(in);
        String column = ValueCodec.readString(in);
        int kindOrdinal = in.readInt();
        int flags = in.readInt();
        IndexKind kind = IndexKind.values()[Math.max(0, Math.min(kindOrdinal, IndexKind.values().length - 1))];
        return IndexDef.restore(name, table, column, kind, (flags & 1) != 0, (flags & 2) != 0);
    }
}
