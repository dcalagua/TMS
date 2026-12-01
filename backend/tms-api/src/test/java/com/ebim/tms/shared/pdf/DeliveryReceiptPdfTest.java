package com.ebim.tms.shared.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The receipt renderer (ADR-041 section 3): a real PDF, its words, its images, its limits. No Docker. */
class DeliveryReceiptPdfTest {

    @Test
    @DisplayName("renders a non-empty PDF carrying every field, the collections, the remarks and the footer")
    void rendersTheReceipt() throws IOException {
        byte[] pdf = DeliveryReceiptPdf.render(receipt(List.of(png(800, 600, Color.ORANGE), png(30, 40, Color.BLUE)),
                png(300, 100, Color.BLACK)));

        assertThat(pdf).isNotEmpty();
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        String text = text(pdf);
        assertThat(text).contains("Constancia de entrega", "Distribuidora Valle Norte", "Pedido PED-4587",
                "Entregado", "Recibió", "María Q.", "Bodega Doña Rosa", "•••-123", "Cobranza contra entrega",
                "Efectivo", "S/ 100.00", "Yape/Plin", "S/ 50.00", "Fotos de la entrega", "Firma de quien recibió",
                "1 video de la entrega", "No es un comprobante de pago");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(document.getDocumentInformation().getTitle()).contains("Constancia de entrega");
        }
    }

    @Test
    @DisplayName("a phone-sized photo is subsampled and re-encoded, so the receipt stays small")
    void photosAreShrunk() throws IOException {
        byte[] big = png(4000, 3000, Color.GREEN);
        byte[] pdf = DeliveryReceiptPdf.render(receipt(List.of(big), null));
        BufferedImage decoded = DeliveryReceiptPdf.decode(big);
        assertThat(Math.max(decoded.getWidth(), decoded.getHeight())).isLessThanOrEqualTo(DeliveryReceiptPdf.MAX_EDGE);
        assertThat(pdf.length).isLessThan(400_000);
    }

    @Test
    @DisplayName("bytes no reader understands are skipped and counted - never an exception")
    void unreadableImagesAreSkipped() throws IOException {
        byte[] pdf = DeliveryReceiptPdf.render(receipt(List.of("not an image".getBytes(StandardCharsets.UTF_8),
                new byte[0]), "garbage".getBytes(StandardCharsets.UTF_8)));
        String text = text(pdf);
        assertThat(text).contains("2 fotos en un formato que no se imprime.").contains("Sin firma")
                .doesNotContain("Fotos de la entrega");
        assertThat(DeliveryReceiptPdf.decode(null)).isNull();
    }

    @Test
    @DisplayName("characters Helvetica cannot encode are dropped, and long values wrap onto more lines")
    void textIsSafe() throws IOException {
        assertThat(DeliveryReceiptPdf.clean("Doña Rosa 😀 ¡ok!")).isEqualTo("Doña Rosa  ¡ok!");
        assertThat(DeliveryReceiptPdf.clean(null)).isEmpty();
        DeliveryReceipt longOne = new DeliveryReceipt("Constancia de entrega", "Empresa", "Pedido X", "Entregado",
                List.of(new DeliveryReceipt.Field("Destino", "Av. ".repeat(80) + "fin")), List.of(), List.of(), null,
                null, List.of(), null);
        assertThat(text(DeliveryReceiptPdf.render(longOne))).contains("fin");
    }

    @Test
    @DisplayName("many photos flow onto a second page")
    void manyPhotosPaginate() throws IOException {
        List<byte[]> photos = new ArrayList<>();
        for (int i = 0; i < 18; i++) {
            photos.add(png(200, 150, Color.GRAY));
        }
        byte[] pdf = DeliveryReceiptPdf.render(receipt(photos, null));
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isGreaterThan(1);
        }
    }

    static DeliveryReceipt receipt(List<byte[]> photos, byte[] signature) {
        return new DeliveryReceipt("Constancia de entrega", "Distribuidora Valle Norte", "Pedido PED-4587", "Entregado",
                List.of(new DeliveryReceipt.Field("Destino", "Bodega Doña Rosa"),
                        new DeliveryReceipt.Field("Recibió", "María Q."),
                        new DeliveryReceipt.Field("Vehículo", "•••-123"),
                        new DeliveryReceipt.Field("Salida", null)),
                List.of(new DeliveryReceipt.Field("Efectivo", "S/ 100.00"),
                        new DeliveryReceipt.Field("Yape/Plin", "S/ 50.00")),
                photos.stream().map(bytes -> new DeliveryReceipt.Image("image/png", bytes)).toList(),
                signature == null ? null : new DeliveryReceipt.Image("image/png", signature),
                signature == null ? null : "Firma de quien recibió · María Q.",
                List.of("1 video de la entrega registrado: no se imprime."),
                "Generada el 01/12/2026 10:00 (America/Lima) por TMS by EBIM. No es un comprobante de pago.");
    }

    static String text(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }

    static byte[] png(int width, int height, Color color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
