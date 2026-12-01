package com.ebim.tms.intelligence.application.documents;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the model read, after {@link DocumentExtractionParser} cleaned it: only the catalogue's
 * fields, only non-blank values, each normalised to its kind.
 *
 * @param expectedDocument the model's own answer to "is this the document you were asked to read"
 * @param fields by name, in the catalogue's order; a field absent here was not legible or not there
 * @param unreadable names of fields the model wrote something for that could not be normalised
 *     (kept in {@code fields} as written, with a capped confidence)
 * @param notes the model's remarks for the reviewer, in Spanish
 */
public record ExtractedDocument(
        ReadableDocumentType type,
        boolean expectedDocument,
        Map<String, Field> fields,
        List<Line> lines,
        Set<String> unreadable,
        List<String> notes) {

    public ExtractedDocument {
        fields = Map.copyOf(fields);
        lines = List.copyOf(lines);
        unreadable = Set.copyOf(unreadable);
        notes = List.copyOf(notes);
    }

    /** @param confidence 0..1, the model's certainty, capped when the value could not be normalised */
    public record Field(String value, double confidence) {
    }

    /** One invoice line as printed. Amounts are {@code null} when not legible. */
    public record Line(String description, String shipmentReference, BigDecimal quantity, BigDecimal unitAmount,
            BigDecimal lineAmount) {
    }

    public String text(String name) {
        Field field = fields.get(name);
        return field == null || unreadable.contains(name) ? null : field.value();
    }

    public BigDecimal amount(String name) {
        return DocumentValues.amount(text(name));
    }

    public LocalDate date(String name) {
        return DocumentValues.date(text(name));
    }

    /** {@code null} when the model did not say. */
    public Boolean bool(String name) {
        String value = text(name);
        return value == null ? null : Boolean.valueOf(value);
    }
}
