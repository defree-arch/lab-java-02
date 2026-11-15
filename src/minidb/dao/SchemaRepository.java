package minidb.dao;

import java.util.Collection;

import minidb.core.Schema;

public interface SchemaRepository {

    Collection<Schema> schemas();

    Schema schema(String table);

    boolean hasTable(String table);

    void createTable(Schema schema);

    void dropTable(String table);
}
