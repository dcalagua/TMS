package com.ebim.tms.integration.connector.domain;

/**
 * What TMS did with one connector event (V88 {@code ck_order_connector_event_status}).
 *
 * <ul>
 *   <li>{@code RECEIVED} - stored, not processed yet (or being processed right now);</li>
 *   <li>{@code CREATED} / {@code UPDATED} / {@code UNCHANGED} - the order upsert's own outcome;</li>
 *   <li>{@code HELD} - a cancellation on the platform became a hold on the order (ADR-025 D-03);</li>
 *   <li>{@code SKIPPED} - nothing to do: a status the mapping ignores, a stale delivery, an order that
 *       is already planned, a cancellation of an order TMS never received;</li>
 *   <li>{@code FAILED} - refused by a rule (unknown origin, invalid address, ...). Retryable.</li>
 * </ul>
 */
public enum ConnectorEventStatus {
    RECEIVED,
    CREATED,
    UPDATED,
    UNCHANGED,
    HELD,
    SKIPPED,
    FAILED;

    /** Whether the payload must be kept for a retry ({@code ck_order_connector_event_payload}). */
    public boolean keepsPayload() {
        return this == RECEIVED || this == FAILED;
    }
}
