package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.EvidenceUpload;
import com.ebim.tms.planning.application.LocationProposalService;
import com.ebim.tms.planning.application.LocationProposalService.LocationProposalView;
import com.ebim.tms.planning.application.LocationProposalService.ProposalCommand;
import com.ebim.tms.planning.application.TripLoadCheckService;
import com.ebim.tms.planning.application.TripLoadCheckService.DiscrepancyCommand;
import com.ebim.tms.planning.application.TripLoadCheckService.LoadCheckCommand;
import com.ebim.tms.planning.application.TripLoadCheckService.TripLoadCheckView;
import com.ebim.tms.planning.application.TripMessageService;
import com.ebim.tms.planning.application.TripMessageService.SendCommand;
import com.ebim.tms.planning.application.TripMessageService.TripMessageThreadView;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * The driver-app parity endpoints of the carrier portal (V82, ADR-018 addendum): the trip chat, the
 * load check before the first stop, and position proposals for a stop's location. Same rules as
 * {@link PortalTripController}: carrier users only, the trip must be one of their carrier's dispatched
 * trips (one 404 otherwise), and every write carries an {@code Idempotency-Key} so the offline queue can
 * resend it.
 */
@RestController
@RequestMapping("${tms.api.base-path}/portal/trips/{tripId}")
@Tag(name = "Carrier portal", description = "Trips assigned to my carrier and the delivery of their documents")
public class PortalDriverAppController {

    private static final TypeReference<List<DiscrepancyCommand>> DISCREPANCIES = new TypeReference<>() {
    };

    private final TripMessageService messages;
    private final TripLoadCheckService loadChecks;
    private final LocationProposalService proposals;
    private final ObjectMapper objectMapper;

    public PortalDriverAppController(TripMessageService messages, TripLoadCheckService loadChecks,
            LocationProposalService proposals, ObjectMapper objectMapper) {
        this.messages = messages;
        this.loadChecks = loadChecks;
        this.proposals = proposals;
        this.objectMapper = objectMapper;
    }

    // --- chat ----------------------------------------------------------------------------------

    @GetMapping("/messages")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "The chat of my trip with the office, oldest first")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripMessageThreadView thread(CompanyScope scope, @PathVariable UUID tripId) {
        return messages.portalThread(scope, tripId);
    }

    @PostMapping(path = "/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('portal.stop:execute')")
    @Operation(summary = "Write to the office about my trip: text up to 1000 characters and/or one photo")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripMessageThreadView send(CompanyScope scope, @PathVariable UUID tripId,
            @RequestHeader(name = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestParam(name = "body", required = false) String body,
            @RequestParam(name = "sentAt", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime sentAt,
            @RequestParam(name = "photo", required = false) MultipartFile photo) {
        return messages.portalSend(scope, tripId, idempotencyKey, new SendCommand(body, sentAt, uploadOf(photo)));
    }

    @PostMapping("/messages/read")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "I read the office's messages on my trip")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripMessageThreadView markRead(CompanyScope scope, @PathVariable UUID tripId) {
        return messages.portalMarkRead(scope, tripId);
    }

    @GetMapping("/messages/{messageId}/photo")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "Download the photo of a chat message on my trip")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> messagePhoto(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID messageId) {
        return PortalTripController.asAttachment(messages.portalPhoto(scope, tripId, messageId));
    }

    // --- load check ----------------------------------------------------------------------------

    @GetMapping("/load-check")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "Whether my company asks for a load check, and the check of this trip if done")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripLoadCheckView loadCheck(CompanyScope scope, @PathVariable UUID tripId) {
        return loadChecks.portalView(scope, tripId);
    }

    /**
     * The load as found before the first stop. {@code discrepancies} is one JSON form field - an array
     * of {@code {orderId, orderLineId, kind, quantity, reason}} - beside an optional {@code photo}.
     */
    @PostMapping(path = "/load-check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('portal.stop:execute')")
    @Operation(summary = "Confirm the load of my trip before the first stop, with any discrepancies")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripLoadCheckView submitLoadCheck(CompanyScope scope, @PathVariable UUID tripId,
            @RequestHeader(name = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestParam(name = "checkedAt", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime checkedAt,
            @RequestParam(name = "notes", required = false) String notes,
            @RequestParam(name = "discrepancies", required = false) String discrepancies,
            @RequestParam(name = "photo", required = false) MultipartFile photo) {
        return loadChecks.portalSubmit(scope, tripId, idempotencyKey,
                new LoadCheckCommand(checkedAt, notes, discrepanciesOf(discrepancies), uploadOf(photo)));
    }

    @GetMapping("/load-check/photo")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "Download the photo of the loaded vehicle")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> loadCheckPhoto(CompanyScope scope, @PathVariable UUID tripId) {
        return PortalTripController.asAttachment(loadChecks.photo(scope, tripId));
    }

    // --- location proposals --------------------------------------------------------------------

    @GetMapping("/location-proposals")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "The position proposals made on my trip and how the office decided them")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<LocationProposalView> proposals(CompanyScope scope, @PathVariable UUID tripId) {
        return proposals.portalList(scope, tripId);
    }

    @PostMapping("/stops/{stopId}/location-proposal")
    @PreAuthorize("hasAuthority('portal.stop:execute')")
    @Operation(summary = "Propose where this stop's customer really is, from the phone's position",
            description = "Kept as a proposal: the office reviews it, and only an approval changes the location.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationProposalView propose(CompanyScope scope, @PathVariable UUID tripId, @PathVariable UUID stopId,
            @RequestHeader(name = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestBody ProposalRequest request) {
        return proposals.portalPropose(scope, tripId, stopId, idempotencyKey,
                new ProposalCommand(request.latitude(), request.longitude(), request.accuracyM(), request.note(),
                        request.capturedAt()));
    }

    /** The body of a proposal. */
    public record ProposalRequest(BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, String note,
            OffsetDateTime capturedAt) {
    }

    private List<DiscrepancyCommand> discrepanciesOf(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<DiscrepancyCommand> lines = objectMapper.readValue(json, DISCREPANCIES);
            return lines == null ? List.of() : lines;
        } catch (JacksonException malformed) {
            throw new InvalidRequestException(
                    "discrepancies must be a JSON array of {orderId, orderLineId, kind, quantity, reason}.");
        }
    }

    static EvidenceUpload uploadOf(MultipartFile file) {
        return file == null || file.isEmpty() ? null : PortalTripController.toUpload(file);
    }
}
