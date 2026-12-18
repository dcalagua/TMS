package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * IA-1: the control tower's shift briefing.
 *
 * <ol>
 *   <li>collect the facts the caller may read ({@link CopilotFactCollector});</li>
 *   <li>decide the findings ({@link CopilotRules}) - deterministic, ranked, always returned;</li>
 *   <li>ask the model to word them ({@link BriefingNarrator}) when AI is on for the company.</li>
 * </ol>
 *
 * <p>Step 3 can only add words. Disabled, out of budget, refused, failed, or answering in a shape
 * the schema did not promise: the findings come back unchanged with a status that says why.
 *
 * <p>Not transactional: each fact read opens its own read-only transaction inside the owning
 * service, and the model call happens outside any of them.
 */
@Service
public class ControlTowerBriefingService {

    private final CopilotFactCollector collector;
    private final BriefingNarrator narrator;
    private final AiAssistant assistant;

    public ControlTowerBriefingService(CopilotFactCollector collector, BriefingNarrator narrator,
            AiAssistant assistant) {
        this.collector = collector;
        this.narrator = narrator;
        this.assistant = assistant;
    }

    public BriefingView briefing(CompanyScope scope, LocalDate date) {
        CopilotFacts facts = collector.collect(scope, date);
        List<Finding> findings = CopilotRules.evaluate(facts);

        AiAvailability availability = assistant.availability(scope, AiFeatures.CONTROL_TOWER_BRIEFING);
        if (availability != AiAvailability.ENABLED) {
            return deterministic(facts, findings, AiNarrationStatus.of(availability));
        }
        if (findings.isEmpty()) {
            return deterministic(facts, findings, AiNarrationStatus.NOTHING_TO_NARRATE);
        }

        AiResult result;
        try {
            result = assistant.complete(scope, narrator.request(facts.date(), findings));
        } catch (AiBudgetExhaustedException exhausted) {
            return deterministic(facts, findings, AiNarrationStatus.BUDGET_EXHAUSTED);
        }
        if (!result.isOk()) {
            return deterministic(facts, findings, AiNarrationStatus.of(result));
        }
        Optional<BriefingNarrator.Narration> narration = narrator.read(result.text(), facts.date(), findings);
        if (narration.isEmpty()) {
            return deterministic(facts, findings, AiNarrationStatus.FAILED);
        }
        Map<String, BriefingNarrator.FindingNarration> byCode = narration.get().findings().stream()
                .collect(Collectors.toMap(BriefingNarrator.FindingNarration::code, Function.identity()));
        List<BriefingView.FindingView> views = findings.stream()
                .map(finding -> {
                    BriefingNarrator.FindingNarration words = byCode.get(finding.code().name());
                    return view(finding, words == null ? null : blankToNull(words.whyItMatters()),
                            words == null ? null : blankToNull(words.whatToDo()));
                })
                .toList();
        return new BriefingView(facts.date(), facts.generatedAt(), views, AiNarrationStatus.GENERATED,
                result.model(), result.cached(), narration.get().summary());
    }

    private static BriefingView deterministic(CopilotFacts facts, List<Finding> findings, AiNarrationStatus status) {
        return new BriefingView(facts.date(), facts.generatedAt(),
                findings.stream().map(finding -> view(finding, null, null)).toList(), status, null, false, null);
    }

    private static BriefingView.FindingView view(Finding finding, String whyItMatters, String whatToDo) {
        return new BriefingView.FindingView(finding.code(), finding.severity(), finding.count(), finding.link(),
                finding.items(), whyItMatters, whatToDo);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
