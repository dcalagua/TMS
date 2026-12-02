import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import {
  Alert, Box, Button, FormControlLabel, Link, MenuItem, Switch, Tab, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Tabs, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from "@mui/material";
import { DownloadRounded, InsightsRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { saveDownloadedFile } from "../../shared/api/httpClient";
import {
  EXECUTION_FINDING_TYPES, downloadExecutionFindings, fetchExecutionFindings, fetchExecutionLocations,
  fetchExecutionSummary, type ExecutionFindingFilters, type ExecutionFindingRow, type ExecutionFindingType,
  type ExecutionLocationRow, type ExecutionSummaryGroupBy, type ExecutionSummaryRow,
} from "../../shared/api/executionReviewApi";
import { fetchCarriers } from "../../shared/api/carriersApi";
import { fetchDrivers } from "../../shared/api/driversApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  AppCard, DataTable, DateRangeFilter, ErrorState, LoadingState, PageHeader, Pagination, StatusChip, dataTableSx,
  type DataTableColumn,
} from "../../shared/ui/components";
import { lastDays } from "../../lib/dateRange";
import { notifyError } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtDecimal, fmtMinutes, fmtQuantity } from "../../lib/locale";
import { fmtDistance } from "../trips/arrivalDistance";
import { findingLabel, findingSentence, findingWhen, severityLabel, severityTone } from "./executionReviewText";

const MAX_RANGE_DAYS = 92;
const DEFAULT_RANGE_DAYS = 7;
const PAGE_SIZE = 50;
const EMPTY = "—";

type View = "findings" | "summary" | "locations";

/**
 * «Retroalimentación de viajes» (fase 1): qué dicen el GPS y los horarios de cómo se ejecutaron los
 * despachos. Tres lecturas del mismo periodo - cada hallazgo, el resumen por transportista o conductor,
 * y las ubicaciones de clientes cuyas llegadas sugieren que están mal registradas. Solo informa
 * (ADR-007); corregir una ubicación se hace en su maestro.
 */
export function ExecutionFeedbackPage() {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [defaultRange] = useState(() => lastDays(DEFAULT_RANGE_DAYS));
  const [range, setRange] = useState(defaultRange);
  const [view, setView] = useState<View>("findings");
  const dates = { dateFrom: range.from, dateTo: range.to };

  return (
    <>
      <PageHeader
        icon={<InsightsRounded />}
        title={t("Retroalimentación de viajes")}
        subtitle={t("Detenciones, tránsito lento, esperas, salidas tardías, paradas fuera de orden y ubicaciones a verificar, según el GPS y los horarios.")}
        filters={
          <DateRangeFilter
            label={t("Periodo")} required maxDays={MAX_RANGE_DAYS}
            from={range.from} to={range.to} defaultFrom={defaultRange.from} defaultTo={defaultRange.to}
            onChange={(from, to) => setRange({ from, to })}
          />
        }
      />
      <Box sx={{ borderBottom: 1, borderColor: "divider", mb: 2 }}>
        <Tabs value={view} onChange={(_e, next: View) => setView(next)} aria-label={t("Vista de la retroalimentación")}>
          <Tab value="findings" label={t("Hallazgos")} />
          <Tab value="summary" label={t("Por transportista / conductor")} />
          <Tab value="locations" label={t("Ubicaciones")} />
        </Tabs>
      </Box>
      {view === "findings" && <FindingsView companyId={companyId} dates={dates} />}
      {view === "summary" && <SummaryView companyId={companyId} dates={dates} />}
      {view === "locations" && <LocationsView companyId={companyId} dates={dates} />}
      <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>
        {t("Los hallazgos informan y no cambian ningún viaje. Con GPS parcial o sin GPS, solo se revisa lo que dicen los horarios.")}
      </Typography>
    </>
  );
}

interface DatesProps {
  companyId: string;
  dates: { dateFrom: string; dateTo: string };
}

// ── Hallazgos ────────────────────────────────────────────────────────────────

