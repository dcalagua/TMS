package com.ebim.tms.integration.api;

import com.ebim.tms.integration.application.CollectionTaskResultV1;
import com.ebim.tms.integration.application.CollectionTaskV1;
import com.ebim.tms.integration.application.IntegrationCollectionTaskService;
import com.ebim.tms.integration.application.IntegrationExecution;
import com.ebim.tms.integration.application.IntegrationPrincipal;
import com.ebim.tms.integration.application.IntegrationRequestExecutor;
import com.ebim.tms.integration.domain.IntegrationOperation;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Collection tasks from the ERP (V98, ADR-046, {@code INBOUND_API_V1.md} section 16): a debt the driver
 * collects at a stop without a delivery. The company is the credential's, never a header's.
 */
@RestController
@RequestMapping(IntegrationApiPaths.V1)
@Tag(name = "Integration v1 - Collection tasks",
        description = "The ERP sends debts a driver collects at a stop without a delivery; TMS moves no money")
@SecurityRequirement(name = OpenApiConfig.INTEGRATION_SCHEME)
public class IntegrationCollectionTaskController {

    private final IntegrationCollectionTaskService service;
    private final IntegrationRequestExecutor executor;

    public IntegrationCollectionTaskController(IntegrationCollectionTaskService service,
            IntegrationRequestExecutor executor) {
        this.service = service;
        this.executor = executor;
    }

    @PostMapping("/collection-tasks")
    @PreAuthorize("hasAuthority('integration.collection-task:write')")
    @Operation(summary = "Create, update or cancel one collection task (COLLECTION_TASK_UPSERT)",
            description = "Upsert by externalSource + externalReference: 201 CREATED, 200 UPDATED or UNCHANGED. "
                    + "409 cod-feature-disabled when the company does not collect without a delivery; 409 when "
                    + "the currency changes or the amount drops below what was collected; 400 unknown destination.")
    @Parameter(name = ApiHeaders.IDEMPOTENCY_KEY, in = ParameterIn.HEADER,
            description = "Recommended. Repeating it with the same payload replays the first response; with "
                    + "another payload it is 409.")
    public ResponseEntity<CollectionTaskResultV1> upsert(
            IntegrationPrincipal principal,
            @RequestHeader(value = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            // No @Valid, for the reason IntegrationOrderController documents: validation runs inside
            // the executor so a refusal is recorded in the inbox like every other outcome.
            @RequestBody CollectionTaskV1 task) {
        IntegrationExecution<CollectionTaskResultV1> execution = executor.execute(principal,
                IntegrationOperation.COLLECTION_TASK_UPSERT, idempotencyKey, task, CollectionTaskResultV1.class,
                () -> service.upsert(principal, task));
        return IntegrationResponses.of(execution);
    }
}
