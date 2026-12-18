package com.ebim.tms.tracking.application.port;

import com.ebim.tms.tracking.domain.GpsProvider;
import com.ebim.tms.tracking.domain.GpsProviderException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The pull half of ADR-007, in the shape a real vendor turned out to have (V85, ADR-007 addendum).
 *
 * <p>{@link TrackingProviderPort} was drawn before any vendor existed, as "the position of one trip,
 * on request". Every vendor actually built against answers a different question - "every device of
 * this account, since then" - with one credential per customer account rather than one per
 * deployment. So the vendors implement this per-account, fleet-shaped contract, and the per-trip read
 * of {@code TrackingProviderPort} stays what it was: a fallback that the poller makes unnecessary,
 * because polled positions are now stored like pushed ones (exactly the "poller with its own schedule
 * and quota" ADR-007 named as the next decision).
 *
 * <p>The four rules of {@code TrackingProviderPort} carry over, with one amended:
 * <ol>
 *   <li><b>Normalise at the edge.</b> A {@link Fix} is TMS vocabulary - degrees, km/h, an instant.</li>
 *   <li><b>Company first.</b> A {@link Account} belongs to one connection of one company; an
 *       implementation keeps sessions per connection id and never shares one across tenants.</li>
 *   <li><b>Cost is the caller's.</b> No background work inside an adapter: the poller decides when.</li>
 *   <li><b>Failures are typed, not swallowed.</b> Unlike the per-trip read, the poller must know
 *       <em>why</em> a call failed (credential, quota, outage) to back off and to tell the
 *       administrator, so this contract throws {@link GpsProviderException} instead of answering
 *       empty. Nothing on a screen calls it.</li>
 * </ol>
 */
public interface GpsProviderClient {

    GpsProvider provider();

    /** The account's devices, for «Probar conexión» and the device -> vehicle mapping. */
    List<Device> listDevices(Account account);

    /**
     * Positions reported since {@code since} (inclusive, best effort), newest per device included.
     * Callers filter to mapped devices and to vehicles on the road; an adapter returns what the
     * account has.
     */
    List<Fix> fetchPositions(Account account, OffsetDateTime since);

    /**
     * Everything an adapter needs to talk to one account. {@code secrets} is the opened credential
     * document - used and dropped, never logged.
     */
    record Account(UUID connectionId, UUID companyId, String endpointUrl, Map<String, String> secrets) {

        public String secret(String key) {
            String value = secrets == null ? null : secrets.get(key);
            return value == null || value.isBlank() ? null : value;
        }

        @Override
        public String toString() {
            // Never the secrets: a record's default toString would print them into any log line
            // that mentions the account.
            return "Account[connectionId=" + connectionId + ", companyId=" + companyId + ", endpointUrl="
                    + endpointUrl + "]";
        }
    }

    /** A vendor device as the vendor names it. {@code licensePlate} when the vendor keeps one. */
    record Device(String externalId, String name, String licensePlate) {
    }

    /** One normalised position of one device. Speed and heading are optional. */
    record Fix(String externalDeviceId, OffsetDateTime recordedAt, BigDecimal latitude, BigDecimal longitude,
            BigDecimal speedKph, BigDecimal headingDegrees) {
    }
}