function FindingsView({ companyId, dates }: DatesProps) {
  const { hasPermission } = useCompany();
  const [type, setType] = useState<ExecutionFindingType | "">("");
  const [carrierId, setCarrierId] = useState("");
  const [driverId, setDriverId] = useState("");
  const [page, setPage] = useState(0);
  const [exporting, setExporting] = useState(false);
  const filters: ExecutionFindingFilters = { ...dates, type, carrierId, driverId };

  const findings = useQuery({
    queryKey: ["execution-findings", companyId, filters, page],
    queryFn: ({ signal }) => fetchExecutionFindings(companyId, filters, page, PAGE_SIZE, signal),
    enabled: companyId !== "",
  });
  // Los filtros de transportista y conductor se ofrecen solo a quien puede leer esos maestros.
  const canCarriers = hasPermission("fleet.carrier:read");
  const canDrivers = hasPermission("fleet.driver:read");
  const carriers = useQuery({
    queryKey: ["execution-filter-carriers", companyId],
    queryFn: ({ signal }) => fetchCarriers({ companyId, size: 200, active: true, signal }),
    enabled: companyId !== "" && canCarriers,
  });
  const drivers = useQuery({
    queryKey: ["execution-filter-drivers", companyId, carrierId],
    queryFn: ({ signal }) => fetchDrivers({ companyId, size: 200, active: true, carrierId: carrierId || undefined, signal }),
    enabled: companyId !== "" && canDrivers,
  });

  async function exportCsv() {
    setExporting(true);
    try {
      const file = await downloadExecutionFindings(companyId, filters);
      saveDownloadedFile(file, "retroalimentacion-viajes.csv");
    } catch (error) {
      notifyError(t("No se pudo exportar"), describeApiError(error as ApiError));
    } finally {
      setExporting(false);
    }
  }

  const columns: DataTableColumn<ExecutionFindingRow>[] = [
    { key: "when", header: t("Cuándo"), minWidth: 150, render: (row) => findingWhen(row) },
    {
      key: "type", header: t("Hallazgo"), minWidth: 220, render: (row) => (
        <Box>
          <Typography variant="body2" sx={{ fontWeight: 700 }}>{findingLabel(row.type)}</Typography>
          <Typography variant="caption" color="text.secondary">{findingSentence(row)}</Typography>
        </Box>
      ),
    },
    { key: "severity", header: t("Nivel"), render: (row) => <StatusChip label={severityLabel(row.severity)} tone={severityTone(row.severity)} /> },
    {
      key: "trip", header: t("Viaje"), minWidth: 130, render: (row) => (
        <Link component={RouterLink} to={`/trips/${row.tripId}`}>{row.shipmentNumber}</Link>
      ),
    },
    {
      key: "stop", header: t("Parada"), minWidth: 160,
      render: (row) => row.stopSequence !== null ? `${row.stopSequence}. ${row.locationName ?? ""}` : (row.locationName ?? EMPTY),
    },
    { key: "carrier", header: t("Transportista"), minWidth: 160, render: (row) => row.carrierName ?? t("Flota propia") },
    { key: "driver", header: t("Conductor"), minWidth: 150, render: (row) => row.driverName ?? EMPTY },
    { key: "duration", header: t("Duración"), numeric: true, render: (row) => fmtMinutes(row.durationMinutes) },
  ];

  return (
    <AppCard
      title={t("Hallazgos del periodo")}
      actions={
        <Button size="small" variant="outlined" startIcon={<DownloadRounded />} onClick={() => void exportCsv()}
          disabled={exporting || (findings.data?.totalElements ?? 0) === 0}>
          {t("Exportar CSV")}
        </Button>
      }
      flush
    >
      <Box sx={{ display: "flex", gap: 1.5, flexWrap: "wrap", p: 2 }}>
        <TextField select size="small" label={t("Tipo de hallazgo")} value={type} sx={{ minWidth: 240 }}
          onChange={(e) => { setType(e.target.value as ExecutionFindingType | ""); setPage(0); }}>
          <MenuItem value="">{t("Todos")}</MenuItem>
          {EXECUTION_FINDING_TYPES.map((value) => <MenuItem key={value} value={value}>{findingLabel(value)}</MenuItem>)}
        </TextField>
        {canCarriers && (
          <TextField select size="small" label={t("Transportista")} value={carrierId} sx={{ minWidth: 200 }}
            onChange={(e) => { setCarrierId(e.target.value); setDriverId(""); setPage(0); }}>
            <MenuItem value="">{t("Todos")}</MenuItem>
            {(carriers.data?.content ?? []).map((carrier) => (
              <MenuItem key={carrier.id} value={carrier.id}>{carrier.businessName}</MenuItem>
            ))}
          </TextField>
        )}
        {canDrivers && (
          <TextField select size="small" label={t("Conductor")} value={driverId} sx={{ minWidth: 200 }}
            onChange={(e) => { setDriverId(e.target.value); setPage(0); }}>
            <MenuItem value="">{t("Todos")}</MenuItem>
            {(drivers.data?.content ?? []).map((driver) => (
              <MenuItem key={driver.id} value={driver.id}>{driver.fullName}</MenuItem>
            ))}
          </TextField>
        )}
      </Box>
      <DataTable
        columns={columns}
        rows={findings.data?.content ?? []}
        total={findings.data?.totalElements}
        rowKey={(row) => row.id ?? `${row.tripId}-${row.type}-${row.startedAt}`}
        rowAccent={(row) => (row.severity === "WARNING" ? "error.main" : null)}
        isLoading={findings.isPending}
        error={findings.isError ? describeApiError(findings.error as ApiError) : null}
        onRetry={() => void findings.refetch()}
        emptyTitle={t("Sin hallazgos")}
        emptyMessage={t("Ningún viaje del periodo tuvo hallazgos con estos filtros.")}
        footer={findings.data ? <Pagination page={findings.data} onPageChange={setPage} /> : undefined}
      />
    </AppCard>
  );
}

