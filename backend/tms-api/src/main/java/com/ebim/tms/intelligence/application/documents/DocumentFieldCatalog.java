package com.ebim.tms.intelligence.application.documents;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The fields IA-2 asks the model for, per document type, with how each value is normalised once it
 * comes back. The list is closed: the response schema is built from it and a field the model adds
 * anyway is dropped by {@link DocumentExtractionParser}.
 */
public final class DocumentFieldCatalog {

    /** How a value is cleaned after the model wrote it. */
    public enum Kind {
        /** Free text, trimmed. */
        TEXT,
        /** A decimal amount; thousands separators and currency symbols removed. */
        AMOUNT,
        /** A percentage as a decimal number (18, not 0.18). */
        PERCENT,
        /** ISO 8601 date (yyyy-MM-dd); dd/MM/yyyy is accepted and converted. */
        DATE,
        /** ISO 4217 currency; S/ and US$ are converted. */
        CURRENCY,
        /** A taxpayer id: digits only. */
        TAX_ID,
        /** A vehicle plate: upper case, letters, digits and hyphens. */
        PLATE,
        /** Digits only (an SRI clave de acceso). */
        DIGITS,
        /** A document number: upper case, inner spaces removed. */
        DOCUMENT_NUMBER,
        /** {@code true} or {@code false}. */
        BOOLEAN,
        /** An ISO 3166-1 alpha-2 country code. */
        COUNTRY
    }

    /** One field: its kind and the instruction the model gets for it. */
    public record FieldSpec(String name, Kind kind, String instruction) {
    }

    private static final List<FieldSpec> INVOICE = List.of(
            new FieldSpec("issuerTaxId", Kind.TAX_ID, "Taxpayer id (RUC) of the issuer, the carrier who bills."),
            new FieldSpec("issuerName", Kind.TEXT, "Legal name of the issuer."),
            new FieldSpec("documentKind", Kind.TEXT,
                    "INVOICE, CREDIT_NOTE or DEBIT_NOTE (factura, nota de crédito, nota de débito)."),
            new FieldSpec("documentNumber", Kind.DOCUMENT_NUMBER,
                    "Series and number exactly as printed, e.g. F001-00012345 (Peru) or 001-001-000000123 (Ecuador)."),
            new FieldSpec("issueDate", Kind.DATE, "Issue date (fecha de emisión)."),
            new FieldSpec("currency", Kind.CURRENCY, "Currency of the amounts as an ISO 4217 code (S/ is PEN)."),
            new FieldSpec("subtotalAmount", Kind.AMOUNT, "Taxable amount before VAT (valor de venta / subtotal)."),
            new FieldSpec("taxLabel", Kind.TEXT, "Name of the VAT printed on the document: IGV, IVA..."),
            new FieldSpec("taxRate", Kind.PERCENT, "VAT rate as a percentage number, e.g. 18."),
            new FieldSpec("taxAmount", Kind.AMOUNT, "VAT amount."),
            new FieldSpec("totalAmount", Kind.AMOUNT, "Total amount of the document (importe total)."),
            new FieldSpec("detractionMentioned", Kind.BOOLEAN,
                    "true if the document mentions a detracción / SPOT (operación sujeta al SPOT), else false."),
            new FieldSpec("detractionRate", Kind.PERCENT, "Detracción percentage when printed."),
            new FieldSpec("detractionAmount", Kind.AMOUNT, "Detracción amount when printed."),
            new FieldSpec("retentionMentioned", Kind.BOOLEAN,
                    "true if the document mentions a retención (withholding), else false."),
            new FieldSpec("retentionAmount", Kind.AMOUNT, "Retención amount when printed."),
            new FieldSpec("referencedDocumentNumber", Kind.DOCUMENT_NUMBER,
                    "For a credit or debit note: the number of the invoice it corrects."));

    private static final List<FieldSpec> REMISSION_GUIDE = List.of(
            new FieldSpec("documentNumber", Kind.DOCUMENT_NUMBER,
                    "Series and number of the guide exactly as printed, e.g. T001-00000123 or 001-001-000000123."),
            new FieldSpec("fiscalCountry", Kind.COUNTRY, "Country of the tax authority: PE (SUNAT) or EC (SRI)."),
            new FieldSpec("fiscalDocumentCode", Kind.TEXT,
                    "Authority document code if printed: 09 GRE remitente, 31 GRE transportista, 06 SRI guía."),
            new FieldSpec("authorizationNumber", Kind.DIGITS,
                    "SRI clave de acceso / número de autorización (49 digits) when present."),
            new FieldSpec("issueDate", Kind.DATE, "Issue date."),
            new FieldSpec("issuerTaxId", Kind.TAX_ID, "RUC of the issuer of the guide."),
            new FieldSpec("issuerName", Kind.TEXT, "Name of the issuer."),
            new FieldSpec("transportStartDate", Kind.DATE, "Start date of the transport (fecha de inicio de traslado)."),
            new FieldSpec("transportEndDate", Kind.DATE, "End date of the transport when printed."),
            new FieldSpec("carrierTaxId", Kind.TAX_ID, "RUC of the carrier (transportista)."),
            new FieldSpec("carrierName", Kind.TEXT, "Name of the carrier (transportista)."),
            new FieldSpec("vehiclePlate", Kind.PLATE, "Vehicle plate (placa)."),
            new FieldSpec("originAddress", Kind.TEXT, "Origin address (punto de partida)."),
            new FieldSpec("destinationAddress", Kind.TEXT, "Destination address (punto de llegada)."),
            new FieldSpec("recipientName", Kind.TEXT, "Name of the recipient (destinatario)."),
            new FieldSpec("recipientTaxId", Kind.TAX_ID, "Taxpayer id of the recipient."),
            new FieldSpec("transferReason", Kind.TEXT, "Reason for the transfer (motivo de traslado)."));

    private static final List<FieldSpec> SIGNED_CARGO = List.of(
            new FieldSpec("documentNumber", Kind.DOCUMENT_NUMBER,
                    "Number of the document this copy belongs to, exactly as printed."),
            new FieldSpec("signed", Kind.BOOLEAN, "true if a handwritten signature of the receiver is visible."),
            new FieldSpec("stamped", Kind.BOOLEAN, "true if a company stamp (sello) of the receiver is visible."),
            new FieldSpec("receiverName", Kind.TEXT, "Name of the person who received, if written or stamped."),
            new FieldSpec("receivedDate", Kind.DATE, "Date of receipt written or stamped by the receiver."),
            new FieldSpec("receivedTime", Kind.TEXT, "Time of receipt (HH:mm) when written."),
            new FieldSpec("receiverRemarks", Kind.TEXT,
                    "Remarks written by the receiver (e.g. 'recibido con observaciones'), transcribed."));

    private DocumentFieldCatalog() {
    }

    public static List<FieldSpec> fields(ReadableDocumentType type) {
        return switch (type) {
            case INVOICE -> INVOICE;
            case REMISSION_GUIDE -> REMISSION_GUIDE;
            case SIGNED_CARGO -> SIGNED_CARGO;
        };
    }

    /** The specs by name, in their declared order. */
    public static Map<String, FieldSpec> byName(ReadableDocumentType type) {
        Map<String, FieldSpec> map = new LinkedHashMap<>();
        fields(type).forEach(spec -> map.put(spec.name(), spec));
        return map;
    }

    /** Whether the type has invoice lines. */
    public static boolean hasLines(ReadableDocumentType type) {
        return type == ReadableDocumentType.INVOICE;
    }
}
