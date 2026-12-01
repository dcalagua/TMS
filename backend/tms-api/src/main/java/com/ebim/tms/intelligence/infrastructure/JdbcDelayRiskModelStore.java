package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskModel;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskModelStore;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** {@code tms.delay_risk_model} (V84) through JDBC, the model as JSON. */
@Component
public class JdbcDelayRiskModelStore implements DelayRiskModelStore {

    private static final Logger log = LoggerFactory.getLogger(JdbcDelayRiskModelStore.class);

    private static final String READ_SQL = """
            SELECT model_json::text FROM tms.delay_risk_model WHERE company_id = ? AND model_version = ?
            """;

    private static final String UPSERT_SQL = """
            INSERT INTO tms.delay_risk_model (company_id, model_version, fitted_at, fitted_by, window_from,
                                              window_to, sample_size, late_count, model_json)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
            ON CONFLICT (company_id) DO UPDATE
               SET model_version = EXCLUDED.model_version,
                   fitted_at = EXCLUDED.fitted_at,
                   fitted_by = EXCLUDED.fitted_by,
                   window_from = EXCLUDED.window_from,
                   window_to = EXCLUDED.window_to,
                   sample_size = EXCLUDED.sample_size,
                   late_count = EXCLUDED.late_count,
                   model_json = EXCLUDED.model_json
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcDelayRiskModelStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<DelayRiskModel> load(UUID companyId) {
        List<String> rows = jdbc.queryForList(READ_SQL, String.class, companyId, DelayRiskModel.CURRENT_VERSION);
        if (rows.isEmpty() || rows.get(0) == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(objectMapper.readValue(rows.get(0), DelayRiskModel.class));
        } catch (RuntimeException unreadable) {
            // A row the code cannot read is a model nobody can use: the rule answers until a refit.
            log.warn("The delay-risk model of a company could not be read ({}); the rule will answer",
                    unreadable.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void save(UUID companyId, DelayRiskModel model, UUID fittedBy) {
        jdbc.update(UPSERT_SQL, companyId, model.version(), Timestamp.from(model.fittedAt().toInstant()), fittedBy,
                java.sql.Date.valueOf(model.windowFrom()), java.sql.Date.valueOf(model.windowTo()),
                model.sampleSize(), model.lateCount(), objectMapper.writeValueAsString(model));
    }
}
