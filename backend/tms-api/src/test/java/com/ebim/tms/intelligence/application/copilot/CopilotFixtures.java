package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.planning.application.ControlTowerAdvisoryView;
import com.ebim.tms.planning.application.ControlTowerBlockerView;
import com.ebim.tms.planning.application.ControlTowerExceptionView;
import com.ebim.tms.planning.application.ControlTowerStopView;
import com.ebim.tms.planning.application.ControlTowerSummaryView;
import com.ebim.tms.planning.application.ControlTowerView;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.planning.domain.TripStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/** Control tower snapshots for the copilot tests. */
final class CopilotFixtures {

    static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 1, 15, 0, 0, 0, ZoneOffset.ofHours(-5));

    private CopilotFixtures() {
    }

    static ControlTowerSummaryView summary(long overdue, long departedLate, Long unplanned, long draft) {
        return new ControlTowerSummaryView(draft, 3, 4, 2, 0, departedLate, overdue, 0, 0, 0, unplanned, 0, 0);
    }

    static ControlTowerSummaryView quietSummary() {
        return summary(0, 0, 0L, 0);
    }

    static ControlTowerStopView stop(String shipment, int sequence, Long minutesPast) {
        return new ControlTowerStopView(UUID.randomUUID(), UUID.randomUUID(), shipment, sequence, UUID.randomUUID(),
                "CLI-" + sequence, "Bodega Cliente " + sequence, StopExecutionStatus.PENDING, LocalTime.of(8, 0),
                LocalTime.of(12, 0), NOW.minusMinutes(minutesPast == null ? -30 : minutesPast), minutesPast, null,
                "ABC-123");
    }

    static ControlTowerExceptionView exception(String shipment, TripExceptionType type) {
        return new ControlTowerExceptionView(UUID.randomUUID(), UUID.randomUUID(), shipment, TripStatus.IN_TRANSIT, null,
                type, NOW.minusMinutes(20), "Llamar a Juan Perez al 999-888-777");
    }

    static ControlTowerBlockerView blocker(String shipment, ControlTowerBlockerView.BlockerReason reason) {
        return new ControlTowerBlockerView(UUID.randomUUID(), 7, shipment, reason, "detail");
    }

    static ControlTowerAdvisoryView advisory(ControlTowerAdvisoryView.AdvisoryType type, String shipment) {
        return new ControlTowerAdvisoryView(type, UUID.randomUUID(), shipment, UUID.randomUUID(),
                type == ControlTowerAdvisoryView.AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN ? new BigDecimal("150.00")
                        : null,
                type == ControlTowerAdvisoryView.AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN ? "PEN" : null,
                "The estimated arrival at Bodega Cliente falls outside its service window.");
    }

    static ControlTowerView tower(ControlTowerSummaryView summary, List<ControlTowerExceptionView> exceptions,
            List<ControlTowerStopView> stops, List<ControlTowerBlockerView> blockers,
            List<ControlTowerAdvisoryView> advisories) {
        return new ControlTowerView(DAY, NOW, summary, List.of(), exceptions, stops, blockers, advisories);
    }

    static CopilotFacts facts(ControlTowerView tower) {
        return new CopilotFacts(DAY, NOW, tower, List.of(), 0, List.of(), 0);
    }

    static CopilotFacts quiet() {
        return facts(tower(quietSummary(), List.of(), List.of(), List.of(), List.of()));
    }
}
