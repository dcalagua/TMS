package com.ebim.tms.ai.domain;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceQuestion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * What «Optimizar paradas» asks a model (ADR-030): the fixed instructions and the question as
 * compact JSON. Pure text building, with no vendor and no framework, so the same words reach any
 * model behind {@code StopSequenceModelPort}.
 *
 * <p><b>Numbers only, by construction.</b> The question carries the origin, the stops by their
 * position in the planner's list and the distance matrix. No name, code or id leaves TMS (ADR-030
 * section 3).
 */
public final class StopSequencePrompt {

    /** Fixed text: a byte that varies per request here would defeat prompt caching for no reason. */
    public static final String SYSTEM_PROMPT = """
            You sequence the stops of a delivery route for a transport management system.

            A vehicle leaves the origin (point 0) and visits every stop exactly once. The route ends at \
            the last stop: the drive back to the origin is not part of it. Choose the visiting order \
            that makes the total driving distance as short as you can.

            Judge distance with the matrix "distanceKm": road estimates in kilometres, row = from, \
            column = to, possibly asymmetric. Index 0 is the origin and index N is stop N. The \
            coordinates are there so you can see the geography; when they and the matrix disagree, \
            the matrix wins. A null entry is a leg nobody could measure: avoid depending on it.

            A dispatcher will see your proposal next to the current order, with both totals. Only \
            propose a different order when it is genuinely shorter; returning the current order is a \
            valid answer.

            Put every stop number exactly once in "sequence". In "rationale", explain the order to the \
            dispatcher in Spanish, in at most three short sentences, naming stops as "parada N" with \
            the numbers given here.
            """;

    private StopSequencePrompt() {
    }

    /**
     * The question as compact JSON. Numbers only, by construction: the origin, the stops by their
     * position in the planner's list, and the matrix. No name, code or id leaves TMS.
     */
    public static String userMessage(StopSequenceQuestion question) {
        int stops = question.stops().size();
        StringBuilder json = new StringBuilder(64 + stops * stops * 8);
        json.append("{\"origin\":").append(point(question.origin()));
        json.append(",\"stops\":[");
        for (int index = 0; index < stops; index++) {
            if (index > 0) {
                json.append(',');
            }
            GeoPoint stop = question.stops().get(index);
            json.append("{\"number\":").append(index + 1)
                    .append(",\"lat\":").append(stop.latitude().toPlainString())
                    .append(",\"lng\":").append(stop.longitude().toPlainString()).append('}');
        }
        json.append("],\"currentOrder\":[");
        for (int number = 1; number <= stops; number++) {
            json.append(number == 1 ? "" : ",").append(number);
        }
        json.append("],\"distanceKm\":[");
        for (int row = 0; row < question.distanceKm().size(); row++) {
            json.append(row == 0 ? "[" : ",[");
            List<BigDecimal> cells = question.distanceKm().get(row);
            for (int column = 0; column < cells.size(); column++) {
                BigDecimal km = cells.get(column);
                json.append(column == 0 ? "" : ",")
                        .append(km == null ? "null" : km.setScale(2, RoundingMode.HALF_UP).toPlainString());
            }
            json.append(']');
        }
        json.append("]}");
        return "Sequence the stops of this route.\n\n" + json;
    }

    private static String point(GeoPoint point) {
        return "{\"lat\":" + point.latitude().toPlainString() + ",\"lng\":" + point.longitude().toPlainString() + "}";
    }
}
