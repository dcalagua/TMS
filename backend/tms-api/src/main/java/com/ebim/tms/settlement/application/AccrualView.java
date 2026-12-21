package com.ebim.tms.settlement.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;

/** One accrual with its movements (V65). The movements sum to {@code summary.balance}. */
@DeclaredNullability
public record AccrualView(AccrualSummaryView summary, List<AccrualEntryView> entries) {

    public AccrualView {
        entries = List.copyOf(entries);
    }
}
