package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.intelligence.application.documents.CrossCheck.Status;
import com.ebim.tms.orders.domain.LogisticsDocumentShape;
import com.ebim.tms.shared.tax.EcuadorRuc;
import com.ebim.tms.shared.tax.PeruRuc;
import com.ebim.tms.shared.tax.TaxIdRule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * IA-2's deterministic half: the read values against the country's rules and against what TMS has.
 * <b>Pure Java, no model</b> - the model only transcribed; whether the RUC's check digit holds, the
 * plate is the trip's, or the clave de acceso belongs to this guide is decided here, the same way
 * every time, and is testable without a network.
 *
 * <p>Rules reused, not re-invented: the taxpayer-id checks are {@code shared.tax} ({@link PeruRuc},
 * {@link EcuadorRuc}, {@link TaxIdRule}), the guide's shape rules are {@link LogisticsDocumentShape}
 * (ADR-028), the invoice number format and VAT rates are the company's resolved regime (ADR-027).
 */
public final class DocumentCrossChecks {

    private static final BigDecimal DEFAULT_TOLERANCE = new BigDecimal("0.01");
    private static final BigDecimal RATE_TOLERANCE = new BigDecimal("0.01");
    private static final Pattern PE_SERIES_NUMBER = Pattern.compile("^[A-Z0-9]{4}-\\d{1,8}$");
    private static final Pattern EC_NUMBER = Pattern.compile("^\\d{3}-\\d{3}-\\d{9}$");
    private static final String SRI_GUIDE_CODE = "06";

    private DocumentCrossChecks() {
    }

    public static List<CrossCheck> run(ExtractedDocument document, DocumentFacts facts) {
        List<CrossCheck> checks = new ArrayList<>();
        switch (document.type()) {
            case INVOICE -> invoice(document, facts, checks);
            case REMISSION_GUIDE -> guide(document, facts, checks);
            case SIGNED_CARGO -> cargo(document, facts, checks);
        }
        return checks;
    }

    // --- carrier invoice -------------------------------------------------------------------------

