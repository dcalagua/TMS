package com.ebim.tms.shared.reference;

/**
 * What a received logistics document is (ADR-015, ADR-028; {@code ck_logistics_document_type}). TMS records
 * them and issues none.
 */
public enum LogisticsDocumentType {
    INVOICE,
    DELIVERY_NOTE,
    /** A remission guide of any country. */
    REMISSION_GUIDE,
    /** SUNAT's sender guide (09): Peru's alias of a remission guide. */
    GRE_REMITENTE,
    /** SUNAT's carrier guide (31): Peru's alias of a remission guide. */
    GRE_TRANSPORTISTA,
    OTHER
}
