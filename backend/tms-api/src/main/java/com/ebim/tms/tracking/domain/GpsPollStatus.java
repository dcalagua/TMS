package com.ebim.tms.tracking.domain;

/** How the last poll of a GPS connection ended. Mirrors {@code ck_gps_provider_connection_status} (V85). */
public enum GpsPollStatus {
    OK,
    FAILED,
    /** The vendor refused the credential, or the stored one cannot be opened: somebody re-enters it. */
    AUTH_FAILED,
    RATE_LIMITED,
    /** The company is inactive or its organization suspended (ADR-021): no positions are taken. */
    SKIPPED_SUSPENDED,
    /** Admitted by the column; the poller does not write it - {@code circuitOpenUntil} says it. */
    CIRCUIT_OPEN
}
