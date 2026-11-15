package minidb.cli;

import java.util.List;

import minidb.query.QueryResult;
import minidb.type.BooleanValue;
import minidb.type.DateValue;
import minidb.type.DoubleValue;
import minidb.type.IntValue;
import minidb.type.StringValue;
import minidb.type.Value;
import minidb.type.ValueType;

public final class TablePrinter {

    private static final int MAX_CELL_WIDTH = 60;

    private TablePrinter() {
    }

    public static String render(QueryResult result) {
        List<String> headers = result.columns();
        List<Value[]> rows = result.rows();
        int count = headers.size();
        int[] widths = new int[count];
        for (int i = 0; i < count; i++) {
            widths[i] = headers.get(i).length();
        }
        String[][] cells = new String[rows.size()][count];
        for (int r = 0; r < rows.size(); r++) {
            Value[] row = rows.get(r);
            for (int c = 0; c < count; c++) {
                String text = cell(row[c]);
                cells[r][c] = text;
                if (text.length() > widths[c]) {
                    widths[c] = text.length();
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append(border(widths)).append('\n');
        sb.append(row(headers, widths, null)).append('\n');
        sb.append(border(widths)).append('\n');
        for (int r = 0; r < cells.length; r++) {
            sb.append(row(java.util.Arrays.asList(cells[r]), widths, result.types())).append('\n');
        }
        sb.append(border(widths));
        return sb.toString();
    }

    private static String cell(Value value) {
        if (value == null) {
            return "NULL";
        }
        String text = display(value);
        if (text.length() > MAX_CELL_WIDTH) {
            return text.substring(0, MAX_CELL_WIDTH - 3) + "...";
        }
        return text;
    }

    private static String display(Value value) {
        if (value instanceof StringValue || value instanceof DateValue || value instanceof BooleanValue
                || value instanceof IntValue || value instanceof DoubleValue) {
            return value.display();
        }
        return value.literal();
    }

    private static String border(int[] widths) {
        StringBuilder sb = new StringBuilder("+");
        for (int width : widths) {
            for (int i = 0; i < width + 2; i++) {
                sb.append('-');
            }
            sb.append('+');
        }
        return sb.toString();
    }

    private static String row(List<String> values, int[] widths, List<ValueType> types) {
        StringBuilder sb = new StringBuilder("|");
        for (int i = 0; i < widths.length; i++) {
            String text = values.get(i);
            boolean rightAligned = types != null && types.get(i) != null && types.get(i).isNumeric();
            sb.append(' ');
            if (rightAligned) {
                for (int j = text.length(); j < widths[i]; j++) {
                    sb.append(' ');
                }
                sb.append(text);
            } else {
                sb.append(text);
                for (int j = text.length(); j < widths[i]; j++) {
                    sb.append(' ');
                }
            }
            sb.append(" |");
        }
        return sb.toString();
    }
}
