package minidb.query.plan;

import java.util.Iterator;

import minidb.core.Row;
import minidb.core.Table;

public final class FullScanPlan implements ScanPlan {

    private final Table table;

    public FullScanPlan(Table table) {
        this.table = table;
    }

    @Override
    public Iterator<Row> open() {
        return table.iterator();
    }

    @Override
    public boolean usesIndex() {
        return false;
    }

    @Override
    public String indexName() {
        return null;
    }

    @Override
    public int estimatedRows() {
        return table.size();
    }

    @Override
    public String description() {
        return String.format("полный просмотр таблицы %s (%d записей)", table.schema().name(), table.size());
    }

    @Override
    public String toString() {
        return description();
    }
}
