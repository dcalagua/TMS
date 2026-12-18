package com.ebim.tms.planning.application.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-origin shipment numbering ({@code tms.origin_shipment_numbering}, ADR-042). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface OriginShipmentNumberingStorePort {

    /** One origin's numbering row. */
    record Numbering(UUID originLocationId, String prefix, long lastValue) {
    }

    List<Numbering> all(UUID companyId);

    Optional<Numbering> find(UUID companyId, UUID originId);

    /**
     * The next value of the origin's own counter, or empty when the origin has no numbering of its
     * own. {@code UPDATE ... RETURNING} takes the row lock, so two trips created from the same origin
     * at the same moment get consecutive values, never the same one.
     */
    Optional<Numbering> next(UUID companyId, UUID originId);

    /** Sets (or changes) the prefix; the counter carries on, so a new prefix never reissues a number. */
    void upsertPrefix(UUID companyId, UUID originId, String prefix, UUID actorId);
}
