package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.CodCollectionStorePort;
import com.ebim.tms.planning.application.port.DeliveryEvidenceStorePort;
import com.ebim.tms.planning.application.port.OrderDeliveryStorePort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.DeliveryEvidence;
import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.EvidenceType;
import com.ebim.tms.planning.domain.OrderDelivery;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.shared.reference.CashCollectionLookupPort;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort;
import com.ebim.tms.shared.storage.EvidenceStoragePort;
import com.ebim.tms.shared.storage.StoredObjectContent;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planning's answers about a handed-over delivery (ADR-041): the facts the «Constancia de entrega» PDF
 * is printed from ({@link ProofOfDeliveryPort}) and what was collected for the customer's «Entregado»
 * message ({@link CashCollectionLookupPort}).
 *
 * <p>Images are read whole from the evidence store, at most {@link ProofOfDeliveryPort.ProofOfDeliveryRecord#MAX_PHOTOS}
 * photos and one signature, each skipped above {@value #MAX_IMAGE_BYTES} bytes or when the store cannot
 * open it: a receipt with a missing photo is better than no receipt. Videos are only counted.
 */
@Service
public class ProofOfDeliveryService implements ProofOfDeliveryPort, CashCollectionLookupPort {

    static final long MAX_IMAGE_BYTES = 15L * 1024 * 1024;
    private static final Set<DeliveryResult> HANDED_OVER = EnumSet.of(DeliveryResult.DELIVERED, DeliveryResult.PARTIAL);

    private final OrderDeliveryStorePort deliveries;
    private final DeliveryEvidenceStorePort evidence;
    private final TripStorePort trips;
    private final EvidenceStoragePort storage;
    private final CodCollectionStorePort collections;
    private final CodCollectionService codCollections;

    public ProofOfDeliveryService(OrderDeliveryStorePort deliveries, DeliveryEvidenceStorePort evidence,
            TripStorePort trips, EvidenceStoragePort storage, CodCollectionStorePort collections,
            CodCollectionService codCollections) {
        this.codCollections = codCollections;
        this.deliveries = deliveries;
        this.evidence = evidence;
        this.trips = trips;
        this.storage = storage;
        this.collections = collections;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProofOfDeliveryRecord> latestHandoverOf(UUID orderId, UUID companyId) {
        Optional<OrderDelivery> latest = deliveries.findByCompanyIdAndOrderIdIn(companyId, Set.of(orderId)).stream()
                .filter(delivery -> HANDED_OVER.contains(delivery.result()))
                .max(Comparator.comparing(OrderDelivery::recordedAt, Comparator.nullsFirst(Comparator.naturalOrder())));
        if (latest.isEmpty()) {
            return Optional.empty();
        }
        OrderDelivery delivery = latest.get();
        Optional<Trip> foundTrip = trips.findByIdAndCompanyId(delivery.tripId(), companyId);
        if (foundTrip.isEmpty()) {
            return Optional.empty();
        }
        Trip trip = foundTrip.get();
        TripStop stop = trip.stops().stream().filter(candidate -> candidate.id().equals(delivery.tripStopId()))
                .findFirst().orElse(null);

        List<DeliveryEvidence> artefacts =
                evidence.findByCompanyIdAndOrderDeliveryIdInOrderByUploadedAtAsc(companyId, List.of(delivery.id()));
        List<EvidenceImage> photos = new ArrayList<>();
        EvidenceImage signature = null;
        int videos = 0;
        for (DeliveryEvidence artefact : artefacts) {
            if (artefact.evidenceType() == EvidenceType.VIDEO) {
                videos++;
                continue;
            }
            if (!isImage(artefact)) {
                continue;
            }
            if (artefact.evidenceType() == EvidenceType.PHOTO && photos.size() < ProofOfDeliveryRecord.MAX_PHOTOS) {
                read(companyId, artefact).ifPresent(photos::add);
            } else if (artefact.evidenceType() == EvidenceType.SIGNATURE) {
                // The newest signature wins: a re-signed delivery replaces the scribble.
                EvidenceImage read = read(companyId, artefact).orElse(null);
                signature = read != null ? read : signature;
            }
        }

        List<CollectedLine> collected = collections.netByMethod(companyId, orderId, delivery.tripId()).stream()
                .map(total -> new CollectedLine(total.method(), total.currency(), total.amount()))
                .toList();
        return Optional.of(new ProofOfDeliveryRecord(delivery.result().name(), trip.planningDate(),
                stop == null ? null : stop.actualArrivalAt(), delivery.deliveredAt(),
                stop == null ? null : stop.actualDepartureAt(), delivery.receiverName(),
                trip.carrierId() != null ? trip.carrierId() : trip.acceptedCarrierId(), trip.vehicleId(),
                trip.shipmentNumber(), photos, signature, videos, collected));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CollectedAmount> collectedFor(UUID orderId, UUID tripId, UUID companyId) {
        List<CodCollectionStorePort.MethodTotal> totals = collections.netByMethod(companyId, orderId, tripId);
        if (totals.isEmpty()) {
            return Optional.empty();
        }
        String currency = totals.get(0).currency();
        BigDecimal paid = totals.stream().filter(total -> total.currency().equals(currency) && total.method().isMoney())
                .map(CodCollectionStorePort.MethodTotal::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = totals.stream()
                .filter(total -> total.currency().equals(currency) && total.method() == CashPaymentMethod.CREDIT)
                .map(CodCollectionStorePort.MethodTotal::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (paid.signum() <= 0 && credit.signum() <= 0) {
            return Optional.empty();
        }
        return Optional.of(new CollectedAmount(currency, paid, credit,
                totals.stream().filter(total -> total.amount().signum() > 0)
                        .map(CodCollectionStorePort.MethodTotal::method).toList()));
    }

    /** V95 (ADR-043): the same net the collection ceiling uses - {@link CodCollectionService#coveredFor}. */
    @Override
    @Transactional(readOnly = true)
    public BigDecimal coveredFor(UUID orderId, UUID companyId) {
        return codCollections.coveredFor(companyId, orderId);
    }

    /** V98 (ADR-046, E14): any row of the ledger for the order, read as the office (owner scope). */
    @Override
    @Transactional(readOnly = true)
    public boolean anyCollectionFor(UUID orderId, UUID companyId) {
        return codCollections.anyCollectionFor(companyId, orderId);
    }

    private static boolean isImage(DeliveryEvidence artefact) {
        return artefact.contentType() != null
                && artefact.contentType().toLowerCase(Locale.ROOT).startsWith("image/");
    }

    private Optional<EvidenceImage> read(UUID companyId, DeliveryEvidence artefact) {
        if (!storage.isEnabled() || artefact.sizeBytes() > MAX_IMAGE_BYTES) {
            return Optional.empty();
        }
        try {
            StoredObjectContent content = storage.open(companyId, artefact.storageKey());
            try (InputStream stream = content.stream()) {
                return Optional.of(new EvidenceImage(artefact.contentType(), stream.readNBytes((int) MAX_IMAGE_BYTES)));
            }
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }
}
