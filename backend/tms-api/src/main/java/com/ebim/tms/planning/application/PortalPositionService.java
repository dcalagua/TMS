package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.DocumentDeliveryQueriesPort.PortalTripRow;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.TrackingIntakeOutcome;
import com.ebim.tms.shared.reference.TrackingIntakePort;
import com.ebim.tms.shared.reference.TrackingIntakeResult;
import com.ebim.tms.shared.reference.TrackingReport;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The carrier's phone as a position source (ADR-033 section 3): while a trip is on the road and
 * the portal is open, the phone reports where it is, and those points go through the same intake
 * as any telematics feed ({@link TrackingIntakePort}) - same validation, same sampling floor, same
 * table - with the provider {@value #PROVIDER}.
 *
 * <p><b>What it adds on top of the intake</b> is only the portal's boundary, as
 * {@link PortalExecutionService} does for stop actions: the caller must be a carrier user, the trip
 * one of its carrier's dispatched trips (one 404 for "not yours" and "does not exist"), and the
 * trip on the road. Outside {@code IN_TRANSIT} the answer is a 409 and the phone stops sharing:
 * positions exist only while a trip is on the road, never off duty (ADR-033 section 5).
 *
 * <p><b>Idempotency.</b> The {@code Idempotency-Key} is required like every portal write, and kept
 * as the point's {@code correlation_reference} so a "we sent it" question is answerable. A replay
 * is a no-op without a receipt table: the intake's unique (company, trip, provider, occurred_at)
 * makes the same point stored once, and a replayed batch comes back as {@code skipped}. Batches are
 * written through {@link TrackingIntakePort#recordTolerant}: a backlog sent after an offline period
 * is stored even when newer points already arrived, as long as it respects the sampling interval.
 *
 * <p><b>Never a lifecycle.</b> Nothing here arrives a stop, opens an exception or writes a timeline
 * entry (ADR-007). A phone standing at the customer's gate is a dot on the office's map; "Llegué"
 * is still a button the driver presses.
 */
@Service
public class PortalPositionService {

    /** The slug a web-portal position carries (V29 provider shape); {@code source=PORTAL_WEB}, the default. */
    public static final String PROVIDER = "carrier-portal";

    /** The slug a native driver-app position carries; {@code source=ANDROID_APP}. */
    public static final String ANDROID_PROVIDER = "carrier-app";

    /** A browser fix less precise than this is not a place; it is dropped rather than drawn. */
    static final BigDecimal MAX_ACCURACY_M = new BigDecimal("500");

    static final int MAX_KEY = 128;

    private final PortalTripService portal;
    private final TrackingIntakePort intake;

    public PortalPositionService(PortalTripService portal, TrackingIntakePort intake) {
        this.portal = portal;
        this.intake = intake;
    }

    @Transactional
    public PortalPositionResult report(CompanyScope scope, UUID tripId, String idempotencyKey,
            PortalPositionRequest request) {
        PortalTripService.requireCarrier(scope);
        String key = requireKey(idempotencyKey);
        PortalTripRow trip = portal.visibleTrip(scope, tripId);
        if (trip.status() != TripStatus.IN_TRANSIT) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " is " + trip.status()
                    + ": the phone's position is shared only while the trip is on the road.");
        }

        String provider = providerOf(request.source());
        List<PortalPositionRequest.Point> points = request.positions();
        List<TrackingReport> reports = new ArrayList<>(points.size());
        int imprecise = 0;
        for (int index = 0; index < points.size(); index++) {
            PortalPositionRequest.Point point = points.get(index);
            if (point.accuracyM() != null && point.accuracyM().compareTo(MAX_ACCURACY_M) > 0) {
                imprecise++;
                continue;
            }
            reports.add(new TrackingReport(trip.shipmentNumber(), provider, point.recordedAt(), point.latitude(),
                    point.longitude(), point.speedKph(), point.headingDegrees(), trip.dispatchPlate(),
                    correlation(key, index, points.size())));
        }

        int recorded = 0;
        int skipped = imprecise;
        int refused = 0;
        for (TrackingIntakeResult result : reports.isEmpty() ? List.<TrackingIntakeResult>of()
                : intake.recordTolerant(scope, reports)) {
            if (result.outcome() == TrackingIntakeOutcome.RECORDED) {
                recorded++;
            } else if (result.accepted()) {
                skipped++;
            } else {
                refused++;
            }
        }
        return new PortalPositionResult(recorded, skipped, refused);
    }

    /**
     * {@code PORTAL_WEB} (or nothing) is the web portal, {@code ANDROID_APP} the native driver app; nothing
     * else. Never an authority: the trip and the carrier come from the session, whatever the label says.
     *
     * <p>A free provider slug used to be accepted here (security review 2026-11-30, NS-03): a driver could
     * then post as {@code geotab} or {@code gps-webhook} - the company's own telematics feed - and, since
     * sampling and staleness are per (trip, provider), make the real fixes arrive "stale" or "thinned" behind
     * fabricated ones, or rotate slugs to escape the sampling floor. A phone is one of the two client labels.
     */
    static String providerOf(String source) {
        if (source == null || source.isBlank() || "PORTAL_WEB".equalsIgnoreCase(source.trim())) {
            return PROVIDER;
        }
        if ("ANDROID_APP".equalsIgnoreCase(source.trim())) {
            return ANDROID_PROVIDER;
        }
        throw new InvalidRequestException("source must be PORTAL_WEB or ANDROID_APP.");
    }

    /** The key itself for one point; the key and the point's index for a batch, within 128 characters. */
    static String correlation(String key, int index, int size) {
        if (size == 1) {
            return key;
        }
        String suffix = "#" + index;
        String head = key.length() + suffix.length() > MAX_KEY ? key.substring(0, MAX_KEY - suffix.length()) : key;
        return head + suffix;
    }

    private static String requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new InvalidRequestException("The Idempotency-Key header is required.");
        }
        String trimmed = key.trim();
        if (trimmed.length() > MAX_KEY) {
            throw new InvalidRequestException("The Idempotency-Key header must be at most " + MAX_KEY + " characters.");
        }
        return trimmed;
    }
}
