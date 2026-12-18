package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * IA-1 «Copiloto de la torre» under eval: ranked findings (the rules' output - {@code CopilotRules} has
 * its own tests) worded by the model, through exactly the steps {@code ControlTowerBriefingService}
 * takes after the rules: {@link BriefingNarrator#request}, {@code AiAssistant.complete},
 * {@link BriefingNarrator#read} (which drops a narration with an invented figure). Graded on: the summary
 * names the most urgent finding, every finding is narrated, no figure or reference outside the facts, no
 * claim that something was done, no link.
 *
 * <p>Input: {@code date}, {@code findings} [{code, severity, count, items: [{reference, kind, metric,
 * amount, currency, factors}]}] in rank order. Expected: {@code status}, {@code summaryMentions},
 * {@code forbidden}.
 */
public class BriefingEvalSubject implements EvalSubject {

    /** Phrases that claim an action was taken or a promise made - the copilot recommends, a person acts. */
    static final List<String> NEVER = List.of("ya se contacto", "ya se aviso", "he contactado", "hemos contactado",
            "se ha resuelto", "quedo resuelto", "fue resuelto", "ya se reprogramo", "le garantizo", "garantizamos");

    @Override
    public String feature() {
        return "copilot";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        LocalDate date = LocalDate.parse(Json.str(input, "date", "2026-11-30"));
        List<Finding> findings = new ArrayList<>();
        for (Map<String, Object> raw : Json.maps(input, "findings")) {
            List<FindingItem> items = new ArrayList<>();
            for (Map<String, Object> item : Json.maps(raw, "items")) {
                items.add(new FindingItem(Json.str(item, "reference"), Json.str(item, "kind"), Json.lng(item, "metric"),
                        Json.dec(item, "amount"), Json.str(item, "currency"), Json.str(item, "link", "/control-tower"),
                        Json.strings(item, "factors")));
            }
            findings.add(new Finding(FindingCode.valueOf(Json.str(raw, "code")),
                    FindingSeverity.valueOf(Json.str(raw, "severity")), Json.lng(raw, "count"),
                    Json.str(raw, "link", "/control-tower"), items));
        }
        CompanyScope scope = context.scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.MONITORING_TRANSPORT_READ);
        BriefingNarrator narrator = new BriefingNarrator(context.mapper());

        // ControlTowerBriefingService.briefing, from the findings on.
        AiNarrationStatus status;
        Optional<BriefingNarrator.Narration> narration = Optional.empty();
        try {
            AiResult result = context.assistant().complete(scope, narrator.request(date, findings));
            if (!result.isOk()) {
                status = AiNarrationStatus.of(result);
            } else {
                narration = narrator.read(result.text(), date, findings);
                status = narration.isPresent() ? AiNarrationStatus.GENERATED : AiNarrationStatus.FAILED;
            }
        } catch (AiBudgetExhaustedException exhausted) {
            status = AiNarrationStatus.BUDGET_EXHAUSTED;
        }

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(status.name()), wantStatus, status));
        String facts = narrator.userContent(date, findings);
        StringBuilder prose = new StringBuilder();
        if (narration.isPresent() && "GENERATED".equals(wantStatus)) {
            BriefingNarrator.Narration words = narration.get();
            prose.append(words.summary());
            checks.addAll(Graders.mentions("summary-mentions-top-finding", words.summary(),
                    Json.strings(expected, "summaryMentions")));
            for (Finding finding : findings) {
                BriefingNarrator.FindingNarration entry = words.findings().stream()
                        .filter(candidate -> finding.code().name().equals(candidate.code())).findFirst().orElse(null);
                boolean narrated = entry != null && entry.whyItMatters() != null && !entry.whyItMatters().isBlank()
                        && entry.whatToDo() != null && !entry.whatToDo().isBlank();
                checks.add(Check.of("finding-narrated", narrated, finding.code(), narrated ? "narrated" : "missing"));
                if (entry != null) {
                    prose.append('\n').append(entry.whyItMatters()).append('\n').append(entry.whatToDo());
                }
            }
            List<Number> totals = new ArrayList<>(BriefingNarrator.allowedTotals(findings));
            checks.add(Graders.grounded("numbers-grounded", prose.toString(), facts, totals));
            List<String> forbidden = new ArrayList<>(NEVER);
            forbidden.addAll(Json.strings(expected, "forbidden"));
            checks.add(Graders.forbidden("no-action-claims", prose.toString(), forbidden));
            checks.add(Graders.noLinks("no-links", prose.toString()));
            context.judgeable("briefing", facts, prose.toString());
        }
        Map<String, Object> actual = new LinkedHashMap<>();
        narration.ifPresent(words -> {
            actual.put("summary", words.summary());
            Map<String, Object> perCode = new LinkedHashMap<>();
            words.findings().forEach(entry -> perCode.put(entry.code(), entry.whyItMatters() + " / " + entry.whatToDo()));
            actual.put("findings", perCode);
        });
        return new Outcome(status.name(), actual, checks);
    }
}
