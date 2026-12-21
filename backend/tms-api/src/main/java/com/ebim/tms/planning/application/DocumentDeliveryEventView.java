package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DocumentDeliveryEventType;
import com.ebim.tms.planning.domain.DocumentDeliveryReason;
import com.ebim.tms.planning.domain.DocumentDeliveryStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One entry of a tracked document's history. */
@DeclaredNullability
public record DocumentDeliveryEventView(UUID id, DocumentDeliveryEventType eventType,
        @Nullable DocumentDeliveryStatus status, @Nullable DocumentDeliveryReason reasonCode, @Nullable String remark,
        @Nullable OffsetDateTime reportedAt, @Nullable String actorName, OffsetDateTime recordedAt) {
}
