package com.ebim.tms.intelligence.application.documents;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.application.documents.CrossCheck.Status;
import com.ebim.tms.shared.tax.EcuadorRuc;
import com.ebim.tms.shared.tax.PeruRuc;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** IA-2's deterministic half: no model, no database - the rules and the TMS facts only. */
class DocumentCrossChecksTest {

    static final String VALID_PE_RUC = "20123456786";
    static final String VALID_EC_RUC = "1790012344001";
    /** 15/11/2026, code 06, RUC 1790012344001, 001-002-000000123, check digit 2 (computed independently). */
    static final String VALID_KEY = "1511202606179001234400120010020000001231234567812";
    static final ZoneId LIMA = ZoneId.of("America/Lima");
    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    @Test
    @DisplayName("fixtures: the RUCs and the clave de acceso are valid by the shared rules")
    void fixtures() {
        assertThat(PeruRuc.isValid(VALID_PE_RUC)).isTrue();
        assertThat(EcuadorRuc.isValid(VALID_EC_RUC)).isTrue();
        assertThat(SriAccessKey.parse(VALID_KEY)).hasValueSatisfying(key -> {
            assertThat(key.checkDigitValid()).isTrue();
            assertThat(key.documentNumber()).isEqualTo("001-002-000000123");
            assertThat(key.issueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
            assertThat(key.issuerRuc()).isEqualTo(VALID_EC_RUC);
        });
        String flipped = VALID_KEY.substring(0, 48) + "5";
        assertThat(SriAccessKey.parse(flipped).orElseThrow().checkDigitValid()).isFalse();
    }

    @Test
    @DisplayName("invoice: RUC check digit, carrier with that RUC, number format, arithmetic and VAT rate")
    void invoiceAgainstRegimeAndCarriers() {
        UUID carrierId = UUID.randomUUID();
        ExtractedDocument invoice = document(ReadableDocumentType.INVOICE, Map.of(
                "issuerTaxId", VALID_PE_RUC,
                "documentNumber", "F001-00012345",
                "subtotalAmount", "1000.00",
                "taxAmount", "180.00",
                "totalAmount", "1190.00",
                "detractionMentioned", "true",
                "detractionRate", "4"), List.of());
        DocumentFacts facts = DocumentFacts.empty(TODAY, LIMA)
                .withRegime(peruRegime())
                .withIssuerCarriers(List.of(new DocumentFacts.Carrier(carrierId, "Transportes Andinos SAC", "RUC",
                        VALID_PE_RUC)));

        List<CrossCheck> checks = DocumentCrossChecks.run(invoice, facts);

        assertThat(status(checks, "TAX_ID_CHECK_DIGIT")).isEqualTo(Status.MATCH);
        assertThat(checks).filteredOn(check -> check.code().equals("ISSUER_CARRIER")).singleElement()
                .satisfies(check -> {
                    assertThat(check.status()).isEqualTo(Status.MATCH);
                    assertThat(check.referenceId()).isEqualTo(carrierId);
                });
        assertThat(status(checks, "DOCUMENT_NUMBER_FORMAT")).isEqualTo(Status.MATCH);
        // 1000 + 180 is 1180, not the 1190 printed.
        assertThat(checks).filteredOn(check -> check.code().equals("BREAKDOWN_ADDS_UP")).singleElement()
                .satisfies(check -> {
                    assertThat(check.status()).isEqualTo(Status.MISMATCH);
                    assertThat(check.tmsValue()).isEqualTo("1180.00");
                });
        assertThat(status(checks, "VAT_RATE_ALLOWED")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "DETRACTION_MENTIONED")).isEqualTo(Status.INFO);
    }

