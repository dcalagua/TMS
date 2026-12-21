package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a column holds, measured in Java over the whole file: how full it is, how varied, and the
 * dominant shape of its cells. Shown to the person beside each column and sent to the model with at
 * most five masked samples - the shape tells it more than the values would, and identifies nobody.
 *
 * @param column   the column's label
 * @param shape    the dominant cell shape: EMPTY, INTEGER, DECIMAL, COORDINATE, TIME, TIME_RANGE, DATE,
 *                 LAT_LNG, EMAIL, PHONE, CODE, TEXT or MIXED
 * @param filled   non-blank cells
 * @param distinct distinct non-blank values (counted up to 1000)
 * @param samples  up to five non-blank cells, masked by {@link SampleMasker}
 */
@DeclaredNullability
public record ColumnProfile(String column, String shape, int filled, int distinct, List<String> samples) {

    public static final int MAX_SAMPLES = 5;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_./-]{0,31}$");

    public ColumnProfile {
        samples = List.copyOf(samples);
    }

    static List<ColumnProfile> of(SourceGrid grid) {
        List<ColumnProfile> profiles = new ArrayList<>(grid.headers().size());
        for (int index = 0; index < grid.headers().size(); index++) {
            profiles.add(profile(grid, index));
        }
        return profiles;
    }

    private static ColumnProfile profile(SourceGrid grid, int index) {
        int filled = 0;
        Set<String> distinct = new HashSet<>();
        List<String> samples = new ArrayList<>();
        java.util.Map<String, Integer> shapes = new java.util.HashMap<>();
        for (SourceGrid.Row row : grid.rows()) {
            String value = row.cell(index);
            if (value.isBlank()) {
                continue;
            }
            filled++;
            if (distinct.size() < 1000) {
                distinct.add(value);
            }
            if (samples.size() < MAX_SAMPLES && !samples.contains(SampleMasker.mask(value))) {
                samples.add(SampleMasker.mask(value));
            }
            if (filled <= 500) {
                shapes.merge(shapeOf(value), 1, Integer::sum);
            }
        }
        String shape = "EMPTY";
        if (filled > 0) {
            var best = shapes.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).orElseThrow();
            int counted = shapes.values().stream().mapToInt(Integer::intValue).sum();
            shape = best.getValue() * 10 >= counted * 8 ? best.getKey() : "MIXED";
        }
        return new ColumnProfile(grid.headers().get(index), shape, filled, distinct.size(), samples);
    }

    static String shapeOf(String value) {
        String text = value.strip();
        if (EMAIL.matcher(text).matches()) {
            return "EMAIL";
        }
        if (CellValues.timeRange(text).isPresent()) {
            return "TIME_RANGE";
        }
        if (text.contains(":") && CellValues.time(text).isPresent()) {
            return "TIME";
        }
        if (CellValues.date(text).isPresent() && !text.matches("^\\d{5}$")) {
            return "DATE";
        }
        if (CellValues.latLng(text).isPresent() && text.matches(".*\\d[,;\\s]+[-+]?\\d.*")) {
            return "LAT_LNG";
        }
        var number = CellValues.number(text);
        if (number.isPresent() && text.matches("^[-+]?[\\d.,\\s]+$")) {
            String digits = text.replaceAll("\\D", "");
            if (digits.length() >= 7 && !text.contains(".") && !text.contains(",")) {
                return "PHONE";
            }
            if (number.get().value().scale() >= 4 && number.get().value().abs().doubleValue() <= 180) {
                return "COORDINATE";
            }
            return number.get().value().stripTrailingZeros().scale() <= 0 ? "INTEGER" : "DECIMAL";
        }
        if (text.matches("^\\+?[\\d\\s().-]{7,}$")) {
            return "PHONE";
        }
        if (CODE.matcher(text).matches() && text.matches(".*\\d.*")) {
            return "CODE";
        }
        return "TEXT";
    }
}
