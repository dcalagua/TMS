package com.ebim.tms.shared.reference;

import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and corrects the coordinates of a {@code tms.location}, for a module that does not own it
 * (migration V82: a driver's position proposal, applied by the office). Implemented by
 * {@code masterdata}, which records the change on the location's audit trail.
 */
public interface LocationCoordinatesPort {

    /** The location's name, code and coordinates, or empty when it is not this company's. */
    Optional<LocationCoordinates> find(UUID companyId, UUID locationId);

    /**
     * Sets the location's latitude and longitude in the caller's transaction and audits it as an
     * {@code UPDATE} of the location, naming the proposal it came from.
     */
    void correct(CompanyScope scope, UUID locationId, BigDecimal latitude, BigDecimal longitude, UUID proposalId);

    /** What a reviewer compares a proposal against. */
    record LocationCoordinates(UUID id, String code, String name, String address, BigDecimal latitude,
            BigDecimal longitude) {
    }
}