    private static void invoice(ExtractedDocument document, DocumentFacts facts, List<CrossCheck> checks) {
        DocumentFacts.Regime regime = facts.regime();
        String issuer = document.text("issuerTaxId");
        DocumentFacts.Carrier issuerCarrier = null;
        if (issuer != null) {
            taxIdCheck(checks, "issuerTaxId", issuer, regime == null ? null : regime.taxIdRule());
            if (facts.issuerCarriers() != null) {
                if (facts.issuerCarriers().isEmpty()) {
                    checks.add(CrossCheck.of("ISSUER_CARRIER", Status.NOT_FOUND, "issuerTaxId", issuer, null));
                } else {
                    issuerCarrier = facts.issuerCarriers().get(0);
                    checks.add(new CrossCheck("ISSUER_CARRIER", Status.MATCH, "issuerTaxId", issuer,
                            issuerCarrier.name(), issuerCarrier.id()));
                }
            }
            DocumentFacts.Carrier selected = facts.selectedCarrier();
            if (selected != null && selected.taxId() != null) {
                boolean same = digits(selected.taxId()).equals(issuer);
                checks.add(new CrossCheck("ISSUER_VS_SELECTED_CARRIER", same ? Status.MATCH : Status.MISMATCH,
                        "issuerTaxId", issuer, selected.taxId() + " · " + selected.name(), selected.id()));
            }
        }

        String number = document.text("documentNumber");
        if (number != null && regime != null && regime.documentNumberPattern() != null) {
            boolean valid = matches(regime.documentNumberPattern(), number);
            checks.add(CrossCheck.of("DOCUMENT_NUMBER_FORMAT", valid ? Status.MATCH : Status.INVALID,
                    "documentNumber", number, regime.documentNumberPlaceholder()));
        }

        BigDecimal subtotal = document.amount("subtotalAmount");
        BigDecimal tax = document.amount("taxAmount");
        BigDecimal total = document.amount("totalAmount");
        if (subtotal != null && tax != null && total != null) {
            BigDecimal tolerance = regime == null || regime.breakdownTolerance() == null
                    ? DEFAULT_TOLERANCE : regime.breakdownTolerance();
            BigDecimal sum = subtotal.add(tax);
            boolean adds = sum.subtract(total).abs().compareTo(tolerance) <= 0;
            checks.add(CrossCheck.of("BREAKDOWN_ADDS_UP", adds ? Status.MATCH : Status.MISMATCH, "totalAmount",
                    total.toPlainString(), sum.toPlainString()));
        }

        BigDecimal rate = document.amount("taxRate");
        if (rate == null && subtotal != null && tax != null && subtotal.signum() > 0) {
            rate = tax.multiply(BigDecimal.valueOf(100)).divide(subtotal, 2, RoundingMode.HALF_UP);
        }
        if (rate != null && regime != null && !regime.allowedVatRates().isEmpty()) {
            BigDecimal observed = rate;
            boolean allowed = regime.allowedVatRates().stream()
                    .anyMatch(candidate -> candidate.subtract(observed).abs().compareTo(RATE_TOLERANCE) <= 0);
            checks.add(CrossCheck.of("VAT_RATE_ALLOWED", allowed ? Status.MATCH : Status.INVALID, "taxRate",
                    observed.stripTrailingZeros().toPlainString(), regime.allowedVatRates().stream()
                            .map(value -> value.stripTrailingZeros().toPlainString()).toList().toString()));
        }

        if (Boolean.TRUE.equals(document.bool("detractionMentioned"))) {
            String detail = joinNonNull(document.text("detractionRate") == null ? null
                    : document.text("detractionRate") + " %", document.text("detractionAmount"));
            checks.add(CrossCheck.of("DETRACTION_MENTIONED", Status.INFO, "detractionMentioned", detail, null));
        }
        if (Boolean.TRUE.equals(document.bool("retentionMentioned"))) {
            checks.add(CrossCheck.of("RETENTION_MENTIONED", Status.INFO, "retentionMentioned",
                    document.text("retentionAmount"), null));
        }

        UUID billingCarrier = issuerCarrier != null ? issuerCarrier.id()
                : facts.selectedCarrier() == null ? null : facts.selectedCarrier().id();
        BigDecimal linesSum = BigDecimal.ZERO;
        boolean everyLineHasAmount = !document.lines().isEmpty();
        for (int index = 0; index < document.lines().size(); index++) {
            ExtractedDocument.Line line = document.lines().get(index);
            if (line.lineAmount() == null) {
                everyLineHasAmount = false;
            } else {
                linesSum = linesSum.add(line.lineAmount());
            }
            String reference = line.shipmentReference();
            if (reference == null) {
                continue;
            }
            String field = "lines[" + index + "]";
            DocumentFacts.Trip trip = facts.tripsByShipment().get(shipmentKey(reference));
            if (trip == null) {
                checks.add(CrossCheck.of("SHIPMENT_FOUND", Status.NOT_FOUND, field, reference, null));
                continue;
            }
            checks.add(new CrossCheck("SHIPMENT_FOUND", Status.MATCH, field, reference, trip.shipmentNumber(),
                    trip.id()));
            if (billingCarrier != null && trip.carrierId() != null && !billingCarrier.equals(trip.carrierId())) {
                checks.add(new CrossCheck("SHIPMENT_CARRIER", Status.MISMATCH, field, reference, trip.carrierName(),
                        trip.id()));
            }
        }
        if (everyLineHasAmount && subtotal != null
                && linesSum.subtract(subtotal).abs().compareTo(DEFAULT_TOLERANCE) > 0) {
            checks.add(CrossCheck.of("LINES_SUM", Status.INFO, "subtotalAmount", subtotal.toPlainString(),
                    linesSum.toPlainString()));
        }
    }

    // --- remission guide ------------------------------------------------------------------------

