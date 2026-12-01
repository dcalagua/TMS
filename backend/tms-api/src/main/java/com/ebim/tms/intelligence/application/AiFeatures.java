package com.ebim.tms.intelligence.application;

import java.util.regex.Pattern;

/**
 * Metering codes of the AI features, as written to {@code tms.ai_usage.feature}. A code, not an
 * enum: a feature added later appends a constant here and needs no migration
 * ({@code ck_ai_usage_feature} only checks the shape).
 */
public final class AiFeatures {

    /** IA-1: the control tower's shift briefing. */
    public static final String CONTROL_TOWER_BRIEFING = "CONTROL_TOWER_BRIEFING";

    /** IA-3: why a carrier invoice differs from what TMS expected. */
    public static final String SETTLEMENT_DISCREPANCY_EXPLANATION = "SETTLEMENT_DISCREPANCY_EXPLANATION";

    /** IA-2: reading a photo or PDF of a logistics document into fields a person confirms. */
    public static final String DOCUMENT_READER = "DOCUMENT_READER";

    /** IA-5: splitting a free-text Peruvian/Ecuadorian address into parts the geocoder understands. */
    public static final String ADDRESS_NORMALIZER = "ADDRESS_NORMALIZER";

    /** «Pregúntale al TMS»: read-only questions answered with tools (ADR-035 addendum). One ledger row per turn. */
    public static final String ASK_TMS = "ASK_TMS";

    /** IA-4: order drafts read from a pasted email, chat message or messy spreadsheet. */
    public static final String ORDER_INTAKE = "ORDER_INTAKE";

    /** IA-6: a driver's spoken or typed problem, classified into the portal's own catalogue. */
    public static final String DRIVER_INCIDENT_ASSIST = "DRIVER_INCIDENT_ASSIST";

    /**
     * «Importación inteligente»: which column of a migrated spreadsheet feeds which master field. The
     * model sees column labels and masked samples only (ADR-035 addendum, smart importer).
     */
    public static final String SMART_IMPORT_MAPPING = "SMART_IMPORT_MAPPING";

    /**
     * ADR-030: «Optimizar paradas» on the route master. The call is made by the ADR-030 provider, not
     * through {@link AiAssistPort}; {@code MeteredStopSequenceAdvisor} gates and meters it here.
     */
    public static final String ROUTE_STOP_SEQUENCE = "ROUTE_STOP_SEQUENCE";

    /**
     * Every model feature, in the order «Centro de IA» lists them. The per-feature kill switches
     * ({@link AiFeatureSwitches}) are keyed by these codes.
     */
    public static final java.util.List<String> ALL = java.util.List.of(CONTROL_TOWER_BRIEFING, ASK_TMS,
            SETTLEMENT_DISCREPANCY_EXPLANATION, DOCUMENT_READER, ORDER_INTAKE, ADDRESS_NORMALIZER,
            ROUTE_STOP_SEQUENCE, DRIVER_INCIDENT_ASSIST, SMART_IMPORT_MAPPING);

    /** Same shape as {@code ck_ai_usage_feature} (V77). */
    private static final Pattern SHAPE = Pattern.compile("^[A-Z][A-Z0-9_]{1,63}$");

    private AiFeatures() {
    }

    public static boolean isValid(String feature) {
        return feature != null && SHAPE.matcher(feature).matches();
    }
}