    @Test
    @DisplayName("invoice: a mistyped RUC is INVALID, an unknown one NOT_FOUND, another carrier chosen MISMATCH")
    void invoiceIssuerProblems() {
        UUID chosen = UUID.randomUUID();
        ExtractedDocument invoice = document(ReadableDocumentType.INVOICE, Map.of(
                "issuerTaxId", "20123456789", "documentNumber", "F1-23", "taxRate", "12"), List.of());
        DocumentFacts facts = DocumentFacts.empty(TODAY, LIMA)
                .withRegime(peruRegime())
                .withIssuerCarriers(List.of())
                .withSelectedCarrier(new DocumentFacts.Carrier(chosen, "Otro SAC", "RUC", VALID_PE_RUC));

        List<CrossCheck> checks = DocumentCrossChecks.run(invoice, facts);

        assertThat(status(checks, "TAX_ID_CHECK_DIGIT")).isEqualTo(Status.INVALID);
        assertThat(status(checks, "ISSUER_CARRIER")).isEqualTo(Status.NOT_FOUND);
        assertThat(status(checks, "ISSUER_VS_SELECTED_CARRIER")).isEqualTo(Status.MISMATCH);
        assertThat(status(checks, "DOCUMENT_NUMBER_FORMAT")).isEqualTo(Status.INVALID);
        assertThat(status(checks, "VAT_RATE_ALLOWED")).isEqualTo(Status.INVALID);
    }

