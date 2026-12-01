package com.ebim.tms.intelligence.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "No invented numbers" (ADR-035 §3, addendum "Evals and kill switches"): every figure a model writes
 * about facts it was given must come from those facts. Used twice - by the features that word facts
 * already decided (the shift briefing, the discrepancy explainer), which drop a narration that invents
 * one, and by the eval graders.
 *
 * <p>A number in the text is <b>grounded</b> when it equals a number of the facts as written, rounded
 * to the precision the text uses (102.26 may be said 102.3 or 102), or one of these readings of a fact:
 * a ratio said as a percentage or back (0.4 -> 40), minutes said in hours (90 -> 1.5); or a number the
 * caller allows explicitly (a total it computed, the parts of the date). Both decimal conventions are
 * read ({@code 1.234,50} and {@code 1,234.50}).
 *
 * <p>Codes are not numbers: a token mixing letters and digits ({@code SH-000123}, {@code F001-123},
 * {@code VNV-H002-1}, {@code 4h}) is an <b>identifier</b>, grounded only when it appears verbatim in the
 * facts - so an invented shipment number is caught as well. Dates and times are checked part by part, and
 * the number of an ordered list item ("1. ...") is not a figure.
 */
public final class GroundedNumbers {

    /** An identifier: letters and digits mixed, possibly joined by - / . _ (codes, shipment numbers, plates). */
    private static final Pattern IDENTIFIER = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?=[\\p{L}\\p{N}_./-]*\\p{N})(?=[\\p{L}\\p{N}_./-]*\\p{L})[\\p{L}\\p{N}]+(?:[-_/.][\\p{L}\\p{N}]+)*");
    private static final Pattern ISO_DATE = Pattern.compile("(?<!\\d)(\\d{4})-(\\d{1,2})-(\\d{1,2})(?!\\d)");
    private static final Pattern SLASH_DATE = Pattern.compile("(?<!\\d)(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?(?!\\d)");
    private static final Pattern TIME = Pattern.compile("(?<!\\d)(\\d{1,2}):(\\d{2})(?!\\d)");
    private static final Pattern LIST_MARKER = Pattern.compile("(?m)^\\s*\\d{1,2}[.)]\\s");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\d])\\d[\\d.,]*");
    private static final Pattern SPACE_GROUPED = Pattern.compile(
            "(?<![\\d.,])\\d{1,3}(?:[ \\u00a0\\u202f]\\d{3})+(?:[.,]\\d+)?(?![\\d])");
    /** "S/ 26.81", "S/26.81", "US$ 120", "$120": the symbol is not part of the figure. */
    private static final Pattern CURRENCY_PREFIX = Pattern.compile("(?i)(?:S/\\.?|US\\$|\\$|€)\\s?");

    private GroundedNumbers() {
    }

    /**
     * The numbers and identifiers of {@code text} that cannot be traced to {@code facts}, as written in
     * the text. Empty when every figure is grounded.
     *
     * @param facts the text the model was given (the JSON of the user turn, a tool result...)
     * @param allowed extra numbers the caller vouches for (a computed total, the parts of the date)
     */
    public static List<String> ungrounded(String text, String facts, Collection<? extends Number> allowed) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String factText = facts == null ? "" : facts;
        Set<BigDecimal> factNumbers = numbers(factText);
        if (allowed != null) {
            allowed.forEach(number -> factNumbers.add(new BigDecimal(number.toString())));
        }
        String foldedFacts = fold(factText);
        List<String> missing = new ArrayList<>();
        String rest = LIST_MARKER.matcher(text).replaceAll(" ");
        rest = CURRENCY_PREFIX.matcher(rest).replaceAll(" ");
        rest = joinSpaceGroupedThousands(rest);

        Matcher date = ISO_DATE.matcher(rest);
        StringBuilder withoutDates = new StringBuilder();
        while (date.find()) {
            if (!foldedFacts.contains(date.group().toLowerCase(Locale.ROOT))) {
                for (int group = 1; group <= 3; group++) {
                    checkNumber(date.group(group), factNumbers, missing, date.group());
                }
            }
            date.appendReplacement(withoutDates, " ");
        }
        date.appendTail(withoutDates);
        rest = withoutDates.toString();

        Matcher slash = SLASH_DATE.matcher(rest);
        StringBuilder withoutSlashDates = new StringBuilder();
        while (slash.find()) {
            for (int group = 1; group <= 3; group++) {
                if (slash.group(group) != null) {
                    checkNumber(slash.group(group), factNumbers, missing, slash.group());
                }
            }
            slash.appendReplacement(withoutSlashDates, " ");
        }
        slash.appendTail(withoutSlashDates);
        rest = withoutSlashDates.toString();

        Matcher time = TIME.matcher(rest);
        StringBuilder withoutTimes = new StringBuilder();
        while (time.find()) {
            if (!factText.contains(time.group())) {
                checkNumber(time.group(1), factNumbers, missing, time.group());
                checkNumber(time.group(2), factNumbers, missing, time.group());
            }
            time.appendReplacement(withoutTimes, " ");
        }
        time.appendTail(withoutTimes);
        rest = withoutTimes.toString();

        Matcher identifier = IDENTIFIER.matcher(rest);
        StringBuilder withoutIdentifiers = new StringBuilder();
        while (identifier.find()) {
            String token = trimPunctuation(identifier.group());
            if (!token.isEmpty() && !foldedFacts.contains(fold(token)) && !unitSuffixed(token, factNumbers)) {
                missing.add(token);
            }
            identifier.appendReplacement(withoutIdentifiers, " ");
        }
        identifier.appendTail(withoutIdentifiers);
        rest = withoutIdentifiers.toString();

        Matcher number = NUMBER.matcher(rest);
        while (number.find()) {
            String token = trimPunctuation(number.group());
            if (!token.isEmpty()) {
                checkNumber(token, factNumbers, missing, token);
            }
        }
        return List.copyOf(new LinkedHashSet<>(missing));
    }

    /** {@link #ungrounded} with nothing allowed beyond the facts. */
    public static List<String> ungrounded(String text, String facts) {
        return ungrounded(text, facts, List.of());
    }

    /** Every number of a text, under every reading of its separators. */
    public static Set<BigDecimal> numbers(String text) {
        Set<BigDecimal> found = new LinkedHashSet<>();
        if (text == null) {
            return found;
        }
        Matcher matcher = Pattern.compile("\\d[\\d.,]*").matcher(text);
        while (matcher.find()) {
            found.addAll(readings(trimPunctuation(matcher.group())));
        }
        return found;
    }

    /** "18 450,20" (thousands grouped by a space, as Spanish typesetting writes them) is one figure: 18450,20. */
    static String joinSpaceGroupedThousands(String text) {
        Matcher grouped = SPACE_GROUPED.matcher(text);
        StringBuilder out = new StringBuilder();
        while (grouped.find()) {
            grouped.appendReplacement(out, Matcher.quoteReplacement(grouped.group().replaceAll("[ \\u00a0\\u202f]", "")));
        }
        grouped.appendTail(out);
        return out.toString();
    }

    /** "45min", "8h", "3x": a number with a unit glued on is the number. */
    private static boolean unitSuffixed(String token, Set<BigDecimal> facts) {
        Matcher glued = Pattern.compile("^(\\d+(?:[.,]\\d+)?)(\\p{L}{1,4})$").matcher(token);
        return glued.matches() && grounded(readings(glued.group(1)), facts, glued.group(1));
    }

    private static void checkNumber(String token, Set<BigDecimal> facts, List<String> missing, String shown) {
        Set<BigDecimal> candidates = readings(token);
        if (candidates.isEmpty()) {
            return;
        }
        if (!grounded(candidates, facts, token)) {
            missing.add(shown);
        }
    }

    private static boolean grounded(Set<BigDecimal> candidates, Set<BigDecimal> facts, String token) {
        for (BigDecimal candidate : candidates) {
            int scale = Math.max(0, candidate.stripTrailingZeros().scale());
            for (BigDecimal fact : facts) {
                for (BigDecimal reading : derived(fact)) {
                    if (reading.setScale(scale, RoundingMode.HALF_UP).compareTo(candidate.setScale(scale,
                            RoundingMode.HALF_UP)) == 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The fact, and only the readings a person would make of it: a ratio (at most 1) said as a percentage,
     * minutes (60 or more) said in hours. Deliberately not "a percentage said as a ratio" or "any fact over
     * 100": with rounding, 1180.00 / 100 would vouch for an invented 12.
     */
    private static List<BigDecimal> derived(BigDecimal fact) {
        BigDecimal abs = fact.abs();
        List<BigDecimal> readings = new ArrayList<>(3);
        readings.add(abs);
        if (abs.compareTo(BigDecimal.ONE) <= 0) {
            readings.add(abs.movePointRight(2));
        }
        if (abs.compareTo(BigDecimal.valueOf(60)) >= 0) {
            readings.add(abs.divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
        }
        return readings;
    }

    /** The values a written number can mean: "1.234,5" and "1,234.5" are 1234.5; "12,5" is 12.5 or 125. */
    static Set<BigDecimal> readings(String raw) {
        Set<BigDecimal> values = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty() || !Character.isDigit(raw.charAt(0))) {
            return values;
        }
        add(values, raw.replace(",", ""));
        add(values, raw.replace(".", "").replace(',', '.'));
        if (raw.matches("\\d{1,3}(\\.\\d{3})+")) {
            add(values, raw.replace(".", ""));
        }
        return values;
    }

    private static void add(Set<BigDecimal> values, String candidate) {
        if (candidate.matches("\\d+(\\.\\d+)?")) {
            values.add(new BigDecimal(candidate));
        }
    }

    private static String trimPunctuation(String token) {
        String value = token;
        while (!value.isEmpty() && ".,-/_".indexOf(value.charAt(value.length() - 1)) >= 0) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String fold(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
