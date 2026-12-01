package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.LocationProposalService;
import com.ebim.tms.planning.application.LocationProposalService.LocationProposalView;
import com.ebim.tms.planning.application.TripLoadCheckService;
import com.ebim.tms.planning.application.TripLoadCheckService.TripLoadCheckView;
import com.ebim.tms.planning.application.TripMessageService;
import com.ebim.tms.planning.application.TripMessageService.SendCommand;
import com.ebim.tms.planning.application.TripMessageService.TripMessageThreadView;
import com.ebim.tms.planning.application.TripMessageService.UnreadTripView;
import com.ebim.tms.planning.domain.DriverAppVocabulary.LocationProposalStatus;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The office's side of the driver-app parity features (V82, ADR-018 addendum): the trip chat, the
 * driver's load check of a trip, and the review of the drivers' location proposals.
 */
@RestController
@Tag(name = "Driver app (office)", description = "Trip chat with the carrier, load checks and location proposals")
public class TripDriverAppController {

    private final TripMessageService messages;
    private final TripLoadCheckService loadChecks;
    private final LocationProposalService proposals;

    public TripDriverAppController(TripMessageService messages, TripLoadCheckService loadChecks,
            LocationProposalService proposals) {
        this.messages = messages;
        this.loadChecks = loadChecks;
        this.proposals = proposals;
    }

    // --- chat ----------------------------------------------------------------------------------

    @GetMapping("${tms.api.base-path}/planning/trips/{tripId}/messages")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "The chat of a trip with its carrier, oldest first")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripMessageThreadView thread(CompanyScope scope, @PathVariable UUID tripId) {
        return messages.officeThread(scope, tripId);
    }

    @PostMapping(path = "${tms.api.base-path}/planning/trips/{tripId}/messages",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('planning.trip:execute')")
    @Operation(summary = "Write to the carrier of a trip: text up to 1000 characters and/or one photo")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripMessageThreadView send(CompanyScope scope, @PathVariable UUID tripId,
            @RequestHeader(name = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestParam(name = "body", required = false) String body,
            @RequestParam(name = "photo", required = false) MultipartFile photo) {
        return messages.officeSend(scope, tripId, idempotencyKey,
                new SendCommand(body, null, PortalDriverAppController.uploadOf(photo)));
    }

    @PostMapping("${tms.api.base-path}/planning/trips/{tripId}/messages/read")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "The office read the carrier's messages on a trip; answers the chat alert")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripMessageThreadView markRead(CompanyScope scope, @PathVariable UUID tripId) {
        return messages.officeMarkRead(scope, tripId);
    }

    @GetMapping("${tms.api.base-path}/planning/trips/{tripId}/messages/{messageId}/photo")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Download the photo of a chat message")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> messagePhoto(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID messageId) {
        return PortalTripController.asAttachment(messages.officePhoto(scope, tripId, messageId));
    }

    @GetMapping("${tms.api.base-path}/planning/trip-messages/unread")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Trips whose carrier wrote messages nobody in the office has read yet")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<UnreadTripView> unread(CompanyScope scope) {
        return messages.officeUnread(scope);
    }

    // --- load check ----------------------------------------------------------------------------

    @GetMapping("${tms.api.base-path}/planning/trips/{tripId}/load-check")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "The driver's load check of a trip, with its discrepancies")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripLoadCheckView loadCheck(CompanyScope scope, @PathVariable UUID tripId) {
        return loadChecks.officeView(scope, tripId);
    }

    @GetMapping("${tms.api.base-path}/planning/trips/{tripId}/load-check/photo")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Download the photo of the loaded vehicle")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> loadCheckPhoto(CompanyScope scope, @PathVariable UUID tripId) {
        return PortalTripController.asAttachment(loadChecks.photo(scope, tripId));
    }

    // --- location proposals --------------------------------------------------------------------

    @GetMapping("${tms.api.base-path}/masterdata/location-proposals")
    @PreAuthorize("hasAuthority('masterdata.location:read')")
    @Operation(summary = "Locations proposed by drivers from the field, newest first")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<LocationProposalView> proposals(CompanyScope scope,
            @RequestParam(name = "status", required = false) LocationProposalStatus status) {
        return proposals.list(scope, status);
    }

    @PostMapping("${tms.api.base-path}/masterdata/location-proposals/{proposalId}/approve")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Apply a driver's proposed position to the location")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationProposalView approve(CompanyScope scope, @PathVariable UUID proposalId,
            @RequestBody(required = false) ReviewRequest request) {
        return proposals.approve(scope, proposalId, request == null ? null : request.note());
    }

    @PostMapping("${tms.api.base-path}/masterdata/location-proposals/{proposalId}/reject")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Reject a driver's proposed position; the location stays as it is")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationProposalView reject(CompanyScope scope, @PathVariable UUID proposalId,
            @RequestBody(required = false) ReviewRequest request) {
        return proposals.reject(scope, proposalId, request == null ? null : request.note());
    }

    /** The reviewer's optional note. */
    public record ReviewRequest(String note) {
    }
}
