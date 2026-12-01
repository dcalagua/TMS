package com.ebim.tms.intelligence.application.documents;

import java.util.UUID;

/**
 * Optional ids naming what a read document should be compared with. Every one is resolved inside
 * the caller's company; none is sent to the model.
 *
 * @param tripId the trip the guide or invoice belongs to (plate, carrier, the ERP's documents)
 * @param orderId the order whose registered documents the guide is compared with
 * @param documentDeliveryId the document delivery whose signed copy («cargo») is being read
 * @param carrierId the carrier already chosen in the invoice form
 */
public record DocumentContext(UUID tripId, UUID orderId, UUID documentDeliveryId, UUID carrierId) {

    public static DocumentContext none() {
        return new DocumentContext(null, null, null, null);
    }
}
