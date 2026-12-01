package com.ebim.tms.shared.pdf;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Prints a {@link DeliveryReceipt} as an A4 PDF (ADR-041 section 3), with Apache PDFBox.
 *
 * <p><b>Pure and stateless</b>: a receipt in, bytes out, nothing read from anywhere else. The only
 * class that imports PDFBox ({@code ModuleBoundaryTest}), so the library is a detail of this package.
 *
 * <p>Text uses the standard Helvetica (WinAnsi), which covers Spanish - á, ñ, ¿, ¡, the bullet of a masked
 * plate. A character it cannot encode (an emoji in a receiver's name) is dropped, never an exception.
 *
 * <p><b>Images are untrusted input.</b> Each is opened with the JDK's readers, its dimensions read before
 * its pixels, refused above {@value #MAX_SOURCE_PIXELS} pixels (a decompression bomb is a tiny PNG of
 * enormous size), subsampled while decoding to at most {@value #MAX_EDGE} px a side, flattened on white
 * (a transparent signature stays legible) and re-encoded as JPEG - so a 12-megapixel phone photo costs
 * tens of kilobytes in the receipt, not megabytes. A format the JDK cannot read (WebP, HEIC) is skipped
 * and counted in a remark.
 */
public final class DeliveryReceiptPdf {

    static final int MAX_EDGE = 1400;
    static final long MAX_SOURCE_PIXELS = 60_000_000L;
    private static final float JPEG_QUALITY = 0.78f;

    private static final float MARGIN = 42f;
    private static final float LABEL_WIDTH = 150f;
    private static final float LINE = 13f;
    private static final Color INK = new Color(17, 17, 17);
    private static final Color MUTED = new Color(90, 90, 90);
    private static final Color RULE = new Color(160, 160, 160);

    private DeliveryReceiptPdf() {
    }

    /** The receipt as PDF bytes. */
    public static byte[] render(DeliveryReceipt receipt) {
        try (PDDocument document = new PDDocument()) {
            PDDocumentInformation info = document.getDocumentInformation();
            info.setTitle(clean(receipt.title()) + (receipt.headline() == null ? "" : " - " + clean(receipt.headline())));
            info.setCreator("TMS by EBIM");
            info.setProducer("TMS by EBIM");
            new Writer(document).write(receipt);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException("The delivery receipt could not be rendered.", failure);
        }
    }

    /** The text with every character Helvetica cannot encode removed. */
    static String clean(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(codePoint -> {
            if (codePoint == '\n' || codePoint == '\r' || codePoint == '\t') {
                out.append(' ');
                return;
            }
            String character = new String(Character.toChars(codePoint));
            try {
                Fonts.REGULAR.encode(character);
                out.append(character);
            } catch (IOException | IllegalArgumentException notEncodable) {
                // Dropped: an emoji or a script Helvetica has no glyph for.
            }
        });
        return out.toString().strip();
    }

    private static final class Fonts {
        static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        static final PDType1Font ITALIC = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);
    }

    /** One rendering: the document, the page being written and where on it the next line goes. */
    private static final class Writer {

        private final PDDocument document;
        private PDPageContentStream content;
        private float y;
        private final float width = PDRectangle.A4.getWidth() - 2 * MARGIN;

        Writer(PDDocument document) {
            this.document = document;
        }

        void write(DeliveryReceipt receipt) throws IOException {
            newPage();
            header(receipt);
            for (DeliveryReceipt.Field field : receipt.fields()) {
                field(field.label(), field.value());
            }
            if (!receipt.collections().isEmpty()) {
                section("Cobranza contra entrega");
                for (DeliveryReceipt.Field row : receipt.collections()) {
                    field(row.label(), row.value());
                }
            }
            List<PDImageXObject> photos = new ArrayList<>();
            int unreadable = 0;
            for (DeliveryReceipt.Image photo : receipt.photos()) {
                PDImageXObject image = image(photo);
                if (image == null) {
                    unreadable++;
                } else {
                    photos.add(image);
                }
            }
            if (!photos.isEmpty()) {
                section("Fotos de la entrega");
                photoGrid(photos);
            }
            signature(receipt);
            List<String> remarks = new ArrayList<>(receipt.remarks());
            if (unreadable > 0) {
                remarks.add(unreadable == 1 ? "1 foto en un formato que no se imprime."
                        : unreadable + " fotos en un formato que no se imprime.");
            }
            if (!remarks.isEmpty()) {
                space(6);
                for (String remark : remarks) {
                    paragraph(remark, Fonts.ITALIC, 9, MUTED);
                }
            }
            if (receipt.footer() != null) {
                space(14);
                rule();
                space(4);
                paragraph(receipt.footer(), Fonts.REGULAR, 8, MUTED);
            }
            content.close();
        }

        private void header(DeliveryReceipt receipt) throws IOException {
            float top = y;
            text(clean(receipt.title()), Fonts.BOLD, 18, MARGIN, top - 16, INK);
            text(clean(receipt.issuer()), Fonts.REGULAR, 10, MARGIN, top - 31, MUTED);
            if (receipt.headline() != null) {
                String headline = clean(receipt.headline());
                float w = Fonts.BOLD.getStringWidth(headline) / 1000 * 13;
                text(headline, Fonts.BOLD, 13, MARGIN + width - w, top - 15, INK);
            }
            if (receipt.outcome() != null) {
                String outcome = clean(receipt.outcome());
                float w = Fonts.BOLD.getStringWidth(outcome) / 1000 * 11;
                text(outcome, Fonts.BOLD, 11, MARGIN + width - w, top - 31, INK);
            }
            y = top - 42;
            rule();
            space(10);
        }

        private void section(String title) throws IOException {
            ensure(40);
            space(8);
            text(clean(title), Fonts.BOLD, 11, MARGIN, y - 11, INK);
            y -= 16;
            rule();
            space(6);
        }

        private void field(String label, String value) throws IOException {
            List<String> lines = wrap(clean(value == null || value.isBlank() ? "-" : value), Fonts.REGULAR, 10,
                    width - LABEL_WIDTH);
            ensure(lines.size() * LINE + 4);
            text(clean(label), Fonts.BOLD, 9, MARGIN, y - 10, MUTED);
            for (String line : lines) {
                text(line, Fonts.REGULAR, 10, MARGIN + LABEL_WIDTH, y - 10, INK);
                y -= LINE;
            }
            y -= 3;
        }

        private void paragraph(String value, PDType1Font font, float size, Color color) throws IOException {
            for (String line : wrap(clean(value), font, size, width)) {
                ensure(size + 4);
                text(line, font, size, MARGIN, y - size, color);
                y -= size + 3;
            }
        }

        private void photoGrid(List<PDImageXObject> photos) throws IOException {
            int columns = 3;
            float gap = 8;
            float cell = (width - gap * (columns - 1)) / columns;
            float cellHeight = cell * 0.75f;
            for (int i = 0; i < photos.size(); i += columns) {
                ensure(cellHeight + gap);
                for (int c = 0; c < columns && i + c < photos.size(); c++) {
                    PDImageXObject photo = photos.get(i + c);
                    float x = MARGIN + c * (cell + gap);
                    float scale = Math.min(cell / photo.getWidth(), cellHeight / photo.getHeight());
                    float w = photo.getWidth() * scale;
                    float h = photo.getHeight() * scale;
                    content.drawImage(photo, x + (cell - w) / 2, y - cellHeight + (cellHeight - h) / 2, w, h);
                    content.setStrokingColor(RULE);
                    content.setLineWidth(0.5f);
                    content.addRect(x, y - cellHeight, cell, cellHeight);
                    content.stroke();
                }
                y -= cellHeight + gap;
            }
        }

        private void signature(DeliveryReceipt receipt) throws IOException {
            float boxWidth = 220;
            float boxHeight = 80;
            ensure(boxHeight + 40);
            space(14);
            PDImageXObject image = receipt.signature() == null ? null : image(receipt.signature());
            if (image != null) {
                float scale = Math.min(boxWidth / image.getWidth(), boxHeight / image.getHeight());
                content.drawImage(image, MARGIN, y - boxHeight, image.getWidth() * scale, image.getHeight() * scale);
            }
            y -= boxHeight + 2;
            content.setStrokingColor(INK);
            content.setLineWidth(0.8f);
            content.moveTo(MARGIN, y);
            content.lineTo(MARGIN + boxWidth, y);
            content.stroke();
            y -= 2;
            // A signature that cannot be drawn is no signature on paper, whatever the caption says.
            paragraph(image == null ? "Sin firma registrada"
                    : receipt.signatureCaption() == null ? "Firma del cliente" : receipt.signatureCaption(),
                    Fonts.REGULAR, 9, MUTED);
        }

        private void rule() throws IOException {
            content.setStrokingColor(INK);
            content.setLineWidth(1f);
            content.moveTo(MARGIN, y);
            content.lineTo(MARGIN + width, y);
            content.stroke();
        }

        private void space(float points) {
            y -= points;
        }

        /** A new page when fewer than {@code needed} points are left above the bottom margin. */
        private void ensure(float needed) throws IOException {
            if (y - needed < MARGIN) {
                content.close();
                newPage();
            }
        }

        private void newPage() throws IOException {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            content = new PDPageContentStream(document, page);
            y = PDRectangle.A4.getHeight() - MARGIN;
        }

        private void text(String text, PDType1Font font, float size, float x, float baseline, Color color)
                throws IOException {
            if (text.isEmpty()) {
                return;
            }
            content.beginText();
            content.setFont(font, size);
            content.setNonStrokingColor(color);
            content.newLineAtOffset(x, baseline);
            content.showText(text);
            content.endText();
        }

        private PDImageXObject image(DeliveryReceipt.Image source) throws IOException {
            BufferedImage decoded = decode(source.bytes());
            return decoded == null ? null : JPEGFactory.createFromImage(document, decoded, JPEG_QUALITY);
        }
    }

    /**
     * The image decoded, subsampled to at most {@link #MAX_EDGE} px a side and flattened on white; null
     * when there are no bytes, no reader for them, or more pixels than {@link #MAX_SOURCE_PIXELS}.
     */
    static BufferedImage decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                long w = reader.getWidth(0);
                long h = reader.getHeight(0);
                if (w <= 0 || h <= 0 || w * h > MAX_SOURCE_PIXELS) {
                    return null;
                }
                int step = (int) Math.max(1, Math.ceil(Math.max(w, h) / (double) MAX_EDGE));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                BufferedImage read = reader.read(0, param);
                return flatten(read);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    private static BufferedImage flatten(BufferedImage source) {
        BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, source.getWidth(), source.getHeight());
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return rgb;
    }

    /** Greedy word wrap to {@code maxWidth} points; a single word longer than the line is cut. */
    static List<String> wrap(String text, PDType1Font font, float size, float maxWidth) throws IOException {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" +")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (font.getStringWidth(candidate) / 1000 * size <= maxWidth) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }
            String rest = word;
            while (font.getStringWidth(rest) / 1000 * size > maxWidth && rest.length() > 1) {
                int cut = rest.length() - 1;
                while (cut > 1 && font.getStringWidth(rest.substring(0, cut)) / 1000 * size > maxWidth) {
                    cut--;
                }
                lines.add(rest.substring(0, cut));
                rest = rest.substring(cut);
            }
            line.append(rest);
        }
        if (!line.isEmpty() || lines.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
