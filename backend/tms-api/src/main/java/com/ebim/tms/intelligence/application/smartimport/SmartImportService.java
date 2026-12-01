package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.imports.ImportFormat;
import com.ebim.tms.shared.imports.ImportGrid;
import com.ebim.tms.shared.imports.ImportSupport;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * «Importación inteligente» (ADR-035 addendum, smart importer): a prospect's masters, exported from
 * Drivin or any other system, into TMS in one afternoon. <b>The model proposes, Java validates, a
 * person confirms.</b>
 *
 * <ol>
 *   <li>{@link #analyze}: the file is read in Java; the model sees only the column labels and masked
 *       samples ({@link AiMappingProposer}) and proposes a mapping; a built-in preset fills the gaps or
 *       does the whole job when AI is off; {@link MappingValidator} checks it against the target schema;
 *       every row is previewed by the target's own rules, with duplicates and a geocoding plan.</li>
 *   <li>{@link #commit}: the rows the person confirmed - re-checked exactly as in the preview - are
 *       written through the owning modules' own services ({@link SmartImportWriter}).</li>
 * </ol>
 *
 * <p>Who may: the target master's existing manage permission, for both steps; the model's proposal
 * additionally needs {@code intelligence.copilot:read} (without it the preset is used, silently). A
 * carrier-portal membership may not import masters. No new permission.
 */
@Service
public class SmartImportService {

    private static final Logger log = LoggerFactory.getLogger(SmartImportService.class);

    /** A migrated customer list, not a data lake: 5 MB, 5 000 rows. */
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    public static final int MAX_ROWS = 5_000;
    public static final int MAX_COLUMNS = 80;

    private final AiMappingProposer proposer;
    private final ExistingMasters masters;
    private final SmartImportPreviewer previewer;
    private final SmartImportWriter writer;
    private final CompanySettingsPort companySettings;
    private final GeocodingPort geocoding;

    public SmartImportService(AiMappingProposer proposer, ExistingMasters masters, SmartImportPreviewer previewer,
            SmartImportWriter writer, CompanySettingsPort companySettings, GeocodingPort geocoding) {
        this.proposer = proposer;
        this.masters = masters;
        this.previewer = previewer;
        this.writer = writer;
        this.companySettings = companySettings;
        this.geocoding = geocoding;
    }

    /**
     * Reads the file, proposes (or takes) a mapping and previews every row. Writes nothing.
     *
     * @param mapping the person's edited mapping; when given, the model is not asked again
     */
    public SmartImportAnalysis analyze(CompanyScope scope, SmartImportTarget target, byte[] content, String fileName,
            ImportPreset preset, boolean useAi, List<ColumnMapping> mapping) {
        authorize(scope, target);
        ImportPreset chosenPreset = preset == null ? ImportPreset.AUTO : preset;
        SourceGrid grid = read(content, fileName);
        List<ColumnProfile> profiles = ColumnProfile.of(grid);
        List<ColumnMapping> presetLines = MappingPresets.suggest(target, grid, chosenPreset);

        List<ColumnMapping> proposal;
        MappingSource source;
        String aiStatus;
        String aiModel = null;
        List<String> aiNotes = List.of();
        List<MappingIssue> droppedAiLines = List.of();
        if (mapping != null) {
            proposal = mapping;
            source = MappingSource.MANUAL;
            aiStatus = "NOT_REQUESTED";
        } else if (!useAi) {
            proposal = presetLines;
            source = MappingSource.PRESET;
            aiStatus = "NOT_REQUESTED";
        } else if (!scope.has(Permission.INTELLIGENCE_COPILOT_READ)) {
            proposal = presetLines;
            source = MappingSource.PRESET;
            aiStatus = "NOT_PERMITTED";
        } else {
            AiMappingProposer.Proposal answer = proposer.propose(scope, target, profiles);
            aiStatus = answer.status().name();
            if (answer.status() == AiNarrationStatus.GENERATED) {
                MappingValidator.Check aiCheck = MappingValidator.validate(target, grid.headers(), answer.mapping());
                // Lines the model got wrong are dropped and said so; the person sees what it tried.
                droppedAiLines = aiCheck.issues().stream()
                        .filter(issue -> !"REQUIRED_FIELD_UNMAPPED".equals(issue.code()) && issue.blocking())
                        .map(issue -> MappingIssue.info(issue.field(), issue.column(), "AI_LINE_DROPPED",
                                issue.message()))
                        .toList();
                proposal = MappingPresets.complete(target, aiCheck.mapping(), presetLines);
                source = MappingSource.AI;
                aiModel = answer.model();
                aiNotes = answer.notes();
            } else {
                proposal = presetLines;
                source = MappingSource.PRESET;
            }
        }
        MappingValidator.Check check = MappingValidator.validate(target, grid.headers(), proposal);
        List<MappingIssue> issues = new ArrayList<>(droppedAiLines);
        issues.addAll(check.issues());

        ExistingMasters.Snapshot snapshot = masters.snapshot(scope, target);
        MasterRequests.Context context = context(scope, grid.fileHash(), chosenPreset, snapshot);
        List<RowTransformer.Mapped> mapped = grid.rows().stream()
                .map(row -> RowTransformer.map(target, grid, row, check.mapping()))
                .toList();
        List<PreviewRow> rows = previewer.evaluate(scope, target, mapped, context);

        return new SmartImportAnalysis(target, chosenPreset, fileName, grid.fileHash(), grid.rows().size(),
                grid.headers(), profiles, examples(grid), SmartImportSchema.fields(target), check.mapping(), issues,
                check.unusedColumns(), check.blocking(), source, aiStatus, aiModel, aiNotes,
                SmartImportAnalysis.Summary.of(rows), geocodingPlan(target, rows), snapshot.complete(), rows);
    }

    /**
     * Re-checks rows the person corrected inline, exactly as the preview and the commit check them.
     * Writes nothing.
     */
    public List<PreviewRow> validate(CompanyScope scope, SmartImportCommitRequest request) {
        authorize(scope, request.target());
        ImportPreset preset = request.preset() == null ? ImportPreset.AUTO : request.preset();
        ExistingMasters.Snapshot snapshot = masters.snapshot(scope, request.target());
        MasterRequests.Context context = context(scope, request.fileHash(), preset, snapshot);
        return previewer.evaluate(scope, request.target(), normalised(request), context);
    }

    /** Writes one batch of confirmed rows; see {@link SmartImportCommitRequest}. */
    public SmartImportCommitReport commit(CompanyScope scope, SmartImportCommitRequest request) {
        SmartImportTarget target = request.target();
        authorize(scope, target);
        ImportPreset preset = request.preset() == null ? ImportPreset.AUTO : request.preset();
        List<RowTransformer.Mapped> mapped = normalised(request);
        ExistingMasters.Snapshot snapshot = masters.snapshot(scope, target);
        MasterRequests.Context context = context(scope, request.fileHash(), preset, snapshot);
        List<PreviewRow> rows = previewer.evaluate(scope, target, mapped, context);
        List<SmartImportCommitReport.RowResult> results = writer.write(scope, target, rows, context);

        int created = 0;
        int skipped = 0;
        int failed = 0;
        int withoutCoordinates = 0;
        for (int index = 0; index < results.size(); index++) {
            SmartImportCommitReport.RowResult result = results.get(index);
            switch (result.outcome()) {
                case SmartImportCommitReport.CREATED -> {
                    created++;
                    if (target.isLocation() && !rows.get(index).values().containsKey("latitude")) {
                        withoutCoordinates++;
                    }
                }
                case SmartImportCommitReport.SKIPPED_DUPLICATE -> skipped++;
                default -> failed++;
            }
        }
        log.info("Smart import batch: company={} target={} received={} created={} skipped={} failed={}",
                scope.companyId(), target, results.size(), created, skipped, failed);
        return new SmartImportCommitReport(target, results.size(), created, skipped, failed, withoutCoordinates,
                results);
    }

    /** The values the screen sent back, normalised by kind like a mapped cell. */
    private static List<RowTransformer.Mapped> normalised(SmartImportCommitRequest request) {
        List<RowTransformer.Mapped> mapped = new ArrayList<>(request.rows().size());
        Set<Integer> seen = new HashSet<>();
        for (SmartImportCommitRequest.Row row : request.rows()) {
            if (!seen.add(row.rowNumber())) {
                throw new InvalidRequestException("Row " + row.rowNumber() + " is sent twice in one batch.");
            }
            RowTransformer.Normalised normalised = RowTransformer.normalise(request.target(), row.values());
            mapped.add(new RowTransformer.Mapped(row.rowNumber(), normalised.values(), normalised.issues()));
        }
        return mapped;
    }

    /** The master's own manage permission; carrier users never. */
    private static void authorize(CompanyScope scope, SmartImportTarget target) {
        if (scope.isCarrierScoped() || !scope.has(target.managePermission())) {
            throw new AccessDeniedException("Importing " + target + " needs " + target.managePermission().code());
        }
    }

    private MasterRequests.Context context(CompanyScope scope, String fileHash, ImportPreset preset,
            ExistingMasters.Snapshot snapshot) {
        return new MasterRequests.Context(fileHash, companySettings.settingsOf(scope.companyId()).defaultCountry(),
                scope.timeZone(), preset.sourceSystem(), snapshot);
    }

    static SourceGrid read(byte[] content, String fileName) {
        if (content == null || content.length == 0) {
            throw new InvalidRequestException("The uploaded file is empty.");
        }
        if (content.length > MAX_BYTES) {
            throw new InvalidRequestException("The file is larger than 5 MB. Split it and import it in parts.");
        }
        ImportFormat format = ImportFormat.detect(content, fileName);
        if (format == null) {
            throw new InvalidRequestException("Only .xlsx and .csv files can be imported.");
        }
        SourceGrid grid = SourceGrid.of(ImportGrid.read(content, format), ImportSupport.sha256(content));
        if (grid.headers().isEmpty() || grid.rows().isEmpty()) {
            throw new InvalidRequestException("The file has no data rows below a header row.");
        }
        if (grid.headers().size() > MAX_COLUMNS) {
            throw new InvalidRequestException("The file has more than " + MAX_COLUMNS + " columns.");
        }
        if (grid.rows().size() > MAX_ROWS) {
            throw new InvalidRequestException("The file has more than " + MAX_ROWS
                    + " data rows. Split it and import it in parts.");
        }
        return grid;
    }

    private static Map<String, List<String>> examples(SourceGrid grid) {
        Map<String, List<String>> examples = new LinkedHashMap<>();
        for (int index = 0; index < grid.headers().size(); index++) {
            List<String> values = new ArrayList<>(3);
            for (SourceGrid.Row row : grid.rows()) {
                String value = row.cell(index);
                if (!value.isBlank() && !values.contains(value)) {
                    values.add(value.length() > 80 ? value.substring(0, 80) : value);
                }
                if (values.size() == 3) {
                    break;
                }
            }
            examples.put(grid.headers().get(index), values);
        }
        return examples;
    }

    private SmartImportAnalysis.Geocoding geocodingPlan(SmartImportTarget target, List<PreviewRow> rows) {
        if (!target.isLocation()) {
            return null;
        }
        int withCoordinates = 0;
        int toGeocode = 0;
        int withoutAddress = 0;
        for (PreviewRow row : rows) {
            if (row.geocode() == null) {
                continue;
            }
            switch (row.geocode().plan()) {
                case "HAS_COORDINATES" -> withCoordinates++;
                case "NO_ADDRESS" -> withoutAddress++;
                default -> toGeocode++;
            }
        }
        return new SmartImportAnalysis.Geocoding(geocoding.providerName(), geocoding.isAvailable(), withCoordinates,
                toGeocode, withoutAddress);
    }
}
