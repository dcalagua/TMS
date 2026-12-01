package com.ebim.tms.intelligence.application.driver;

/**
 * Which portal form the driver is filling in, and therefore which catalogue the suggestion must
 * come from (IA-6).
 *
 * <ul>
 *   <li>{@link #INCIDENT} - «Reportar incidencia»: a {@code TripExceptionType}; the four stop-only
 *       types only when the problem is about a stop.</li>
 *   <li>{@link #STOP_FAILURE} - «No se pudo atender la parada»: the stop-failure reasons the portal
 *       offers ({@code CUSTOMER_CLOSED}, {@code ADDRESS_NOT_FOUND}, {@code DELIVERY_REJECTED},
 *       {@code DELIVERY_FAILED}, {@code OTHER}).</li>
 *   <li>{@link #DELIVERY} - the delivery result of one order: a {@code DeliveryResult}.</li>
 * </ul>
 */
public enum ProblemContext {
    INCIDENT,
    STOP_FAILURE,
    DELIVERY
}
