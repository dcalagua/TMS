package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.documents.DocumentExtractionView.Warning;
import com.ebim.tms.intelligence.application.documents.DocumentExtractionView.WarningCode;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiContent;
import com.ebim.tms.intelligence.domain.AiEffort;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * IA-2: reads a photo or PDF of a logistics document into fields for a person to confirm.
 *
 * <h2>What the model gets, and what it does not</h2>
 * The document and the instruction - nothing else. No trip, carrier, expected amount or other
 * tenant data goes into the prompt (ADR-035 §5). The document's own content does reach the provider:
 * that is the feature, and the ADR-035 addendum says so.
 *
 * <h2>Who decides</h2>
 * The model transcribes; {@link DocumentCrossChecks} compares, in Java. The answer is a proposal:
 * <b>this service writes nothing</b> - no invoice, no document, no confirmation. The form it pre-fills
 * saves through its own endpoint, under the person's own permissions, when the person presses save.
 *
 * <h2>Who may</h2>
 * {@code intelligence.copilot:read} (on the endpoint) plus the permission of the screen the reading
 * serves: {@code settlement.invoice:manage} for an invoice (it pre-fills «Registrar factura»),
 * {@code orders.order:read} for a remission guide, {@code planning.document_delivery:read} for a cargo.
 * Office users only: a carrier-portal membership is refused.
 */
@Service
public class DocumentReader {

    /** Below this the screen marks the value for a second look. */
    static final double LOW_CONFIDENCE = 0.6;
    /** Reading a dense page needs more than narration's low effort, and adaptive thinking counts here. */
    static final int MAX_OUTPUT_TOKENS = 8000;

    private final AiAssistant assistant;
    private final DocumentFactCollector collector;
    private final DocumentExtractionParser parser;
    private final Clock clock;

    public DocumentReader(AiAssistant assistant, DocumentFactCollector collector, ObjectMapper objectMapper,
            Clock clock) {
        this.assistant = assistant;
        this.collector = collector;
        this.parser = new DocumentExtractionParser(objectMapper);
        this.clock = clock;
    }

    public DocumentExtractionView read(CompanyScope scope, ReadableDocumentType type, byte[] data, String filename,
            DocumentContext context) {
        authorize(scope, type);
        // The file and the context are checked before any token is spent: a bad upload is a 400 and a
        // foreign trip a 404, whether AI is on or not.
        DocumentFile file = DocumentFile.of(data, filename);
        DocumentFacts facts = collector.collect(scope, type, context == null ? DocumentContext.none() : context);

        AiAvailability availability = assistant.availability(scope, AiFeatures.DOCUMENT_READER);
        if (availability != AiAvailability.ENABLED) {
            return empty(type, AiNarrationStatus.of(availability));
        }
        AiRequest request = new AiRequest(AiFeatures.DOCUMENT_READER, DocumentExtractionPrompt.SYSTEM_PROMPT,
                List.of(file.content(), AiContent.text(DocumentExtractionPrompt.instruction(type))),
                DocumentExtractionPrompt.schema(type), AiEffort.MEDIUM, MAX_OUTPUT_TOKENS, file.situation(type));
        // AiBudgetExhaustedException propagates: 429, as for the discrepancy explainer.
        AiResult result = assistant.complete(scope, request);
        if (!result.isOk()) {
            return empty(type, AiNarrationStatus.of(result));
        }
        Optional<ExtractedDocument> parsed = parser.parse(type, result.text());
        if (parsed.isEmpty()) {
            return empty(type, AiNarrationStatus.FAILED);
        }
        ExtractedDocument document = parsed.get();
        DocumentFacts enriched = collector.enrich(scope, facts, document);
        List<CrossCheck> checks = document.expectedDocument() ? DocumentCrossChecks.run(document, enriched) : List.of();
        return view(document, enriched, checks, result);
    }

    static void authorize(CompanyScope scope, ReadableDocumentType type) {
        if (scope.isCarrierScoped()) {
            throw new AccessDeniedException("Document reading is an office feature.");
        }
        Permission needed = switch (type) {
            case INVOICE -> Permission.SETTLEMENT_INVOICE_MANAGE;
            case REMISSION_GUIDE -> Permission.ORDERS_ORDER_READ;
            case SIGNED_CARGO -> Permission.PLANNING_DOCUMENT_DELIVERY_READ;
        };
        if (!scope.has(Permission.INTELLIGENCE_COPILOT_READ) || !scope.has(needed)) {
            throw new AccessDeniedException("Reading a " + type + " requires " + needed.code() + ".");
        }
    }

    private DocumentExtractionView view(ExtractedDocument document, DocumentFacts facts, List<CrossCheck> checks,
            AiResult result) {
        Map<String, DocumentExtractionView.FieldView> fields = new LinkedHashMap<>();
        List<DocumentExtractionView.Warning> warnings = new ArrayList<>();
        if (!document.expectedDocument()) {
            warnings.add(new Warning(WarningCode.NOT_EXPECTED_DOCUMENT, null));
        }
        for (DocumentFieldCatalog.FieldSpec spec : DocumentFieldCatalog.fields(document.type())) {
            ExtractedDocument.Field field = document.fields().get(spec.name());
            if (field == null) {
                continue;
            }
            fields.put(spec.name(), new DocumentExtractionView.FieldView(field.value(), round(field.confidence())));
            if (document.unreadable().contains(spec.name())) {
                warnings.add(new Warning(WarningCode.UNREADABLE_VALUE, spec.name()));
            } else if (field.confidence() < LOW_CONFIDENCE) {
                warnings.add(new Warning(WarningCode.LOW_CONFIDENCE, spec.name()));
            }
        }
        List<DocumentExtractionView.LineView> lines = document.lines().stream().map(line -> {
            DocumentFacts.Trip trip = line.shipmentReference() == null ? null
                    : facts.tripsByShipment().get(DocumentCrossChecks.shipmentKey(line.shipmentReference()));
            return new DocumentExtractionView.LineView(line.description(), line.shipmentReference(),
                    trip == null ? null : trip.id(), trip == null ? null : trip.shipmentNumber(), line.quantity(),
                    line.unitAmount(), line.lineAmount());
        }).toList();

        UUID carrierId = null;
        String carrierName = null;
        if (facts.issuerCarriers() != null && !facts.issuerCarriers().isEmpty()) {
            carrierId = facts.issuerCarriers().get(0).id();
            carrierName = facts.issuerCarriers().get(0).name();
        }
        return new DocumentExtractionView(document.type(), AiNarrationStatus.GENERATED, result.model(),
                result.cached(), fields, lines, warnings, checks, document.notes(), carrierId, carrierName,
                OffsetDateTime.now(clock));
    }

    private DocumentExtractionView empty(ReadableDocumentType type, AiNarrationStatus status) {
        return new DocumentExtractionView(type, status, null, false, Map.of(), List.of(), List.of(), List.of(),
                List.of(), null, null, OffsetDateTime.now(clock));
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
