package minidb.query.ast;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class UpdateStatement extends Statement {

    private final String table;

    private final Map<String, Expression> assignments;

    private final Expression where;

    public UpdateStatement(String table, Map<String, Expression> assignments, Expression where) {
        this.table = table;
        this.assignments = Collections.unmodifiableMap(new LinkedHashMap<String, Expression>(assignments));
        this.where = where;
    }

    public String table() {
        return table;
    }

    public Map<String, Expression> assignments() {
        return assignments;
    }

    public Expression where() {
        return where;
    }

    @Override
    public String type() {
        return "UPDATE";
    }
}