// ── Por transportista / conductor ────────────────────────────────────────────

function SummaryView({ companyId, dates }: DatesProps) {
  const [groupBy, setGroupBy] = useState<ExecutionSummaryGroupBy>("CARRIER");
  const summary = useQuery({
    queryKey: ["execution-summary", companyId, dates, groupBy],
    queryFn: ({ signal }) => fetchExecutionSummary(companyId, dates, groupBy, signal),
    enabled: companyId !== "",
  });

  return (
    <AppCard
      title={t("Resumen del periodo")}
      actions={
        <ToggleButtonGroup size="small" exclusive value={groupBy} aria-label={t("Agrupar por")}
          onChange={(_e, next: ExecutionSummaryGroupBy | null) => next && setGroupBy(next)}>
          <ToggleButton value="CARRIER">{t("Transportista")}</ToggleButton>
          <ToggleButton value="DRIVER">{t("Conductor")}</ToggleButton>
        </ToggleButtonGroup>
      }
      flush
    >
      {summary.isPending ? (
        <LoadingState minHeight={160} />
      ) : summary.isError ? (
        <ErrorState message={describeApiError(summary.error as ApiError)} onRetry={() => void summary.refetch()} />
      ) : summary.data.rows.length === 0 ? (
        <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>{t("Ningún viaje revisado en el periodo.")}</Typography>
      ) : (
        <TableContainer tabIndex={0}>
          <Table size="small" sx={dataTableSx} aria-label={t("Resumen por {{g}}", { g: groupBy === "CARRIER" ? t("transportista") : t("conductor") })}>
            <TableHead>
              <TableRow>
                <TableCell>{groupBy === "CARRIER" ? t("Transportista") : t("Conductor")}</TableCell>
                <TableCell align="right">{t("Viajes")}</TableCell>
                <TableCell align="right">{t("Revisados")}</TableCell>
                <TableCell align="right">{t("Con hallazgos")}</TableCell>
                {EXECUTION_FINDING_TYPES.map((type) => <TableCell key={type} align="right">{findingLabel(type)}</TableCell>)}
                <TableCell align="right">{t("Minutos perdidos")}</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {summary.data.rows.map((row, index) => <SummaryLine key={row.id ?? `none-${index}`} row={row} groupBy={groupBy} />)}
              <SummaryLine row={summary.data.totals} groupBy={groupBy} total />
            </TableBody>
          </Table>
        </TableContainer>
      )}
    </AppCard>
  );
}

function SummaryLine({ row, groupBy, total = false }: { row: ExecutionSummaryRow; groupBy: ExecutionSummaryGroupBy; total?: boolean }) {
  const name = total ? t("Total") : row.name ?? (groupBy === "CARRIER" ? t("Flota propia") : t("Sin conductor"));
  return (
    <TableRow sx={total ? { "& td": { fontWeight: 800 } } : undefined}>
      <TableCell>{name}</TableCell>
      <TableCell align="right">{fmtQuantity(row.trips)}</TableCell>
      <TableCell align="right">{fmtQuantity(row.reviewedTrips)}</TableCell>
      <TableCell align="right">{fmtQuantity(row.tripsWithFindings)}</TableCell>
      {EXECUTION_FINDING_TYPES.map((type) => (
        <TableCell key={type} align="right">{fmtQuantity(row.countsByType[type] ?? 0)}</TableCell>
      ))}
      <TableCell align="right">{fmtMinutes(row.minutesLost)}</TableCell>
    </TableRow>
  );
}

