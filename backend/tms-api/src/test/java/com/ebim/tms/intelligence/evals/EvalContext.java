package com.ebim.tms.intelligence.evals;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiFeatureSwitches;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiResponseCache;
import com.ebim.tms.intelligence.application.port.AiCompanySwitch;
import com.ebim.tms.intelligence.application.port.AiUsageLedger;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;

/**
 * What a subject needs to run one case: the model ({@link #port()}) behind a real {@link AiAssistant}
 * (every switch on, no budget ceiling, no cache - each case is a fresh, isolated trial), a fixed clock
 * (2026-11-30 10:00 in Lima: "mañana" is 2026-12-01), a company scope, and the repository root for
 * sample files.
 */
public final class EvalContext {

    /** 2026-11-30 10:00 America/Lima - every relative date in the datasets is read against it. */
    public static final Instant NOW = Instant.parse("2026-11-30T15:00:00Z");
    public static final UUID COMPANY = UUID.fromString("7a11e000-0000-4000-8000-00000000e7a1");

    private final EvalMode mode;
    private final EvalDataset.EvalCase evalCase;
    private final RecordingAiPort port;
    private final AiAssistant assistant;
    private final LiveConfig live;
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final List<Judgeable> judgeables = new ArrayList<>();

    /** Text a live-mode LLM judge may grade, with the facts it must stay within. */
    public record Judgeable(String rubric, String facts, String output) {
    }

    EvalContext(EvalMode mode, EvalDataset.EvalCase evalCase, RecordingAiPort port, LiveConfig live) {
        this.mode = mode;
        this.evalCase = evalCase;
        this.port = port;
        this.live = live;
        AiProperties properties = new AiProperties(true, port.model(), "low", 4000, 0, Duration.ZERO,
                Duration.ofSeconds(90), true, null);
        this.assistant = new AiAssistant(port, alwaysOn(), discardingLedger(),
                new AiResponseCache(properties, clock), properties, new AuditActorProvider(), clock,
                AiFeatureSwitches.allOn(), new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
    }

    public EvalMode mode() {
        return mode;
    }

    public EvalDataset.EvalCase evalCase() {
        return evalCase;
    }

    public RecordingAiPort port() {
        return port;
    }

    /** The real gatekeeper, over the eval's model. */
    public AiAssistant assistant() {
        return assistant;
    }

    public ObjectMapper mapper() {
        return Json.MAPPER;
    }

    public Clock clock() {
        return clock;
    }

    /** Live settings (key, model) - only in {@link EvalMode#LIVE}. */
    public LiveConfig live() {
        return live;
    }

    /** An office user of the eval company in Lima, holding exactly these permissions. */
    public CompanyScope scope(Set<Permission> permissions) {
        return new CompanyScope(COMPANY, "VALLE-NORTE", "Grupo Valle Norte (ficticio)", "America/Lima",
                UUID.fromString("7a11e000-0000-4000-8000-0000000000a1"), "EBIM-DEMO", "Demo", permissions);
    }

    public CompanyScope scope(Permission... permissions) {
        return scope(permissions.length == 0 ? Set.of() : EnumSet.of(permissions[0], permissions));
    }

    /** A carrier-portal user (the driver assistant's caller). */
    public CompanyScope carrierScope() {
        return new CompanyScope(COMPANY, "VALLE-NORTE", "Grupo Valle Norte (ficticio)", "America/Lima",
                UUID.fromString("7a11e000-0000-4000-8000-0000000000a1"), "EBIM-DEMO", "Demo", Set.of(),
                UUID.fromString("7a11e000-0000-4000-8000-0000000000c1"));
    }

    private final List<RecordingAiPort.Call> externalCalls = new ArrayList<>();

    /** A model call made outside {@code AiAssistPort} (ADR-030's route provider), for the report's tokens. */
    public void recordExternal(RecordingAiPort.Call call) {
        externalCalls.add(call);
    }

    /** Every model call of this case: through the port and outside it. */
    public List<RecordingAiPort.Call> allCalls() {
        List<RecordingAiPort.Call> all = new ArrayList<>(port.calls());
        all.addAll(externalCalls);
        return all;
    }

    /** Offers text to the optional live-mode judge. Ignored in mock mode. */
    public void judgeable(String rubric, String facts, String output) {
        if (output != null && !output.isBlank()) {
            judgeables.add(new Judgeable(rubric, facts, output));
        }
    }

    List<Judgeable> judgeables() {
        return List.copyOf(judgeables);
    }

    /** The repository root (the directory holding {@code docs/demo}). */
    public static Path repoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (Path candidate = dir; candidate != null; candidate = candidate.getParent()) {
            if (Files.isDirectory(candidate.resolve("docs").resolve("demo"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("Cannot find the repository root (docs/demo) above " + dir);
    }

    private static AiCompanySwitch alwaysOn() {
        return new AiCompanySwitch() {
            @Override
            public boolean isEnabled(UUID companyId) {
                return true;
            }

            @Override
            public void setEnabled(UUID companyId, boolean enabled, UUID actorId) {
            }
        };
    }

    private static AiUsageLedger discardingLedger() {
        return new AiUsageLedger() {
            @Override
            public long tokensSince(UUID companyId, Instant since) {
                return 0;
            }

            @Override
            public long carrierTokensSince(UUID companyId, UUID carrierId, Instant since) {
                return 0;
            }

            @Override
            public void record(Entry entry) {
            }
        };
    }
}
