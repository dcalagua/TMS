package com.ebim.tms.planning.domain;

/**
 * The small vocabularies of the driver-app parity features (migration V82, ADR-018 addendum), each
 * mirroring a CHECK constraint of that migration. Grouped in one holder because none of them carries
 * behaviour of its own.
 */
public final class DriverAppVocabulary {

    private DriverAppVocabulary() {
    }

    /** Who wrote a trip message. Mirrors {@code ck_trip_message_side}. */
    public enum MessageAuthorSide {
        /** A carrier user, from the portal. */
        CARRIER,
        /** Anyone in the office. */
        OFFICE
    }

    /** What the driver found when checking the load. Mirrors {@code ck_trip_load_check_outcome}. */
    public enum LoadCheckOutcome {
        CONFIRMED,
        WITH_DISCREPANCIES
    }

    /** One kind of load discrepancy. Mirrors {@code ck_trip_load_check_line_kind}. */
    public enum LoadDiscrepancyKind {
        /** Planned and not on the truck. */
        MISSING,
        /** On the truck and not planned. */
        EXTRA,
        /** On the truck, in a state the customer may refuse. */
        DAMAGED
    }

    /** Where a driver's position proposal stands. Mirrors {@code ck_location_position_proposal_status}. */
    public enum LocationProposalStatus {
        PENDING,
        APPROVED,
        REJECTED
    }
}
