package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.fleet.application.DriverFilter;
import com.ebim.tms.fleet.application.DriverService;
import com.ebim.tms.fleet.application.DriverView;
import com.ebim.tms.fleet.application.VehicleFilter;
import com.ebim.tms.fleet.application.VehicleService;
import com.ebim.tms.fleet.application.VehicleView;
import com.ebim.tms.masterdata.application.LocationFilter;
import com.ebim.tms.masterdata.application.LocationRequest;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.application.LocationView;
import com.ebim.tms.orders.application.imports.OrderImportReport;
import com.ebim.tms.orders.application.imports.OrderImportService;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes previewed rows through the owning modules' own services - {@code LocationService.create},
 * {@code VehicleService.create}, {@code DriverService.create} and the bulk order import's
 * {@code OrderImportService.apply} - so every business rule, uniqueness check, audit row and tenant
 * predicate of a hand-made record applies. This class decides nothing a module would: it calls, and
 * reports what came back.
 *
 * <p>Each master row is its own transaction (the module's {@code @Transactional} create): one refused
 * row does not undo the others, which is what a person migrating three hundred customers expects.
 * Orders keep the order import's all-or-nothing per batch, and fall back to one order at a time when
 * a batch is refused, so a single bad order does not hold the rest back.
 */
@Component
public class SmartImportWriter {

    private static final Logger log = LoggerFactory.getLogger(SmartImportWriter.class);

    private final LocationService locations;
    private final VehicleService vehicles;
    private final DriverService drivers;
    private final OrderImportService orderImport;

    public SmartImportWriter(LocationService locations, VehicleService vehicles, DriverService drivers,
            OrderImportService orderImport) {
        this.locations = locations;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.orderImport = orderImport;
    }

    /** Writes the rows the preview accepted; refused and duplicate rows are reported as such. */
    public List<SmartImportCommitReport.RowResult> write(CompanyScope scope, SmartImportTarget target,
            List<PreviewRow> rows, MasterRequests.Context context) {
        if (target == SmartImportTarget.ORDERS) {
            return orders(scope, rows);
        }
        List<SmartImportCommitReport.RowResult> results = new ArrayList<>(rows.size());
        for (PreviewRow row : rows) {
            String code = row.values().get("code");
            if (PreviewRow.ERROR.equals(row.status())) {
                results.add(failed(row.rowNumber(), code, errors(row)));
            } else if (PreviewRow.DUPLICATE.equals(row.status())) {
                results.add(skipped(row, code));
            } else {
                results.add(writeOne(scope, target, row, code, context));
            }
        }
        return results;
    }

    private SmartImportCommitReport.RowResult writeOne(CompanyScope scope, SmartImportTarget target, PreviewRow row,
            String code, MasterRequests.Context context) {
        Map<String, String> values = new LinkedHashMap<>(row.values());
        Supplier<UUID> create = switch (target) {
            case LOCATIONS, CUSTOMERS -> () -> {
                LocationRequest request = MasterRequests.location(target, values, row.rowNumber(), context);
                LocationView created = locations.create(scope, request);
                return created.id();
            };
            case VEHICLES -> () -> {
                VehicleView created = vehicles.create(scope, MasterRequests.vehicle(values, row.rowNumber(), context));
                return created.id();
            };
            case DRIVERS -> () -> {
                DriverView created = drivers.create(scope, MasterRequests.driver(values, row.rowNumber(), context));
                return created.id();
            };
            case ORDERS -> throw new IllegalStateException("orders are written in batches");
        };
        try {
            UUID id = create.get();
            return new SmartImportCommitReport.RowResult(row.rowNumber(), SmartImportCommitReport.CREATED, code, id,
                    null, List.of());
        } catch (ConflictException conflict) {
            // A uniqueness rule of the module. The same code now existing (an earlier batch of this
            // very import, a retry, another tab) is the idempotent no-op; anything else that is taken
            // - another record's plate, document or licence - is a refusal the person must see.
            if (existsByCode(scope, target, code)) {
                return new SmartImportCommitReport.RowResult(row.rowNumber(),
                        SmartImportCommitReport.SKIPPED_DUPLICATE, code, null, null,
                        List.of(RowIssue.info("code", "EXISTS", code)));
            }
            return failed(row.rowNumber(), code, List.of(RowIssue.error(null, "MASTER_RULE", conflict.getMessage())));
        } catch (InvalidRequestException | ResourceNotFoundException refused) {
            return failed(row.rowNumber(), code, List.of(RowIssue.error(null, "MASTER_RULE", refused.getMessage())));
        } catch (RuntimeException unexpected) {
            log.warn("Smart import could not write row {} of a {} import: {}", row.rowNumber(), target,
                    unexpected.getClass().getSimpleName());
            return failed(row.rowNumber(), code, List.of(RowIssue.error(null, "NOT_SAVED",
                    unexpected.getClass().getSimpleName())));
        }
    }

    /** Whether the company already holds a record with exactly this code, read through the module's list. */
    private boolean existsByCode(CompanyScope scope, SmartImportTarget target, String code) {
        if (code == null) {
            return false;
        }
        PageQuery page = new PageQuery(0, 50, null);
        return switch (target) {
            case LOCATIONS, CUSTOMERS -> locations.list(scope, new LocationFilter(code, null, null, null, null), page)
                    .content().stream().anyMatch(view -> view.code().equalsIgnoreCase(code));
            case VEHICLES -> vehicles.list(scope, new VehicleFilter(code, null, null, null, null, null), page)
                    .content().stream().anyMatch(view -> view.code().equalsIgnoreCase(code));
            case DRIVERS -> drivers.list(scope, new DriverFilter(code, null, null, null, null), page)
                    .content().stream().anyMatch(view -> view.code().equalsIgnoreCase(code));
            case ORDERS -> false;
        };
    }

    // --- orders ----------------------------------------------------------------------------------

    private List<SmartImportCommitReport.RowResult> orders(CompanyScope scope, List<PreviewRow> rows) {
        Map<Integer, SmartImportCommitReport.RowResult> results = new LinkedHashMap<>();
        Map<String, List<PreviewRow>> groups = new LinkedHashMap<>();
        for (PreviewRow row : rows) {
            String reference = row.values().get("externalReference");
            if (PreviewRow.ERROR.equals(row.status())) {
                results.put(row.rowNumber(), failed(row.rowNumber(), reference, errors(row)));
            } else if (PreviewRow.DUPLICATE.equals(row.status())) {
                results.put(row.rowNumber(), skipped(row, reference));
            } else {
                groups.computeIfAbsent(reference, key -> new ArrayList<>()).add(row);
            }
        }
        if (!groups.isEmpty()) {
            List<PreviewRow> all = groups.values().stream().flatMap(List::stream).toList();
            OrderImportReport report = applyOrders(scope, all);
            if (report != null && report.applied()) {
                record(results, all, report);
            } else {
                // One order at a time: the refused one fails alone.
                for (List<PreviewRow> group : groups.values()) {
                    OrderImportReport single = applyOrders(scope, group);
                    if (single != null && single.applied()) {
                        record(results, group, single);
                    } else {
                        List<RowIssue> issues = single == null
                                ? List.of(RowIssue.error(null, "NOT_SAVED", "order import failed"))
                                : single.issues().stream()
                                        .map(issue -> RowIssue.error(issue.column(), "MASTER_RULE", issue.message()))
                                        .toList();
                        for (PreviewRow row : group) {
                            results.put(row.rowNumber(), failed(row.rowNumber(),
                                    row.values().get("externalReference"), issues));
                        }
                    }
                }
            }
        }
        List<SmartImportCommitReport.RowResult> ordered = new ArrayList<>(rows.size());
        for (PreviewRow row : rows) {
            ordered.add(results.get(row.rowNumber()));
        }
        return ordered;
    }

    private OrderImportReport applyOrders(CompanyScope scope, List<PreviewRow> rows) {
        try {
            return orderImport.apply(scope, SmartImportPreviewer.ORDER_SOURCE,
                    SmartImportPreviewer.orderCsv(rows.stream().map(PreviewRow::values).toList()), "smart-import.csv");
        } catch (ConflictException | InvalidRequestException refused) {
            return null;
        }
    }

    private static void record(Map<Integer, SmartImportCommitReport.RowResult> results, List<PreviewRow> rows,
            OrderImportReport report) {
        Map<String, OrderImportReport.OrderPreview> byReference = new LinkedHashMap<>();
        report.orders().forEach(order -> byReference.put(order.externalReference(), order));
        for (PreviewRow row : rows) {
            String reference = row.values().get("externalReference");
            OrderImportReport.OrderPreview order = byReference.get(reference);
            boolean created = order != null && order.outcome() == OrderImportReport.Outcome.CREATE;
            results.put(row.rowNumber(), new SmartImportCommitReport.RowResult(row.rowNumber(),
                    created ? SmartImportCommitReport.CREATED : SmartImportCommitReport.SKIPPED_DUPLICATE, reference,
                    null, order == null ? null : order.orderNumber(),
                    created ? List.of() : List.of(RowIssue.info("externalReference", "EXISTS", reference))));
        }
    }

    // --- results ---------------------------------------------------------------------------------

    private static List<RowIssue> errors(PreviewRow row) {
        return row.issues().stream().filter(RowIssue::isError).toList();
    }

    private static SmartImportCommitReport.RowResult skipped(PreviewRow row, String code) {
        String existing = row.duplicate() == null ? code : row.duplicate().existingCode();
        return new SmartImportCommitReport.RowResult(row.rowNumber(), SmartImportCommitReport.SKIPPED_DUPLICATE, code,
                null, null, List.of(RowIssue.info(null, "EXISTS", existing)));
    }

    private static SmartImportCommitReport.RowResult failed(int rowNumber, String code, List<RowIssue> issues) {
        return new SmartImportCommitReport.RowResult(rowNumber, SmartImportCommitReport.FAILED, code, null, null,
                issues);
    }
}
