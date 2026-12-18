package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.reference.TrackedTrip;
import com.ebim.tms.shared.reference.TrackingIntakePort;
import com.ebim.tms.shared.reference.TrackingIntakeResult;
import com.ebim.tms.shared.reference.TrackingReport;
import com.ebim.tms.shared.reference.TripTrackingLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.tracking.application.port.GpsDeviceMappingStorePort;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Fix;
import com.ebim.tms.tracking.domain.GpsDeviceMapping;
import com.ebim.tms.tracking.domain.GpsProviderConnection;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns a vendor's device positions into tracking reports and hands them to the one intake (V85,
 * ADR-007 addendum). The only path from a GPS connection - polled or pushed - into
 * {@code tms.tracking_position}.
 *
 * <p>device -> vehicle ({@code tms.gps_device_mapping}) -> the vehicle's trip on the road
 * ({@link TripTrackingLookupPort#findOnRoadByVehicleIds}) -> {@link TrackingReport} by shipment number
 * -> {@link TrackingIntakePort#record}, the <em>strict</em> path: one point per sampling interval per
 * (shipment, feed), older-than-kept dropped as {@code STALE} - the rule ADR-033 keeps for partner feeds.
 *
 * <p>Three things are dropped here and never reach the table: a device nobody mapped, a mapped
 * device without a vehicle, and a vehicle with no trip {@code IN_TRANSIT} (ADR-033 section 5: TMS keeps
 * no off-duty positions). Nothing here - or anywhere downstream - moves a stop, a trip or an order.
 */
@Service
public class GpsPositionRelay {

    static final String POSITIONS_METRIC = "tms.gps.positions";

    /** The most devices a webhook connection lists unmapped: a feed of random ids must not grow a table. */
    static final int MAX_DISCOVERED_DEVICES = 500;

    private static final int MAX_ERRORS = 20;
    private static final BigDecimal FULL_TURN = new BigDecimal("360");

    private final GpsDeviceMappingStorePort mappings;
    private final TripTrackingLookupPort trips;
    private final TrackingIntakePort intake;
    private final MeterRegistry meterRegistry;

    public GpsPositionRelay(GpsDeviceMappingStorePort mappings, TripTrackingLookupPort trips,
            TrackingIntakePort intake, MeterRegistry meterRegistry) {
        this.mappings = mappings;
        this.trips = trips;
        this.intake = intake;
        this.meterRegistry = meterRegistry;
    }

    /**
     * @param discoverDevices list unknown devices as unmapped (generic webhook) - a polled vendor's
     *     device list comes from «Probar conexión» instead
     */
    @Transactional
    public GpsRelayResult relay(CompanyScope scope, GpsProviderConnection connection, List<Fix> fixes,
            boolean discoverDevices) {
        if (fixes.isEmpty()) {
            return GpsRelayResult.empty();
        }
        UUID companyId = scope.companyId();
        List<GpsDeviceMapping> known = mappings.findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(
                connection.id(), companyId);
        Map<String, GpsDeviceMapping> byDevice = new HashMap<>();
        known.forEach(mapping -> byDevice.put(mapping.externalDeviceId(), mapping));

        Set<UUID> vehicleIds = new HashSet<>();
        Set<String> unknown = new LinkedHashSet<>();
        for (Fix fix : fixes) {
            GpsDeviceMapping mapping = byDevice.get(fix.externalDeviceId());
            if (mapping == null) {
                unknown.add(fix.externalDeviceId());
            } else if (mapping.vehicleId() != null) {
                vehicleIds.add(mapping.vehicleId());
            }
        }
        Map<UUID, TrackedTrip> onRoad = vehicleIds.isEmpty() ? Map.of()
                : trips.findOnRoadByVehicleIds(companyId, vehicleIds);

        int unknownDevices = 0;
        int unmapped = 0;
        int notOnRoad = 0;
        List<TrackingReport> reports = new ArrayList<>();
        List<Integer> reportToFix = new ArrayList<>();
        for (int index = 0; index < fixes.size(); index++) {
            Fix fix = fixes.get(index);
            GpsDeviceMapping mapping = byDevice.get(fix.externalDeviceId());
            if (mapping == null) {
                unknownDevices++;
                continue;
            }
            if (mapping.vehicleId() == null) {
                unmapped++;
                continue;
            }
            TrackedTrip trip = onRoad.get(mapping.vehicleId());
            if (trip == null) {
                notOnRoad++;
                continue;
            }
            reports.add(new TrackingReport(trip.shipmentNumber(), connection.sourceSlug(), fix.recordedAt(),
                    fix.latitude(), fix.longitude(), speed(fix.speedKph()), heading(fix.headingDegrees()),
                    abbreviate(fix.externalDeviceId()), null));
            reportToFix.add(index);
        }

        if (discoverDevices && !unknown.isEmpty() && known.size() < MAX_DISCOVERED_DEVICES) {
            unknown.stream().limit((long) MAX_DISCOVERED_DEVICES - known.size())
                    .filter(device -> device.length() <= 128)
                    .forEach(device -> mappings.discover(companyId, connection.id(), device));
        }

        int recorded = 0;
        int duplicates = 0;
        int thinned = 0;
        int stale = 0;
        int invalid = 0;
        List<GpsRelayResult.ItemError> errors = new ArrayList<>();
        List<TrackingIntakeResult> results = reports.isEmpty() ? List.of() : intake.record(scope, reports);
        for (TrackingIntakeResult result : results) {
            switch (result.outcome()) {
                case RECORDED -> recorded++;
                case DUPLICATE -> duplicates++;
                case THINNED -> thinned++;
                case STALE -> stale++;
                default -> {
                    invalid++;
                    if (errors.size() < MAX_ERRORS) {
                        errors.add(new GpsRelayResult.ItemError(reportToFix.get(result.index()), result.reason()));
                    }
                }
            }
        }

        String provider = connection.provider().name();
        count(provider, "RECORDED", recorded);
        count(provider, "DUPLICATE", duplicates);
        count(provider, "THINNED", thinned);
        count(provider, "STALE", stale);
        count(provider, "INVALID", invalid);
        count(provider, "UNKNOWN_DEVICE", unknownDevices);
        count(provider, "UNMAPPED_DEVICE", unmapped);
        count(provider, "NOT_ON_ROAD", notOnRoad);
        return new GpsRelayResult(fixes.size(), recorded, duplicates, thinned, stale, invalid, unknownDevices,
                unmapped, notOnRoad, List.copyOf(errors));
    }

    /** A negative speed is a vendor's "unknown", not a direction. */
    private static BigDecimal speed(BigDecimal value) {
        return value == null || value.signum() < 0 ? null : value;
    }

    /** Vendors send 360 for north and the odd negative bearing; the intake wants [0, 360). */
    static BigDecimal heading(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal normalised = value.remainder(FULL_TURN);
        return normalised.signum() < 0 ? normalised.add(FULL_TURN) : normalised;
    }

    private static String abbreviate(String value) {
        return value == null || value.length() <= 128 ? value : value.substring(0, 128);
    }

    private void count(String provider, String outcome, int amount) {
        if (amount > 0) {
            Counter.builder(POSITIONS_METRIC).tag("provider", provider).tag("outcome", outcome)
                    .register(meterRegistry).increment(amount);
        }
    }
}
