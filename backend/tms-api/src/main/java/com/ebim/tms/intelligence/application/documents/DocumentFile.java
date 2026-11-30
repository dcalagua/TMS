package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.ContextHash;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PayloadTooLargeException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * An uploaded document, checked and made ready for the model: the type is decided by the file's
 * own first bytes (never by the name or the declared content type), the size is bounded, and a
 * large photo is reduced to what the model reads anyway (2576 px on the long edge) so a 12 MP phone
 * picture does not cost three times the tokens or exceed the provider's per-image ceiling.
 *
 * <p>Nothing here is stored: the bytes live for the request and are gone (ADR-035 §5; ADR-006 keeps
 * evidence, and a document read to pre-fill a form is not evidence until a person saves it).
 *
 * @param sha256 of the bytes as uploaded - the cache key's document part
 */
public record DocumentFile(AiContent content, String mediaType, int bytes, String sha256) {

    public static final int MAX_BYTES = 10 * 1024 * 1024;
    /** The model's high-resolution ceiling; a larger image is scaled down to it. */
    static final int MAX_EDGE = 2576;
    /** Above this an image is re-encoded even if small enough in pixels (provider limit is 5 MB). */
    static final int REENCODE_ABOVE_BYTES = 3_750_000;
    static final int PROVIDER_IMAGE_LIMIT = 5 * 1024 * 1024;
    /** Above this a photo is refused before it is decoded (NS-04): a 50 MP camera is well inside it. */
    static final long MAX_PIXELS = 60_000_000L;
    static final int MAX_DECLARED_EDGE = 16_000;

    public static DocumentFile of(byte[] data, String filename) {
        if (data == null || data.length == 0) {
            throw new InvalidRequestException("The file is empty.");
        }
        if (data.length > MAX_BYTES) {
            throw new PayloadTooLargeException("The document exceeds 10 MB.");
        }
        String sha = HexFormat.of().formatHex(sha256(data));
        String mediaType = sniff(data);
        if (mediaType == null) {
            throw new InvalidRequestException("Unsupported file: send a JPEG, PNG, WebP or GIF photo, or a PDF.");
        }
        if ("application/pdf".equals(mediaType)) {
            return new DocumentFile(AiContent.pdf(Base64.getEncoder().encodeToString(data), safeTitle(filename)),
                    mediaType, data.length, sha);
        }
        byte[] image = data;
        String imageType = mediaType;
        byte[] reduced = reduce(data);
        if (reduced != null) {
            image = reduced;
            imageType = "image/jpeg";
        }
        if (image.length > PROVIDER_IMAGE_LIMIT) {
            throw new PayloadTooLargeException("The photo is too large to read; send it as a JPEG under 5 MB.");
        }
        return new DocumentFile(AiContent.image(imageType, Base64.getEncoder().encodeToString(image)), imageType,
                image.length, sha);
    }

    /** The media type the first bytes prove, or {@code null}. */
    static String sniff(byte[] data) {
        if (data.length >= 5 && data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F' && data[4] == '-') {
            return "application/pdf";
        }
        if (data.length >= 3 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (data.length >= 8 && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return "image/png";
        }
        if (data.length >= 6 && data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8') {
            return "image/gif";
        }
        if (data.length >= 12 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    /**
     * A JPEG of at most {@link #MAX_EDGE} px on the long edge, or {@code null} when the image is
     * already small enough or the JDK cannot decode it (WebP): then the original goes as it is.
     */
    static byte[] reduce(byte[] data) {
        BufferedImage source;
        try {
            source = decodeBounded(data);
        } catch (IOException | RuntimeException undecodable) {
            if (undecodable instanceof InvalidRequestException refused) {
                throw refused;
            }
            return null;
        }
        if (source == null) {
            return null;
        }
        int longEdge = Math.max(source.getWidth(), source.getHeight());
        if (longEdge <= MAX_EDGE && data.length <= REENCODE_ABOVE_BYTES) {
            return null;
        }
        double scale = Math.min(1.0, (double) MAX_EDGE / longEdge);
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, java.awt.Color.WHITE, null);
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            if (!writers.hasNext()) {
                return null;
            }
            ImageWriter writer = writers.next();
            try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(stream);
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(0.85f);
                writer.write(null, new IIOImage(target, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException failed) {
            return null;
        }
    }

    /**
     * Decodes the image without ever allocating the raster its header merely claims (security review
     * 2026-11-30, NS-04). A few kilobytes of PNG can declare 30000 x 30000 pixels; {@code ImageIO.read}
     * would try to allocate gigabytes on the heap every tenant shares and die with an
     * {@link OutOfMemoryError} that nothing catches. The dimensions are read from the header first and
     * refused above {@link #MAX_PIXELS}; what is admitted is decoded subsampled, so the raster is never
     * much larger than the {@link #MAX_EDGE} it is about to be scaled to.
     *
     * @return the decoded image, or {@code null} when no JDK reader handles the format (WebP)
     * @throws InvalidRequestException when the declared dimensions are out of bounds
     */
    static BufferedImage decodeBounded(byte[] data) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (in == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_DECLARED_EDGE || height > MAX_DECLARED_EDGE
                        || (long) width * height > MAX_PIXELS) {
                    throw new InvalidRequestException("The photo's dimensions are too large to read; send a photo"
                            + " of at most " + (MAX_PIXELS / 1_000_000) + " megapixels.");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int step = Math.max(1, Math.max(width, height) / MAX_EDGE);
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private static byte[] sha256(byte[] data) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(data);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** A PDF title for the model: the file name without path, or nothing. Never a person's data. */
    private static String safeTitle(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }
        String name = filename.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        return name.length() > 100 ? name.substring(0, 100) : name;
    }

    /** For the cache key. */
    String situation(ReadableDocumentType type) {
        return ContextHash.of(DocumentExtractionPrompt.VERSION + '|' + type + '|' + sha256);
    }

    @Override
    public String toString() {
        return "DocumentFile[" + mediaType + ", " + bytes + " bytes]";
    }
}
