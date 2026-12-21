package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.intelligence.application.smartimport.PreviewRow.Duplicate.Kind;
import com.ebim.tms.intelligence.application.smartimport.PreviewRow.Geocode.Plan;
import com.ebim.tms.orders.application.imports.OrderImportColumn;
import com.ebim.tms.orders.application.imports.OrderImportReport;
import com.ebim.tms.orders.application.imports.OrderImportService;
import com.ebim.tms.shared.geocoding.GeocodeQuery;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.security.CompanyScope;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Turns mapped rows into the preview: every row valid, with warnings, in error or a duplicate, by
 * the target's own rules.
 *
 * <ul>
 *   <li>Locations, vehicles and drivers: the row becomes the owning module's request record
 *       ({@link MasterRequests}) and is checked with that record's own Bean Validation constraints,
 *       plus the references it names (zone, vehicle type, carrier) against the company's masters.</li>
 *   <li>Orders: the rows become the order import's own CSV and go through
 *       {@link OrderImportService#dryRun} - the same validation the bulk order import applies.</li>
 *   <li>Duplicates: against the company's masters by code, then by second identity (normalised name
 *       and address, plate, document number), and against earlier rows of the same file.</li>
 * </ul>
 *
 * <p>The commit runs the same evaluation over the values the person sends back, so a preview cannot
 * promise what the commit will not do.
 */
@Component
public class SmartImportPreviewer {

    /** The order import's external source for everything the smart importer creates. */
    public static final String ORDER_SOURCE = "SMART_IMPORT";

    private static final Map<String, String> PROPERTY_TO_FIELD = Map.of(
            "zoneId", "zoneCode", "vehicleTypeId", "vehicleTypeCode", "carrierId", "carrierCode");

    private final Validator validator;
    private final GeocodingPort geocoding;
    private final OrderImportService orderImport;

    public SmartImportPreviewer(Validator validator, GeocodingPort geocoding, OrderImportService orderImport) {
        this.validator = validator;
        this.geocoding = geocoding;
        this.orderImport = orderImport;
    }

    public List<PreviewRow> evaluate(CompanyScope scope, SmartImportTarget target, List<RowTransformer.Mapped> rows,
            MasterRequests.Context context) {
        return switch (target) {
            case LOCATIONS, CUSTOMERS -> locations(target, rows, context);
            case VEHICLES -> vehicles(rows, context);
            case DRIVERS -> drivers(scope, rows, context);
            case ORDERS -> orders(scope, rows, context);
        };
    }

    // --- locations -------------------------------------------------------------------------------

    private List<PreviewRow> locations(SmartImportTarget target, List<RowTransformer.Mapped> rows,
            MasterRequests.Context context) {
        ExistingMasters.Snapshot snapshot = context.snapshot();
        boolean geocoderOn = geocoding.isAvailable();
        Map<String, Integer> codesInFile = new HashMap<>();
        Map<String, Integer> placesInFile = new HashMap<>();
        List<PreviewRow> preview = new ArrayList<>(rows.size());
        for (RowTransformer.Mapped row : rows) {
            Map<String, String> values = new LinkedHashMap<>(row.values());
            List<RowIssue> issues = new ArrayList<>(row.issues());
            required(values, issues, "name", "type", "roles");
            String code = generate(target, values, issues, context, row.rowNumber());
            if (values.containsKey("latitude") != values.containsKey("longitude")) {
                issues.add(RowIssue.error(values.containsKey("latitude") ? "longitude" : "latitude",
                        "COORDINATES_INCOMPLETE", "latitude and longitude go together"));
            }
            reference(values, issues, "zoneCode", snapshot.zoneIds().keySet());
            window(values, issues, false);
            validate(MasterRequests.location(target, values, row.rowNumber(), context), issues);

            PreviewRow.Duplicate duplicate = null;
            ExistingMasters.Entry existing = snapshot.byCode().get(ExistingMasters.upper(code));
            String place = ExistingMasters.nameAddressKey(values.get("name"), values.get("address"));
            if (existing != null) {
                duplicate = new PreviewRow.Duplicate(Kind.CODE, existing.code(), existing.name());
                issues.add(RowIssue.info("code", "EXISTS", existing.code()));
            } else if (values.containsKey("name") && snapshot.bySecondary().containsKey(place)) {
                ExistingMasters.Entry similar = snapshot.bySecondary().get(place);
                duplicate = new PreviewRow.Duplicate(Kind.NAME_ADDRESS, similar.code(), similar.name());
                issues.add(RowIssue.warning("name", "POSSIBLE_DUPLICATE", similar.code()));
            }
            Integer earlier = codesInFile.putIfAbsent(ExistingMasters.upper(code), row.rowNumber());
            if (earlier != null) {
                duplicate = new PreviewRow.Duplicate(Kind.IN_FILE, String.valueOf(earlier), null);
                issues.add(RowIssue.error("code", "DUPLICATE_IN_FILE", "row " + earlier));
            } else if (values.containsKey("name")) {
                Integer samePlace = placesInFile.putIfAbsent(place, row.rowNumber());
                if (samePlace != null && duplicate == null) {
                    duplicate = new PreviewRow.Duplicate(Kind.IN_FILE, String.valueOf(samePlace), null);
                    issues.add(RowIssue.warning("name", "POSSIBLE_DUPLICATE_IN_FILE", "row " + samePlace));
                }
            }
            PreviewRow.Geocode geocode = geocodePlan(values, context, geocoderOn);
            values.put("code", code);
            preview.add(new PreviewRow(row.rowNumber(), PreviewRow.statusOf(issues, duplicate), values, issues,
                    duplicate, geocode));
        }
        return preview;
    }

