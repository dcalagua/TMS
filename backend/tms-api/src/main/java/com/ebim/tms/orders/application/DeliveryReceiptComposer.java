package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.PublicDisclosure;
import com.ebim.tms.shared.notification.CustomerDisclosure;
import com.ebim.tms.shared.pdf.DeliveryReceipt;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort.CollectedLine;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort.EvidenceImage;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort.ProofOfDeliveryRecord;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The words of the customer's «Constancia de entrega» (ADR-041 section 3), under ADR-029's minimisation:
 * the receiver as a first name and an initial, the plate as the company publishes it (masked or absent),
 * the carrier's name - and no driver, no address, no price, no shipment number, no internal id. What was
 * collected at the door is printed: it is the customer's own payment, and the receipt is theirs.
 *
 * <p>Pure: facts in, {@link DeliveryReceipt} out; {@code DeliveryReceiptPdf} draws it.
 */
public final class DeliveryReceiptComposer {

    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private DeliveryReceiptComposer() {
    }

    /** What the receipt is about, as the public page already discloses it. */
    public record Facts(String companyName, String orderNumber, String reference, String destinationName,
            String carrierName, String plate, ZoneId zone, OffsetDateTime generatedAt) {
    }

    public static DeliveryReceipt compose(Facts facts, ProofOfDeliveryRecord record) {
        ZoneId zone = facts.zone();
        List<DeliveryReceipt.Field> fields = new ArrayList<>();
        fields.add(new DeliveryReceipt.Field("Pedido", facts.orderNumber()));
        if (facts.reference() != null) {
            fields.add(new DeliveryReceipt.Field("Referencia", facts.reference()));
        }
        fields.add(new DeliveryReceipt.Field("Destino", facts.destinationName()));
        if (record.planningDate() != null) {
            fields.add(new DeliveryReceipt.Field("Fecha de reparto", DAY.format(record.planningDate())));
        }
        fields.add(new DeliveryReceipt.Field("Llegada", time(record.arrivedAt(), zone)));
        fields.add(new DeliveryReceipt.Field("Entrega", time(record.deliveredAt(), zone)));
        if (record.departedAt() != null) {
            fields.add(new DeliveryReceipt.Field("Salida", time(record.departedAt(), zone)));
        }
        fields.add(new DeliveryReceipt.Field("Recibió", PublicDisclosure.receiver(record.receiverName())));
        if (facts.carrierName() != null) {
            fields.add(new DeliveryReceipt.Field("Transportista", facts.carrierName()));
        }
        if (facts.plate() != null) {
            fields.add(new DeliveryReceipt.Field("Vehículo", facts.plate()));
        }

        List<DeliveryReceipt.Field> collections = collectionRows(record.collections());
        List<String> remarks = new ArrayList<>();
        if ("PARTIAL".equals(record.result())) {
            remarks.add("Entrega parcial: parte del pedido no fue recibida. La empresa te contactará por lo pendiente.");
        }
        if (record.videoCount() > 0) {
            remarks.add(record.videoCount() == 1 ? "1 video de la entrega registrado: no se imprime."
                    : record.videoCount() + " videos de la entrega registrados: no se imprimen.");
        }
        String receiver = PublicDisclosure.receiver(record.receiverName());
        String caption = record.signature() == null ? "Sin firma registrada"
                : "Firma de quien recibió" + (receiver == null ? "" : " · " + receiver);
        String footer = "Generada el " + TIME.format(facts.generatedAt().atZoneSameInstant(zone)) + " ("
                + zone.getId() + ") por TMS by EBIM con lo registrado en la entrega. No es un comprobante de pago"
                + " ni un documento tributario.";
        return new DeliveryReceipt("Constancia de entrega", facts.companyName(), "Pedido " + facts.orderNumber(),
                "DELIVERED".equals(record.result()) ? "Entregado" : "Entrega parcial", fields, collections,
                record.photos().stream().map(DeliveryReceiptComposer::image).toList(),
                record.signature() == null ? null : image(record.signature()), caption, remarks, footer);
    }

    /** One row per method, then the totals: what was paid and what was left on credit. */
    static List<DeliveryReceipt.Field> collectionRows(List<CollectedLine> lines) {
        List<DeliveryReceipt.Field> rows = new ArrayList<>();
        Map<String, BigDecimal> paid = new LinkedHashMap<>();
        Map<String, BigDecimal> credit = new LinkedHashMap<>();
        for (CollectedLine line : lines) {
            if (line.amount() == null || line.amount().signum() <= 0) {
                continue;
            }
            rows.add(new DeliveryReceipt.Field(line.method().label(),
                    CustomerDisclosure.money(line.currency(), line.amount())));
            (line.method() == CashPaymentMethod.CREDIT ? credit : paid).merge(line.currency(), line.amount(),
                    BigDecimal::add);
        }
        if (rows.size() > 1 || !credit.isEmpty()) {
            paid.forEach((currency, amount) -> rows.add(new DeliveryReceipt.Field("Total pagado",
                    CustomerDisclosure.money(currency, amount))));
        }
        credit.forEach((currency, amount) -> rows.add(new DeliveryReceipt.Field("Queda a crédito",
                CustomerDisclosure.money(currency, amount))));
        return rows;
    }

    private static DeliveryReceipt.Image image(EvidenceImage image) {
        return new DeliveryReceipt.Image(image.contentType(), image.bytes());
    }

    private static String time(OffsetDateTime at, ZoneId zone) {
        return at == null ? null : TIME.format(at.atZoneSameInstant(zone));
    }

    /** {@code constancia-PED-4587.pdf}: the order number the customer knows, never an id. */
    public static String fileName(String orderNumber) {
        String safe = orderNumber == null ? "pedido" : orderNumber.replaceAll("[^A-Za-z0-9._-]", "_");
        return "constancia-" + safe + ".pdf";
    }
}
