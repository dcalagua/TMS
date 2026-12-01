package com.ebim.tms.intelligence.application.smartimport;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a sample cell looks like once nothing personal is left in it (ADR-035 §5, smart importer
 * addendum). The model needs to tell a phone from a weight and a window from a date - the
 * <em>shape</em> - not to read anybody's name, number or street.
 *
 * <ul>
 *   <li>Emails keep their shape and top-level domain: {@code ana.perez@cliente.pe} ->
 *       {@code xxxxxxxxx@xxxxxxx.pe}.</li>
 *   <li>Phones and long digit runs (document numbers, tax ids) become nines:
 *       {@code +51 987 654 321} -> {@code +99 999 999 999}.</li>
 *   <li>Coordinates keep their whole degrees only: {@code -12.0464} -> {@code -12.9999}.</li>
 *   <li>Times, windows, dates and short numbers (a weight, minutes, a capacity) are kept: they are
 *       what the mapping is about and identify nobody.</li>
 *   <li>Any other text keeps its words' shape - capitals as {@code X}, small letters as {@code x},
 *       digits as {@code 9} - except a short vocabulary of street types, units and list words
 *       ("Av.", "Jr.", "kg", "Cliente", "Urgente") that say what a column is without saying who.</li>
 * </ul>
 */
public final class SampleMasker {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[\\d\\s().-]{7,}$");
    private static final Pattern SHORT_NUMBER = Pattern.compile("^[-+]?\\d{1,6}([.,]\\d{1,3})?$");
    private static final Pattern DECIMAL = Pattern.compile("^([-+]?\\d{1,3})[.,](\\d{3,})$");
    private static final Set<String> SAFE_WORDS = Set.of(
            // street types and address words
            "av", "avenida", "jr", "jiron", "calle", "ca", "psje", "pasaje", "pje", "mz", "lt", "lote", "urb",
            "km", "carretera", "ruta", "nro", "n", "no", "s", "sn", "esq", "esquina", "of", "dpto", "int", "piso",
            "block", "sector", "parque", "plaza", "camino", "pista", "prolongacion", "prol",
            // units
            "kg", "kgs", "ton", "tn", "t", "m3", "lts", "un", "und", "unid", "cj", "caja", "cajas", "bol",
            "pqt", "sac", "pal", "pallet", "pallets", "min", "h", "hrs", "seg", "am", "pm",
            // list words a column is recognised by
            "cliente", "tienda", "local", "almacen", "bodega", "cd", "planta", "sucursal", "hub", "origen",
            "destino", "disponible", "activo", "inactivo", "taller", "mantenimiento", "si", "normal", "alta",
            "baja", "media", "urgente", "dni", "rut", "ce", "ruc", "pasaporte", "camion", "furgon", "van",
            "tracto", "moto", "de", "del", "la", "el", "los", "las", "y", "a", "pe", "cl", "ec", "co", "bo");

    private SampleMasker() {
    }

    public static String mask(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.strip();
        if (text.length() > 60) {
            text = text.substring(0, 60);
        }
        if (EMAIL.matcher(text).matches()) {
            int at = text.indexOf('@');
            int dot = text.lastIndexOf('.');
            return "x".repeat(at) + "@" + "x".repeat(Math.max(1, dot - at - 1)) + text.substring(dot);
        }
        if (CellValues.time(text).isPresent() || CellValues.timeRange(text).isPresent()
                || CellValues.date(text).isPresent() && !text.matches("^\\d{5}$")) {
            return text;
        }
        java.util.regex.Matcher decimal = DECIMAL.matcher(text);
        if (decimal.matches()) {
            return decimal.group(1) + text.charAt(decimal.group(1).length()) + "9".repeat(decimal.group(2).length());
        }
        if (SHORT_NUMBER.matcher(text).matches()) {
            return text;
        }
        if (PHONE.matcher(text).matches() && text.replaceAll("\\D", "").length() >= 7) {
            return text.replaceAll("\\d", "9");
        }
        StringBuilder out = new StringBuilder(text.length());
        for (String token : text.split("(?<=\\s)|(?=\\s)")) {
            if (token.isBlank()) {
                out.append(token);
                continue;
            }
            String word = fold(token);
            out.append(SAFE_WORDS.contains(word) ? token : shape(token));
        }
        return out.toString();
    }

    private static String shape(String token) {
        StringBuilder out = new StringBuilder(token.length());
        for (int index = 0; index < token.length(); index++) {
            char ch = token.charAt(index);
            if (Character.isDigit(ch)) {
                out.append('9');
            } else if (Character.isLetter(ch)) {
                out.append(Character.isUpperCase(ch) ? 'X' : 'x');
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    private static String fold(String token) {
        String decomposed = Normalizer.normalize(token, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
