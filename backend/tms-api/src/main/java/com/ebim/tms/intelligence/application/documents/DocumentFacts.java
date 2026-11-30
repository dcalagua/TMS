package com.ebim.tms.intelligence.application.documents;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What TMS already knows that a read document can be compared with - collected by
 * {@link DocumentFactCollector} through the owning modules' application services, each family only
 * when the caller holds its read permission. <b>Never sent to the model</b>: it is the other side of
 * the deterministic comparison. A {@code null} family means "not asked for, or not readable", and its
 * checks are skipped rather than reported as failures.
 */
public record DocumentFacts(
        Regime regime,
        Carrier selectedCarrier,
        List<Carrier> issuerCarriers,
        Trip trip,
        Map<String, Trip> tripsByShipment,
        List<RegisteredDocument> registeredDocuments,
        Delivery delivery,
        LocalDate today,
        ZoneId zone) {

    public DocumentFacts {
        issuerCarriers = issuerCarriers == null ? null : List.copyOf(issuerCarriers);
        tripsByShipment = tripsByShipment == null ? Map.of() : Map.copyOf(tripsByShipment);
        registeredDocuments = registeredDocuments == null ? null : List.copyOf(registeredDocuments);
    }

    public static DocumentFacts empty(LocalDate today, ZoneId zone) {
        return new DocumentFacts(null, null, null, null, Map.of(), null, null, today, zone);
    }

    public DocumentFacts withRegime(Regime value) {
        return new DocumentFacts(value, selectedCarrier, issuerCarriers, trip, tripsByShipment, registeredDocuments,
                delivery, today, zone);
    }

    public DocumentFacts withSelectedCarrier(Carrier value) {
        return new DocumentFacts(regime, value, issuerCarriers, trip, tripsByShipment, registeredDocuments, delivery,
                today, zone);
    }

    public DocumentFacts withIssuerCarriers(List<Carrier> value) {
        return new DocumentFacts(regime, selectedCarrier, value, trip, tripsByShipment, registeredDocuments, delivery,
                today, zone);
    }

    public DocumentFacts withTrip(Trip value) {
        return new DocumentFacts(regime, selectedCarrier, issuerCarriers, value, tripsByShipment, registeredDocuments,
                delivery, today, zone);
    }

    public DocumentFacts withTripsByShipment(Map<String, Trip> value) {
        return new DocumentFacts(regime, selectedCarrier, issuerCarriers, trip, value, registeredDocuments, delivery,
                today, zone);
    }

    public DocumentFacts withRegisteredDocuments(List<RegisteredDocument> value) {
        return new DocumentFacts(regime, selectedCarrier, issuerCarriers, trip, tripsByShipment, value, delivery,
                today, zone);
    }

    public DocumentFacts withDelivery(Delivery value) {
        return new DocumentFacts(regime, selectedCarrier, issuerCarriers, trip, tripsByShipment, registeredDocuments,
                value, today, zone);
    }

    /** The company's tax regime as far as a received invoice's shape goes (ADR-027). */
    public record Regime(String country, String vatLabel, String taxIdRule, String documentNumberPattern,
            String documentNumberPlaceholder, List<BigDecimal> allowedVatRates, BigDecimal breakdownTolerance) {

        public Regime {
            allowedVatRates = allowedVatRates == null ? List.of() : List.copyOf(allowedVatRates);
        }
    }

    public record Carrier(UUID id, String name, String taxIdType, String taxId) {
    }

    /** @param carrierTaxId the tax id of the trip's carrier, when the caller may read carriers */
    public record Trip(UUID id, String shipmentNumber, String plate, UUID carrierId, String carrierName,
            String carrierTaxId) {
    }

    /** A logistics document the ERP registered (ADR-028), as far as the guide checks go. */
    public record RegisteredDocument(UUID id, String documentType, String documentNumber, LocalDate issueDate,
            String issuerTaxId, String fiscalCountry, String authorizationNumber, LocalDate transportStartDate,
            String carrierTaxId, String vehiclePlate) {
    }

    /** A document delivery on a trip (ADR-018) whose signed copy is being read. */
    public record Delivery(UUID id, UUID tripId, String documentType, String documentNumber,
            OffsetDateTime dispatchedAt, OffsetDateTime reportedAt, String status) {
    }
}
