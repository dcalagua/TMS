package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.CollectionTaskViews.AssignmentSource;
import com.ebim.tms.planning.application.CollectionTaskViews.DocumentType;
import com.ebim.tms.planning.application.CollectionTaskViews.TaskCollectionView;
import com.ebim.tms.planning.application.CollectionTaskViews.TaskListView;
import com.ebim.tms.planning.application.CollectionTaskViews.TaskSource;
import com.ebim.tms.planning.application.CollectionTaskViews.TaskView;
import com.ebim.tms.planning.application.CollectionTaskViews.TripCandidateView;
import com.ebim.tms.planning.application.port.CodCollectionStorePort;
import com.ebim.tms.planning.application.port.CollectionTaskStorePort;
import com.ebim.tms.planning.application.port.CollectionTaskStorePort.TaskChange;
import com.ebim.tms.planning.application.port.CollectionTaskStorePort.TaskRow;
import com.ebim.tms.planning.application.port.CollectionTaskStorePort.TripCandidate;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.shared.api.CodFeatureDisabledException;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.reference.CollectionTaskIntakePort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.DriverLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CashOnDeliverySettingsPort;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Collection tasks (V98, ADR-046): a debt the customer pays the driver at a stop without a delivery - an
 * earlier invoice, a receipt, a debit note. The office types them, the ERP sends them
 * ({@link CollectionTaskIntakePort}), and each lands on a trip that stops at the customer's location.
 *
 * <p><b>Only when the company switched on {@code cod_collect_without_delivery}</b>: creating, editing and
 * assigning are refused otherwise ({@code cod-feature-disabled}); reading, cancelling and unassigning stay
 * open, so a company that switches off can still clean up.
 *
 * <p><b>Assignment.</b> Automatically, to the earliest unfinished trip (draft, confirmed, ready or on the road)
 * with a stop at the task's destination, planned on or after its {@code collectFrom} day - when the task is
 * created or edited, and when a trip is confirmed ({@link #assignToConfirmedTrip}); a task still on a trip
 * that finished or was cancelled without collecting it in full is free to move on. Or by hand («Asignar al
 * viaje»), to any unfinished trip with such a stop.
 *
 * <p>The task's own row holds OPEN or CANCELLED; PARTIAL and COLLECTED are derived from the ledger
 * ({@link CollectionTaskViews#statusOf}). D-01: TMS records; it moves no money.
 */
@Service
public class CollectionTaskService implements CollectionTaskIntakePort {

    static final int MAX_LIST = 500;
    static final int MAX_CUSTOMER = 200;
    static final int MAX_DOCUMENT = 60;
    static final int MAX_NOTES = 500;
    static final int MAX_EXTERNAL_SOURCE = 60;
    static final int MAX_EXTERNAL_REFERENCE = 120;
    static final Set<String> DOCUMENT_TYPES = Set.of("INVOICE", "RECEIPT", "DEBIT_NOTE", "OTHER");
    /** CREDIT is not offered for a debt: leaving it on credit is not collecting it. */
    static final List<CashPaymentMethod> DEFAULT_METHODS = List.of(CashPaymentMethod.CASH, CashPaymentMethod.TRANSFER,
            CashPaymentMethod.YAPE_PLIN, CashPaymentMethod.CHECK);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

    /** What the office sends to create or edit a task; {@code version} only on an edit. */
    public record TaskRequest(UUID destinationId, String customerName, String documentType, String documentNumber,
            String currency, BigDecimal amount, List<String> acceptedMethods, LocalDate dueDate,
            LocalDate collectFrom, String notes, Long version) {
    }

    public record CancelRequest(String reason, Long version) {
    }

    public record AssignRequest(UUID tripId, Long version) {
    }

    private final CollectionTaskStorePort store;
    private final CodCollectionStorePort collections;
    private final CashOnDeliverySettingsPort settings;
    private final DestinationLookupPort destinations;
    private final TripStorePort trips;
    private final DriverLookupPort drivers;
    private final CarrierLookupPort carriers;
    private final AuditRecorder audit;
    private final AuditActorProvider actors;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public CollectionTaskService(CollectionTaskStorePort store, CodCollectionStorePort collections,
            CashOnDeliverySettingsPort settings, DestinationLookupPort destinations, TripStorePort trips,
            DriverLookupPort drivers, CarrierLookupPort carriers, AuditRecorder audit, AuditActorProvider actors,
            Clock clock) {
        this.store = store;
        this.collections = collections;
        this.settings = settings;
        this.destinations = destinations;
        this.trips = trips;
        this.drivers = drivers;
        this.carriers = carriers;
        this.audit = audit;
        this.actors = actors;
        this.clock = clock;
    }

    // --- reads ---------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public TaskListView list(CompanyScope scope, String status, String query, UUID tripId, LocalDate from,
            LocalDate to) {
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (wanted != null && !Set.of("OPEN", "PARTIAL", "COLLECTED", "CANCELLED").contains(wanted)) {
            throw new InvalidRequestException("status takes OPEN, PARTIAL, COLLECTED or CANCELLED.");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new InvalidRequestException("to cannot be before from.");
        }
        List<TaskRow> rows = store.list(scope.companyId(), wanted, query, tripId, from, to, MAX_LIST + 1);
        boolean truncated = rows.size() > MAX_LIST;
        List<TaskRow> shown = truncated ? rows.subList(0, MAX_LIST) : rows;
        Map<UUID, MasterReference> places = places(scope, shown);
        return new TaskListView(shown.stream().map(row -> toView(row, places.get(row.destinationId()), List.of()))
                .toList(), truncated);
    }

    @Transactional(readOnly = true)
    public TaskView get(CompanyScope scope, UUID id) {
        TaskRow row = require(scope, id);
        return view(scope, row);
    }

    /** The unfinished trips with a stop at the task's destination, the earliest first («Asignar al viaje»). */
    @Transactional(readOnly = true)
    public List<TripCandidateView> candidates(CompanyScope scope, UUID id) {
        TaskRow row = require(scope, id);
        List<TripCandidate> found = store.candidateTrips(scope.companyId(), row.destinationId(),
                scope.today().minusDays(30));
        Map<UUID, String> driverNames = new HashMap<>();
        Set<UUID> driverIds = found.stream().map(TripCandidate::driverId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!driverIds.isEmpty()) {
            drivers.findAllInCompany(driverIds, scope.companyId())
                    .forEach((driverId, driver) -> driverNames.put(driverId, driver.fullName()));
        }
        Map<UUID, String> carrierNames = new HashMap<>();
        Set<UUID> carrierIds = found.stream().map(TripCandidate::carrierId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!carrierIds.isEmpty()) {
            carriers.findAllInCompany(carrierIds, scope.companyId())
                    .forEach((carrierId, carrier) -> carrierNames.put(carrierId, carrier.name()));
        }
        return found.stream().map(candidate -> new TripCandidateView(candidate.tripId(), candidate.shipmentNumber(),
                candidate.tripNumber(), candidate.planningDate(), TripStatus.valueOf(candidate.status()),
                candidate.stopId(), candidate.stopSequence(), driverNames.get(candidate.driverId()),
                carrierNames.get(candidate.carrierId()))).toList();
    }

    // --- office writes -------------------------------------------------------------------

    @Transactional
    public TaskView create(CompanyScope scope, TaskRequest request) {
        requireEnabled(scope);
        Valid valid = validate(scope, request == null ? null : new Fields(request));
        TaskRow saved = store.insert(new CollectionTaskStorePort.NewTask(scope.companyId(), valid.destinationId(),
                valid.customerName(), valid.documentType(), valid.documentNumber(), valid.currency(), valid.amount(),
                valid.methods(), valid.dueDate(), valid.collectFrom(), valid.notes(), "OFFICE", null, null,
                actors.requireAppUserId(), null));
        audit.record(scope, AuditAggregateType.COLLECTION_TASK, saved.id(), AuditAction.CREATE, detailOf(saved));
        autoAssign(scope, saved);
        return view(scope, require(scope, saved.id()));
    }

    @Transactional
    public TaskView update(CompanyScope scope, UUID id, TaskRequest request) {
        requireEnabled(scope);
        TaskRow current = lockForWrite(scope, id, request == null ? null : request.version());
        Valid valid = validate(scope, request == null ? null : new Fields(request));
        change(scope, current, valid, "OFFICE", actors.requireAppUserId(), null);
        return view(scope, require(scope, id));
    }

    @Transactional
    public TaskView cancel(CompanyScope scope, UUID id, CancelRequest request) {
        TaskRow current = lockForWrite(scope, id, request == null ? null : request.version());
        String reason = text("reason", request.reason(), MAX_NOTES);
        if (reason == null) {
            throw new InvalidRequestException("A cancellation needs its reason.");
        }
        cancel(scope, current, reason, actors.requireAppUserId(), null);
        return view(scope, require(scope, id));
    }

    /** «Asignar al viaje»: any unfinished trip with a stop at the task's destination. */
    @Transactional
    public TaskView assign(CompanyScope scope, UUID id, AssignRequest request) {
        requireEnabled(scope);
        if (request == null || request.tripId() == null) {
            throw new InvalidRequestException("tripId is required.");
        }
        TaskRow current = lockForWrite(scope, id, request.version());
        requireOpen(current);
        Trip trip = trips.findByIdAndCompanyIdForUpdate(request.tripId(), scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        if (!CollectionTaskStorePort.UNFINISHED_TRIP.contains(trip.status().name())) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " is " + trip.status()
                    + ": a collection task goes on a trip that has not finished.");
        }
        TripStop stop = trip.stops().stream().filter(candidate -> candidate.destinationId().equals(current.destinationId()))
                .findFirst()
                .orElseThrow(() -> new ConflictException("Trip " + trip.shipmentNumber()
                        + " has no stop at this task's customer location."));
        if (!store.assign(scope.companyId(), id, current.version(), trip.id(), stop.id(), "OFFICE", now())) {
            throw stale();
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("documentNumber", current.documentNumber());
        detail.put("tripId", trip.id().toString());
        detail.put("shipmentNumber", trip.shipmentNumber());
        detail.put("assignmentSource", "OFFICE");
        if (current.tripId() != null) {
            detail.put("previousTripId", current.tripId().toString());
        }
        audit.record(scope, AuditAggregateType.COLLECTION_TASK, id, AuditAction.COLLECTION_TASK_ASSIGNED, detail);
        return view(scope, require(scope, id));
    }

    /** «Quitar del viaje». What was already collected on that trip stays recorded there. */
    @Transactional
    public TaskView unassign(CompanyScope scope, UUID id, Long version) {
        TaskRow current = lockForWrite(scope, id, version);
        if (current.tripId() == null) {
            return view(scope, current);
        }
        if (!store.assign(scope.companyId(), id, current.version(), null, null, null, null)) {
            throw stale();
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("documentNumber", current.documentNumber());
        detail.put("previousTripId", current.tripId().toString());
        detail.put("shipmentNumber", current.shipmentNumber());
        audit.record(scope, AuditAggregateType.COLLECTION_TASK, id, AuditAction.COLLECTION_TASK_UNASSIGNED, detail);
        return view(scope, require(scope, id));
    }

    // --- the ERP ---------------------------------------------------------------------------

    @Override
    @Transactional
    public Result upsert(CompanyScope scope, Command command) {
        requireEnabled(scope);
        if (command == null) {
            throw new InvalidRequestException("The collection task is required.");
        }
        String externalSource = required("externalSource", command.externalSource(), MAX_EXTERNAL_SOURCE);
        String externalReference = required("externalReference", command.externalReference(), MAX_EXTERNAL_REFERENCE);
        UUID client = Objects.requireNonNull(command.integrationClientId(), "integrationClientId");
        Optional<TaskRow> existing = store.findByExternal(scope.companyId(), externalSource, externalReference);

        if (command.cancelled()) {
            TaskRow current = existing.orElseThrow(() -> new ResourceNotFoundException(
                    "No collection task " + externalSource + "/" + externalReference + " to cancel."));
            if (current.cancelled()) {
                return result(current, Outcome.UNCHANGED);
            }
            store.lock(scope.companyId(), current.id());
            String reason = text("cancelReason", command.cancelReason(), MAX_NOTES);
            cancel(scope, require(scope, current.id()), reason == null ? "Cancelled by the sending system." : reason,
                    null, client);
            return result(require(scope, current.id()), Outcome.UPDATED);
        }

        UUID destinationId = resolveDestination(scope, command.destinationCode());
        Valid valid = validate(scope, new Fields(destinationId, command.customerName(), command.documentType(),
                command.documentNumber(), command.currency(), command.amount(), command.acceptedMethods(),
                command.dueDate(), command.collectFrom(), command.notes()));
        if (existing.isEmpty()) {
            TaskRow saved = store.insert(new CollectionTaskStorePort.NewTask(scope.companyId(), valid.destinationId(),
                    valid.customerName(), valid.documentType(), valid.documentNumber(), valid.currency(),
                    valid.amount(), valid.methods(), valid.dueDate(), valid.collectFrom(), valid.notes(),
                    "INTEGRATION", externalSource, externalReference, null, client));
            audit.record(scope, AuditAggregateType.COLLECTION_TASK, saved.id(), AuditAction.CREATE, detailOf(saved));
            autoAssign(scope, saved);
            return result(require(scope, saved.id()), Outcome.CREATED);
        }
        store.lock(scope.companyId(), existing.get().id());
        TaskRow current = require(scope, existing.get().id());
        if (current.cancelled()) {
            throw new ConflictException("Collection task " + externalReference + " was cancelled; send a new"
                    + " externalReference to collect it again.");
        }
        if (same(current, valid)) {
            return result(current, Outcome.UNCHANGED);
        }
        change(scope, current, valid, "INTEGRATION", null, client);
        return result(require(scope, current.id()), Outcome.UPDATED);
    }

    // --- the trip's confirmation -------------------------------------------------------------

    /**
     * Puts the open tasks of the trip's destinations on it (V98): called when a trip is confirmed, inside
     * that transaction. Nothing happens while the company has collection tasks switched off.
     */
    @Transactional
    public void assignToConfirmedTrip(CompanyScope scope, Trip trip) {
        if (!settings.cashOnDeliverySettings(scope.companyId()).collectWithoutDelivery()) {
            return;
        }
        Map<UUID, TripStop> stopByDestination = new LinkedHashMap<>();
        trip.stops().forEach(stop -> stopByDestination.putIfAbsent(stop.destinationId(), stop));
        if (stopByDestination.isEmpty()) {
            return;
        }
        for (TaskRow task : store.assignableFor(scope.companyId(), stopByDestination.keySet(), trip.planningDate())) {
            TripStop stop = stopByDestination.get(task.destinationId());
            store.lock(scope.companyId(), task.id());
            if (store.assign(scope.companyId(), task.id(), task.version(), trip.id(), stop.id(), "AUTO", now())) {
                auditAssigned(scope, task, trip.id(), trip.shipmentNumber());
            }
        }
    }

    // --- helpers ---------------------------------------------------------------------------

    /** The earliest unfinished trip with a stop at the task's destination from its collect-from day. */
    private void autoAssign(CompanyScope scope, TaskRow task) {
        if (task.cancelled() || task.collected().compareTo(task.amount()) >= 0) {
            return;
        }
        boolean onLiveTrip = task.tripId() != null && task.tripStatus() != null
                && CollectionTaskStorePort.UNFINISHED_TRIP.contains(task.tripStatus());
        if (onLiveTrip) {
            return;
        }
        List<TripCandidate> candidates = store.candidateTrips(scope.companyId(), task.destinationId(),
                task.collectFrom());
        if (candidates.isEmpty()) {
            return;
        }
        TripCandidate first = candidates.get(0);
        if (store.assign(scope.companyId(), task.id(), task.version(), first.tripId(), first.stopId(), "AUTO", now())) {
            auditAssigned(scope, task, first.tripId(), first.shipmentNumber());
        }
    }

    private void auditAssigned(CompanyScope scope, TaskRow task, UUID tripId, String shipmentNumber) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("documentNumber", task.documentNumber());
        detail.put("tripId", tripId.toString());
        detail.put("shipmentNumber", shipmentNumber);
        detail.put("assignmentSource", "AUTO");
        audit.record(scope, AuditAggregateType.COLLECTION_TASK, task.id(), AuditAction.COLLECTION_TASK_ASSIGNED,
                detail);
    }

    /**
     * An edit, by the office or the ERP. The currency is fixed once anything was collected (TMS converts
     * nothing), and the amount never drops below what was collected. A new destination takes the task off a
     * trip that does not stop there and looks for one that does.
     */
    private void change(CompanyScope scope, TaskRow current, Valid valid, String source, UUID person, UUID client) {
        requireOpen(current);
        boolean anyCollection = !collections.forTask(scope.companyId(), current.id()).isEmpty();
        if (anyCollection && !current.currency().equals(valid.currency())) {
            throw new ConflictException("Collection task " + current.documentNumber() + " already has collections in "
                    + current.currency() + ": its currency cannot change. TMS converts no currency.");
        }
        if (valid.amount().compareTo(current.collected()) < 0) {
            throw new ConflictException("Collection task " + current.documentNumber() + " already has "
                    + current.collected().toPlainString() + " collected: its amount cannot be lower.");
        }
        if (!store.update(scope.companyId(), current.id(), current.version(), new TaskChange(valid.destinationId(),
                valid.customerName(), valid.documentType(), valid.documentNumber(), valid.currency(), valid.amount(),
                valid.methods(), valid.dueDate(), valid.collectFrom(), valid.notes()), source, person, client)) {
            throw stale();
        }
        Map<String, Object> detail = detailOf(current);
        detail.put("amount", current.amount().toPlainString() + " -> " + valid.amount().toPlainString());
        detail.put("source", source);
        audit.record(scope, AuditAggregateType.COLLECTION_TASK, current.id(), AuditAction.UPDATE, detail);
        TaskRow changed = require(scope, current.id());
        if (changed.tripId() != null && !changed.destinationId().equals(current.destinationId())) {
            store.assign(scope.companyId(), changed.id(), changed.version(), null, null, null, null);
            changed = require(scope, current.id());
        }
        autoAssign(scope, changed);
    }

    private void cancel(CompanyScope scope, TaskRow current, String reason, UUID person, UUID client) {
        requireOpen(current);
        if (current.collected().signum() > 0) {
            throw new ConflictException("Collection task " + current.documentNumber() + " already has "
                    + current.collected().toPlainString() + " collected and cannot be cancelled. Correct the"
                    + " collections first.");
        }
        if (!store.cancel(scope.companyId(), current.id(), current.version(), reason, now(), person, client)) {
            throw stale();
        }
        Map<String, Object> detail = detailOf(current);
        detail.put("reason", reason);
        audit.record(scope, AuditAggregateType.COLLECTION_TASK, current.id(), AuditAction.CANCEL, detail);
    }

    private TaskRow lockForWrite(CompanyScope scope, UUID id, Long version) {
        if (!store.lock(scope.companyId(), id)) {
            throw new ResourceNotFoundException("Collection task not found.");
        }
        TaskRow current = require(scope, id);
        if (version == null) {
            throw new InvalidRequestException("version is required.");
        }
        if (version != current.version()) {
            throw stale();
        }
        return current;
    }

    private static void requireOpen(TaskRow task) {
        if (task.cancelled()) {
            throw new ConflictException("Collection task " + task.documentNumber() + " is cancelled.");
        }
    }

    private void requireEnabled(CompanyScope scope) {
        if (!settings.cashOnDeliverySettings(scope.companyId()).collectWithoutDelivery()) {
            throw new CodFeatureDisabledException("This company does not record collection tasks (collections"
                    + " without a delivery). Switch them on in the company settings.");
        }
    }

    private TaskRow require(CompanyScope scope, UUID id) {
        return store.find(scope.companyId(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Collection task not found."));
    }

    private static ConflictException stale() {
        return new ConflictException("This collection task changed since you opened it. Reload it.");
    }

    private UUID resolveDestination(CompanyScope scope, String code) {
        String trimmed = code == null ? null : code.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new InvalidRequestException("destinationCode is required.");
        }
        MasterReference found = destinations.findActiveByCodesInCompany(List.of(trimmed), scope.companyId())
                .get(trimmed);
        if (found == null) {
            throw new InvalidRequestException("destinationCode " + trimmed + " is not an active location.");
        }
        return found.id();
    }

    private TaskView view(CompanyScope scope, TaskRow row) {
        List<CodCollectionStorePort.CollectionRow> rows = collections.forTask(scope.companyId(), row.id());
        Map<UUID, String> shipmentNumbers = new HashMap<>();
        rows.stream().map(CodCollectionStorePort.CollectionRow::tripId).distinct().forEach(tripId -> trips
                .findByIdAndCompanyId(tripId, scope.companyId())
                .ifPresent(trip -> shipmentNumbers.put(tripId, trip.shipmentNumber())));
        List<TaskCollectionView> views = rows.stream().map(collection -> new TaskCollectionView(collection.id(),
                collection.tripId(), shipmentNumbers.get(collection.tripId()),
                CodViews.CollectionKind.valueOf(collection.kind()), collection.method(), collection.currency(),
                collection.amount(), collection.reference(), collection.notes(), collection.reason(),
                collection.collectedAt(), CodViews.CollectionSource.valueOf(collection.source()),
                collection.hasVoucher(), false, collection.collectionTaskId())).toList();
        return toView(row, places(scope, List.of(row)).get(row.destinationId()), views);
    }

    private Map<UUID, MasterReference> places(CompanyScope scope, List<TaskRow> rows) {
        Set<UUID> ids = rows.stream().map(TaskRow::destinationId).collect(Collectors.toCollection(LinkedHashSet::new));
        return ids.isEmpty() ? Map.of() : destinations.findAllInCompany(ids, scope.companyId());
    }

    static TaskView toView(TaskRow row, MasterReference place, List<TaskCollectionView> collections) {
        return new TaskView(row.id(), row.destinationId(), place == null ? null : place.code(),
                place == null ? null : place.name(), row.customerName(), DocumentType.valueOf(row.documentType()),
                row.documentNumber(), row.currency(), row.amount(), row.acceptedMethods(), row.dueDate(),
                row.collectFrom(), row.notes(), TaskSource.valueOf(row.source()), row.externalSource(),
                row.externalReference(), CollectionTaskViews.statusOf(row.status(), row.amount(), row.collected()),
                row.collected(), row.remaining(), row.tripId(), row.tripStopId(), row.shipmentNumber(),
                row.tripStatus() == null ? null : TripStatus.valueOf(row.tripStatus()),
                row.tripPlanningDate(),
                row.assignmentSource() == null ? null : AssignmentSource.valueOf(row.assignmentSource()),
                row.assignedAt(), row.cancelReason(), row.cancelledAt(), row.version(), row.createdAt(),
                row.updatedAt(), collections);
    }

    private static Result result(TaskRow row, Outcome outcome) {
        return new Result(row.id(), outcome,
                CollectionTaskViews.statusOf(row.status(), row.amount(), row.collected()).name(),
                row.tripId());
    }

    private static Map<String, Object> detailOf(TaskRow row) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("documentType", row.documentType());
        detail.put("documentNumber", row.documentNumber());
        detail.put("currency", row.currency());
        detail.put("amount", row.amount().toPlainString());
        detail.put("source", row.source());
        return detail;
    }

    private static boolean same(TaskRow row, Valid valid) {
        return row.destinationId().equals(valid.destinationId()) && row.customerName().equals(valid.customerName())
                && row.documentType().equals(valid.documentType())
                && row.documentNumber().equals(valid.documentNumber()) && row.currency().equals(valid.currency())
                && row.amount().compareTo(valid.amount()) == 0 && row.acceptedMethods().equals(valid.methods())
                && Objects.equals(row.dueDate(), valid.dueDate()) && row.collectFrom().equals(valid.collectFrom())
                && Objects.equals(row.notes(), valid.notes());
    }

    /** The fields both channels send, before validation. */
    private record Fields(UUID destinationId, String customerName, String documentType, String documentNumber,
            String currency, BigDecimal amount, List<String> acceptedMethods, LocalDate dueDate, LocalDate collectFrom,
            String notes) {

        Fields(TaskRequest request) {
            this(request.destinationId(), request.customerName(), request.documentType(), request.documentNumber(),
                    request.currency(), request.amount(), request.acceptedMethods(), request.dueDate(),
                    request.collectFrom(), request.notes());
        }
    }

    private record Valid(UUID destinationId, String customerName, String documentType, String documentNumber,
            String currency, BigDecimal amount, List<CashPaymentMethod> methods, LocalDate dueDate,
            LocalDate collectFrom, String notes) {
    }

    private Valid validate(CompanyScope scope, Fields fields) {
        if (fields == null) {
            throw new InvalidRequestException("The collection task is required.");
        }
        if (fields.destinationId() == null) {
            throw new InvalidRequestException("destinationId is required.");
        }
        if (destinations.findActiveInCompany(fields.destinationId(), scope.companyId()).isEmpty()) {
            throw new InvalidRequestException("destinationId is not an active location of this company.");
        }
        String customerName = required("customerName", fields.customerName(), MAX_CUSTOMER);
        String documentType = fields.documentType() == null ? null
                : fields.documentType().trim().toUpperCase(Locale.ROOT);
        if (documentType == null || !DOCUMENT_TYPES.contains(documentType)) {
            throw new InvalidRequestException("documentType takes INVOICE, RECEIPT, DEBIT_NOTE or OTHER.");
        }
        String documentNumber = required("documentNumber", fields.documentNumber(), MAX_DOCUMENT);
        String currency = fields.currency() == null ? null : fields.currency().trim().toUpperCase(Locale.ROOT);
        if (currency == null || !currency.matches("[A-Z]{3}")) {
            throw new InvalidRequestException("currency must be an ISO 4217 code such as PEN or USD.");
        }
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("currency " + currency + " is not an ISO 4217 code.");
        }
        BigDecimal amount = fields.amount();
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidRequestException("amount must be greater than zero.");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidRequestException("amount takes at most two decimals.");
        }
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidRequestException("amount is too large.");
        }
        List<CashPaymentMethod> methods;
        if (fields.acceptedMethods() == null || fields.acceptedMethods().isEmpty()) {
            methods = DEFAULT_METHODS;
        } else {
            LinkedHashSet<CashPaymentMethod> chosen = new LinkedHashSet<>();
            for (String raw : fields.acceptedMethods()) {
                CashPaymentMethod method;
                try {
                    method = CashPaymentMethod.valueOf(raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException unknown) {
                    throw new InvalidRequestException("acceptedMethods takes CASH, TRANSFER, YAPE_PLIN or CHECK.");
                }
                if (method == CashPaymentMethod.CREDIT) {
                    throw new InvalidRequestException("A collection task is not collected on CREDIT.");
                }
                chosen.add(method);
            }
            methods = new ArrayList<>(chosen);
        }
        LocalDate collectFrom = fields.collectFrom() == null ? scope.today() : fields.collectFrom();
        String notes = text("notes", fields.notes(), MAX_NOTES);
        return new Valid(fields.destinationId(), customerName, documentType, documentNumber, currency, amount,
                List.copyOf(methods), fields.dueDate(), collectFrom, notes);
    }

    private static String required(String field, String value, int max) {
        String trimmed = text(field, value, max);
        if (trimmed == null) {
            throw new InvalidRequestException(field + " is required.");
        }
        return trimmed;
    }

    private static String text(String field, String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new InvalidRequestException(field + " must be at most " + max + " characters.");
        }
        return trimmed;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
