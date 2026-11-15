package minidb.dao;

import java.util.List;

import minidb.core.IndexDef;
import minidb.index.Index;

public interface IndexRepository {

    List<IndexDef> definitions();

    Index byName(String name);

    List<Index> forTable(String table);

    Index forColumn(String table, String column);

    Index create(IndexDef def, minidb.type.ValueType keyType);


    void drop(String name);

    void saveAll();
}
