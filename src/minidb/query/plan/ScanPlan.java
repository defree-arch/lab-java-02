package minidb.query.plan;

import java.util.Iterator;

import minidb.core.Row;

public interface ScanPlan {

    Iterator<Row> open();

    String description();

    boolean usesIndex();

    String indexName();

    int estimatedRows();
}
