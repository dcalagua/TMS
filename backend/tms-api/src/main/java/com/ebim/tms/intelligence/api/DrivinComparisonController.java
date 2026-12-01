package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.drivin.DrivinComparisonService;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView;
import com.ebim.tms.intelligence.application.smartimport.DrivinRoutesPreset.Field;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * «Comparador Drivin vs EBIM»: upload a Drivin route export and get both plans measured on one ruler.
 * Stateless - nothing is stored, no order or trip is created - and gated like the fleet simulator
 * (ADR-040), with the permissions a planner already has.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning/drivin-comparison")
@Tag(name = "Drivin comparator", description = "A competitor's routes vs EBIM's plan for the same stops (writes nothing)")
public class DrivinComparisonController {

    private final DrivinComparisonService service;
    private final ObjectMapper objectMapper;

    public DrivinComparisonController(DrivinComparisonService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('planning.plan:read') and hasAuthority('orders.order:read')")
    @Operation(summary = "Compare a Drivin route export with EBIM's plan for the same stops (writes nothing)",
            description = "Reads the .xlsx/.csv export (one row per stop) with the DRIVIN_ROUTES preset or the "
                    + "given mapping ({\"ROUTE\":\"Ruta\",...}), measures Drivin's routes exactly as given and plans the "
                    + "same stops with the same vehicles through OPTIMIZED_VRP_V1, both on the same routing ruler. At most "
                    + "2,000 stops; the search is capped at 60 s. useAi is accepted for symmetry with the smart "
                    + "importer; in v1 the DRIVIN_ROUTES preset is deterministic and the person corrects it with "
                    + "mapping.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DrivinComparisonView compare(CompanyScope scope, @RequestParam("file") MultipartFile file,
            @RequestParam(name = "costPerKm", required = false) BigDecimal costPerKm,
            @RequestParam(name = "co2KgPerKm", required = false) BigDecimal co2KgPerKm,
            @RequestParam(name = "depotLatitude", required = false) BigDecimal depotLatitude,
            @RequestParam(name = "depotLongitude", required = false) BigDecimal depotLongitude,
            @RequestParam(name = "useAi", defaultValue = "false") boolean useAi,
            @RequestParam(name = "mapping", required = false) String mapping) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException unreadable) {
            throw new InvalidRequestException("The uploaded file could not be read. Try uploading it again.");
        }
        String name = file.getOriginalFilename() == null ? "drivin.xlsx" : file.getOriginalFilename();
        return service.compare(scope, content, name, new DrivinComparisonService.Options(costPerKm, co2KgPerKm,
                depotLatitude, depotLongitude, mapping(mapping)));
    }

    private Map<Field, String> mapping(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        Map<String, String> raw;
        try {
            raw = objectMapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (RuntimeException malformed) {
            throw new InvalidRequestException("The mapping is not valid JSON.");
        }
        Map<Field, String> mapping = new EnumMap<>(Field.class);
        raw.forEach((field, column) -> {
            try {
                mapping.put(Field.valueOf(field), column);
            } catch (IllegalArgumentException unknown) {
                throw new InvalidRequestException("Unknown mapping field " + field + ".");
            }
        });
        return mapping;
    }
}
