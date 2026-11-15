package minidb.query.plan;

import java.util.ArrayList;
import java.util.List;

import minidb.core.Table;
import minidb.dao.IndexRepository;
import minidb.index.Index;
import minidb.query.Operator;
import minidb.query.predicate.FieldPredicate;
import minidb.query.predicate.Predicate;
import minidb.query.predicate.Predicates;

public final class Planner {

    private final IndexRepository indexes;

    public Planner(IndexRepository indexes) {
        this.indexes = indexes;
    }

    
    public ScanPlan plan(Table table, Predicate predicate) {
        for (FieldPredicate candidate : Predicates.conjuncts(predicate)) {
            Index index = indexes.forColumn(table.schema().name(), candidate.column());
            if (index == null) {
                continue;
            }
            Operator operator = candidate.operator();
            if (operator == Operator.NE) {
                continue;
            }
            if (operator.isRange() && !index.supportsRange()) {
                continue;
            }
            return new IndexScanPlan(table, index, candidate);
        }
        return new FullScanPlan(table);
    }

    public List<String> explain(Table table, Predicate predicate) {
        List<String> lines = new ArrayList<String>();
        ScanPlan plan = plan(table, predicate);
        lines.add("таблица: " + table.schema().name() + ", записей: " + table.size());
        lines.add("условие: " + predicate);
        lines.add("способ доступа: " + plan.description());
        if (plan.usesIndex()) {
            Index index = indexes.byName(plan.indexName());
            if (index != null) {
                lines.add(String.format("индекс: %s, тип: %s, значений: %d, ссылок: %d",
                        index.definition().name(), index.definition().kind().sqlName(), index.size(), index.entryCount()));
            }
        }
        List<FieldPredicate> candidates = Predicates.conjuncts(predicate);
        if (!candidates.isEmpty()) {
            lines.add("условия, проверенные на возможность индексации:");
            for (FieldPredicate candidate : candidates) {
                Index index = indexes.forColumn(table.schema().name(), candidate.column());
                String verdict;
                if (index == null) {
                    verdict = "индекса по столбцу нет";
                } else if (candidate.operator() == Operator.NE) {
                    verdict = "оператор <> не обслуживается индексом";
                } else if (candidate.operator().isRange() && !index.supportsRange()) {
                    verdict = "индекс " + index.definition().name() + " не поддерживает диапазоны";
                } else {
                    verdict = "используется индекс " + index.definition().name();
                }
                lines.add("  " + candidate + " — " + verdict);
            }
        }
        return lines;
    }
}
