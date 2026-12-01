package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.LiveFleetService;
import com.ebim.tms.planning.application.LiveFleetView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The live fleet map (ADR-033): the trips on the road, their last position and how they stand.
 * Polled by the screen every {@code refreshSeconds}; no push channel (Supabase Realtime stays
 * deferred). Same permission as the rest of monitoring, {@code monitoring.transport:read}.
 */
@RestController
@RequestMapping("${tms.api.base-path}/monitoring/live-fleet")
@Tag(name = "Live fleet map", description = "Where every vehicle on the road is, and how it stands against its next stop")
public class LiveFleetController {

    private final LiveFleetService service;

    public LiveFleetController(LiveFleetService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "Every trip on the road with its last position, next stop, ETA and state",
            description = "Bounded to IN_TRANSIT trips. A position informs and never moves a lifecycle (ADR-007).")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<LiveFleetView> fleet(CompanyScope scope) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.fleet(scope));
    }

    @GetMapping("/{tripId}")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "One trip on the road: its stops, recent trail and the orders of its next stop")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<LiveFleetView.TripDetail> trip(CompanyScope scope, @PathVariable UUID tripId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.trip(scope, tripId));
    }
}
