package com.ebim.tms.intelligence.application.documents;

/**
 * The documents IA-2 can read (ADR-035 addendum). Each one has its own field list
 * ({@link DocumentFieldCatalog}), its own permission next to {@code intelligence.copilot:read}, and
 * its own deterministic cross-checks ({@link DocumentCrossChecks}).
 */
public enum ReadableDocumentType {
    /** A carrier's invoice (or note), to pre-fill «Registrar factura» in Settlement. */
    INVOICE,
    /** A remission guide (guía de remisión / GRE / SRI guía), checked against the trip and the ERP's copy. */
    REMISSION_GUIDE,
    /** The «cargo»: the signed and stamped copy a document comes back with. */
    SIGNED_CARGO
}
