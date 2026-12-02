package com.ebim.tms.shared.api;

import java.io.Serial;

/**
 * A driver's «Iniciar viaje» refused because the company does not let drivers start trips
 * ({@code company_settings.driver_can_start_trip}, ADR-044). A {@link ConflictException}, answered with its
 * own problem code ({@code driver-start-disabled}) so the app can say why instead of retrying.
 */
public class DriverStartDisabledException extends ConflictException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DriverStartDisabledException(String message) {
        super(message);
    }
}
