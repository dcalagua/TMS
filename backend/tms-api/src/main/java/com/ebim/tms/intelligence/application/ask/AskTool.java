package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.util.Map;

/**
 * One read-only tool of «Pregúntale al TMS» (ADR-035 addendum).
 *
 * <p>The contract every implementation keeps:
 * <ul>
 *   <li><b>a thin wrapper over an existing application service</b> - the same read the module's own
 *       screen makes, with its company predicate and RLS. Never a repository, never SQL, never a
 *       write (ArchUnit forbids {@code intelligence} from reaching any module's infrastructure);</li>
 *   <li><b>the company comes from {@code scope}</b>, i.e. from the authenticated request. No tool
 *       accepts a company, carrier or user id from the model;</li>
 *   <li><b>{@link #permission()}</b> is the caller's own read permission for that data family. The
 *       toolbox offers the tool only to callers who hold it and checks it again before running;</li>
 *   <li><b>bounded</b>: every argument is validated again in Java (dates within
 *       {@link AskArgs#MAX_RANGE_DAYS}, lengths, enums), whatever the schema promised;</li>
 *   <li><b>compact and minimal</b>: top N rows and aggregates; codes, counts, amounts, shipment and
 *       order numbers, business names. No driver names, phones, addresses, plates or free-text notes
 *       (ADR-035 section 5).</li>
 * </ul>
 */
public interface AskTool {

    /** What the model sees: name, when to call it, and a strict, closed argument schema. */
    AiToolDefinition definition();

    /** The caller's own read permission this data family needs. */
    Permission permission();

    /**
     * Runs the read for the scope's company.
     *
     * @throws AskToolException for an argument out of bounds - the message goes back to the model
     *     as an error result, so it is written for it and carries no data
     */
    AskToolOutput execute(CompanyScope scope, Map<String, Object> input);

    default String name() {
        return definition().name();
    }
}
