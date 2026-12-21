package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.TripLoadCheckStorePort;
import com.ebim.tms.planning.application.port.TripLoadCheckStorePort.CheckRow;
import com.ebim.tms.planning.application.port.TripLoadCheckStorePort.LineRow;
import com.ebim.tms.planning.application.port.TripLoadCheckStorePort.NewCheck;
import com.ebim.tms.planning.application.port.TripLoadCheckStorePort.NewLine;
import com.ebim.tms.planning.application.port.TripOrderAssignmentStorePort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.DocumentEvidenceType;
import com.ebim.tms.planning.domain.DriverAppVocabulary.LoadCheckOutcome;
import com.ebim.tms.planning.domain.DriverAppVocabulary.LoadDiscrepancyKind;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.IdempotencyConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.DriverAppSettingsPort;
import com.ebim.tms.shared.settings.LoadCheckMode;
import com.ebim.tms.shared.storage.StoredObjectContent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The driver's load check before the first stop (migration V82, ADR-018 addendum).
 *
 * <p><b>A check, not a dispatch.</b> It moves no trip and no order (ADR-009); the warehouse dispatch
 * stays the dispatch source (ADR-013). What it does: keeps what the driver confirmed and what did not
 * match, per order line, with an optional photo of the loaded truck; and when something did not match,
 * opens a trip exception {@code LOAD_DISCREPANCY} through {@link TripExceptionService} - the same door
 * the office's incidents use - which raises {@code EXCEPTION_OPENED} for the office.
 *
 * <p><b>Configurable per company</b> ({@link LoadCheckMode}). With {@code REQUIRED},
 * {@link #requireBeforeStopAction} refuses the portal's stop actions until the check exists; the office
 * is never blocked.
 *
 * <p>One check per trip. The phone's offline queue resends with the same {@code Idempotency-Key}, which
 * is answered with the stored check; a second check with another key is a 409.
 */
@Service
public class TripLoadCheckService {

    static final int MAX_NOTES = 1000;
    static final int MAX_REASON = 300;
    static final int MAX_LINES = 200;

    /** What the portal and the office read: the mode in force and the check, when there is one. */
    @DeclaredNullability
    public record TripLoadCheckView(UUID tripId, LoadCheckMode mode, @Nullable LoadCheckView check,
            boolean photosEnabled) {
    }

    @DeclaredNullability
    public record LoadCheckView(UUID id, LoadCheckOutcome outcome, @Nullable String notes, boolean hasPhoto,
            OffsetDateTime checkedAt, @Nullable String checkedByName, @Nullable UUID tripExceptionId,
            List<DiscrepancyView> discrepancies) {
    }

    @DeclaredNullability
    public record DiscrepancyView(UUID orderId, String orderNumber, @Nullable UUID orderLineId,
            @Nullable String materialCode, @Nullable String materialDescription, @Nullable String uom,
            LoadDiscrepancyKind kind, @Nullable BigDecimal quantity, String reason) {
    }

    /** What the driver sends. {@code discrepancies} empty: everything as planned. */
    public record LoadCheckCommand(OffsetDateTime checkedAt, String notes, List<DiscrepancyCommand> discrepancies,
            EvidenceUpload photo) {
    }

    public record DiscrepancyCommand(UUID orderId, UUID orderLineId, LoadDiscrepancyKind kind, BigDecimal quantity,
            String reason) {
    }

    private final PortalTripService portal;
    private final TripStorePort trips;
    private final TripOrderAssignmentStorePort assignments;
    private final TripLoadCheckStorePort checks;
    private final TripExceptionService exceptions;
    private final DocumentEvidenceStore evidence;
    private final DriverAppSettingsPort settings;
    private final AuditActorProvider actors;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public TripLoadCheckService(PortalTripService portal, TripStorePort trips,
            TripOrderAssignmentStorePort assignments, TripLoadCheckStorePort checks, TripExceptionService exceptions,
            DocumentEvidenceStore evidence, DriverAppSettingsPort settings, AuditActorProvider actors, Clock clock) {
        this.portal = portal;
        this.trips = trips;
        this.assignments = assignments;
        this.checks = checks;
        this.exceptions = exceptions;
        this.evidence = evidence;
        this.settings = settings;
        this.actors = actors;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TripLoadCheckView portalView(CompanyScope scope, UUID tripId) {
        portal.visibleTrip(scope, tripId);
        return view(scope, tripId);
    }

    @Transactional(readOnly = true)
    public TripLoadCheckView officeView(CompanyScope scope, UUID tripId) {
        TripMessageService.requireOffice(scope);
        trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        return view(scope, tripId);
    }

    @Transactional(readOnly = true)
    public DeliveryEvidenceDownload photo(CompanyScope scope, UUID tripId) {
        if (scope.isCarrierScoped()) {
            portal.visibleTrip(scope, tripId);
        }
        CheckRow row = checks.forTrip(scope.companyId(), tripId)
                .filter(check -> check.photoStorageKey() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found on this trip."));
        StoredObjectContent content = evidence.open(scope.companyId(), row.photoStorageKey());
        String extension = row.photoStorageKey().substring(row.photoStorageKey().lastIndexOf('.') + 1)
                .toLowerCase(Locale.ROOT);
        return new DeliveryEvidenceDownload(row.photoContentType(), "carga-" + row.id() + "." + extension,
                content.sizeBytes(), content.stream());
    }

    @Transactional
    public TripLoadCheckView portalSubmit(CompanyScope scope, UUID tripId, String idempotencyKey,
            LoadCheckCommand command) {
        PortalTripService.requireCarrier(scope);
        String key = TripMessageService.requireKey(idempotencyKey);
        UUID actorId = actors.requireAppUserId();
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        var previous = checks.findByKey(scope.companyId(), actorId, key);
        if (previous.isPresent()) {
            if (!previous.get().tripId().equals(tripId)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used for another load check. Send this one with a new key.");
            }
            return view(scope, tripId);
        }
        if (settings.loadCheckMode(scope.companyId()) == LoadCheckMode.OFF) {
            throw new InvalidRequestException("This company does not use the load check.");
        }
        // ADR-044: at the dock before «Iniciar viaje» (CONFIRMED / READY_FOR_DISPATCH), or on the road
        // before the first stop. A REQUIRED check gates the driver's start, so it must be possible before it.
        if (trip.status() != TripStatus.IN_TRANSIT && trip.status() != TripStatus.CONFIRMED
                && trip.status() != TripStatus.READY_FOR_DISPATCH) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " is " + trip.status()
                    + ": the load is checked before the trip starts or on the road, before its first stop.");
        }
        if (checks.forTrip(scope.companyId(), tripId).isPresent()) {
            throw new ConflictException("The load of trip " + trip.shipmentNumber()
                    + " is already confirmed. Report anything new as an incident or in the chat.");
        }

        String notes = trimToNull(command.notes());
        if (notes != null && notes.length() > MAX_NOTES) {
            throw new InvalidRequestException("notes must be at most " + MAX_NOTES + " characters.");
        }
        List<NewLine> lines = validLines(scope, tripId, command.discrepancies());
        EvidenceUpload photo = command.photo();
        if (photo != null) {
            if (!evidence.isEnabled()) {
                throw new InvalidRequestException("This system does not store photos. Confirm the load without it.");
            }
            evidence.requireAcceptable(DocumentEvidenceType.PHOTO, photo);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime checkedAt = command.checkedAt() == null || command.checkedAt().isAfter(now)
                ? now : command.checkedAt();

        UUID exceptionId = null;
        if (!lines.isEmpty()) {
            // The office's own door for a problem: the timeline entry, the bell, the incident list.
            exceptions.report(scope, tripId, new TripExceptionRequest(null, TripExceptionType.LOAD_DISCREPANCY,
                    checkedAt, summary(lines, notes)));
            exceptionId = checks.openLoadDiscrepancy(scope.companyId(), tripId).orElse(null);
        }

        DocumentEvidenceStore.Stored stored = photo == null ? null
                : evidence.store(scope.companyId(), DocumentEvidenceType.PHOTO, photo);
        UUID checkId = checks.insert(new NewCheck(scope.companyId(), tripId, actorId,
                lines.isEmpty() ? LoadCheckOutcome.CONFIRMED : LoadCheckOutcome.WITH_DISCREPANCIES, notes,
                stored == null ? null : stored.object().storageKey(), stored == null ? null : stored.contentType(),
                stored == null ? null : stored.object().sizeBytes(),
                stored == null ? null : stored.object().checksumSha256(), checkedAt, exceptionId, key));
        lines.forEach(line -> checks.insertLine(scope.companyId(), checkId, line));
        return view(scope, tripId);
    }

    /**
     * The REQUIRED gate (V82), called by {@link PortalExecutionService} before a stop action. A no-op
     * for the office, for OFF and OPTIONAL, and once the check exists.
     */
    public void requireBeforeStopAction(CompanyScope scope, Trip trip) {
        if (!scope.isCarrierScoped()) {
            return;
        }
        if (settings.loadCheckMode(scope.companyId()) != LoadCheckMode.REQUIRED) {
            return;
        }
        if (checks.forTrip(scope.companyId(), trip.id()).isEmpty()) {
            throw new ConflictException("Confirm the load of trip " + trip.shipmentNumber()
                    + " before starting its stops.");
        }
    }

    private TripLoadCheckView view(CompanyScope scope, UUID tripId) {
        LoadCheckMode mode = settings.loadCheckMode(scope.companyId());
        LoadCheckView check = checks.forTrip(scope.companyId(), tripId).map(row -> {
            List<DiscrepancyView> discrepancies = checks.lines(scope.companyId(), row.id()).stream()
                    .map(TripLoadCheckService::discrepancy)
                    .toList();
            return new LoadCheckView(row.id(), row.outcome(), row.notes(), row.photoStorageKey() != null,
                    row.checkedAt(), row.checkedByName(), row.tripExceptionId(), discrepancies);
        }).orElse(null);
        return new TripLoadCheckView(tripId, mode, check, evidence.isEnabled());
    }

    private static DiscrepancyView discrepancy(LineRow line) {
        return new DiscrepancyView(line.orderId(), line.orderNumber(), line.orderLineId(), line.materialCode(),
                line.materialDescription(), line.uom(), line.kind(), line.quantity(), line.reason());
    }

    /** Every discrepancy names an order on this trip, a product of that order when it names one, and a reason. */
    private List<NewLine> validLines(CompanyScope scope, UUID tripId, List<DiscrepancyCommand> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        if (requested.size() > MAX_LINES) {
            throw new InvalidRequestException("At most " + MAX_LINES + " discrepancies per load check.");
        }
        Set<UUID> ordersOnTrip = new HashSet<>();
        for (TripOrderAssignment assignment
                : assignments.findByTripIdAndStatusOrderByAssignedAtAsc(tripId, AssignmentStatus.ACTIVE)) {
            if (assignment.companyId().equals(scope.companyId())) {
                ordersOnTrip.add(assignment.orderId());
            }
        }
        Map<UUID, UUID> orderOfLine = new HashMap<>();
        checks.orderLinePairs(List.copyOf(ordersOnTrip)).forEach(pair -> orderOfLine.put(pair[1], pair[0]));

        return requested.stream().map(line -> {
            if (line == null || line.orderId() == null || line.kind() == null) {
                throw new InvalidRequestException("Each discrepancy needs its orderId and kind.");
            }
            if (!ordersOnTrip.contains(line.orderId())) {
                throw new InvalidRequestException("Order " + line.orderId() + " is not on this trip.");
            }
            if (line.orderLineId() != null && !line.orderId().equals(orderOfLine.get(line.orderLineId()))) {
                throw new InvalidRequestException("That product is not a line of order " + line.orderId() + ".");
            }
            if (line.quantity() != null && line.quantity().signum() <= 0) {
                throw new InvalidRequestException("A discrepancy quantity must be greater than zero.");
            }
            String reason = trimToNull(line.reason());
            if (reason == null) {
                throw new InvalidRequestException("Say what is wrong with each discrepancy.");
            }
            if (reason.length() > MAX_REASON) {
                throw new InvalidRequestException("A discrepancy reason is at most " + MAX_REASON + " characters.");
            }
            return new NewLine(line.orderId(), line.orderLineId(), line.kind(), line.quantity(), reason);
        }).toList();
    }

    /**
     * The exception's note: what the office reads in the incident list without opening the check.
     * Written in Spanish, like the notes a person types there - it is content, not a message key.
     */
    private static String summary(List<NewLine> lines, String notes) {
        Map<LoadDiscrepancyKind, Integer> counts = new HashMap<>();
        lines.forEach(line -> counts.merge(line.kind(), 1, Integer::sum));
        StringBuilder text = new StringBuilder("Control de carga: ");
        text.append(counts.getOrDefault(LoadDiscrepancyKind.MISSING, 0)).append(" faltante(s), ")
                .append(counts.getOrDefault(LoadDiscrepancyKind.EXTRA, 0)).append(" sobrante(s), ")
                .append(counts.getOrDefault(LoadDiscrepancyKind.DAMAGED, 0)).append(" dañado(s). ");
        lines.forEach(line -> text.append(KIND_LABEL.get(line.kind())).append(": ").append(line.reason()).append(". "));
        if (notes != null) {
            text.append(notes);
        }
        String result = text.toString().strip();
        return result.length() > MAX_NOTES ? result.substring(0, MAX_NOTES - 1) + "…" : result;
    }

    private static final Map<LoadDiscrepancyKind, String> KIND_LABEL = Map.of(
            LoadDiscrepancyKind.MISSING, "Falta", LoadDiscrepancyKind.EXTRA, "Sobra",
            LoadDiscrepancyKind.DAMAGED, "Dañado");

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
