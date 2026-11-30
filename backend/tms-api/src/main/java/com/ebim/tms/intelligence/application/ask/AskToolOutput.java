package com.ebim.tms.intelligence.application.ask;

import java.util.List;
import java.util.Objects;

/**
 * What a tool read: the data sent to the model, how many rows it holds, and the screens that show
 * the same data. The links are decided here, by code - the model cannot invent one.
 *
 * @param data serialised to JSON for the model (records, maps, lists)
 * @param rowCount rows (or aggregates) returned, for the "Herramientas consultadas" panel
 * @param links deep links to the source screens, in the app's own paths
 */
public record AskToolOutput(Object data, int rowCount, List<AskView.Link> links) {

    public AskToolOutput {
        Objects.requireNonNull(data, "data");
        links = links == null ? List.of() : List.copyOf(links);
    }
}