    private static void guide(ExtractedDocument document, DocumentFacts facts, List<CrossCheck> checks) {
        String number = document.text("documentNumber");
        String key = document.text("authorizationNumber");
        String issuer = document.text("issuerTaxId");
        String country = guideCountry(document);

        if (issuer != null) {
            taxIdCheck(checks, "issuerTaxId", issuer, null);
        }
        String carrierTaxId = document.text("carrierTaxId");
        if (carrierTaxId != null) {
            taxIdCheck(checks, "carrierTaxId", carrierTaxId, null);
        }

        if (number != null) {
            if ("EC".equals(country)) {
                checks.add(CrossCheck.of("DOCUMENT_NUMBER_FORMAT",
                        EC_NUMBER.matcher(number).matches() ? Status.MATCH : Status.INVALID, "documentNumber", number,
                        "001-001-000000123"));
            } else if ("PE".equals(country)) {
                checks.add(CrossCheck.of("DOCUMENT_NUMBER_FORMAT",
                        PE_SERIES_NUMBER.matcher(number).matches() ? Status.MATCH : Status.INVALID, "documentNumber",
                        number, "T001-00000123"));
            }
        }

        // ADR-028's own shape rules, as the inbound API applies them - reported once each.
        String code = document.text("fiscalDocumentCode");
        LogisticsDocumentShape.Subject subject = new LogisticsDocumentShape.Subject("REMISSION_GUIDE",
                number == null ? "" : number, "EC".equals(country) ? issuer : null, country,
                code == null || code.isBlank() ? null : code.trim(), key, document.date("transportStartDate"),
                document.date("transportEndDate"));
        for (String violation : LogisticsDocumentShape.violations(subject)) {
            if (violation.startsWith("documentNumber")) {
                continue; // already reported as DOCUMENT_NUMBER_FORMAT, with an example
            }
            String field = violation.startsWith("authorizationNumber") ? "authorizationNumber"
                    : violation.startsWith("issuerTaxId") ? "issuerTaxId"
                    : violation.startsWith("transportEndDate") ? "transportEndDate"
                    : violation.startsWith("fiscalDocumentCode") ? "fiscalDocumentCode" : "documentNumber";
            checks.add(CrossCheck.of("SHAPE_RULE", Status.INVALID, field, document.text(field), violation));
        }

        if (key != null) {
            accessKey(document, key, number, issuer, checks);
        }

        DocumentFacts.Trip trip = facts.trip();
        if (trip != null) {
            String plate = document.text("vehiclePlate");
            if (plate != null && trip.plate() != null) {
                checks.add(new CrossCheck("PLATE_VS_TRIP", DocumentValues.samePlate(plate, trip.plate())
                        ? Status.MATCH : Status.MISMATCH, "vehiclePlate", plate, trip.plate(), trip.id()));
            }
            if (carrierTaxId != null && trip.carrierTaxId() != null) {
                checks.add(new CrossCheck("CARRIER_VS_TRIP", carrierTaxId.equals(digits(trip.carrierTaxId()))
                        ? Status.MATCH : Status.MISMATCH, "carrierTaxId", carrierTaxId,
                        trip.carrierTaxId() + " · " + trip.carrierName(), trip.carrierId()));
            } else if (document.text("carrierName") != null && trip.carrierName() != null) {
                checks.add(new CrossCheck("CARRIER_VS_TRIP", sameName(document.text("carrierName"), trip.carrierName())
                        ? Status.MATCH : Status.MISMATCH, "carrierName", document.text("carrierName"),
                        trip.carrierName(), trip.carrierId()));
            }
        }

        if (facts.registeredDocuments() != null && number != null) {
            Optional<DocumentFacts.RegisteredDocument> registered = facts.registeredDocuments().stream()
                    .filter(candidate -> DocumentValues.sameDocumentNumber(candidate.documentNumber(), number))
                    .findFirst();
            if (registered.isEmpty()) {
                checks.add(CrossCheck.of("REGISTERED_DOCUMENT", Status.NOT_FOUND, "documentNumber", number,
                        String.valueOf(facts.registeredDocuments().size())));
            } else {
                DocumentFacts.RegisteredDocument copy = registered.get();
                checks.add(new CrossCheck("REGISTERED_DOCUMENT", Status.MATCH, "documentNumber", number,
                        copy.documentNumber(), copy.id()));
                compare(checks, "REGISTERED_ACCESS_KEY", "authorizationNumber", key, copy.authorizationNumber(),
                        copy.id(), Objects::equals);
                compare(checks, "REGISTERED_PLATE", "vehiclePlate", document.text("vehiclePlate"),
                        copy.vehiclePlate(), copy.id(), DocumentValues::samePlate);
                compare(checks, "REGISTERED_CARRIER", "carrierTaxId", carrierTaxId, copy.carrierTaxId(), copy.id(),
                        (left, right) -> left.equals(digits(right)));
                compare(checks, "REGISTERED_ISSUER", "issuerTaxId", issuer, copy.issuerTaxId(), copy.id(),
                        (left, right) -> left.equals(digits(right)));
                compare(checks, "REGISTERED_ISSUE_DATE", "issueDate", document.text("issueDate"),
                        copy.issueDate() == null ? null : copy.issueDate().toString(), copy.id(), Objects::equals);
                compare(checks, "REGISTERED_TRANSPORT_START", "transportStartDate",
                        document.text("transportStartDate"),
                        copy.transportStartDate() == null ? null : copy.transportStartDate().toString(), copy.id(),
                        Objects::equals);
            }
        }
    }

