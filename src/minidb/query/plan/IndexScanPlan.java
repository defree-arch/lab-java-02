package minidb.query.plan;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.NoSuchElementException;
import java.util.Set;

import minidb.core.Row;
import minidb.core.Table;
import minidb.index.Index;
import minidb.query.Operator;
import minidb.query.predicate.FieldPredicate;

public final class IndexScanPlan implements ScanPlan {

    private final Table table;

    private final Index index;

    private final FieldPredicate condition;

    private final Set<Integer> primaryKeys;

    public IndexScanPlan(Table table, Index index, FieldPredicate condition) {
        this.table = table;
        this.index = index;
        this.condition = condition;
        this.primaryKeys = collectKeys();
    }

    private Set<Integer> collectKeys() {
        Operator operator = condition.operator();
        if (operator.isEquality()) {
            return new LinkedHashSet<Integer>(index.lookup(condition.value()));
        }
        switch (operator) {
            case GT:
                return new LinkedHashSet<Integer>(index.range(condition.value(), false, null, false));
            case GE:
                return new LinkedHashSet<Integer>(index.range(condition.value(), true, null, false));
            case LT:
                return new LinkedHashSet<Integer>(index.range(null, false, condition.value(), false));
            default:
                return new LinkedHashSet<Integer>(index.range(null, false, condition.value(), true));
        }
    }

    @Override
    public Iterator<Row> open() {
        final Iterator<Integer> keys = primaryKeys.iterator();
        return new Iterator<Row>() {

            private Row next;

            private boolean ready;

            @Override
            public boolean hasNext() {
                if (!ready) {
                    advance();
                }
                return next != null;
            }

            @Override
            public Row next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                Row row = next;
                ready = false;
                next = null;
                return row;
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("удаление через итератор не поддерживается");
            }

            private void advance() {
                ready = true;
                next = null;
                while (keys.hasNext()) {
                    Row row = table.findById(keys.next());
                    if (row != null) {
                        next = row;
                        return;
                    }
                }
            }
        };
    }

    @Override
    public boolean usesIndex() {
        return true;
    }

    @Override
    public String indexName() {
        return index.definition().name();
    }

    @Override
    public int estimatedRows() {
        return primaryKeys.size();
    }

    @Override
    public String description() {
        return String.format("доступ по индексу %s (%s.%s %s %s): отобрано ключей — %d",
                index.definition().name(), table.schema().name(), condition.column(),
                condition.operator().sql(), condition.value().literal(), primaryKeys.size());
    }

    @Override
    public String toString() {
        return description();
    }
}
