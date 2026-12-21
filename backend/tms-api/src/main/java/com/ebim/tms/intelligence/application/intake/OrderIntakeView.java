package com.ebim.tms.intelligence.application.intake;

import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The answer of {@code POST /api/v1/intelligence/orders/intake}: drafts to review, never orders.
 *
 * @param aiStatus {@code GENERATED} when the model read the text; any other value means there are
 *     no drafts and says why (AI off for the company, refused, failed...)
 * @param warnings what the model could not place ("la línea 7 no indica cantidad"), in Spanish
 * @param readyCount how many drafts are creatable as they stand
 */
@DeclaredNullability
public record OrderIntakeView(
        AiNarrationStatus aiStatus,
        @Nullable String aiModel,
        boolean aiCached,
        OrderIntakeSource source,
        List<OrderDraftView> drafts,
        List<String> warnings,
        int readyCount,
        OffsetDateTime generatedAt) {

    public OrderIntakeView {
        drafts = List.copyOf(drafts);
        warnings = List.copyOf(warnings);
    }
}