// ── Ubicaciones ──────────────────────────────────────────────────────────────

function LocationsView({ companyId, dates }: DatesProps) {
  const [onlyIssues, setOnlyIssues] = useState(false);
  const locations = useQuery({
    queryKey: ["execution-locations", companyId, dates, onlyIssues],
    queryFn: ({ signal }) => fetchExecutionLocations(companyId, dates, onlyIssues, signal),
    enabled: companyId !== "",
  });
  const suggested = (locations.data ?? []).filter(hasSuggestion).length;

  return (
    <AppCard
      title={t("Ubicaciones visitadas")}
      actions={
        <FormControlLabel
          control={<Switch checked={onlyIssues} onChange={(e) => setOnlyIssues(e.target.checked)} />}
          label={t("Solo con problemas")}
        />
      }
      flush
    >
      {locations.isPending ? (
        <LoadingState minHeight={160} />
      ) : locations.isError ? (
        <ErrorState message={describeApiError(locations.error as ApiError)} onRetry={() => void locations.refetch()} />
      ) : locations.data.length === 0 ? (
        <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>{t("Ninguna ubicación visitada en el periodo.")}</Typography>
      ) : (
        <>
          {suggested > 0 && (
            <Alert severity="warning" sx={{ m: 2 }}>
              {t("{{n}} ubicaciones parecen estar mal registradas: las llegadas ocurren lejos del punto guardado. Revísalas en el maestro.", { n: suggested })}
            </Alert>
          )}
          <TableContainer tabIndex={0}>
            <Table size="small" sx={dataTableSx} aria-label={t("Ubicaciones visitadas")}>
              <TableHead>
                <TableRow>
                  <TableCell>{t("Ubicación")}</TableCell>
                  <TableCell align="right">{t("Visitas")}</TableCell>
                  <TableCell align="right">{t("Con posición")}</TableCell>
                  <TableCell align="right">{t("Distancia típica")}</TableCell>
                  <TableCell align="right">{t("Llegadas lejos")}</TableCell>
                  <TableCell align="right">{t("Servicio previsto")}</TableCell>
                  <TableCell align="right">{t("Servicio real (promedio)")}</TableCell>
                  <TableCell>{t("Sugerencia")}</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {locations.data.map((row) => <LocationLine key={row.locationId} row={row} />)}
              </TableBody>
            </Table>
          </TableContainer>
        </>
      )}
    </AppCard>
  );
}

function hasSuggestion(row: ExecutionLocationRow): boolean {
  return row.suggestedLatitude !== null && row.suggestedLongitude !== null;
}

function LocationLine({ row }: { row: ExecutionLocationRow }) {
  const suggestion = hasSuggestion(row);
  const slowService = row.plannedServiceMinutes !== null && row.averageServiceMinutes !== null
    && row.averageServiceMinutes > row.plannedServiceMinutes;
  return (
    <TableRow data-suggested={suggestion ? "true" : undefined}
      sx={suggestion ? { bgcolor: "warning.light", "& td": { color: "warning.contrastText" } } : undefined}>
      <TableCell>
        <Link component={RouterLink} to={`/masters/locations?search=${encodeURIComponent(row.code ?? row.name ?? "")}`}>
          {row.name ?? row.code ?? EMPTY}
        </Link>
        {row.code && <Typography variant="caption" component="div">{row.code}</Typography>}
      </TableCell>
      <TableCell align="right">{fmtQuantity(row.visits)}</TableCell>
      <TableCell align="right">{fmtQuantity(row.measuredVisits)}</TableCell>
      <TableCell align="right">{row.medianDistanceM === null ? EMPTY : fmtDistance(row.medianDistanceM / 1000)}</TableCell>
      <TableCell align="right">{fmtQuantity(row.mismatchVisits)}</TableCell>
      <TableCell align="right">{fmtMinutes(row.plannedServiceMinutes)}</TableCell>
      <TableCell align="right" sx={slowService ? { fontWeight: 800 } : undefined}>{fmtMinutes(row.averageServiceMinutes)}</TableCell>
      <TableCell>
        {suggestion
          ? t("Mover a {{lat}}, {{lon}}", { lat: fmtDecimal(row.suggestedLatitude, 6), lon: fmtDecimal(row.suggestedLongitude, 6) })
          : EMPTY}
      </TableCell>
    </TableRow>
  );
}
