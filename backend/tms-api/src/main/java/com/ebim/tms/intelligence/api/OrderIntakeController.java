package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.intake.IntakeFileReader;
import com.ebim.tms.intelligence.application.intake.OrderIntakeAssistant;
import com.ebim.tms.intelligence.application.intake.OrderIntakeRequest;
import com.ebim.tms.intelligence.application.intake.OrderIntakeSource;
import com.ebim.tms.intelligence.application.intake.OrderIntakeView;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * IA-4 (ADR-035 addendum): order drafts from free text. Returns drafts only; the orders are created
 * by the screen through {@code POST /api/v1/orders}, one by one, after the person confirms.
 *
 * <p>Gated by the copilot permission <em>and</em> {@code orders.order:manage} - reading drafts is
 * only useful to someone who may create the orders, and creating many from a paste must not be an
 * easier authorisation than creating one by hand.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence/orders")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class OrderIntakeController {

    private final OrderIntakeAssistant intake;
    private final IntakeFileReader files;

    public OrderIntakeController(OrderIntakeAssistant intake, IntakeFileReader files) {
        this.intake = intake;
        this.files = files;
    }

    @PostMapping("/intake")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('orders.order:manage')")
    @Operation(summary = "Read order drafts out of a pasted email, chat message or spreadsheet (creates nothing)",
            description = "The model reads the text; masters are resolved by code then by name similarity against "
                    + "the company's own masters (RESOLVED / AMBIGUOUS with candidates / UNKNOWN). aiStatus other "
                    + "than GENERATED means no drafts. 429 when the company's daily AI budget is spent.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderIntakeView intake(CompanyScope scope, @Valid @RequestBody OrderIntakeRequest request) {
        return intake.read(scope, request);
    }

    /** The same, from an uploaded .txt, .eml, .csv or .xlsx (at most 2 MB). The file is not stored. */
    @PostMapping(path = "/intake/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('orders.order:manage')")
    @Operation(summary = "Read order drafts out of an uploaded .txt, .eml, .csv or .xlsx (creates nothing)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderIntakeView intakeFile(CompanyScope scope, @RequestParam("file") MultipartFile file,
            @RequestParam(name = "source", required = false) OrderIntakeSource source) {
        // Refused on the declared part size before the bytes are pulled onto the heap (review NS-04).
        if (file.getSize() > IntakeFileReader.MAX_BYTES) {
            throw new InvalidRequestException("The file is larger than 2 MB. Use the order import for large files.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException unreadable) {
            throw new InvalidRequestException("The uploaded file could not be read. Try uploading it again.");
        }
        return intake.read(scope, files.toRequest(content, fileNameOf(file), source));
    }

    /** The last path segment of the original name, at most 255 characters; never a client directory. */
    private static String fileNameOf(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "upload";
        }
        String trimmed = name.strip();
        String bare = trimmed.substring(Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\')) + 1);
        return bare.isBlank() ? "upload" : bare.substring(0, Math.min(bare.length(), 255));
    }
}
