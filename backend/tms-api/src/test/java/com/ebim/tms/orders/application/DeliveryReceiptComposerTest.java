package com.ebim.tms.orders.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.pdf.DeliveryReceipt;
import com.ebim.tms.shared.pdf.DeliveryReceiptPdf;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort.CollectedLine;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort.ProofOfDeliveryRecord;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The customer's «Constancia de entrega» (ADR-041 section 3) under ADR-029's minimisation: what it says,
 * what it never says, and the PDF it becomes.
 */
class DeliveryReceiptComposerTest {

    private static final Pattern UUID_SHAPE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    @Test
    @DisplayName("the receipt names the receiver by first name and initial, the plate as published, and no internal id")
    void minimised() throws IOException {
        UUID carrier = UUID.randomUUID();
        UUID vehicle = UUID.randomUUID();
        ProofOfDeliveryRecord record = record("DELIVERED", carrier, vehicle, List.of(
                new CollectedLine(CashPaymentMethod.CASH, "PEN", new BigDecimal("100.00")),
                new CollectedLine(CashPaymentMethod.YAPE_PLIN, "PEN", new BigDecimal("50.00"))));
        DeliveryReceipt receipt = DeliveryReceiptComposer.compose(facts("•••-123"), record);

        assertThat(receipt.outcome()).isEqualTo("Entregado");
        assertThat(receipt.fields()).extracting(DeliveryReceipt.Field::label)
                .contains("Pedido", "Referencia", "Destino", "Llegada", "Entrega", "Recibió", "Transportista",
                        "Vehículo")
                .doesNotContain("Conductor", "Dirección", "Viaje");
        assertThat(receipt.fields()).filteredOn(field -> field.label().equals("Recibió"))
                .extracting(DeliveryReceipt.Field::value).containsExactly("María Q.");
        assertThat(receipt.collections()).extracting(DeliveryReceipt.Field::label, DeliveryReceipt.Field::value)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Efectivo", "S/ 100.00"),
                        org.assertj.core.groups.Tuple.tuple("Yape/Plin", "S/ 50.00"),
                        org.assertj.core.groups.Tuple.tuple("Total pagado", "S/ 150.00"));

        String text = text(DeliveryReceiptPdf.render(receipt));
        assertThat(text).contains("Constancia de entrega", "PED-4587", "María Q.", "S/ 150.00", "•••-123",
                "Transportes SA", "Bodega Doña Rosa");
        assertThat(UUID_SHAPE.matcher(text).find()).as("no internal id in the receipt").isFalse();
        assertThat(text).doesNotContain(carrier.toString(), vehicle.toString(), "Quispe", "SH-000042", "40404040");
    }

    @Test
    @DisplayName("a hidden plate is absent, a partial delivery says so, credit is a separate line")
    void hiddenPlatePartialAndCredit() {
        ProofOfDeliveryRecord record = record("PARTIAL", null, null, List.of(
                new CollectedLine(CashPaymentMethod.CASH, "PEN", new BigDecimal("80.00")),
                new CollectedLine(CashPaymentMethod.CREDIT, "PEN", new BigDecimal("20.00"))));
        DeliveryReceipt receipt = DeliveryReceiptComposer.compose(facts(null), record);

        assertThat(receipt.outcome()).isEqualTo("Entrega parcial");
        assertThat(receipt.fields()).extracting(DeliveryReceipt.Field::label).doesNotContain("Vehículo");
        assertThat(receipt.remarks()).anyMatch(remark -> remark.startsWith("Entrega parcial"));
        assertThat(receipt.collections()).extracting(DeliveryReceipt.Field::label)
                .containsExactly("Efectivo", "Crédito", "Total pagado", "Queda a crédito");
    }

    @Test
    @DisplayName("nothing collected prints no collection block; the file is named after the order number")
    void noCollection() {
        DeliveryReceipt receipt = DeliveryReceiptComposer.compose(facts(null), record("DELIVERED", null, null,
                List.of()));
        assertThat(receipt.collections()).isEmpty();
        assertThat(DeliveryReceiptComposer.fileName("PED 45/87")).isEqualTo("constancia-PED_45_87.pdf");
    }

    private static DeliveryReceiptComposer.Facts facts(String plate) {
        return new DeliveryReceiptComposer.Facts("Distribuidora Valle Norte", "PED-4587", "OC-998",
                "Bodega Doña Rosa", "Transportes SA", plate, LIMA,
                OffsetDateTime.of(2026, 12, 1, 15, 0, 0, 0, ZoneOffset.UTC));
    }

    private static ProofOfDeliveryRecord record(String result, UUID carrier, UUID vehicle, List<CollectedLine> lines) {
        OffsetDateTime arrived = OffsetDateTime.of(2026, 12, 1, 14, 5, 0, 0, ZoneOffset.UTC);
        return new ProofOfDeliveryRecord(result, LocalDate.of(2026, 12, 1), arrived, arrived.plusMinutes(10),
                arrived.plusMinutes(15), "María Quispe Huamán", carrier, vehicle, "SH-000042", List.of(), null, 1,
                lines);
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }
}
