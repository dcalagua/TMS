package com.ebim.tms.intelligence.application.smartimport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An uploaded sheet as text: unique column labels and the data rows below them.
 *
 * <p>Labels are the header cells, made unique ("Nombre", "Nombre (2)") and given a name when blank
 * ("Columna C"), because a mapping names a column by its label and two columns cannot share one.
 *
 * @param headers  the column labels, in file order
 * @param rows     the non-blank data rows
 * @param fileHash SHA-256 of the uploaded bytes - the namespace of generated codes
 */
public record SourceGrid(List<String> headers, List<Row> rows, String fileHash) {

    public SourceGrid {
        headers = List.copyOf(headers);
        rows = List.copyOf(rows);
    }

    /**
     * @param rowNumber the row as the person sees it in the spreadsheet, header included (row 2 is
     *                  the first data row)
     */
    public record Row(int rowNumber, List<String> cells) {

        public Row {
            cells = List.copyOf(cells);
        }

        public String cell(int index) {
            return index >= 0 && index < cells.size() ? cells.get(index) : "";
        }
    }

    public int indexOf(String header) {
        return headers.indexOf(header);
    }

    /** Builds the grid from raw cells: the first non-blank row is the header. */
    static SourceGrid of(List<List<String>> raw, String fileHash) {
        int headerIndex = 0;
        while (headerIndex < raw.size() && isBlank(raw.get(headerIndex))) {
            headerIndex++;
        }
        if (headerIndex >= raw.size()) {
            return new SourceGrid(List.of(), List.of(), fileHash);
        }
        List<String> headerCells = raw.get(headerIndex);
        int width = lastNonBlank(headerCells) + 1;
        for (int index = headerIndex + 1; index < raw.size(); index++) {
            width = Math.max(width, lastNonBlank(raw.get(index)) + 1);
        }
        List<String> headers = new ArrayList<>(width);
        Map<String, Integer> seen = new HashMap<>();
        for (int column = 0; column < width; column++) {
            String text = column < headerCells.size() && headerCells.get(column) != null
                    ? headerCells.get(column).strip().replaceAll("\\s+", " ") : "";
            String label = text.isEmpty() ? "Columna " + letters(column) : text;
            if (label.length() > 80) {
                label = label.substring(0, 80);
            }
            int count = seen.merge(label.toLowerCase(Locale.ROOT), 1, Integer::sum);
            headers.add(count == 1 ? label : label + " (" + count + ")");
        }
        List<Row> rows = new ArrayList<>();
        for (int index = headerIndex + 1; index < raw.size(); index++) {
            List<String> cells = raw.get(index);
            if (isBlank(cells)) {
                continue;
            }
            List<String> trimmed = new ArrayList<>(width);
            for (int column = 0; column < width; column++) {
                String cell = column < cells.size() && cells.get(column) != null ? cells.get(column).strip() : "";
                trimmed.add(cell);
            }
            rows.add(new Row(index + 1, trimmed));
        }
        return new SourceGrid(headers, rows, fileHash);
    }

    /** "A", "B", ..., "Z", "AA" - the spreadsheet's own column letters. */
    static String letters(int column) {
        StringBuilder out = new StringBuilder();
        int value = column + 1;
        while (value > 0) {
            int remainder = (value - 1) % 26;
            out.insert(0, (char) ('A' + remainder));
            value = (value - 1) / 26;
        }
        return out.toString();
    }

    private static boolean isBlank(List<String> cells) {
        return cells == null || cells.stream().allMatch(cell -> cell == null || cell.isBlank());
    }

    private static int lastNonBlank(List<String> cells) {
        for (int index = cells.size() - 1; index >= 0; index--) {
            if (cells.get(index) != null && !cells.get(index).isBlank()) {
                return index;
            }
        }
        return -1;
    }
}
