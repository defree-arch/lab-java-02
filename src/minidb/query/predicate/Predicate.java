package minidb.query.predicate;

import minidb.core.Row;

public interface Predicate {

    boolean test(Row row);

    boolean isAlwaysTrue();
}
