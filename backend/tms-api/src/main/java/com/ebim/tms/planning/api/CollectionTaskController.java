package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.CollectionTaskService;
import com.ebim.tms.planning.application.CollectionTaskService.AssignRequest;
import com.ebim.tms.planning.application.CollectionTaskService.CancelRequest;
import com.ebim.tms.planning.application.CollectionTaskService.TaskRequest;
import com.ebim.tms.planning.application.CollectionTaskViews.TaskListView;
import com.ebim.tms.planning.application.CollectionTaskViews.TaskView;
import com.ebim.tms.planning.application.CollectionTaskViews.TripCandidateView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Tareas de cobro» (V98, ADR-046): debts the driver collects at a stop without a delivery - an earlier
 * invoice. Only while the company switched on {@code cod_collect_without_delivery}; writes are refused
 * otherwise with {@code cod-feature-disabled}.
 *
 * <p><b>No new permission</b> (ADR-041 section 6): reading is {@code settlement.invoice:read}, writing
 * {@code settlement.payment:record}. TMS records; it moves no money (D-01).
 */
@RestController
@RequestMapping("${tms.api.base-path}/collection-tasks")
@Tag(name = "Collection tasks", description = "Debts collected at a stop without a delivery")
public class CollectionTaskController {

    private final CollectionTaskService service;

    public CollectionTaskController(CollectionTaskService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "List collection tasks (at most 500, newest collect-from day first)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskListView list(CompanyScope scope,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "tripId", required = false) UUID tripId,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(scope, status, query, tripId, from, to);
    }

    @GetMapping("/{taskId}")
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "One collection task with its payments")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskView get(CompanyScope scope, @PathVariable UUID taskId) {
        return service.get(scope, taskId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Create a collection task; it goes on the first pending trip that stops at its customer")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskView create(CompanyScope scope, @RequestBody TaskRequest request) {
        return service.create(scope, request);
    }

    @PutMapping("/{taskId}")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Edit a collection task (version required; the currency is fixed once collected)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskView update(CompanyScope scope, @PathVariable UUID taskId, @RequestBody TaskRequest request) {
        return service.update(scope, taskId, request);
    }

    @PostMapping("/{taskId}/cancel")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Cancel a collection task with a reason (refused once something was collected)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskView cancel(CompanyScope scope, @PathVariable UUID taskId, @RequestBody CancelRequest request) {
        return service.cancel(scope, taskId, request);
    }

    @GetMapping("/{taskId}/trip-candidates")
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "The unfinished trips with a stop at the task's customer location")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<TripCandidateView> candidates(CompanyScope scope, @PathVariable UUID taskId) {
        return service.candidates(scope, taskId);
    }

    @PutMapping("/{taskId}/assignment")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Put the task on a trip that stops at its customer («Asignar al viaje»)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskView assign(CompanyScope scope, @PathVariable UUID taskId, @RequestBody AssignRequest request) {
        return service.assign(scope, taskId, request);
    }

    @DeleteMapping("/{taskId}/assignment")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Take the task off its trip")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TaskView unassign(CompanyScope scope, @PathVariable UUID taskId,
            @RequestParam(name = "version", required = false) Long version) {
        return service.unassign(scope, taskId, version);
    }
}