    private PreviewRow.Geocode geocodePlan(Map<String, String> values, MasterRequests.Context context,
            boolean geocoderOn) {
        if (values.containsKey("latitude") && values.containsKey("longitude")) {
            return new PreviewRow.Geocode(Plan.HAS_COORDINATES, null);
        }
        GeocodeQuery query = new GeocodeQuery(values.get("address"), values.get("district"), values.get("province"),
                values.get("department"), MasterRequests.country(values.get("country"), context.defaultCountry()));
        if (!query.isSearchable()) {
            return new PreviewRow.Geocode(Plan.NO_ADDRESS, null);
        }
        return new PreviewRow.Geocode(geocoderOn ? Plan.WILL_GEOCODE : Plan.GEOCODER_OFF, query.freeText());
    }

    // --- vehicles --------------------------------------------------------------------------------

    private List<PreviewRow> vehicles(List<RowTransformer.Mapped> rows, MasterRequests.Context context) {
        ExistingMasters.Snapshot snapshot = context.snapshot();
        Map<String, Integer> codesInFile = new HashMap<>();
        Map<String, Integer> platesInFile = new HashMap<>();
        List<PreviewRow> preview = new ArrayList<>(rows.size());
        for (RowTransformer.Mapped row : rows) {
            Map<String, String> values = new LinkedHashMap<>(row.values());
            List<RowIssue> issues = new ArrayList<>(row.issues());
            required(values, issues, "licensePlate", "vehicleTypeCode");
            String code = generate(SmartImportTarget.VEHICLES, values, issues, context, row.rowNumber());
            reference(values, issues, "vehicleTypeCode", snapshot.vehicleTypeIds().keySet());
            reference(values, issues, "carrierCode", snapshot.carrierIds().keySet());
            validate(MasterRequests.vehicle(values, row.rowNumber(), context), issues);

            String plate = ExistingMasters.plateKey(values.get("licensePlate"));
            PreviewRow.Duplicate duplicate = identity(snapshot, code, plate, Kind.PLATE, issues, "licensePlate");
            duplicate = inFile(codesInFile, platesInFile, code, plate, row.rowNumber(), issues, "licensePlate",
                    duplicate);
            values.put("code", code);
            preview.add(new PreviewRow(row.rowNumber(), PreviewRow.statusOf(issues, duplicate), values, issues,
                    duplicate, null));
        }
        return preview;
    }

    // --- drivers ---------------------------------------------------------------------------------

    private List<PreviewRow> drivers(CompanyScope scope, List<RowTransformer.Mapped> rows,
            MasterRequests.Context context) {
        ExistingMasters.Snapshot snapshot = context.snapshot();
        LocalDate today = scope.today();
        Map<String, Integer> codesInFile = new HashMap<>();
        Map<String, Integer> documentsInFile = new HashMap<>();
        List<PreviewRow> preview = new ArrayList<>(rows.size());
        for (RowTransformer.Mapped row : rows) {
            Map<String, String> values = new LinkedHashMap<>(row.values());
            List<RowIssue> issues = new ArrayList<>(row.issues());
            required(values, issues, "firstName", "lastName", "documentType", "documentNumber", "licenseNumber");
            String code = generate(SmartImportTarget.DRIVERS, values, issues, context, row.rowNumber());
            reference(values, issues, "carrierCode", snapshot.carrierIds().keySet());
            if (values.containsKey("licenseExpiresOn") && LocalDate.parse(values.get("licenseExpiresOn")).isBefore(today)) {
                issues.add(RowIssue.warning("licenseExpiresOn", "LICENSE_EXPIRED", values.get("licenseExpiresOn")));
            }
            validate(MasterRequests.driver(values, row.rowNumber(), context), issues);

            String document = ExistingMasters.documentKey(values.get("documentNumber"));
            PreviewRow.Duplicate duplicate = identity(snapshot, code, document, Kind.DOCUMENT, issues,
                    "documentNumber");
            duplicate = inFile(codesInFile, documentsInFile, code, document, row.rowNumber(), issues, "documentNumber",
                    duplicate);
            values.put("code", code);
            preview.add(new PreviewRow(row.rowNumber(), PreviewRow.statusOf(issues, duplicate), values, issues,
                    duplicate, null));
        }
        return preview;
    }

