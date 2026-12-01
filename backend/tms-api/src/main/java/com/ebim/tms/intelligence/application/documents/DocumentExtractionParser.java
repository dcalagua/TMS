package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.intelligence.application.AiTextGuard;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the model's JSON into an {@link ExtractedDocument}. Defensive by construction: the schema
 * already constrains the answer, and this still drops any field outside the catalogue, clamps every
 * confidence into 0..1, normalises every value to its kind, and refuses an answer it cannot read
 * ({@link Optional#empty()}) rather than half-trusting it.
 */
public final class DocumentExtractionParser {

    /** A value written but not normalisable is shown, and flagged, at no more than this confidence. */
    static final double UNREADABLE_CONFIDENCE_CAP = 0.3;
    static final int MAX_LINES = 50;
    static final int MAX_NOTES = 3;
    static final int MAX_TEXT = 300;

    private final ObjectMapper objectMapper;

    public DocumentExtractionParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Optional<ExtractedDocument> parse(ReadableDocumentType type, String json) {
        Map<?, ?> root;
        try {
            root = objectMapper.readValue(json, Map.class);
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
        if (root == null || !(root.get("fields") instanceof Map<?, ?> rawFields)) {
            return Optional.empty();
        }
        boolean expected = !Boolean.FALSE.equals(root.get("isExpectedDocument"));

        Map<String, ExtractedDocument.Field> fields = new LinkedHashMap<>();
        Set<String> unreadable = new LinkedHashSet<>();
        for (DocumentFieldCatalog.FieldSpec spec : DocumentFieldCatalog.fields(type)) {
            if (!(rawFields.get(spec.name()) instanceof Map<?, ?> rawField)) {
                continue;
            }
            String written = rawField.get("value") == null ? null : clip(String.valueOf(rawField.get("value")));
            if (written == null || written.isBlank()) {
                continue;
            }
            double confidence = confidence(rawField.get("confidence"));
            String normalized = DocumentValues.normalize(spec.kind(), written);
            if (normalized == null) {
                unreadable.add(spec.name());
                fields.put(spec.name(), new ExtractedDocument.Field(written.strip(),
                        Math.min(confidence, UNREADABLE_CONFIDENCE_CAP)));
            } else {
                fields.put(spec.name(), new ExtractedDocument.Field(normalized, confidence));
            }
        }

        List<ExtractedDocument.Line> lines = new ArrayList<>();
        if (DocumentFieldCatalog.hasLines(type) && root.get("lines") instanceof List<?> rawLines) {
            for (Object item : rawLines) {
                if (lines.size() >= MAX_LINES) {
                    break;
                }
                if (!(item instanceof Map<?, ?> line)) {
                    continue;
                }
                String description = text(line.get("description"));
                ExtractedDocument.Line parsed = new ExtractedDocument.Line(description,
                        DocumentValues.normalize(DocumentFieldCatalog.Kind.DOCUMENT_NUMBER,
                                text(line.get("shipmentReference"))),
                        DocumentValues.amount(text(line.get("quantity"))),
                        DocumentValues.amount(text(line.get("unitAmount"))),
                        DocumentValues.amount(text(line.get("lineAmount"))));
                if (description != null || parsed.lineAmount() != null) {
                    lines.add(parsed);
                }
            }
        }

        List<String> notes = new ArrayList<>();
        if (root.get("notes") instanceof List<?> rawNotes) {
            for (Object note : rawNotes) {
                String text = text(note) == null ? null : AiTextGuard.clean(text(note), MAX_TEXT);
                if (text != null && !text.isBlank() && notes.size() < MAX_NOTES) {
                    notes.add(text);
                }
            }
        }
        return Optional.of(new ExtractedDocument(type, expected, expected ? fields : Map.of(),
                expected ? lines : List.of(), expected ? unreadable : Set.of(), notes));
    }

    private static double confidence(Object raw) {
        double value;
        if (raw instanceof Number number) {
            value = number.doubleValue();
        } else {
            try {
                value = raw == null ? 0 : Double.parseDouble(String.valueOf(raw));
            } catch (NumberFormatException unreadable) {
                value = 0;
            }
        }
        if (Double.isNaN(value)) {
            return 0;
        }
        // A percentage written as one (95) is read as 0.95; a slight overshoot (1.2) is clamped below.
        if (value > 1.5 && value <= 100) {
            value = value / 100;
        }
        return Math.max(0, Math.min(1, value));
    }

    private static String text(Object raw) {
        if (raw == null) {
            return null;
        }
        String value = clip(String.valueOf(raw)).strip();
        return value.isEmpty() ? null : value;
    }

    private static String clip(String value) {
        return value.length() > MAX_TEXT ? value.substring(0, MAX_TEXT) : value;
    }
}
