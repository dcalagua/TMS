package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.planning.application.CodCollectionService.AdjustmentCommand;
import com.ebim.tms.planning.application.CodCollectionService.CollectionCommand;
import com.ebim.tms.planning.application.CodCollectionService.HandoverCommand;
import com.ebim.tms.planning.application.CodCollectionService.HandoverDecision;
import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.OrderDelivery;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.infrastructure.CodCollectionStore;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.CollectionRow;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.HandoverRow;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.NewCollection;
import com.ebim.tms.planning.infrastructure.OrderDeliveryRepository;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort.CashOnDeliveryTerms;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.storage.EvidenceStoragePort;
import com.ebim.tms.shared.storage.EvidenceStorageProperties;
import com.ebim.tms.shared.storage.StoredObject;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.util.unit.DataSize;

/**
 * The rules of cash on delivery (ADR-041 section 2) without a database: what a collection must satisfy,
 * what a correction may do, and the four eyes of the hand-over.
 */
class CodCollectionServiceTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID STOP = UUID.randomUUID();
    private static final UUID ORDER = UUID.randomUUID();
    private static final UUID CLERK = UUID.randomUUID();
    private static final UUID SUPERVISOR = UUID.randomUUID();
    private static final CompanyScope SCOPE = new CompanyScope(COMPANY, "C", "Company", "America/Lima",
            UUID.randomUUID(), "O", "Org", Set.of());

    private final CodCollectionStore store = mock(CodCollectionStore.class);
    private final CashOnDeliveryLookupPort terms = mock(CashOnDeliveryLookupPort.class);
    private final OrderDeliveryRepository deliveries = mock(OrderDeliveryRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final EvidenceStoragePort storage = mock(EvidenceStoragePort.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AuditActorProvider actors = mock(AuditActorProvider.class);
    private final Trip trip = mock(Trip.class);
    private final OrderDelivery delivery = mock(OrderDelivery.class);
    private final com.ebim.tms.shared.settings.CashOnDeliverySettingsPort settings =
            mock(com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.class);
    private final com.ebim.tms.planning.infrastructure.CollectionTaskStore tasks =
            mock(com.ebim.tms.planning.infrastructure.CollectionTaskStore.class);
    private CodCollectionService service;

    @BeforeEach
    void setUp() {
        EvidenceStorageProperties properties = new EvidenceStorageProperties(EvidenceStorageProperties.Mode.LOCAL,
                "/tmp/x", DataSize.ofMegabytes(5), List.of("image/jpeg", "image/png", "application/pdf"));
        service = new CodCollectionService(store, terms, deliveries, trips, storage, properties, audit, actors,
                Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC), settings, new CodOwnerLedger(store, mock(org.springframework.beans.factory.ObjectProvider.class)),
                tasks);
        when(settings.cashOnDeliverySettings(COMPANY))
                .thenReturn(com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.CashOnDeliverySettings.OFF);
        when(terms.lockTerms(ORDER, COMPANY)).thenCallRealMethod();
        when(trip.id()).thenReturn(TRIP);
        when(trip.shipmentNumber()).thenReturn("SH-1");
        when(trip.status()).thenReturn(TripStatus.IN_TRANSIT);
        when(trips.findByIdAndCompanyIdForUpdate(TRIP, COMPANY)).thenReturn(Optional.of(trip));
        when(trips.findByIdAndCompanyId(TRIP, COMPANY)).thenReturn(Optional.of(trip));
        when(terms.termsOf(Set.of(ORDER), COMPANY)).thenReturn(Map.of(ORDER, new CashOnDeliveryTerms(ORDER, "PEN",
                new BigDecimal("150.00"), List.of(CashPaymentMethod.CASH, CashPaymentMethod.YAPE_PLIN,
                        CashPaymentMethod.CREDIT))));
        when(delivery.tripId()).thenReturn(TRIP);
        when(delivery.tripStopId()).thenReturn(STOP);
        when(delivery.orderId()).thenReturn(ORDER);
        when(delivery.result()).thenReturn(DeliveryResult.DELIVERED);
        when(deliveries.findByCompanyIdAndTripStopIdAndOrderId(COMPANY, STOP, ORDER)).thenReturn(Optional.of(delivery));
        when(actors.requireAppUserId()).thenReturn(CLERK);
        when(store.insert(any())).thenAnswer(invocation -> saved(invocation.getArgument(0)));
    }

    @Test
    @DisplayName("a valid collection is stored as COLLECTION, in the order's currency, and audited")
    void collects() {
        service.collect(SCOPE, trip, STOP, ORDER, command(CashPaymentMethod.CASH, "100", null), CodCollectionService.Source.CARRIER_PORTAL);

        ArgumentCaptor<NewCollection> row = ArgumentCaptor.forClass(NewCollection.class);
        verify(store).insert(row.capture());
        assertThat(row.getValue().kind()).isEqualTo("COLLECTION");
        assertThat(row.getValue().currency()).isEqualTo("PEN");
        assertThat(row.getValue().amount()).isEqualByComparingTo("100.00");
        assertThat(row.getValue().source()).isEqualTo("CARRIER_PORTAL");
        assertThat(row.getValue().collectedAt()).isEqualTo(OffsetDateTime.parse("2026-12-01T15:00Z"));
        verify(audit).record(eq(SCOPE), any(), eq(TRIP), eq(com.ebim.tms.shared.audit.AuditAction.COD_COLLECTED), any());
    }

    @Test
    @DisplayName("refused: no terms, other currency, method not accepted, zero, three decimals")
    void refusesInvalid() {
        when(terms.termsOf(Set.of(ORDER), COMPANY)).thenReturn(Map.of());
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "10", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("nothing to collect");
        when(terms.termsOf(Set.of(ORDER), COMPANY)).thenReturn(Map.of(ORDER, new CashOnDeliveryTerms(ORDER, "PEN",
                new BigDecimal("150.00"), List.of(CashPaymentMethod.CASH, CashPaymentMethod.YAPE_PLIN))));
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "10", "USD")))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("PEN");
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CHECK, "10", null)))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("does not accept CHECK");
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "0", null)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "10.005", null)))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("two decimals");
        verify(store, never()).insert(any());
    }

    @Test
    @DisplayName("nothing is collected for goods not handed over, nor above the order's amount")
    void refusesNotDeliveredAndExcess() {
        when(delivery.result()).thenReturn(DeliveryResult.FAILED);
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "10", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("FAILED");
        when(deliveries.findByCompanyIdAndTripStopIdAndOrderId(COMPANY, STOP, ORDER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "10", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("Record the delivery");

        when(delivery.result()).thenReturn(DeliveryResult.PARTIAL);
        when(deliveries.findByCompanyIdAndTripStopIdAndOrderId(COMPANY, STOP, ORDER)).thenReturn(Optional.of(delivery));
        covered("130");
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.YAPE_PLIN, "20.01", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("more than this order asks");
        collect(command(CashPaymentMethod.YAPE_PLIN, "20", null));
        verify(store).insert(any());
    }

    @Test
    @DisplayName("a voucher must be an allowed image, and is stored through the evidence port")
    void voucher() {
        when(storage.isEnabled()).thenReturn(true);
        when(storage.store(eq(COMPANY), eq("image/png"), anyString(), any(), anyLong()))
                .thenReturn(new StoredObject(COMPANY + "/v.png", 10, "abc"));
        CollectionCommand pdf = new CollectionCommand(CashPaymentMethod.CASH, new BigDecimal("10"), null, null, null,
                null, new EvidenceUpload("application/pdf", "v.pdf", new ByteArrayInputStream(new byte[] {1})));
        assertThatThrownBy(() -> collect(pdf)).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("photo");
        CollectionCommand png = new CollectionCommand(CashPaymentMethod.CASH, new BigDecimal("10"), null, "OP-1", null,
                null, new EvidenceUpload("image/png", "v.png", new ByteArrayInputStream(new byte[] {1})));
        collect(png);
        ArgumentCaptor<NewCollection> row = ArgumentCaptor.forClass(NewCollection.class);
        verify(store).insert(row.capture());
        assertThat(row.getValue().voucherStorageKey()).isEqualTo(COMPANY + "/v.png");
        assertThat(row.getValue().reference()).isEqualTo("OP-1");
    }

    @Test
    @DisplayName("a correction needs a reason, never leaves less than nothing, and is the office's")
    void adjustments() {
        when(store.forTrip(COMPANY, TRIP)).thenReturn(List.of(row("COLLECTION", CashPaymentMethod.CASH, "100")));
        covered("100");
        assertThatThrownBy(() -> service.adjust(SCOPE, TRIP, ORDER,
                new AdjustmentCommand(CashPaymentMethod.CASH, new BigDecimal("-10"), " ", null)))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("reason");
        assertThatThrownBy(() -> service.adjust(SCOPE, TRIP, ORDER,
                new AdjustmentCommand(CashPaymentMethod.CASH, new BigDecimal("-101"), "typo", null)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.adjust(SCOPE, TRIP, ORDER,
                new AdjustmentCommand(CashPaymentMethod.YAPE_PLIN, new BigDecimal("-10"), "typo", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("YAPE_PLIN");
        assertThatThrownBy(() -> service.adjust(SCOPE, TRIP, ORDER,
                new AdjustmentCommand(CashPaymentMethod.CASH, new BigDecimal("51"), "typo", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("more than the order asks");
        service.adjust(SCOPE, TRIP, ORDER, new AdjustmentCommand(CashPaymentMethod.CASH, new BigDecimal("-10"),
                "Billete falso", null));
        ArgumentCaptor<NewCollection> row = ArgumentCaptor.forClass(NewCollection.class);
        verify(store).insert(row.capture());
        assertThat(row.getValue().kind()).isEqualTo("ADJUSTMENT");
        assertThat(row.getValue().source()).isEqualTo("OFFICE");
        assertThat(row.getValue().reason()).isEqualTo("Billete falso");
    }

    @Test
    @DisplayName("hand-over: the counter cannot confirm, a changed expectation refuses, a rejection needs a reason")
    void fourEyes() {
        UUID handover = UUID.randomUUID();
        HandoverRow pending = new HandoverRow(handover, TRIP, null, "PEN", new BigDecimal("100.00"),
                new BigDecimal("90.00"), new BigDecimal("-10.00"), "PENDING", null, CLERK,
                OffsetDateTime.parse("2026-12-01T14:00Z"), null, null, null, null, null, 0);
        when(store.findHandover(COMPANY, handover)).thenReturn(Optional.of(pending));
        when(store.handedInNet(COMPANY, TRIP, "PEN")).thenReturn(new BigDecimal("100.00"));

        assertThatThrownBy(() -> service.confirm(SCOPE, handover, new HandoverDecision(0L, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("cannot confirm");

        when(actors.requireAppUserId()).thenReturn(SUPERVISOR);
        assertThatThrownBy(() -> service.confirm(SCOPE, handover, new HandoverDecision(3L, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("changed since");
        when(store.handedInNet(COMPANY, TRIP, "PEN")).thenReturn(new BigDecimal("120.00"));
        assertThatThrownBy(() -> service.confirm(SCOPE, handover, new HandoverDecision(0L, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("Collections changed");
        when(store.handedInNet(COMPANY, TRIP, "PEN")).thenReturn(new BigDecimal("100.00"));
        when(store.confirm(eq(COMPANY), eq(handover), eq(0L), eq(SUPERVISOR), any())).thenReturn(true);
        assertThat(service.confirm(SCOPE, handover, new HandoverDecision(0L, null))).isEqualTo(TRIP);

        assertThatThrownBy(() -> service.reject(SCOPE, handover, new HandoverDecision(0L, "")))
                .isInstanceOf(InvalidRequestException.class);
        // The counter may reject their own count: refusing commits nothing (V67's asymmetry).
        when(actors.requireAppUserId()).thenReturn(CLERK);
        when(store.reject(eq(COMPANY), eq(handover), eq(0L), eq(CLERK), any(), eq("Conté mal"))).thenReturn(true);
        assertThat(service.reject(SCOPE, handover, new HandoverDecision(0L, "Conté mal"))).isEqualTo(TRIP);
    }

    @Test
    @DisplayName("hand-over: one live count per trip and currency, expected frozen from cash and cheques")
    void recordsHandover() {
        when(store.liveHandovers(COMPANY, TRIP, "PEN")).thenReturn(List.of());
        when(store.handedInNet(COMPANY, TRIP, "PEN")).thenReturn(new BigDecimal("100.00"));
        when(store.insertHandover(eq(COMPANY), eq(TRIP), any(), eq("PEN"), any(), any(), any(), eq(CLERK), any(),
                org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(invocation -> new HandoverRow(UUID.randomUUID(), TRIP, null, "PEN",
                        invocation.getArgument(4), invocation.getArgument(5),
                        ((BigDecimal) invocation.getArgument(5)).subtract(invocation.getArgument(4)), "PENDING", null,
                        CLERK, OffsetDateTime.now(), null, null, null, null, null, 0));
        service.recordHandover(SCOPE, TRIP, new HandoverCommand("pen", new BigDecimal("95.5"), null));
        verify(store).insertHandover(eq(COMPANY), eq(TRIP), any(), eq("PEN"), eq(new BigDecimal("100.00")),
                eq(new BigDecimal("95.50")), any(), eq(CLERK), any(), eq(0));

        when(store.liveHandovers(COMPANY, TRIP, "PEN")).thenReturn(List.of(handover("PENDING", "100.00", 0)));
        assertThatThrownBy(() -> service.recordHandover(SCOPE, TRIP, new HandoverCommand("PEN", BigDecimal.TEN, null)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.recordHandover(SCOPE, TRIP, new HandoverCommand("PEN",
                new BigDecimal("-1"), null))).isInstanceOf(InvalidRequestException.class);

        when(trip.status()).thenReturn(TripStatus.CONFIRMED);
        assertThatThrownBy(() -> service.recordHandover(SCOPE, TRIP, new HandoverCommand("PEN", BigDecimal.TEN, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("on the road");
    }

    @Test
    @DisplayName("V98: with cod_collect_on_failed_delivery a FAILED delivery may be collected, still within the terms")
    void collectsOnFailedDeliveryWhenAllowed() {
        when(delivery.result()).thenReturn(DeliveryResult.FAILED);
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "10", null)))
                .isInstanceOf(com.ebim.tms.shared.api.CodFeatureDisabledException.class);
        when(settings.cashOnDeliverySettings(COMPANY)).thenReturn(
                new com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.CashOnDeliverySettings(true, false));
        covered("100");
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "50.01", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("more than this order asks");
        collect(command(CashPaymentMethod.CASH, "50", null));
        verify(store).insert(any());
        // NOT_ATTEMPTED stays refused whatever the switch says.
        when(delivery.result()).thenReturn(DeliveryResult.NOT_ATTEMPTED);
        assertThatThrownBy(() -> collect(command(CashPaymentMethod.CASH, "1", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("NOT_ATTEMPTED");
    }

    @Test
    @DisplayName("V98 (E13): the order's terms are locked before the ceiling is read")
    void locksTheTermsFirst() {
        collect(command(CashPaymentMethod.CASH, "10", null));
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(terms, store);
        order.verify(terms).lockTerms(ORDER, COMPANY);
        order.verify(store).coveredByOrders(eq(COMPANY), any(), org.mockito.ArgumentMatchers.isNull());
        order.verify(store).insert(any());
    }

    @Test
    @DisplayName("V98 (E11): after a confirmed count, a supplementary count expects only what came after it")
    void supplementaryHandover() {
        when(store.liveHandovers(COMPANY, TRIP, "PEN")).thenReturn(List.of(handover("CONFIRMED", "100.00", 0)));
        when(store.handedInNet(COMPANY, TRIP, "PEN")).thenReturn(new BigDecimal("100.00"));
        assertThatThrownBy(() -> service.recordHandover(SCOPE, TRIP, new HandoverCommand("PEN", BigDecimal.TEN, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already handed over");

        when(store.handedInNet(COMPANY, TRIP, "PEN")).thenReturn(new BigDecimal("130.00"));
        when(store.insertHandover(eq(COMPANY), eq(TRIP), any(), eq("PEN"), any(), any(), any(), eq(CLERK), any(),
                org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(invocation -> new HandoverRow(UUID.randomUUID(), TRIP, null, "PEN",
                        invocation.getArgument(4), invocation.getArgument(5),
                        ((BigDecimal) invocation.getArgument(5)).subtract(invocation.getArgument(4)), "PENDING", null,
                        CLERK, OffsetDateTime.now(), null, null, null, null, null, 0, invocation.getArgument(9)));
        service.recordHandover(SCOPE, TRIP, new HandoverCommand("PEN", new BigDecimal("30"), null));
        verify(store).insertHandover(eq(COMPANY), eq(TRIP), any(), eq("PEN"), eq(new BigDecimal("30.00")),
                eq(new BigDecimal("30.00")), any(), eq(CLERK), any(), eq(1));
    }

    @Test
    @DisplayName("V98: a task is collected only with the switch on, on its stop, once reached, within its amount")
    void collectsTasks() {
        UUID task = UUID.randomUUID();
        com.ebim.tms.planning.domain.TripStop stop = mock(com.ebim.tms.planning.domain.TripStop.class);
        when(stop.id()).thenReturn(STOP);
        when(stop.executionStatus()).thenReturn(com.ebim.tms.planning.domain.StopExecutionStatus.ARRIVED);
        when(trip.stops()).thenReturn(List.of(stop));
        when(tasks.lock(COMPANY, task)).thenReturn(true);
        when(tasks.find(COMPANY, task)).thenReturn(Optional.of(taskRow(task, TRIP, STOP)));
        CollectionCommand cash = command(CashPaymentMethod.CASH, "200", null);

        assertThatThrownBy(() -> service.collectTask(SCOPE, trip, STOP, task, cash,
                CodCollectionService.Source.CARRIER_PORTAL))
                .isInstanceOf(com.ebim.tms.shared.api.CodFeatureDisabledException.class);
        when(settings.cashOnDeliverySettings(COMPANY)).thenReturn(
                new com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.CashOnDeliverySettings(false, true));
        assertThatThrownBy(() -> service.collectTask(SCOPE, trip, UUID.randomUUID(), task, cash,
                CodCollectionService.Source.CARRIER_PORTAL))
                .isInstanceOf(com.ebim.tms.shared.api.ResourceNotFoundException.class);
        when(store.coveredByTasks(eq(COMPANY), any(), any())).thenReturn(Map.of(task, new BigDecimal("400.00")));
        assertThatThrownBy(() -> service.collectTask(SCOPE, trip, STOP, task, cash,
                CodCollectionService.Source.CARRIER_PORTAL))
                .isInstanceOf(ConflictException.class).hasMessageContaining("more than this task asks");
        assertThatThrownBy(() -> service.collectTask(SCOPE, trip, STOP, task,
                command(CashPaymentMethod.CREDIT, "10", null), CodCollectionService.Source.CARRIER_PORTAL))
                .isInstanceOf(InvalidRequestException.class);
        when(stop.executionStatus()).thenReturn(com.ebim.tms.planning.domain.StopExecutionStatus.PENDING);
        assertThatThrownBy(() -> service.collectTask(SCOPE, trip, STOP, task,
                command(CashPaymentMethod.CASH, "100", null), CodCollectionService.Source.CARRIER_PORTAL))
                .isInstanceOf(ConflictException.class).hasMessageContaining("not been reached");
        when(stop.executionStatus()).thenReturn(com.ebim.tms.planning.domain.StopExecutionStatus.ARRIVED);
        service.collectTask(SCOPE, trip, STOP, task, command(CashPaymentMethod.CASH, "100", null),
                CodCollectionService.Source.CARRIER_PORTAL);
        ArgumentCaptor<NewCollection> row = ArgumentCaptor.forClass(NewCollection.class);
        verify(store).insert(row.capture());
        assertThat(row.getValue().orderId()).isNull();
        assertThat(row.getValue().collectionTaskId()).isEqualTo(task);
    }

    private void covered(String amount) {
        when(store.coveredByOrders(eq(COMPANY), any(), any())).thenReturn(Map.of(ORDER, new BigDecimal(amount)));
    }

    private static HandoverRow handover(String status, String expected, int supplement) {
        boolean confirmed = "CONFIRMED".equals(status);
        return new HandoverRow(UUID.randomUUID(), TRIP, null, "PEN", new BigDecimal(expected), new BigDecimal(expected),
                BigDecimal.ZERO, status, null, CLERK, OffsetDateTime.parse("2026-12-01T14:00Z"),
                confirmed ? SUPERVISOR : null, confirmed ? OffsetDateTime.parse("2026-12-01T14:10Z") : null, null, null,
                null, 1, supplement);
    }

    private static com.ebim.tms.planning.infrastructure.CollectionTaskStore.TaskRow taskRow(UUID id, UUID tripId,
            UUID stopId) {
        return new com.ebim.tms.planning.infrastructure.CollectionTaskStore.TaskRow(id, UUID.randomUUID(), "Bodega",
                "INVOICE", "F001-1", "PEN", new BigDecimal("500.00"),
                List.of(CashPaymentMethod.CASH, CashPaymentMethod.YAPE_PLIN), null,
                java.time.LocalDate.parse("2026-12-01"), null, "OFFICE", null, null, "OPEN", null, null, tripId, stopId,
                "AUTO", OffsetDateTime.parse("2026-12-01T10:00Z"), 0, OffsetDateTime.parse("2026-12-01T10:00Z"),
                OffsetDateTime.parse("2026-12-01T10:00Z"), BigDecimal.ZERO, "SH-1", "IN_TRANSIT",
                java.time.LocalDate.parse("2026-12-01"));
    }

    private void collect(CollectionCommand command) {
        service.collect(SCOPE, trip, STOP, ORDER, command, CodCollectionService.Source.CARRIER_PORTAL);
    }

    private static CollectionCommand command(CashPaymentMethod method, String amount, String currency) {
        return new CollectionCommand(method, new BigDecimal(amount), currency, null, null, null, null);
    }

    private static CollectionRow row(String kind, CashPaymentMethod method, String amount) {
        return new CollectionRow(UUID.randomUUID(), TRIP, STOP, ORDER, kind, method, "PEN", new BigDecimal(amount),
                null, null, null, OffsetDateTime.parse("2026-12-01T14:00Z"), "CARRIER_PORTAL", CLERK, null, null, null,
                OffsetDateTime.parse("2026-12-01T14:00Z"));
    }

    private static CollectionRow saved(NewCollection row) {
        return new CollectionRow(UUID.randomUUID(), row.tripId(), row.tripStopId(), row.orderId(), row.kind(),
                row.method(), row.currency(), row.amount(), row.reference(), row.notes(), row.reason(),
                row.collectedAt(), row.source(), row.recordedBy(), row.voucherStorageKey(), row.voucherContentType(),
                row.voucherSizeBytes(), OffsetDateTime.parse("2026-12-01T15:00Z"));
    }
}
