package com.ebim.tms.intelligence.application.port;

import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code tms.delay_risk_model} (V84): one fitted model per company, replaced by each fit. RLS keeps
 * a company to its own row; the implementation also names the company in every statement.
 */
public interface DelayRiskModelStore {

    /** The company's model, or empty when never fitted or unreadable (the rule answers then). */
    Optional<DelayRiskModel> load(UUID companyId);

    /** Insert or replace the company's model. {@code fittedBy} is null for the scheduled job. */
    void save(UUID companyId, DelayRiskModel model, UUID fittedBy);
}
