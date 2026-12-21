package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripExceptionStatus;
import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A problem on a portal trip (V70): reported by the carrier or by the office, open or resolved. */
@DeclaredNullability
public record PortalIncidentView(UUID id, @Nullable UUID tripStopId, @Nullable Integer stopSequence,
        TripExceptionType exceptionType, TripExceptionStatus status, OffsetDateTime reportedAt, @Nullable String notes,
        @Nullable OffsetDateTime resolvedAt, int videoCount) {
}
