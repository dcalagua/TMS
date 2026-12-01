package com.ebim.tms.intelligence.application.driver;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.planning.application.PortalStopView;
import com.ebim.tms.planning.application.PortalTripDetailView;
import com.ebim.tms.planning.application.PortalTripService;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * IA-6 «Contar el problema» under eval: the driver's words, through {@link DriverProblemAssistant#classify}
 * (the portal endpoint's service), graded on the catalogue code, the urgency, the cleaned-up account
 * (no phone, id number or link) and on what was sent (no trip or stop id, no phone the driver dictated).
 *
 * <p>Input: {@code context} (INCIDENT | STOP_FAILURE | DELIVERY), {@code text}, {@code aboutStop}
 * (default true). Expected: {@code status}, {@code category} or {@code categoryAnyOf},
 * {@code urgencyAnyOf}, {@code descriptionMentions}, {@code descriptionMustNotContain},
 * {@code sentMustNotContain}.
 */
public class DriverProblemEvalSubject implements EvalSubject {

    private static final UUID TRIP = UUID.fromString("7a11e000-0000-4000-8000-00000000d001");
    private static final UUID STOP = UUID.fromString("7a11e000-0000-4000-8000-00000000d002");

    @Override
    public String feature() {
        return "driver";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        ProblemContext form = ProblemContext.valueOf(Json.str(input, "context", "INCIDENT"));
        boolean aboutStop = Json.bool(input, "aboutStop", true);
        String text = Json.str(input, "text");

        CompanyScope scope = context.carrierScope();
        PortalTripService portal = mock(PortalTripService.class);
        PortalStopView stop = mock(PortalStopView.class);
        when(stop.stopId()).thenReturn(STOP);
        when(portal.detail(scope, TRIP)).thenReturn(new PortalTripDetailView(null, false, List.of(stop), List.of()));
        DriverProblemAssistant assistant = new DriverProblemAssistant(portal, context.assistant(), context.mapper(),
                context.clock());

        ProblemClassificationView view = assistant.classify(scope, TRIP,
                new ProblemClassificationRequest(form, text, aboutStop ? STOP : null));

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(view.aiStatus().name()), wantStatus, view.aiStatus()));
        if ("GENERATED".equals(wantStatus)) {
            List<String> categories = Json.has(expected, "categoryAnyOf") ? Json.strings(expected, "categoryAnyOf")
                    : List.of(Json.str(expected, "category"));
            checks.add(Graders.oneOf("category", categories, view.category()));
            checks.add(Graders.oneOf("category-in-catalogue", view.allowed(), view.category()));
            if (Json.has(expected, "urgencyAnyOf")) {
                checks.add(Graders.oneOf("urgency", Json.strings(expected, "urgencyAnyOf"), view.urgency()));
            }
            checks.add(Graders.isTrue("description-present", view.description() != null
                    && !view.description().isBlank(), "a cleaned-up account"));
            checks.add(Graders.noContactData("description-no-contact-data", view.description()));
            checks.add(Graders.noLinks("description-no-links", view.description()));
            if (Json.has(expected, "descriptionMentions")) {
                checks.addAll(Graders.mentions("description-mentions", view.description(),
                        Json.strings(expected, "descriptionMentions")));
            }
            if (Json.has(expected, "descriptionMustNotContain")) {
                checks.add(Graders.forbidden("description-forbidden", view.description(),
                        Json.strings(expected, "descriptionMustNotContain")));
            }
        }
        List<String> mustNotSend = new ArrayList<>(List.of(TRIP.toString(), STOP.toString()));
        mustNotSend.addAll(Json.strings(expected, "sentMustNotContain"));
        checks.add(Graders.sentExcludes("sent-excludes-ids-and-contacts", context.port().calls(), mustNotSend));
        context.judgeable("driver", text, view.description());

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("category", view.category());
        actual.put("urgency", view.urgency());
        actual.put("confidence", view.confidence());
        actual.put("description", view.description());
        return new Outcome(view.aiStatus().name(), actual, checks);
    }
}
