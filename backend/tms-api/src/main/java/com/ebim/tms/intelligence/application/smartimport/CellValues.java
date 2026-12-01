package com.ebim.tms.intelligence.application.smartimport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reading the cells of somebody else's spreadsheet: numbers with either decimal separator, times
 * written six ways, dates in day-first order, "08:00-12:00" windows, "lat, lng" pairs and Spanish
 * names. Pure functions, no model: the AI proposes <em>which</em> transform; this decides what it does.
 */
public final class CellValues {

    private static final Pattern NUMBER = Pattern.compile("^([-+]?)([\\d.,\\s']+)\\s*([a-zA-Z³/]{0,6})$");
    private static final Pattern TIME_HM = Pattern.compile(
            "^(\\d{1,2})(?:\\s*[:.h]\\s*(\\d{2}))?(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.|hrs?|h)?$");
    private static final Pattern TIME_COMPACT = Pattern.compile("^(\\d{2})(\\d{2})$");
    private static final Pattern RANGE_SPLIT = Pattern.compile("\\s*(?:-|–|—|/|\\ba\\b|\\bhasta\\b|\\bto\\b)\\s*");
    private static final Pattern DATE_ISO = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[T ].*)?$");
    private static final Pattern DATE_DMY = Pattern.compile("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2}|\\d{4})(?:\\s.*)?$");
    private static final Pattern EXCEL_SERIAL = Pattern.compile("^\\d{5}(?:\\.0+)?$");
    private static final Pattern LATLNG = Pattern.compile(
            "^\\(?\\s*([-+]?\\d{1,3}(?:[.,]\\d+)?)\\s*[,;\\s]\\s*([-+]?\\d{1,3}(?:[.,]\\d+)?)\\s*\\)?$");
    private static final Pattern DISTRICT_PREFIX = Pattern.compile(
            "^(?:distrito|comuna|municipio|municipalidad)\\s+(?:de\\s+)?", Pattern.CASE_INSENSITIVE);
    private static final Set<String> LOWER_WORDS = Set.of("de", "del", "la", "las", "el", "los", "y", "e", "en");

    private CellValues() {
    }

    /** A header as a key: no accents, lower case, letters and digits only ("Código cliente" -> "codigocliente"). */
    public static String headerKey(String header) {
        return fold(header).replace(" ", "");
    }

    /** No accents, lower case, words separated by single spaces. */
    public static String fold(String text) {
        if (text == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    public static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** The result of reading a number: the value, and whether the separators made it a guess. */
    public record ParsedNumber(BigDecimal value, boolean ambiguous) {
    }

    /**
     * Reads "1.234,5", "1,234.5", "1 234", "12,5 kg" or "-12,0464". A single separator followed by
     * exactly three digits ("1,500" / "1.500") is read as thousands for a comma and as a decimal
     * point for a dot, and is flagged as ambiguous so the person sees it.
     */
    public static Optional<ParsedNumber> number(String raw) {
        if (isBlank(raw)) {
            return Optional.empty();
        }
        Matcher matcher = NUMBER.matcher(raw.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String sign = matcher.group(1);
        String body = matcher.group(2).replace(" ", "").replace("'", "");
        if (body.isEmpty() || !Character.isDigit(body.charAt(body.length() - 1))) {
            return Optional.empty();
        }
        int dots = count(body, '.');
        int commas = count(body, ',');
        boolean ambiguous = false;
        String plain;
        if (dots > 0 && commas > 0) {
            boolean commaIsDecimal = body.lastIndexOf(',') > body.lastIndexOf('.');
            plain = commaIsDecimal ? body.replace(".", "").replace(',', '.') : body.replace(",", "");
        } else if (commas > 1) {
            plain = body.replace(",", "");
        } else if (dots > 1) {
            plain = body.replace(".", "");
        } else if (commas == 1) {
            int decimals = body.length() - body.indexOf(',') - 1;
            if (decimals == 3 && body.indexOf(',') > 0 && !body.startsWith("0,")) {
                plain = body.replace(",", "");
                ambiguous = true;
            } else {
                plain = body.replace(',', '.');
            }
        } else {
            plain = body;
            if (dots == 1) {
                int decimals = body.length() - body.indexOf('.') - 1;
                ambiguous = decimals == 3 && body.indexOf('.') > 0 && !body.startsWith("0.");
            }
        }
        try {
            BigDecimal value = new BigDecimal(("-".equals(sign) ? "-" : "") + plain);
            return Optional.of(new ParsedNumber(value, ambiguous));
        } catch (NumberFormatException invalid) {
            return Optional.empty();
        }
    }

    /** A number written as TMS writes it: dot decimal, no exponent, no trailing zeros. */
    public static String plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0, RoundingMode.UNNECESSARY).toPlainString()
                : stripped.toPlainString();
    }

    /**
     * "8", "08:00", "8:30 pm", "0830", "8h", "08h30", "14.30", "08:00:00" or an Excel day fraction
     * ("0.3333") as HH:mm.
     */
    public static Optional<String> time(String raw) {
        if (isBlank(raw)) {
            return Optional.empty();
        }
        String text = raw.strip().toLowerCase(Locale.ROOT);
        Matcher compact = TIME_COMPACT.matcher(text);
        if (compact.matches()) {
            return hm(Integer.parseInt(compact.group(1)), Integer.parseInt(compact.group(2)));
        }
        if (text.matches("^0?\\.\\d+$") || text.matches("^0,\\d+$")) {
            double fraction = Double.parseDouble(text.replace(',', '.'));
            int minutes = (int) Math.round(fraction * 24 * 60);
            return minutes >= 24 * 60 ? Optional.empty() : hm(minutes / 60, minutes % 60);
        }
        Matcher matcher = TIME_HM.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
        String meridiem = matcher.group(4);
        if (meridiem != null && meridiem.startsWith("p") && hour < 12) {
            hour += 12;
        } else if (meridiem != null && meridiem.startsWith("a") && hour == 12) {
            hour = 0;
        }
        if (hour == 24 && minute == 0) {
            return Optional.of("23:59");
        }
        return hm(hour, minute);
    }

    private static Optional<String> hm(int hour, int minute) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return Optional.empty();
        }
        return Optional.of(String.format(Locale.ROOT, "%02d:%02d", hour, minute));
    }

    /** "08:00-12:00", "8 a 12", "08:00 – 12:00", "8am/1pm" as two HH:mm values. */
    public static Optional<String[]> timeRange(String raw) {
        if (isBlank(raw)) {
            return Optional.empty();
        }
        String[] parts = RANGE_SPLIT.split(raw.strip().toLowerCase(Locale.ROOT), 3);
        if (parts.length != 2) {
            return Optional.empty();
        }
        Optional<String> start = time(parts[0]);
        Optional<String> end = time(parts[1]);
        if (start.isEmpty() || end.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new String[] {start.get(), end.get()});
    }

    /** yyyy-MM-dd, dd/MM/yyyy, dd-MM-yy, dd.MM.yyyy or an Excel serial day number. Day first, always. */
    public static Optional<LocalDate> date(String raw) {
        if (isBlank(raw)) {
            return Optional.empty();
        }
        String text = raw.strip();
        try {
            Matcher iso = DATE_ISO.matcher(text);
            if (iso.matches()) {
                return Optional.of(LocalDate.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)),
                        Integer.parseInt(iso.group(3))));
            }
            Matcher dmy = DATE_DMY.matcher(text);
            if (dmy.matches()) {
                int year = Integer.parseInt(dmy.group(3));
                if (year < 100) {
                    year += 2000;
                }
                return Optional.of(LocalDate.of(year, Integer.parseInt(dmy.group(2)), Integer.parseInt(dmy.group(1))));
            }
            if (EXCEL_SERIAL.matcher(text).matches()) {
                long serial = (long) Double.parseDouble(text);
                // Excel's day 1 is 1900-01-01 and it counts a 29 February 1900 that never was.
                return Optional.of(LocalDate.of(1899, 12, 30).plusDays(serial));
            }
        } catch (DateTimeException | NumberFormatException invalid) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    /** "-12.0464, -77.0428" or "(-12,0464; -77,0428)" as two plain decimals. */
    public static Optional<String[]> latLng(String raw) {
        if (isBlank(raw)) {
            return Optional.empty();
        }
        String text = raw.strip();
        // "-12,0464, -77,0428": decimal commas and a comma between the two.
        String[] commaParts = text.split(",\\s+");
        if (commaParts.length == 2) {
            Optional<ParsedNumber> lat = number(commaParts[0]);
            Optional<ParsedNumber> lng = number(commaParts[1]);
            if (lat.isPresent() && lng.isPresent()) {
                return Optional.of(new String[] {plain(lat.get().value()), plain(lng.get().value())});
            }
        }
        Matcher matcher = LATLNG.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new String[] {
            plain(new BigDecimal(matcher.group(1).replace(',', '.'))),
            plain(new BigDecimal(matcher.group(2).replace(',', '.')))});
    }

    /** Digits only, keeping one leading "+": "+51 987-654-321" -> "+51987654321". */
    public static String digits(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.strip();
        String digits = text.replaceAll("\\D", "");
        return text.startsWith("+") && !digits.isEmpty() ? "+" + digits : digits;
    }

    /** "SAN JUAN DE LURIGANCHO" -> "San Juan de Lurigancho". */
    public static String titleCase(String raw) {
        if (raw == null) {
            return "";
        }
        String[] words = raw.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT).split(" ");
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < words.length; index++) {
            String word = words[index];
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            if (index > 0 && LOWER_WORDS.contains(word)) {
                out.append(word);
            } else {
                out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }

    /** "DISTRITO DE  SAN ISIDRO" / "Comuna de Providencia" -> "San Isidro" / "Providencia". */
    public static String district(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.strip().replaceAll("\\s+", " ");
        // Only the prefix and the case: which part of "Lima - Miraflores" is the district is a
        // guess, and a guess here would be silent. The geocoder reads the whole text anyway.
        text = DISTRICT_PREFIX.matcher(text).replaceFirst("");
        return titleCase(text);
    }

    /**
     * Splits a full name the Latin American way: the last two words are the surnames when there are
     * three or more ("Juan Carlos Pérez Soto" -> "Juan Carlos" / "Pérez Soto"); "Pérez Soto, Juan"
     * puts the surnames first.
     */
    public static String[] splitName(String raw) {
        if (isBlank(raw)) {
            return new String[] {"", ""};
        }
        String text = raw.strip().replaceAll("\\s+", " ");
        int comma = text.indexOf(',');
        if (comma > 0) {
            return new String[] {text.substring(comma + 1).strip(), text.substring(0, comma).strip()};
        }
        String[] words = text.split(" ");
        if (words.length == 1) {
            return new String[] {words[0], ""};
        }
        int surnames = words.length >= 3 ? 2 : 1;
        List<String> first = new ArrayList<>(List.of(words).subList(0, words.length - surnames));
        List<String> last = List.of(words).subList(words.length - surnames, words.length);
        return new String[] {String.join(" ", first), String.join(" ", last)};
    }

    private static int count(String text, char wanted) {
        int count = 0;
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) == wanted) {
                count++;
            }
        }
        return count;
    }
}