    @Test
    @DisplayName("invoice lines: a shipment TMS knows is matched; one billed by another carrier is flagged")
    void invoiceLines() {
        UUID billing = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID tripOk = UUID.randomUUID();
        UUID tripOther = UUID.randomUUID();
        ExtractedDocument invoice = document(ReadableDocumentType.INVOICE, Map.of("issuerTaxId", VALID_PE_RUC,
                "subtotalAmount", "1500.00"), List.of(
                new ExtractedDocument.Line("Flete Lima-Ica", "SH-00000142", null, null, new BigDecimal("1000.00")),
                new ExtractedDocument.Line("Flete Lima-Pisco", "SH-00000143", null, null, new BigDecimal("400.00")),
                new ExtractedDocument.Line("Estiba", "SH-99999999", null, null, null)));
        DocumentFacts facts = DocumentFacts.empty(TODAY, LIMA)
                .withIssuerCarriers(List.of(new DocumentFacts.Carrier(billing, "Billing SAC", "RUC", VALID_PE_RUC)))
                .withTripsByShipment(Map.of(
                        "SH-00000142", new DocumentFacts.Trip(tripOk, "SH-00000142", "ABC-123", billing, "Billing SAC",
                                VALID_PE_RUC),
                        "SH-00000143", new DocumentFacts.Trip(tripOther, "SH-00000143", "XYZ-789", other, "Otro SAC",
                                null)));

        List<CrossCheck> checks = DocumentCrossChecks.run(invoice, facts);

        assertThat(checks).filteredOn(check -> check.code().equals("SHIPMENT_FOUND"))
                .extracting(CrossCheck::field, CrossCheck::status)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("lines[0]", Status.MATCH),
                        org.assertj.core.groups.Tuple.tuple("lines[1]", Status.MATCH),
                        org.assertj.core.groups.Tuple.tuple("lines[2]", Status.NOT_FOUND));
        assertThat(checks).filteredOn(check -> check.code().equals("SHIPMENT_CARRIER")).singleElement()
                .satisfies(check -> assertThat(check.field()).isEqualTo("lines[1]"));
        // One line has no amount: the sum is not compared.
        assertThat(checks).noneMatch(check -> check.code().equals("LINES_SUM"));
    }

    @Test
    @DisplayName("SRI guide: the clave de acceso's check digit and the identity it restates")
    void ecuadorGuide() {
        ExtractedDocument guide = document(ReadableDocumentType.REMISSION_GUIDE, Map.of(
                "documentNumber", "001-002-000000123",
                "authorizationNumber", VALID_KEY,
                "issuerTaxId", VALID_EC_RUC,
                "issueDate", "2026-11-15"), List.of());

        List<CrossCheck> checks = DocumentCrossChecks.run(guide, DocumentFacts.empty(TODAY, LIMA));

        assertThat(checks).filteredOn(CrossCheck::isProblem).isEmpty();
        assertThat(status(checks, "DOCUMENT_NUMBER_FORMAT")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "ACCESS_KEY_CHECK_DIGIT")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "ACCESS_KEY_DOCUMENT_CODE")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "ACCESS_KEY_ISSUER")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "ACCESS_KEY_NUMBER")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "ACCESS_KEY_DATE")).isEqualTo(Status.MATCH);
    }

    @Test
    @DisplayName("SRI guide: a misread key, a 3-3-9 violation and a key of another document are reported")
    void ecuadorGuideProblems() {
        String misread = VALID_KEY.substring(0, 48) + "7";
        ExtractedDocument guide = document(ReadableDocumentType.REMISSION_GUIDE, Map.of(
                "documentNumber", "001-002-124",
                "authorizationNumber", misread,
                "issuerTaxId", VALID_EC_RUC,
                "transportStartDate", "2026-11-20",
                "transportEndDate", "2026-11-18"), List.of());

        List<CrossCheck> checks = DocumentCrossChecks.run(guide, DocumentFacts.empty(TODAY, LIMA));

        assertThat(status(checks, "DOCUMENT_NUMBER_FORMAT")).isEqualTo(Status.INVALID);
        assertThat(status(checks, "ACCESS_KEY_CHECK_DIGIT")).isEqualTo(Status.INVALID);
        assertThat(status(checks, "ACCESS_KEY_NUMBER")).isEqualTo(Status.MISMATCH);
        // ADR-028's shape rule, reused: the transport cannot end before it starts.
        assertThat(checks).filteredOn(check -> check.code().equals("SHAPE_RULE"))
                .extracting(CrossCheck::field).contains("transportEndDate");

        ExtractedDocument shortKey = document(ReadableDocumentType.REMISSION_GUIDE, Map.of(
                "fiscalCountry", "EC", "documentNumber", "001-002-000000123",
                "authorizationNumber", "123456"), List.of());
        assertThat(DocumentCrossChecks.run(shortKey, DocumentFacts.empty(TODAY, LIMA)))
                .filteredOn(check -> check.code().equals("SHAPE_RULE"))
                .extracting(CrossCheck::field).containsExactly("authorizationNumber");
    }

    @Test
    @DisplayName("guide against the trip: «La placa del documento no coincide con la del viaje»")
    void guideAgainstTrip() {
        UUID tripId = UUID.randomUUID();
        UUID carrierId = UUID.randomUUID();
        ExtractedDocument guide = document(ReadableDocumentType.REMISSION_GUIDE, Map.of(
                "documentNumber", "T001-00000123",
                "issuerTaxId", VALID_PE_RUC,
                "vehiclePlate", "ABC-123",
                "carrierTaxId", VALID_PE_RUC), List.of());
        DocumentFacts facts = DocumentFacts.empty(TODAY, LIMA)
                .withTrip(new DocumentFacts.Trip(tripId, "SH-1", "XYZ-789", carrierId, "Andinos SAC", VALID_PE_RUC))
                .withRegisteredDocuments(List.of(new DocumentFacts.RegisteredDocument(UUID.randomUUID(),
                        "GRE_REMITENTE", "T001-123", LocalDate.of(2026, 11, 29), VALID_PE_RUC, "PE", null,
                        LocalDate.of(2026, 11, 30), VALID_PE_RUC, "XYZ789")));

        List<CrossCheck> checks = DocumentCrossChecks.run(guide, facts);

        assertThat(checks).filteredOn(check -> check.code().equals("PLATE_VS_TRIP")).singleElement()
                .satisfies(check -> {
                    assertThat(check.status()).isEqualTo(Status.MISMATCH);
                    assertThat(check.documentValue()).isEqualTo("ABC-123");
                    assertThat(check.tmsValue()).isEqualTo("XYZ-789");
                });
        assertThat(status(checks, "CARRIER_VS_TRIP")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "DOCUMENT_NUMBER_FORMAT")).isEqualTo(Status.MATCH);
        // T001-00000123 and T001-123 are one guide; the ERP's copy has the trip's plate.
        assertThat(status(checks, "REGISTERED_DOCUMENT")).isEqualTo(Status.MATCH);
        assertThat(status(checks, "REGISTERED_PLATE")).isEqualTo(Status.MISMATCH);
        assertThat(status(checks, "REGISTERED_CARRIER")).isEqualTo(Status.MATCH);

        ExtractedDocument unknown = document(ReadableDocumentType.REMISSION_GUIDE,
                Map.of("documentNumber", "T001-999"), List.of());
        assertThat(status(DocumentCrossChecks.run(unknown, facts), "REGISTERED_DOCUMENT")).isEqualTo(Status.NOT_FOUND);
    }

    @Test
    @DisplayName("cargo: number, signature, stamp and a date that cannot be before dispatch or in the future")
    void signedCargo() {
        UUID deliveryId = UUID.randomUUID();
        DocumentFacts facts = DocumentFacts.empty(TODAY, LIMA).withDelivery(new DocumentFacts.Delivery(deliveryId,
                UUID.randomUUID(), "INVOICE", "F001-00012345", OffsetDateTime.parse("2026-11-28T08:00:00-05:00"),
                OffsetDateTime.parse("2026-11-29T15:30:00-05:00"), "DELIVERED"));

        List<CrossCheck> good = DocumentCrossChecks.run(document(ReadableDocumentType.SIGNED_CARGO, Map.of(
                "documentNumber", "F001-12345", "signed", "true", "stamped", "true", "receivedDate", "2026-11-29"),
                List.of()), facts);
        assertThat(good).filteredOn(CrossCheck::isProblem).isEmpty();
        assertThat(status(good, "CARGO_DOCUMENT_NUMBER")).isEqualTo(Status.MATCH);
        assertThat(status(good, "CARGO_DATE_VS_REPORTED")).isEqualTo(Status.MATCH);

        List<CrossCheck> bad = DocumentCrossChecks.run(document(ReadableDocumentType.SIGNED_CARGO, Map.of(
                "documentNumber", "F001-777", "signed", "false", "stamped", "false", "receivedDate", "2026-11-27"),
                List.of()), facts);
        assertThat(status(bad, "CARGO_DOCUMENT_NUMBER")).isEqualTo(Status.MISMATCH);
        assertThat(status(bad, "CARGO_SIGNED")).isEqualTo(Status.MISMATCH);
        assertThat(status(bad, "CARGO_STAMPED")).isEqualTo(Status.INFO);
        assertThat(status(bad, "CARGO_DATE_BEFORE_DISPATCH")).isEqualTo(Status.INVALID);

        List<CrossCheck> future = DocumentCrossChecks.run(document(ReadableDocumentType.SIGNED_CARGO,
                Map.of("receivedDate", "2026-12-05"), List.of()), facts);
        assertThat(status(future, "CARGO_DATE_FUTURE")).isEqualTo(Status.INVALID);
    }

    @Test
    @DisplayName("without TMS facts nothing is invented: only the rule checks run")
    void noFactsNoComparisons() {
        ExtractedDocument guide = document(ReadableDocumentType.REMISSION_GUIDE,
                Map.of("vehiclePlate", "ABC-123", "documentNumber", "T001-1"), List.of());
        assertThat(DocumentCrossChecks.run(guide, DocumentFacts.empty(TODAY, LIMA)))
                .extracting(CrossCheck::code).doesNotContain("PLATE_VS_TRIP", "REGISTERED_DOCUMENT");
    }

    // --- helpers ---------------------------------------------------------------------------------

    static ExtractedDocument document(ReadableDocumentType type, Map<String, String> values,
            List<ExtractedDocument.Line> lines) {
        Map<String, ExtractedDocument.Field> fields = new LinkedHashMap<>();
        values.forEach((name, value) -> fields.put(name, new ExtractedDocument.Field(value, 0.95)));
        return new ExtractedDocument(type, true, fields, lines, Set.of(), List.of());
    }

    private static DocumentFacts.Regime peruRegime() {
        return new DocumentFacts.Regime("PE", "IGV", "PE_RUC", "^[A-Z0-9]{4}-[0-9]{1,8}$", "F001-00012345",
                List.of(new BigDecimal("18"), BigDecimal.ZERO), new BigDecimal("0.01"));
    }

    private static Status status(List<CrossCheck> checks, String code) {
        return checks.stream().filter(check -> check.code().equals(code)).map(CrossCheck::status).findFirst()
                .orElse(null);
    }
}
