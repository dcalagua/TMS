package com.ebim.tms.shared.pdf;

import java.util.List;
import java.util.Objects;

/**
 * What a «Constancia de entrega» says, already in words (ADR-041 section 3). The renderer
 * ({@link DeliveryReceiptPdf}) lays it out and decides nothing: which facts a reader may see - a masked
 * plate, a receiver's first name, no internal id - is the caller's rule, applied before this is built.
 *
 * @param title the document's name, «Constancia de entrega»
 * @param issuer who issues it - the company's name
 * @param headline what it is about, top right: «Pedido PED-4587»
 * @param outcome the result in words: «Entregado», «Entrega parcial»
 * @param fields label and value rows, in reading order
 * @param collections the cash-on-delivery rows (method, amount), empty when nothing was collected
 * @param photos the delivery photos, already read
 * @param signature the signature image, or null
 * @param signatureCaption the line under the signature
 * @param remarks short lines printed after the evidence - «1 video adjunto: no se imprime.»
 * @param footer the last line - when and by what it was generated
 */
public record DeliveryReceipt(
        String title,
        String issuer,
        String headline,
        String outcome,
        List<Field> fields,
        List<Field> collections,
        List<Image> photos,
        Image signature,
        String signatureCaption,
        List<String> remarks,
        String footer) {

    public DeliveryReceipt {
        Objects.requireNonNull(title, "title");
        fields = List.copyOf(fields);
        collections = List.copyOf(collections);
        photos = List.copyOf(photos);
        remarks = List.copyOf(remarks);
    }

    /** One label and its value; a null value prints a dash. */
    public record Field(String label, String value) {
    }

    /** An image as stored: its declared type and its bytes. Anything the JDK cannot decode is skipped. */
    public record Image(String contentType, byte[] bytes) {
    }
}
