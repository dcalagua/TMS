package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.fleet.application.FleetDocumentFilter;
import com.ebim.tms.fleet.application.FleetDocumentService;
import com.ebim.tms.fleet.application.FleetDocumentView;
import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.reference.FleetDocumentSubject;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * "¿Qué documentos de flota vencen esta semana?" - the active fleet documents
 * ({@link FleetDocumentService}, the documents screen) in their default order, soonest expiry first,
 * kept when they expire within the asked number of days (and, optionally, when already expired).
 * Subjects are named by their code - vehicle or driver code - never by a person's name.
 */
@Component
public class FleetDocumentExpiriesTool implements AskTool {

    static final int MAX_ROWS = 25;
    /** One page of the screen's own read, soonest expiry first: the documents that matter come first. */
    static final int SCAN = 200;
    static final List<String> SUBJECTS = List.of("VEHICLE", "DRIVER");

    private final FleetDocumentService documentService;

    public FleetDocumentExpiriesTool(FleetDocumentService documentService) {
        this.documentService = documentService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("withinDays", AskArgs.integerProperty("Keep documents expiring from today up to this many days "
                + "ahead, 0 to 92. Default 7 (this week)."));
        properties.put("includeExpired", AskArgs.booleanProperty("Also list documents already expired. Default true."));
        properties.put("subjectType", AskArgs.enumProperty("Only vehicle or only driver documents. Default both.",
                SUBJECTS));
        return new AiToolDefinition("fleet_document_expiries",
                "Fleet compliance documents (vehicle registration, inspection, insurance, permits; driver medical "
                        + "certificate, courses) that are expired or expire within N days: subject code, document type, "
                        + "expiry date, days left, mandatory or not. Call this for questions about expiring or expired "
                        + "fleet documents, vehicle or driver compliance.",
                AskArgs.object(properties, List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.FLEET_DOCUMENT_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        AskArgs args = new AskArgs(input);
        int withinDays = args.integer("withinDays", 0, AskArgs.MAX_RANGE_DAYS, 7);
        boolean includeExpired = args.bool("includeExpired", true);
        String subject = args.choice("subjectType", SUBJECTS, null);

        List<FleetDocumentView> scanned = documentService.list(scope,
                new FleetDocumentFilter(subject == null ? null : FleetDocumentSubject.valueOf(subject), null, null, null,
                        null, true),
                new PageQuery(0, SCAN, null)).content();
        List<FleetDocumentView> matching = scanned.stream()
                .filter(document -> document.daysToExpiry() != null)
                .filter(document -> document.daysToExpiry() <= withinDays
                        && (includeExpired || document.daysToExpiry() >= 0))
                .toList();
        long expired = matching.stream().filter(document -> document.daysToExpiry() < 0).count();

        LocalDate today = scope.today();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("today", today.toString());
        data.put("withinDays", withinDays);
        data.put("expiredCount", expired);
        data.put("expiringCount", matching.size() - expired);
        data.put("documents", matching.stream().limit(MAX_ROWS).map(document -> {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("subjectType", document.subjectType() == null ? null : document.subjectType().name());
            view.put("subjectCode", document.subjectCode());
            view.put("documentType", document.documentType() == null ? null : document.documentType().name());
            view.put("expiresOn", document.expiresOn() == null ? null : document.expiresOn().toString());
            view.put("daysToExpiry", document.daysToExpiry());
            view.put("mandatory", document.mandatory());
            return view;
        }).toList());
        return new AskToolOutput(data, (int) Math.min(MAX_ROWS, matching.size()),
                List.of(new AskView.Link("Documentos de flota", "/fleet/documents")));
    }
}
