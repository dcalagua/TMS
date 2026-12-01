package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.intelligence.application.AiNarrationStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * IA-2's answer: values for a person to confirm, never saved by this endpoint.
 *
 * @param fields what was read, by catalogue name, each with the model's confidence (0..1)
 * @param lines invoice lines, with the trip TMS found for each shipment reference
 * @param warnings deterministic remarks about the reading itself (low confidence, unreadable value,
 *     not the expected document)
 * @param crossChecks deterministic comparisons with the country's rules and TMS's data
 * @param notes the model's own remarks for the reviewer (model text: shown as such)
 * @param suggestedCarrierId the carrier whose tax id is the issuer's, for the invoice form
 */
public record DocumentExtractionView(
        ReadableDocumentType documentType,
        AiNarrationStatus aiStatus,
        String aiModel,
        boolean aiCached,
        Map<String, FieldView> fields,
        List<LineView> lines,
        List<Warning> warnings,
        List<CrossCheck> crossChecks,
        List<String> notes,
        UUID suggestedCarrierId,
        String suggestedCarrierName,
        OffsetDateTime generatedAt) {

    public record FieldView(String value, double confidence) {
    }

    public record LineView(String description, String shipmentReference, UUID tripId, String shipmentNumber,
            BigDecimal quantity, BigDecimal unitAmount, BigDecimal lineAmount) {
    }

    /**
     * @param code {@code LOW_CONFIDENCE}, {@code UNREADABLE_VALUE} or {@code NOT_EXPECTED_DOCUMENT}
     * @param field the field it is about, or {@code null} for the whole document
     */
    public record Warning(String code, String field) {
    }
}