    private static void accessKey(ExtractedDocument document, String key, String number, String issuer,
            List<CrossCheck> checks) {
        Optional<SriAccessKey> parsed = SriAccessKey.parse(key);
        if (parsed.isEmpty()) {
            return; // its length is already a SHAPE_RULE of ADR-028
        }
        SriAccessKey access = parsed.get();
        checks.add(CrossCheck.of("ACCESS_KEY_CHECK_DIGIT", access.checkDigitValid() ? Status.MATCH : Status.INVALID,
                "authorizationNumber", key, null));
        checks.add(CrossCheck.of("ACCESS_KEY_DOCUMENT_CODE",
                SRI_GUIDE_CODE.equals(access.documentCode()) ? Status.MATCH : Status.MISMATCH, "authorizationNumber",
                access.documentCode(), SRI_GUIDE_CODE));
        if (issuer != null) {
            checks.add(CrossCheck.of("ACCESS_KEY_ISSUER", access.issuerRuc().equals(issuer) ? Status.MATCH
                    : Status.MISMATCH, "issuerTaxId", issuer, access.issuerRuc()));
        }
        if (number != null) {
            checks.add(CrossCheck.of("ACCESS_KEY_NUMBER", DocumentValues.sameDocumentNumber(number,
                    access.documentNumber()) ? Status.MATCH : Status.MISMATCH, "documentNumber", number,
                    access.documentNumber()));
        }
        LocalDate issued = document.date("issueDate");
        if (issued != null && access.issueDate() != null) {
            checks.add(CrossCheck.of("ACCESS_KEY_DATE", issued.equals(access.issueDate()) ? Status.MATCH
                    : Status.MISMATCH, "issueDate", issued.toString(), access.issueDate().toString()));
        }
    }

    /** The guide's country: as read, else what its identifiers can only belong to. */
    static String guideCountry(ExtractedDocument document) {
        String country = document.text("fiscalCountry");
        if (country != null) {
            return country;
        }
        String key = document.text("authorizationNumber");
        if (key != null && key.length() == SriAccessKey.LENGTH) {
            return "EC";
        }
        String issuer = document.text("issuerTaxId");
        if (issuer != null) {
            if (issuer.length() == 13) {
                return "EC";
            }
            if (issuer.length() == 11) {
                return "PE";
            }
        }
        return null;
    }

    // --- signed copy («cargo») --------------------------------------------------------------------

