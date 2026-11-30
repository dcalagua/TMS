package com.ebim.tms.intelligence.application.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Security review 2026-11-30, NS-04: a photo's header cannot make the server allocate an unbounded raster. */
class DocumentFileBoundsTest {

    @Test
    @DisplayName("a tiny PNG declaring 30000 x 30000 pixels is refused before it is decoded")
    void pixelBombIsRefused() throws IOException {
        byte[] bomb = pngDeclaring(30_000, 30_000);
        assertThat(bomb.length).isLessThan(1024);

        assertThatThrownBy(() -> DocumentFile.of(bomb, "bomb.png"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dimensions");
    }

    @Test
    @DisplayName("a large but honest photo is still read and reduced to the model's long edge")
    void honestPhotoIsReduced() throws IOException {
        BufferedImage wide = new BufferedImage(6000, 400, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(wide, "png", out);

        DocumentFile file = DocumentFile.of(out.toByteArray(), "wide.png");

        assertThat(file.mediaType()).isEqualTo("image/jpeg");
        byte[] reduced = DocumentFile.reduce(out.toByteArray());
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(reduced));
        assertThat(Math.max(decoded.getWidth(), decoded.getHeight())).isEqualTo(DocumentFile.MAX_EDGE);
    }

    /** A valid PNG header (IHDR) declaring the given size, with a token IDAT - a few hundred bytes. */
    private static byte[] pngDeclaring(int width, int height) throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        ByteArrayOutputStream ihdr = new ByteArrayOutputStream();
        DataOutputStream header = new DataOutputStream(ihdr);
        header.writeInt(width);
        header.writeInt(height);
        header.writeByte(8); // bit depth
        header.writeByte(0); // greyscale
        header.writeByte(0);
        header.writeByte(0);
        header.writeByte(0);
        chunk(png, "IHDR", ihdr.toByteArray());
        Deflater deflater = new Deflater();
        deflater.setInput(new byte[1024]);
        deflater.finish();
        byte[] buffer = new byte[256];
        int length = deflater.deflate(buffer);
        deflater.end();
        byte[] idat = new byte[length];
        System.arraycopy(buffer, 0, idat, 0, length);
        chunk(png, "IDAT", idat);
        chunk(png, "IEND", new byte[0]);
        return png.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream png, String type, byte[] data) throws IOException {
        DataOutputStream out = new DataOutputStream(png);
        out.writeInt(data.length);
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.write(typeBytes);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.writeInt((int) crc.getValue());
    }
}
