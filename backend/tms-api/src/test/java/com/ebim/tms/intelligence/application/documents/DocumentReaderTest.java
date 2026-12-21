package com.ebim.tms.intelligence.application.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiContent;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PayloadTooLargeException;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.json.JsonMapper;

/** The orchestration of IA-2 with a mocked {@link AiAssistant}: no network, no key. */
class DocumentReaderTest {

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj <<>> endobj\n".getBytes(StandardCharsets.US_ASCII);
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private final AiAssistant assistant = mock(AiAssistant.class);
    private final DocumentFactCollector collector = mock(DocumentFactCollector.class);
    private final DocumentReader reader = new DocumentReader(assistant, collector, JsonMapper.builder().build(),
            Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));

    private static CompanyScope scope(Permission... permissions) {
        return new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima", UUID.randomUUID(), "ORG", "Org",
                Set.of(permissions));
    }

    @Test
    @DisplayName("permissions: the copilot capability plus the document type's own; carriers never")
    void authorization() {
        CompanyScope copilotOnly = scope(Permission.INTELLIGENCE_COPILOT_READ);
        assertThatThrownBy(() -> reader.read(copilotOnly, ReadableDocumentType.INVOICE, PDF, "f.pdf",
                DocumentContext.none())).isInstanceOf(AccessDeniedException.class);
        CompanyScope invoiceReader = scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.SETTLEMENT_INVOICE_READ);
        assertThatThrownBy(() -> reader.read(invoiceReader, ReadableDocumentType.INVOICE, PDF, "f.pdf",
                DocumentContext.none())).isInstanceOf(AccessDeniedException.class);
        CompanyScope carrier = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima", UUID.randomUUID(),
                "ORG", "Org", Set.of(Permission.INTELLIGENCE_COPILOT_READ,
                        Permission.PLANNING_DOCUMENT_DELIVERY_READ), UUID.randomUUID());
        assertThatThrownBy(() -> reader.read(carrier, ReadableDocumentType.SIGNED_CARGO, PDF, "c.pdf",
                DocumentContext.none())).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(assistant);
    }

    @Test
    @DisplayName("AI off: 200 with the reason and no fields - the file is still checked, no call is made")
    void aiOff() {
        CompanyScope scope = scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.ORDERS_ORDER_READ);
        when(collector.collect(eq(scope), eq(ReadableDocumentType.REMISSION_GUIDE), any()))
                .thenReturn(DocumentFacts.empty(LocalDate.of(2026, 11, 30), LIMA));
        when(assistant.availability(eq(scope), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);

        DocumentExtractionView view = reader.read(scope, ReadableDocumentType.REMISSION_GUIDE, PDF, "guia.pdf",
                DocumentContext.none());

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.COMPANY_DISABLED);
        assertThat(view.fields()).isEmpty();
        assertThat(view.crossChecks()).isEmpty();
        verify(assistant, never()).complete(any(), any());

        assertThatThrownBy(() -> reader.read(scope, ReadableDocumentType.REMISSION_GUIDE,
                "not a document".getBytes(StandardCharsets.UTF_8), "x.txt", DocumentContext.none()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("AI on: the model gets the document and the instruction only; Java checks what it read")
    void readsAndChecks() {
        CompanyScope scope = scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.ORDERS_ORDER_READ);
        UUID tripId = UUID.randomUUID();
        DocumentFacts facts = DocumentFacts.empty(LocalDate.of(2026, 11, 30), LIMA)
                .withTrip(new DocumentFacts.Trip(tripId, "SH-00000142", "XYZ-789", UUID.randomUUID(), "Andinos SAC",
                        null));
        when(collector.collect(eq(scope), eq(ReadableDocumentType.REMISSION_GUIDE), any())).thenReturn(facts);
        when(collector.enrich(eq(scope), eq(facts), any())).thenReturn(facts);
        when(assistant.availability(eq(scope), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(scope), any())).thenReturn(AiResult.ok("""
                {"isExpectedDocument": true,
                 "fields": {"documentNumber": {"value": "T001-00000123", "confidence": 0.95},
                            "vehiclePlate": {"value": "ABC-123", "confidence": 0.92},
                            "carrierName": {"value": "Andinos", "confidence": 0.4}},
                 "notes": []}""", "scripted", 1500, 300));

        DocumentExtractionView view = reader.read(scope, ReadableDocumentType.REMISSION_GUIDE, PDF, "guia.pdf",
                new DocumentContext(tripId, null, null, null));

        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(scope), sent.capture());
        AiRequest request = sent.getValue();
        assertThat(request.feature()).isEqualTo(AiFeatures.DOCUMENT_READER);
        assertThat(request.content()).hasSize(2);
        assertThat(request.content().get(0)).isInstanceOf(AiContent.Pdf.class);
        // Data minimisation: nothing TMS knows about the trip is in the prompt.
        String prompt = request.systemPrompt() + request.content().get(1);
        assertThat(((AiContent.Text) request.content().get(1)).text()).doesNotContain("XYZ-789", "SH-00000142",
                "Andinos");
        assertThat(prompt).doesNotContain(tripId.toString());
        assertThat(request.cacheKey()).isNotBlank();

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.fields().get("vehiclePlate").value()).isEqualTo("ABC-123");
        assertThat(view.warnings()).extracting(DocumentExtractionView.Warning::code, DocumentExtractionView.Warning::field)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(DocumentExtractionView.WarningCode.LOW_CONFIDENCE,
                        "carrierName"));
        assertThat(view.crossChecks()).filteredOn(check -> check.code().equals("PLATE_VS_TRIP")).singleElement()
                .satisfies(check -> assertThat(check.status()).isEqualTo(CrossCheck.Status.MISMATCH));
    }

    @Test
    @DisplayName("the model's failures become a status, never an exception or a half answer")
    void modelFailures() {
        CompanyScope scope = scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.PLANNING_DOCUMENT_DELIVERY_READ);
        when(collector.collect(eq(scope), any(), any())).thenReturn(DocumentFacts.empty(LocalDate.now(), LIMA));
        when(assistant.availability(eq(scope), anyString())).thenReturn(AiAvailability.ENABLED);

        when(assistant.complete(eq(scope), any())).thenReturn(AiResult.notOk(AiOutcome.REFUSED, "m", 10, 0, "refusal"));
        assertThat(reader.read(scope, ReadableDocumentType.SIGNED_CARGO, PDF, null, null).aiStatus())
                .isEqualTo(AiNarrationStatus.REFUSED);

        when(assistant.complete(eq(scope), any())).thenReturn(AiResult.ok("not json", "m", 10, 5));
        DocumentExtractionView garbage = reader.read(scope, ReadableDocumentType.SIGNED_CARGO, PDF, null, null);
        assertThat(garbage.aiStatus()).isEqualTo(AiNarrationStatus.FAILED);
        assertThat(garbage.fields()).isEmpty();
    }

    @Test
    @DisplayName("files: type from the bytes, 10 MB ceiling, a large photo scaled to the model's 2576 px")
    void files() throws Exception {
        assertThat(DocumentFile.sniff(PDF)).isEqualTo("application/pdf");
        assertThatThrownBy(() -> DocumentFile.of(new byte[DocumentFile.MAX_BYTES + 1], "big.pdf"))
                .isInstanceOf(PayloadTooLargeException.class);
        assertThatThrownBy(() -> DocumentFile.of(new byte[0], "empty.pdf"))
                .isInstanceOf(InvalidRequestException.class);

        BufferedImage photo = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(photo, "png", png);
        DocumentFile file = DocumentFile.of(png.toByteArray(), "foto.png");
        assertThat(file.mediaType()).isEqualTo("image/jpeg");
        BufferedImage sent = ImageIO.read(new java.io.ByteArrayInputStream(
                Base64.getDecoder().decode(((AiContent.Image) file.content()).base64Data())));
        assertThat(Math.max(sent.getWidth(), sent.getHeight())).isEqualTo(DocumentFile.MAX_EDGE);

        BufferedImage small = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream smallPng = new ByteArrayOutputStream();
        ImageIO.write(small, "png", smallPng);
        assertThat(DocumentFile.of(smallPng.toByteArray(), "s.png").mediaType()).isEqualTo("image/png");
        assertThat(file.toString()).doesNotContain(((AiContent.Image) file.content()).base64Data().substring(0, 20));
        assertThat(List.of(file.sha256())).allMatch(hash -> hash.length() == 64);
    }
}