    // --- orders ----------------------------------------------------------------------------------

    private List<PreviewRow> orders(CompanyScope scope, List<RowTransformer.Mapped> rows,
            MasterRequests.Context context) {
        List<Map<String, String>> values = new ArrayList<>(rows.size());
        List<List<RowIssue>> issues = new ArrayList<>(rows.size());
        Map<String, Boolean> groupHasError = new HashMap<>();
        for (RowTransformer.Mapped row : rows) {
            Map<String, String> rowValues = new LinkedHashMap<>(row.values());
            List<RowIssue> rowIssues = new ArrayList<>(row.issues());
            required(rowValues, rowIssues, "originCode", "destinationCode", "serviceDate");
            String reference = generate(SmartImportTarget.ORDERS, rowValues, rowIssues, context, row.rowNumber());
            rowValues.put("externalReference", reference);
            window(rowValues, rowIssues, true);
            values.add(rowValues);
            issues.add(rowIssues);
            if (rowIssues.stream().anyMatch(RowIssue::isError)) {
                groupHasError.put(reference, true);
            }
        }
        // Only rows that are clean so far go to the order import's own validation.
        List<Integer> sent = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            if (issues.get(index).stream().noneMatch(RowIssue::isError)) {
                sent.add(index);
            }
        }
        Set<String> duplicates = new HashSet<>();
        if (!sent.isEmpty()) {
            OrderImportReport report = orderImport.dryRun(scope, ORDER_SOURCE,
                    orderCsv(sent.stream().map(values::get).toList()), "smart-import.csv");
            for (OrderImportReport.Issue issue : report.issues()) {
                int csvIndex = issue.rowNumber() - 2;
                if (csvIndex >= 0 && csvIndex < sent.size()) {
                    int index = sent.get(csvIndex);
                    issues.get(index).add(RowIssue.error(issue.column(), "MASTER_RULE", issue.message()));
                    groupHasError.put(values.get(index).get("externalReference"), true);
                }
            }
            for (OrderImportReport.OrderPreview order : report.orders()) {
                if (order.outcome() == OrderImportReport.Outcome.SKIPPED_DUPLICATE) {
                    duplicates.add(order.externalReference());
                }
            }
        }
        List<PreviewRow> preview = new ArrayList<>(rows.size());
        for (int index = 0; index < rows.size(); index++) {
            Map<String, String> rowValues = values.get(index);
            List<RowIssue> rowIssues = issues.get(index);
            String reference = rowValues.get("externalReference");
            if (groupHasError.getOrDefault(reference, false) && rowIssues.stream().noneMatch(RowIssue::isError)) {
                rowIssues.add(RowIssue.error("externalReference", "ORDER_HAS_ERRORS", reference));
            }
            PreviewRow.Duplicate duplicate = null;
            if (duplicates.contains(reference)) {
                duplicate = new PreviewRow.Duplicate(Kind.CODE, reference, null);
                rowIssues.add(RowIssue.info("externalReference", "EXISTS", reference));
            }
            preview.add(new PreviewRow(rows.get(index).rowNumber(), PreviewRow.statusOf(rowIssues, duplicate),
                    rowValues, rowIssues, duplicate, null));
        }
        return preview;
    }

    /** The rows as the order import's own CSV template: every column, in its order. */
    static byte[] orderCsv(List<Map<String, String>> rows) {
        StringBuilder csv = new StringBuilder();
        OrderImportColumn[] columns = OrderImportColumn.values();
        for (int index = 0; index < columns.length; index++) {
            csv.append(index == 0 ? "" : ",").append(columns[index].header());
        }
        csv.append("\r\n");
        for (Map<String, String> row : rows) {
            for (int index = 0; index < columns.length; index++) {
                String value = row.get(columns[index].header());
                csv.append(index == 0 ? "" : ",").append(quote(value == null ? "" : value));
            }
            csv.append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String quote(String value) {
        // A leading =, +, - or @ is left as written: this CSV is read by TMS's own parser, never opened
        // in a spreadsheet, so there is no formula to inject into.
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")
                || value.contains(";") || value.contains("\t")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    // --- shared checks ---------------------------------------------------------------------------

    private static void required(Map<String, String> values, List<RowIssue> issues, String... fields) {
        for (String field : fields) {
            boolean alreadyFlagged = issues.stream().anyMatch(issue -> field.equals(issue.field()) && issue.isError());
            if (!values.containsKey(field) && !alreadyFlagged) {
                issues.add(RowIssue.error(field, "REQUIRED", null));
            }
        }
    }

    /** The row's code, generated when absent - and said so. */
    private static String generate(SmartImportTarget target, Map<String, String> values, List<RowIssue> issues,
            MasterRequests.Context context, int rowNumber) {
        String key = target == SmartImportTarget.ORDERS ? "externalReference" : "code";
        String code = MasterRequests.codeOf(target, values, context.fileHash(), rowNumber);
        if (!values.containsKey(key)) {
            issues.add(RowIssue.info(key, "AUTO_CODE", code));
        }
        return code;
    }

    private static void reference(Map<String, String> values, List<RowIssue> issues, String field, Set<String> known) {
        String code = values.get(field);
        if (code != null && !known.contains(ExistingMasters.upper(code))) {
            issues.add(RowIssue.error(field, "UNKNOWN_REFERENCE", code));
        }
    }

    private static void window(Map<String, String> values, List<RowIssue> issues, boolean blocking) {
        String start = values.get("windowStart");
        String end = values.get("windowEnd");
        if (start != null && end != null && start.compareTo(end) >= 0) {
            issues.add(blocking ? RowIssue.error("windowEnd", "WINDOW_ORDER", start + "-" + end)
                    : RowIssue.warning("windowEnd", "WINDOW_ORDER", start + "-" + end));
        } else if ((start == null) != (end == null)) {
            issues.add(RowIssue.warning(start == null ? "windowStart" : "windowEnd", "WINDOW_INCOMPLETE", null));
        }
    }

    /** The module's own Bean Validation constraints, worded per field; one issue per field at most. */
    private <T> void validate(T request, List<RowIssue> issues) {
        for (ConstraintViolation<T> violation : validator.validate(request)) {
            String property = violation.getPropertyPath().toString();
            String field = PROPERTY_TO_FIELD.getOrDefault(property, property);
            boolean flagged = issues.stream().anyMatch(issue -> field.equals(issue.field()) && issue.isError());
            if (!flagged) {
                issues.add(RowIssue.error(field, "MASTER_RULE", violation.getMessage()));
            }
        }
    }

    private static PreviewRow.Duplicate identity(ExistingMasters.Snapshot snapshot, String code, String secondary,
            Kind kind, List<RowIssue> issues, String secondaryField) {
        ExistingMasters.Entry existing = snapshot.byCode().get(ExistingMasters.upper(code));
        if (existing != null) {
            issues.add(RowIssue.info("code", "EXISTS", existing.code()));
            return new PreviewRow.Duplicate(Kind.CODE, existing.code(), existing.name());
        }
        ExistingMasters.Entry same = secondary.isEmpty() ? null : snapshot.bySecondary().get(secondary);
        if (same != null) {
            issues.add(RowIssue.info(secondaryField, "EXISTS", same.code()));
            return new PreviewRow.Duplicate(kind, same.code(), same.name());
        }
        return null;
    }

    private static PreviewRow.Duplicate inFile(Map<String, Integer> codes, Map<String, Integer> secondaries,
            String code, String secondary, int rowNumber, List<RowIssue> issues, String secondaryField,
            PreviewRow.Duplicate current) {
        Integer earlier = codes.putIfAbsent(ExistingMasters.upper(code), rowNumber);
        if (earlier != null) {
            issues.add(RowIssue.error("code", "DUPLICATE_IN_FILE", "row " + earlier));
            return new PreviewRow.Duplicate(Kind.IN_FILE, String.valueOf(earlier), null);
        }
        if (!secondary.isEmpty()) {
            Integer same = secondaries.putIfAbsent(secondary, rowNumber);
            if (same != null) {
                issues.add(RowIssue.error(secondaryField, "DUPLICATE_IN_FILE", "row " + same));
                return new PreviewRow.Duplicate(Kind.IN_FILE, String.valueOf(same), null);
            }
        }
        return current;
    }
}
