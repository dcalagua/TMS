package com.ebim.tms.intelligence.application.smartimport;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Spanish words for the closed lists a file may hold: "Cliente" is {@code CUSTOMER}, "Taller" is
 * {@code IN_MAINTENANCE}, "Urgente" is {@code URGENT}. The value itself ("CUSTOMER") always works.
 */
final class EnumSynonyms {

    private static final Map<String, Map<String, String>> WORDS = Map.of(
            "type", Map.ofEntries(
                    Map.entry("cliente", "CUSTOMER"), Map.entry("tienda", "STORE"), Map.entry("local", "STORE"),
                    Map.entry("almacen", "WAREHOUSE"), Map.entry("bodega", "WAREHOUSE"),
                    Map.entry("deposito", "WAREHOUSE"), Map.entry("cd", "DISTRIBUTION_CENTER"),
                    Map.entry("centrodedistribucion", "DISTRIBUTION_CENTER"),
                    Map.entry("centrodistribucion", "DISTRIBUTION_CENTER"), Map.entry("planta", "PLANT"),
                    Map.entry("fabrica", "PLANT"), Map.entry("hub", "HUB"), Map.entry("sucursal", "BRANCH"),
                    Map.entry("puntodeentrega", "DELIVERY_POINT"), Map.entry("puntoentrega", "DELIVERY_POINT"),
                    Map.entry("otro", "OTHER")),
            "roles", Map.of("origen", "ORIGIN", "destino", "DESTINATION", "entrega", "DESTINATION",
                    "recojo", "ORIGIN", "retiro", "ORIGIN"),
            "availabilityStatus", Map.of("disponible", "AVAILABLE", "activo", "AVAILABLE", "si", "AVAILABLE",
                    "mantenimiento", "IN_MAINTENANCE", "enmantenimiento", "IN_MAINTENANCE", "taller", "IN_MAINTENANCE",
                    "fueradeservicio", "OUT_OF_SERVICE", "fueraservicio", "OUT_OF_SERVICE",
                    "inactivo", "OUT_OF_SERVICE", "baja", "OUT_OF_SERVICE"),
            "priority", Map.of("baja", "LOW", "normal", "NORMAL", "media", "NORMAL", "alta", "HIGH",
                    "urgente", "URGENT"));

    private EnumSynonyms() {
    }

    /** One value of {@code field}'s list, or empty when {@code raw} names none of them. */
    static Optional<String> one(TargetField field, String raw) {
        if (CellValues.isBlank(raw)) {
            return Optional.empty();
        }
        String upper = raw.strip().toUpperCase(Locale.ROOT).replace(' ', '_');
        if (field.allowedValues().contains(upper)) {
            return Optional.of(upper);
        }
        String key = CellValues.headerKey(raw);
        String word = WORDS.getOrDefault(field.key(), Map.of()).get(key);
        return word != null && field.allowedValues().contains(word) ? Optional.of(word) : Optional.empty();
    }

    /** Several values ("Origen, Destino", "ambos"), or empty when any part names none. */
    static Optional<List<String>> many(TargetField field, String raw) {
        if (CellValues.isBlank(raw)) {
            return Optional.empty();
        }
        String key = CellValues.headerKey(raw);
        if ("ambos".equals(key) || "both".equals(key) || "origenydestino".equals(key)) {
            return Optional.of(List.copyOf(field.allowedValues()));
        }
        Set<String> values = new LinkedHashSet<>();
        for (String part : raw.split("[,;/|]|\\by\\b")) {
            if (part.isBlank()) {
                continue;
            }
            Optional<String> value = one(field, part);
            if (value.isEmpty()) {
                return Optional.empty();
            }
            values.add(value.get());
        }
        return values.isEmpty() ? Optional.empty() : Optional.of(List.copyOf(values));
    }
}
