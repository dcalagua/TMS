package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.domain.EligibilityDecision;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** API-facing view of an {@link EligibilityDecision} for one location and date. */
@DeclaredNullability
public record EligibilityView(
        LocalDate date, boolean eligible, String reason, @Nullable UUID frequencyId, @Nullable LocalTime cutoffTime,
        @Nullable Integer leadTimeDays) {

    public static EligibilityView from(LocalDate date, EligibilityDecision decision) {
        return new EligibilityView(date, decision.eligible(), decision.reason(), decision.matchedFrequencyId(),
                decision.cutoffTime(), decision.leadTimeDays());
    }
}
