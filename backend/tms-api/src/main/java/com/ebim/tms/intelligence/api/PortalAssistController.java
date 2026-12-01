package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.driver.DriverProblemAssistant;
import com.ebim.tms.intelligence.application.driver.ProblemClassificationRequest;
import com.ebim.tms.intelligence.application.driver.ProblemClassificationView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * IA-6 (ADR-035 addendum): the driver's assistant in the carrier portal and the Android app. A
 * suggestion for the problem form; it writes nothing, so it takes no {@code Idempotency-Key}.
 *
 * <p>Gated by {@code portal.stop:execute} - the permission of the very actions the suggestion feeds -
 * and by the shipper company's AI switch. {@code CARRIER_OPERATOR} holds no {@code intelligence.*}
 * permission and gets none: the assistant reads only what the driver typed.
 */
@RestController
@RequestMapping("${tms.api.base-path}/portal/trips")
@Tag(name = "Carrier portal", description = "Trips assigned to my carrier and the delivery of their documents")
public class PortalAssistController {

    private final DriverProblemAssistant assistant;

    public PortalAssistController(DriverProblemAssistant assistant) {
        this.assistant = assistant;
    }

    @PostMapping("/{tripId}/assist/classify-problem")
    @PreAuthorize("hasAuthority('portal.stop:execute')")
    @Operation(summary = "Suggest the category, a clean description and the urgency of a problem the driver told",
            description = "context INCIDENT | STOP_FAILURE | DELIVERY picks the catalogue. Writes nothing: the driver "
                    + "confirms and submits through the ordinary portal action. aiStatus other than GENERATED means "
                    + "no suggestion. 404 for a trip or stop that is not this carrier's; 429 when the daily AI "
                    + "budget is spent.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ProblemClassificationView classifyProblem(CompanyScope scope, @PathVariable UUID tripId,
            @Valid @RequestBody ProblemClassificationRequest request) {
        return assistant.classify(scope, tripId, request);
    }
}
