package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.TransportEventSource;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the carrier sees of a recorded delivery (V70): the same row the office corrects, so a result
 * the office fixed shows here fixed, with {@code source} saying who recorded it last. The refused
 * amounts are null when no quantities were recorded. {@code refusedLines} (V75) lists the products
 * that came back, empty when none did or nobody said which.
 */
@DeclaredNullability
public record PortalDeliveryView(UUID id, DeliveryResult result, @Nullable OffsetDateTime deliveredAt,
        @Nullable String receiverName, @Nullable String receiverDocument, @Nullable String notes,
        TransportEventSource source, OffsetDateTime recordedAt, int evidenceCount,
        @Nullable BigDecimal refusedWeightKg, @Nullable BigDecimal refusedVolumeM3, @Nullable BigDecimal refusedPallets,
        List<RefusedLineView> refusedLines) {

    /** One product the customer refused, in the line's own unit. */
    @DeclaredNullability
    public record RefusedLineView(UUID orderLineId, @Nullable Integer lineNumber, @Nullable String materialCode,
            BigDecimal quantity, String uom, @Nullable String notes) {
    }
}
