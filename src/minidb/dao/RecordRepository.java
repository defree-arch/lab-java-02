package minidb.dao;

import java.util.Iterator;

import minidb.core.Row;
import minidb.core.Schema;

public interface RecordRepository extends Iterable<Row> {

    Schema schema();

    void insert(Row row);

    Row update(int primaryKey, Row row);

    boolean delete(int primaryKey);

    Row findById(int primaryKey);

    int size();

    @Override
    Iterator<Row> iterator();
}
