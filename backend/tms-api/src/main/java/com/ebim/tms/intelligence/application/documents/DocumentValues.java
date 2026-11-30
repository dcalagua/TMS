package com.ebim.tms.intelligence.application.documents;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic cleaning of what the model transcribed: the same normalisation for every value of a
 * kind, so a cross-check compares like with like. Pure; every method returns {@code null} for a
 * value it cannot read rather than guessing.
 */
public final class DocumentValues {

    private static final Pattern THOUSANDS_COMMA = Pattern.compile("^-?\\d{1,3}(,\\d{3})+$");
    private static final Pattern THOUSANDS_DOT = Pattern.compile("^-?\\d{1,3}(\\.\\d{3})+$");
    private static final Pattern DAY_FIRST = Pattern.compile("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})$");
    private static final Pattern ISO = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");

    private DocumentValues() {
    }

    /** Normalises {@code raw} as {@code kind}; {@code null} when it is blank or unreadable. */
    public static String normalize(DocumentFieldCatalog.Kind kind, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.strip();
        return switch (kind) {
            case TEXT -> value.replaceAll("\\s+", " ");
            case AMOUNT -> {
                BigDecimal amount = amount(value);
                yield amount == null ? null : amount.toPlainString();
            }
            case PERCENT -> {
                BigDecimal rate = amount(value.replace("%", ""));
                if (rate != null && rate.signum() > 0 && rate.compareTo(BigDecimal.ONE) < 0) {
                    rate = rate.movePointRight(2);
                }
                yield rate == null ? null : rate.stripTrailingZeros().toPlainString();
            }
            case DATE -> {
                LocalDate date = date(value);
                yield date == null ? null : date.toString();
            }
            case CURRENCY -> currency(value);
            case TAX_ID, DIGITS -> {
                String digits = value.replaceAll("\\D", "");
                yield digits.isEmpty() ? null : digits;
            }
            case PLATE -> plate(value);
            case DOCUMENT_NUMBER -> {
                String number = value.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
                yield number.isEmpty() ? null : number;
            }
            case BOOLEAN -> bool(value);
            case COUNTRY -> country(value);
        };
    }

    /** A decimal amount with either decimal separator; {@code null} when it is not one. */
    public static BigDecimal amount(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.replaceAll("[^0-9.,-]", "");
        if (value.isEmpty() || "-".equals(value)) {
            return null;
        }
        int lastDot = value.lastIndexOf('.');
        int lastComma = value.lastIndexOf(',');
        if (lastDot >= 0 && lastComma >= 0) {
            value = lastComma > lastDot
                    ? value.replace(".", "").replace(',', '.')
                    : value.replace(",", "");
        } else if (lastComma >= 0) {
            value = THOUSANDS_COMMA.matcher(value).matches() ? value.replace(",", "") : value.replace(',', '.');
        } else if (lastDot >= 0 && THOUSANDS_DOT.matcher(value).matches() && value.indexOf('.') != lastDot) {
            value = value.replace(".", "");
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    /** ISO or day-first (dd/MM/yyyy) dates, as printed in Peru and Ecuador. */
    public static LocalDate date(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.strip();
        try {
            Matcher iso = ISO.matcher(value);
            if (iso.matches()) {
                return LocalDate.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)),
                        Integer.parseInt(iso.group(3)));
            }
            Matcher dayFirst = DAY_FIRST.matcher(value);
            if (dayFirst.matches()) {
                int year = Integer.parseInt(dayFirst.group(3));
                if (year < 100) {
                    year += 2000;
                }
                return LocalDate.of(year, Integer.parseInt(dayFirst.group(2)), Integer.parseInt(dayFirst.group(1)));
            }
        } catch (DateTimeException | NumberFormatException unreadable) {
            return null;
        }
        return null;
    }

    static String currency(String raw) {
        String value = raw.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        if (value.startsWith("S/") || value.equals("SOLES") || value.equals("PEN")) {
            return "PEN";
        }
        if (value.startsWith("US$") || value.equals("$") || value.startsWith("DOLAR") || value.startsWith("DÓLAR")) {
            return "USD";
        }
        return CURRENCY.matcher(value).matches() ? value : null;
    }

    /** Upper case, letters, digits and hyphens: "abc 123" and "ABC-123" are told apart by {@link #samePlate}. */
    public static String plate(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9-]", "");
        return value.isEmpty() ? null : value;
    }

    /** Two plates are the same vehicle when their letters and digits agree, hyphens and spaces aside. */
    public static boolean samePlate(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return left.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")
                .equals(right.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""));
    }

    /**
     * Two document numbers name the same document when their series agree and their sequential parts
     * are the same number: F001-12345 and F001-00012345 are one invoice.
     */
    public static boolean sameDocumentNumber(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return canonicalNumber(left).equals(canonicalNumber(right));
    }

    static String canonicalNumber(String raw) {
        String value = raw.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        String[] parts = value.split("-");
        StringBuilder canonical = new StringBuilder();
        for (int index = 0; index < parts.length; index++) {
            String part = parts[index];
            boolean last = index == parts.length - 1;
            if (last && part.matches("\\d+")) {
                part = part.replaceFirst("^0+(?=\\d)", "");
            }
            if (index > 0) {
                canonical.append('-');
            }
            canonical.append(part);
        }
        return canonical.toString();
    }

    static String bool(String raw) {
        String value = raw.toLowerCase(Locale.ROOT).strip();
        return switch (value) {
            case "true", "yes", "si", "sí", "1" -> "true";
            case "false", "no", "0" -> "false";
            default -> null;
        };
    }

    static String country(String raw) {
        String value = raw.toUpperCase(Locale.ROOT).strip();
        if (value.startsWith("PER") || value.equals("PE")) {
            return "PE";
        }
        if (value.startsWith("ECU") || value.equals("EC")) {
            return "EC";
        }
        return value.matches("^[A-Z]{2}$") ? value : null;
    }
}