    private static void cargo(ExtractedDocument document, DocumentFacts facts, List<CrossCheck> checks) {
        DocumentFacts.Delivery delivery = facts.delivery();
        String number = document.text("documentNumber");
        if (delivery != null && number != null) {
            checks.add(new CrossCheck("CARGO_DOCUMENT_NUMBER",
                    DocumentValues.sameDocumentNumber(number, delivery.documentNumber()) ? Status.MATCH
                            : Status.MISMATCH, "documentNumber", number, delivery.documentNumber(), delivery.id()));
        }
        Boolean signed = document.bool("signed");
        if (signed != null) {
            checks.add(CrossCheck.of("CARGO_SIGNED", signed ? Status.MATCH : Status.MISMATCH, "signed",
                    signed.toString(), null));
        }
        Boolean stamped = document.bool("stamped");
        if (stamped != null) {
            checks.add(CrossCheck.of("CARGO_STAMPED", stamped ? Status.MATCH : Status.INFO, "stamped",
                    stamped.toString(), null));
        }
        LocalDate received = document.date("receivedDate");
        if (received != null) {
            if (facts.today() != null && received.isAfter(facts.today())) {
                checks.add(CrossCheck.of("CARGO_DATE_FUTURE", Status.INVALID, "receivedDate", received.toString(),
                        facts.today().toString()));
            }
            if (delivery != null && delivery.dispatchedAt() != null && facts.zone() != null) {
                LocalDate dispatched = delivery.dispatchedAt().atZoneSameInstant(facts.zone()).toLocalDate();
                if (received.isBefore(dispatched)) {
                    checks.add(CrossCheck.of("CARGO_DATE_BEFORE_DISPATCH", Status.INVALID, "receivedDate",
                            received.toString(), dispatched.toString()));
                }
            }
            if (delivery != null && delivery.reportedAt() != null && facts.zone() != null) {
                LocalDate reported = delivery.reportedAt().atZoneSameInstant(facts.zone()).toLocalDate();
                checks.add(CrossCheck.of("CARGO_DATE_VS_REPORTED", received.equals(reported) ? Status.MATCH
                        : Status.MISMATCH, "receivedDate", received.toString(), reported.toString()));
            }
        }
    }

    // --- helpers ---------------------------------------------------------------------------------

    /** The key {@code tripsByShipment} is indexed by. */
    public static String shipmentKey(String reference) {
        return reference == null ? "" : reference.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static void taxIdCheck(List<CrossCheck> checks, String field, String taxId, String regimeRule) {
        TaxIdRule rule = null;
        if (regimeRule != null) {
            try {
                rule = TaxIdRule.valueOf(regimeRule);
            } catch (IllegalArgumentException unknown) {
                rule = null;
            }
        }
        if (rule == null || rule == TaxIdRule.FREE_TEXT) {
            rule = taxId.length() == 11 ? TaxIdRule.PE_RUC : taxId.length() == 13 ? TaxIdRule.EC_RUC : null;
        }
        if (rule == null) {
            return;
        }
        checks.add(CrossCheck.of("TAX_ID_CHECK_DIGIT", rule.isValid(taxId) ? Status.MATCH : Status.INVALID, field,
                taxId, rule.name()));
    }

    private static void compare(List<CrossCheck> checks, String code, String field, String documentValue,
            String tmsValue, UUID reference, java.util.function.BiPredicate<String, String> same) {
        if (documentValue == null || tmsValue == null || tmsValue.isBlank()) {
            return;
        }
        checks.add(new CrossCheck(code, same.test(documentValue, tmsValue) ? Status.MATCH : Status.MISMATCH, field,
                documentValue, tmsValue, reference));
    }

    private static boolean matches(String pattern, String value) {
        try {
            return Pattern.compile(pattern).matcher(value).matches();
        } catch (PatternSyntaxException invalid) {
            return true;
        }
    }

    /** Loose: letters only, legal suffixes ignored, one contained in the other. */
    static boolean sameName(String left, String right) {
        String a = simpleName(left);
        String b = simpleName(right);
        return !a.isEmpty() && !b.isEmpty() && (a.contains(b) || b.contains(a));
    }

    private static String simpleName(String name) {
        return java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("\\b(S\\.?A\\.?C?|S\\.?R\\.?L\\.?|E\\.?I\\.?R\\.?L\\.?|CIA|LTDA|S\\.?A\\.?S)\\b\\.?", "")
                .replaceAll("[^A-Z0-9]", "");
    }

    private static String digits(String value) {
        return value == null ? "" : value.replaceAll("\\D", "");
    }

    private static String joinNonNull(String... parts) {
        List<String> present = new ArrayList<>();
        for (String part : parts) {
            if (part != null) {
                present.add(part);
            }
        }
        return present.isEmpty() ? null : String.join(" · ", present);
    }
}
