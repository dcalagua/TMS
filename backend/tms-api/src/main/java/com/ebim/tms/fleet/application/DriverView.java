package com.ebim.tms.fleet.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.DriverLoginPort;
import com.ebim.tms.fleet.domain.Carrier;
import com.ebim.tms.fleet.domain.Driver;
import com.ebim.tms.shared.reference.DriverLicenseStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * API-facing view of a {@link Driver}, kept separate from the JPA entity (review chain rule).
 *
 * <p>Carries the two derived values the frontend must not compute itself: {@code fullName}, so a
 * screen never has to guess the order of the two name columns, and {@code licenseStatus}, so the
 * badge on a list, the warning in a picker and the refusal from an assignment all come from one
 * rule ({@link DriverLicenseStatus}) evaluated in one place.
 *
 * @param licenseStatus judged against the company's own current day, not the server's - see
 *     {@code DriverService.today}
 */
@DeclaredNullability
public record DriverView(
        UUID id,
        String code,
        String firstName,
        String lastName,
        String fullName,
        String documentType,
        String documentNumber,
        @Nullable String phone,
        String licenseNumber,
        @Nullable String licenseCategory,
        @Nullable LocalDate licenseExpiresOn,
        DriverLicenseStatus licenseStatus,
        @Nullable UUID carrierId,
        @Nullable String carrierCode,
        @Nullable String carrierBusinessName,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        /** The app login of this driver (ADR-044), or null when the driver has none. */
        DriverLoginPort.@Nullable DriverLogin linkedUser) {

    /**
     * @param carrier the driver's carrier, already resolved by the caller (batched for lists) -
     *     {@code null} when the driver is the company's own staff
     * @param today the day the licence status is judged against
     */
    public static DriverView from(Driver driver, Carrier carrier, LocalDate today) {
        return from(driver, carrier, today, null);
    }

    /** {@link #from(Driver, Carrier, LocalDate)} with the driver's app login (ADR-044), or null. */
    public static DriverView from(Driver driver, Carrier carrier, LocalDate today,
            DriverLoginPort.DriverLogin linkedUser) {
        return new DriverView(driver.id(), driver.code(), driver.firstName(), driver.lastName(), driver.fullName(),
                driver.documentType(), driver.documentNumber(), driver.phone(), driver.licenseNumber(),
                driver.licenseCategory(), driver.licenseExpiresOn(),
                DriverLicenseStatus.of(driver.licenseExpiresOn(), today), driver.carrierId(),
                carrier == null ? null : carrier.code(), carrier == null ? null : carrier.businessName(),
                driver.active(), driver.createdAt(), driver.updatedAt(), linkedUser);
    }
}
