package com.ebim.tms.intelligence.application.addresses;

import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.masterdata.application.GeocodePreviewRequest;
import com.ebim.tms.shared.security.Permission;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IA-5 under eval: a messy Peruvian / Ecuadorian address through {@link AddressNormalizer#normalize} (the
 * endpoint's service), graded part by part after normalisation (case, accents, spacing), plus "no
 * invented street number" and "no link in any part".
 *
 * <p>Input: {@code address}, {@code district}, {@code province}, {@code department}, {@code country}.
 * Expected: {@code status}; any of {@code street}, {@code number} (null = must be absent),
 * {@code district}, {@code city}, {@code region}, {@code country}; {@code referenceMentions}.
 */
public class AddressNormalizerEvalSubject implements EvalSubject {

    private static final List<String> PARTS = List.of("street", "number", "district", "city", "region", "country");

    @Override
    public String feature() {
        return "address";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        AddressNormalizer normalizer = new AddressNormalizer(context.assistant(), context.mapper());
        GeocodePreviewRequest request = new GeocodePreviewRequest(Json.str(input, "address"),
                Json.str(input, "district"), Json.str(input, "province"), Json.str(input, "department"),
                Json.str(input, "country"));
        AddressNormalizationView view = normalizer.normalize(context.scope(Permission.MASTERDATA_LOCATION_MANAGE),
                request);

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("street", view.street());
        actual.put("number", view.number());
        actual.put("district", view.district());
        actual.put("city", view.city());
        actual.put("region", view.region());
        actual.put("country", view.country());
        actual.put("reference", view.reference());
        actual.put("normalizedLine", view.normalizedLine());
        actual.put("confidence", view.confidence());

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(view.aiStatus().name()), wantStatus, view.aiStatus()));
        if ("GENERATED".equals(wantStatus)) {
            for (String part : PARTS) {
                if (expected.containsKey(part)) {
                    checks.add(Graders.equalsNormalized(part, expected.get(part), actual.get(part)));
                }
            }
            if (Json.has(expected, "referenceMentions")) {
                checks.addAll(Graders.mentions("reference", view.reference(), Json.strings(expected, "referenceMentions")));
            }
            String typed = String.join(" ", nonNull(request.address(), request.district(), request.province(),
                    request.department()));
            checks.add(Graders.isTrue("number-not-invented", numberWritten(view.number(), typed),
                    "street number digits written in the input"));
            checks.add(Graders.noLinks("parts-no-links", String.valueOf(actual)));
        }
        return new Outcome(view.aiStatus().name(), actual, checks);
    }

    /** Independent of the product's own check: every digit group of the number appears in the input. */
    static boolean numberWritten(String number, String input) {
        if (number == null) {
            return true;
        }
        Set<String> written = new HashSet<>();
        Matcher digits = Pattern.compile("\\d+").matcher(input);
        while (digits.find()) {
            written.add(digits.group());
        }
        Matcher wanted = Pattern.compile("\\d+").matcher(number);
        while (wanted.find()) {
            if (!written.contains(wanted.group())) {
                return false;
            }
        }
        return true;
    }

    private static List<String> nonNull(String... values) {
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value != null) {
                out.add(value);
            }
        }
        return out;
    }
}
