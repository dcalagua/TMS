package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.ExternalDispatchOrderStorePort;
import com.ebim.tms.planning.application.port.ExternalDispatchStorePort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.application.port.WarehouseMilestoneStorePort;
import com.ebim.tms.planning.domain.DispatchVerificationStatus;
import com.ebim.tms.planning.domain.ExternalDispatch;
import com.ebim.tms.planning.domain.ExternalDispatchOrder;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads for the trip workspace's warehouse card and for the raw document behind it. */
@Service
public class TripWarehouseQueryService {

    private final TripStorePort tripStore;
    private final ExternalDispatchStorePort dispatches;
    private final ExternalDispatchOrderStorePort dispatchOrders;
    private final WarehouseMilestoneStorePort milestones;
    private final CompanySettingsPort companySettings;
    private final ExternalDispatchService externalDispatchService;

    public TripWarehouseQueryService(TripStorePort tripStore, ExternalDispatchStorePort dispatches,
            ExternalDispatchOrderStorePort dispatchOrders, WarehouseMilestoneStorePort milestones,
            CompanySettingsPort companySettings, ExternalDispatchService externalDispatchService) {
        this.tripStore = tripStore;
        this.dispatches = dispatches;
        this.dispatchOrders = dispatchOrders;
        this.milestones = milestones;
        this.companySettings = companySettings;
        this.externalDispatchService = externalDispatchService;
    }

    @Transactional(readOnly = true)
    public TripWarehouseView forTrip(CompanyScope scope, UUID tripId) {
        Trip trip = tripStore.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        List<ExternalDispatch> documents = dispatches.findByCompanyIdAndTripIdOrderByReceivedAtDesc(scope.companyId(),
                trip.id());
        Map<UUID, List<ExternalDispatchOrder>> ordersByDocument = documents.isEmpty()
                ? Map.of()
                : dispatchOrders.findByCompanyIdAndExternalDispatchIdIn(scope.companyId(),
                        documents.stream().map(ExternalDispatch::id).toList()).stream()
                        .collect(Collectors.groupingBy(ExternalDispatchOrder::externalDispatchId));

        return new TripWarehouseView(trip.id(), trip.shipmentNumber(),
                companySettings.settingsOf(scope.companyId()).dispatchConfirmationMode(),
                trip.dispatchSource(), trip.actualDepartureAt(),
                derivedVerification(documents),
                documents.stream().map(document -> toView(document, ordersByDocument.getOrDefault(document.id(),
                List.of())))
                        .toList(),
                milestones.findByCompanyIdAndTripIdOrderByOccurredAtAsc(scope.companyId(), trip.id()).stream()
                        .map(milestone -> new TripWarehouseView.Milestone(
                                TripWarehouseView.MilestoneType.valueOf(milestone.milestoneType()), milestone.eventId(),
                                milestone.loadReference(), milestone.warehouseCode(), milestone.occurredAt(),
                                milestone.receivedAt()))
                        .toList());
    }

    /** The document exactly as received, for a person who needs to read what the warehouse sent. */
    @Transactional(readOnly = true)
    public String rawDocument(CompanyScope scope, UUID tripId, UUID documentId) {
        return dispatches.findByIdAndCompanyId(documentId, scope.companyId())
                .filter(document -> tripId.equals(document.tripId()))
                .map(ExternalDispatch::rawPayload)
                .orElseThrow(() -> new ResourceNotFoundException("Dispatch document not found."));
    }

    /** ADR-013 section 2: a trip's verification is derived from its current documents, never stored. */
    static DispatchVerificationStatus derivedVerification(List<ExternalDispatch> documents) {
        List<ExternalDispatch> current = documents.stream().filter(ExternalDispatch::isCurrent).toList();
        if (current.isEmpty()) {
            return DispatchVerificationStatus.UNVERIFIED;
        }
        if (current.stream().anyMatch(document -> document.verificationStatus() == DispatchVerificationStatus.MISMATCH)) {
            return DispatchVerificationStatus.MISMATCH;
        }
        return current.stream().anyMatch(document -> document.verificationStatus() == DispatchVerificationStatus.OVERRIDDEN)
                ? DispatchVerificationStatus.OVERRIDDEN
                : DispatchVerificationStatus.MATCHED;
    }

    private TripWarehouseView.Document toView(ExternalDispatch document, List<ExternalDispatchOrder> orders) {
        return new TripWarehouseView.Document(document.id(), document.sourceSystem(), document.dispatchReference(),
                document.revision(), document.isCurrent(), document.outcome(),
                document.verificationStatus(), document.loadReference(), document.warehouseCode(),
                document.actualDispatchAt(), document.carrierCode(), document.carrierName(),
                document.vehicleLicensePlate(), document.vehicleTrailerPlate(), document.driverName(), document.driverDocumentNumber(),
                document.sealNumber(), document.transportDocumentNumber(), document.totalHandlingUnits(),
                document.totalWeightKg(), document.totalVolumeM3(), document.receivedAt(),
                externalDispatchService.fromJson(document.discrepancies()),
                orders.stream().map(order -> new TripWarehouseView.Order(order.orderId(), order.externalSource(),
                        order.externalReference(), order.warehouseOrderNumber(), order.status(), order.handlingUnits(),
                        order.weightKg(), order.volumeM3(), order.matchResult(), order.stacks(),
                        order.effectiveVolumeM3(), order.loadingMeters(), order.geometryReason())).toList());
    }
}
