package com.ebim.tms.shared.reference;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The facts of a handed-over delivery that the «Constancia de entrega» PDF is printed from
 * (V93, ADR-041 section 3), asked by {@code orders} for the customer tracking link and answered by
 * {@code planning}, which owns the delivery, its evidence and its collections.
 *
 * <p>Plain values only - names of enums - and the images as bytes: the caller lays them out, it never
 * learns a storage key. The carrier, vehicle and driver ids are for the caller's own lookups and are
 * never printed.
 */
public interface ProofOfDeliveryPort {

    /**
     * The most recent DELIVERED or PARTIAL result recorded for the order, with what proves it. Empty
     * while the order has not been handed over, or when it belongs to another company.
     */
    Optional<ProofOfDeliveryRecord> latestHandoverOf(UUID orderId, UUID companyId);

    /**
     * @param result a {@code DeliveryResult} name: DELIVERED or PARTIAL
     * @param photos the delivery photos that are images, oldest first, at most {@link #MAX_PHOTOS}
     * @param signature the captured signature image, or null
     * @param videoCount videos attached to the delivery - not printable, only counted
     * @param collections what was collected for the order on this trip, net per method
     */
    record ProofOfDeliveryRecord(
            String result,
            LocalDate planningDate,
            OffsetDateTime arrivedAt,
            OffsetDateTime deliveredAt,
            OffsetDateTime departedAt,
            String receiverName,
            UUID carrierId,
            UUID vehicleId,
            String shipmentNumber,
            List<EvidenceImage> photos,
            EvidenceImage signature,
            int videoCount,
            List<CollectedLine> collections) {

        public static final int MAX_PHOTOS = 6;

        public ProofOfDeliveryRecord {
            photos = List.copyOf(photos);
            collections = List.copyOf(collections);
        }
    }

    /** One image of the evidence store, read whole. */
    record EvidenceImage(String contentType, byte[] bytes) {
    }

    /** The net collected with one method. */
    record CollectedLine(CashPaymentMethod method, String currency, BigDecimal amount) {
    }
}
