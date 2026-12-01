package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.smartimport.ColumnMapping;
import com.ebim.tms.intelligence.application.smartimport.ImportPreset;
import com.ebim.tms.intelligence.application.smartimport.PreviewRow;
import com.ebim.tms.intelligence.application.smartimport.SmartImportAnalysis;
import com.ebim.tms.intelligence.application.smartimport.SmartImportCommitReport;
import com.ebim.tms.intelligence.application.smartimport.SmartImportCommitRequest;
import com.ebim.tms.intelligence.application.smartimport.SmartImportService;
import com.ebim.tms.intelligence.application.smartimport.SmartImportTarget;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * «Importación inteligente» (ADR-035 addendum, smart importer): analyse a spreadsheet exported from
 * another system, then commit the rows a person confirmed.
 *
 * <p>The annotation admits anyone who may manage <em>some</em> importable master; the service then
 * requires the chosen target's own manage permission (403 otherwise) - the same permission creating
 * one such record by hand needs. The model's mapping proposal additionally needs
 * {@code intelligence.copilot:read}; without it the built-in preset is used.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence/import")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class SmartImportController {

    private static final String ANY_IMPORTABLE_MASTER = "hasAnyAuthority('masterdata.location:manage', "
            + "'fleet.vehicle:manage', 'fleet.driver:manage', 'orders.order:manage')";

    private final SmartImportService smartImport;
    private final ObjectMapper objectMapper;

    public SmartImportController(SmartImportService smartImport, ObjectMapper objectMapper) {
        this.smartImport = smartImport;
        this.objectMapper = objectMapper;
    }

    @PostMapping(path = "/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(ANY_IMPORTABLE_MASTER)
    @Operation(summary = "Read a .xlsx/.csv export, propose a column mapping and preview every row (writes nothing)",
            description = "The model sees only the column labels and at most five masked samples per column. "
                    + "Pass 'mapping' (JSON array of {field, column, transform, constant}) to preview an edited "
                    + "mapping without asking the model again. aiStatus says whether the model was used.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public SmartImportAnalysis analyze(CompanyScope scope, @RequestParam("file") MultipartFile file,
            @RequestParam("target") SmartImportTarget target,
            @RequestParam(name = "preset", required = false) ImportPreset preset,
            @RequestParam(name = "useAi", defaultValue = "true") boolean useAi,
            @RequestParam(name = "mapping", required = false) String mapping) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException unreadable) {
            throw new InvalidRequestException("The uploaded file could not be read. Try uploading it again.");
        }
        return smartImport.analyze(scope, target, content, fileNameOf(file), preset, useAi, mapping(mapping));
    }

    @PostMapping("/commit")
    @PreAuthorize(ANY_IMPORTABLE_MASTER)
    @Operation(summary = "Write one batch (at most 200) of confirmed rows through the owning module's services",
            description = "Every row is re-checked as in the preview. Rows already present (same code, plate, "
                    + "document or order reference - including codes generated from the file hash and row) are "
                    + "skipped, so re-sending a batch creates nothing twice.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public SmartImportCommitReport commit(CompanyScope scope, @Valid @RequestBody SmartImportCommitRequest request) {
        return smartImport.commit(scope, request);
    }

    @PostMapping("/validate")
    @PreAuthorize(ANY_IMPORTABLE_MASTER)
    @Operation(summary = "Re-check rows corrected in the preview, exactly as the commit would (writes nothing)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<PreviewRow> validate(CompanyScope scope, @Valid @RequestBody SmartImportCommitRequest request) {
        return smartImport.validate(scope, request);
    }

    private List<ColumnMapping> mapping(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        if (json.length() > 64 * 1024) {
            throw new InvalidRequestException("The mapping is too large.");
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<ColumnMapping>>() { });
        } catch (RuntimeException unreadable) {
            throw new InvalidRequestException("The mapping is not a JSON array of {field, column, transform, constant}.");
        }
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
