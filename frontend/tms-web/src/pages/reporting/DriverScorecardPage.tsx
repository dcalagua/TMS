import { useQuery } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { Link as RouterLink } from "react-router-dom";
import {
  Alert, Box, Button, Chip, Link, MenuItem, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs,
  TextField, Tooltip, Typography,
} from "@mui/material";
import {
  DownloadRounded, EmojiEventsRounded, GroupsRounded, ListAltRounded, StarRounded, VerifiedRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { saveDownloadedFile } from "../../shared/api/httpClient";
import {
  fetchDriverScorecard, fetchDriverScorecardTrips,
  type CarrierDriverRollup, type DriverScoreRow, type DriverScorecardView,
} from "../../shared/api/driverScorecardApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  AppCard, DateRangeFilter, ErrorState, FormDrawer, KpiCard, LoadingState, PageHeader, StatusChip, dataTableSx,
} from "../../shared/ui/components";
import type { StatusTone } from "../../theme";
import { lastDays } from "../../lib/dateRange";
import { buildXlsx, XLSX_MIME } from "../../lib/xlsx";
import { notifyError } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { enumLabel } from "../../lib/enums";
import { fmtDate, fmtDateTime, fmtDecimal, fmtKm, formatMoney, fmtPercent, fmtQuantity } from "../../lib/locale";

const MAX_RANGE_DAYS = 31;
const EMPTY = "—";

type View = "drivers" | "carriers";

/**
 * Scorecard de conductores (ADR-041 §2): por conductor, cómo atendió sus paradas — llegadas a tiempo,
 * ventanas, entregas completas, parciales y fallidas con sus motivos, diferencias de la carga, evidencia
 * completa (foto y firma), la encuesta del cliente, km planificados contra recorridos y la cobranza.
 *
 * Como el de transportistas, **nada se divide aquí**: un `null` es «—», nunca 0%. El puntaje y el puesto
 * los calcula el backend; esta pantalla ordena por ellos y pinta un semáforo de lectura.
 */
export function DriverScorecardPage() {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [defaultRange] = useState(() => lastDays(MAX_RANGE_DAYS));
  const [applied, setApplied] = useState(defaultRange);
  const [carrierFilter, setCarrierFilter] = useState("");
  const [view, setView] = useState<View>("drivers");
  const [drill, setDrill] = useState<DriverScoreRow | null>(null);

  const query = useQuery({
    queryKey: ["driver-scorecard", companyId, applied],
    queryFn: ({ signal }) => fetchDriverScorecard({ companyId, from: applied.from, to: applied.to, signal }),
    enabled: companyId !== "",
  });

  const ranked = useMemo(() => [...(query.data?.drivers ?? [])]
    .filter((row) => carrierFilter === "" || (row.carrierId ?? "OWN") === carrierFilter)
    .sort(byRank), [query.data, carrierFilter]);

  if (query.isPending) return <LoadingState label={t("Cargando el scorecard...")} />;
  if (query.isError) {
    return <ErrorState message={describeApiError(query.error as ApiError)} onRetry={() => void query.refetch()} />;
  }
  const report = query.data;
  const best = ranked[0];
  const carriers = [...new Map(report.drivers.map((row) => [row.carrierId ?? "OWN", row.carrierName ?? t("Flota propia")])).entries()];

  function exportExcel() {
    try {
      const bytes = buildXlsx(sheetRows(report, ranked), t("Scorecard de conductores"));
      saveDownloadedFile(
        { blob: new Blob([bytes as Uint8Array<ArrayBuffer>], { type: XLSX_MIME }), fileName: `scorecard-conductores-${report.from}-${report.to}.xlsx` },
        "scorecard-conductores.xlsx",
      );
    } catch (error) {
      notifyError(t("No se pudo exportar"), describeApiError(error as ApiError));
    }
  }

  return (
    <>
      <PageHeader
        icon={<EmojiEventsRounded />}
        title={t("Scorecard de conductores")}
        subtitle={t("{{from}} → {{to}} · {{days}} días", { from: fmtDate(report.from), to: fmtDate(report.to), days: report.days })}
        meta={<Chip size="small" variant="outlined" label={t("Al {{time}}", { time: fmtDateTime(report.generatedAt) })} />}
        filters={
          <DateRangeFilter
            label={t("Periodo")} required maxDays={MAX_RANGE_DAYS}
            from={applied.from} to={applied.to} defaultFrom={defaultRange.from} defaultTo={defaultRange.to}
            onChange={(from, to) => setApplied({ from, to })}
          />
        }
        onRefresh={() => void query.refetch()}
        refreshing={query.isFetching}
        actions={
          <Button variant="contained" startIcon={<DownloadRounded />} onClick={exportExcel} disabled={ranked.length === 0}>
            {t("Exportar a Excel")}
          </Button>
        }
      />

      <Box sx={{ display: "grid", gap: 2, mb: 3, gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0,1fr))" } }}>
        <KpiCard icon={<GroupsRounded />} color="primary.main" title={t("Conductores evaluados")}
          value={fmtQuantity(report.drivers.length)} sub={t("Con viajes en el periodo")} />
        <KpiCard icon={<StarRounded />} color="success.main" title={t("Mejor puntaje")}
          value={best?.score != null ? fmtDecimal(best.score, 1) : EMPTY} sub={best?.driverName ?? t("sin datos")} />
        <KpiCard icon={<VerifiedRounded />} color="info.main" title={t("Evidencia completa")}
          value={fmtPercent(rate(sum(report.drivers, "podComplete"), sum(report.drivers, "podHandovers")), 1)}
          sub={t("Entregas con foto y firma")} />
      </Box>

      <AppCard
        title={
          <Tabs value={view} onChange={(_e, next: View) => setView(next)} aria-label={t("Vista")}>
            <Tab value="drivers" label={t("Ranking de conductores")} />
            <Tab value="carriers" label={t("Por transportista")} />
          </Tabs>
        }
        actions={view === "drivers" ? (
          <TextField select size="small" label={t("Transportista")} value={carrierFilter} sx={{ minWidth: 200 }}
            onChange={(e) => setCarrierFilter(e.target.value)}>
            <MenuItem value="">{t("Todos")}</MenuItem>
            {carriers.map(([id, name]) => <MenuItem key={id} value={id}>{name}</MenuItem>)}
          </TextField>
        ) : undefined}
        flush
      >
        {view === "drivers" ? (
          ranked.length === 0 ? (
            <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>{t("Ningún conductor tuvo viajes en el periodo.")}</Typography>
          ) : <DriverTable rows={ranked} codVisible={report.codVisible} onDrill={setDrill} />
        ) : (
          <CarrierTable rows={report.carriers} />
        )}
      </AppCard>

      <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>
        {t("«—» quiere decir que no hubo nada que medir — nunca 0%. Km recorridos: suma de las posiciones guardadas del viaje, solo donde las hay. El puntaje promedia los indicadores medidos.")}
      </Typography>

      <TripsDrawer companyId={companyId} driver={drill} range={applied} onClose={() => setDrill(null)} />
    </>
  );
}

/** Por puesto; los que no tienen puesto (sin nada medido) al final, por nombre. */
export function byRank(a: DriverScoreRow, b: DriverScoreRow): number {
  if (a.rank !== null && b.rank !== null) return a.rank - b.rank;
  if (a.rank !== null) return -1;
  if (b.rank !== null) return 1;
  return (a.driverName ?? "").localeCompare(b.driverName ?? "");
}

function sum(rows: DriverScoreRow[], field: "podComplete" | "podHandovers"): number {
  return rows.reduce((total, row) => total + row[field], 0);
}

function rate(part: number, whole: number): number | null {
  return whole === 0 ? null : (part * 100) / whole;
}

const GOOD = 95;
const FAIR = 85;

function tone(value: number | null): StatusTone {
  if (value === null) return "neutral";
  return value >= GOOD ? "done" : value >= FAIR ? "inProgress" : "overdue";
}

/** Un porcentaje con su semáforo y su denominador, o «—». */
function Rate({ value, of }: { value: number | null; of: number }) {
  if (value === null) return <Typography variant="body2" color="text.disabled" component="span">{EMPTY}</Typography>;
  return (
    <Box sx={{ display: "inline-flex", flexDirection: "column", alignItems: "flex-end", gap: 0.25 }}>
      <StatusChip label={fmtPercent(value, 1)} tone={tone(value)} />
      <Typography variant="caption" color="text.secondary">{t("de {{n}}", { n: fmtQuantity(of) })}</Typography>
    </Box>
  );
}

function RankBadge({ rank }: { rank: number | null }) {
  if (rank === null) return <Typography variant="body2" color="text.disabled" component="span">{EMPTY}</Typography>;
  const medal = rank === 1 ? "#D4AF37" : rank === 2 ? "#A7A7AD" : rank === 3 ? "#B87333" : null;
  return (
    <Box aria-label={t("Puesto {{n}}", { n: rank })} sx={{
      width: 30, height: 30, borderRadius: "50%", display: "grid", placeItems: "center", fontWeight: 800, fontSize: 13,
      bgcolor: medal ?? "action.selected", color: medal ? "#1a1a1a" : "text.primary",
    }}>
      {rank}
    </Box>
  );
}

function DriverTable({ rows, codVisible, onDrill }: { rows: DriverScoreRow[]; codVisible: boolean; onDrill: (row: DriverScoreRow) => void }) {
  return (
    <TableContainer tabIndex={0} sx={{ "& th, & td": { minWidth: 112 }, "& th:nth-of-type(2), & td:nth-of-type(2)": { minWidth: 200 } }}>
      <Table size="small" sx={dataTableSx} aria-label={t("Ranking de conductores")}>
        <TableHead>
          <TableRow>
            <TableCell sx={{ minWidth: "56px !important" }}>{t("Puesto")}</TableCell>
            <TableCell>{t("Conductor")}</TableCell>
            <TableCell className="numeric-col">{t("Puntaje")}</TableCell>
            <TableCell className="numeric-col">{t("Viajes")}</TableCell>
            <TableCell className="numeric-col">{t("Llegada a tiempo")}</TableCell>
            <TableCell className="numeric-col">{t("En ventana")}</TableCell>
            <TableCell className="numeric-col">{t("Entregas completas")}</TableCell>
            <TableCell>{t("Motivos de falla")}</TableCell>
            <TableCell className="numeric-col">{t("Evidencia completa")}</TableCell>
            <TableCell className="numeric-col">{t("Encuesta")}</TableCell>
            <TableCell className="numeric-col">{t("Carga con diferencias")}</TableCell>
            <TableCell className="numeric-col">{t("Km plan / real")}</TableCell>
            {codVisible && <TableCell>{t("Cobranza")}</TableCell>}
            <TableCell aria-label={t("Acciones")} />
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((row) => (
            <TableRow key={row.driverId} hover>
              <TableCell><RankBadge rank={row.rank} /></TableCell>
              <TableCell sx={{ fontWeight: 600 }}>
                {row.driverName ?? row.driverCode ?? EMPTY}
                <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                  {row.carrierName ?? t("Flota propia")}
                </Typography>
              </TableCell>
              <TableCell className="numeric-col" sx={{ fontWeight: 800 }}>
                {row.score === null ? EMPTY : fmtDecimal(row.score, 1)}
              </TableCell>
              <TableCell className="numeric-col">
                {fmtQuantity(row.trips)}
                <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>{t("{{n}} paradas", { n: fmtQuantity(row.stops) })}</Typography>
              </TableCell>
              <TableCell className="numeric-col"><Rate value={row.onTimePercent} of={row.arrivalsMeasured} /></TableCell>
              <TableCell className="numeric-col"><Rate value={row.inWindowPercent} of={row.windowsMeasured} /></TableCell>
              <TableCell className="numeric-col">
                <Rate value={row.deliverySuccessPercent} of={row.deliveries} />
                {(row.partial > 0 || row.failed > 0) && (
                  <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                    {t("{{p}} parciales · {{f}} fallidas", { p: fmtQuantity(row.partial), f: fmtQuantity(row.failed) })}
                  </Typography>
                )}
              </TableCell>
              <TableCell>
                {row.failureReasons.length === 0 ? <Typography variant="body2" color="text.disabled" component="span">{EMPTY}</Typography> : (
                  <Box sx={{ display: "flex", gap: 0.5, flexWrap: "wrap" }}>
                    {row.failureReasons.slice(0, 3).map((reason) => (
                      <Chip key={reason.reason} size="small" variant="outlined"
                        label={`${enumLabel("tripExceptionType", reason.reason)} · ${fmtQuantity(reason.count)}`} />
                    ))}
                  </Box>
                )}
              </TableCell>
              <TableCell className="numeric-col">
                <Tooltip title={t("Con foto: {{p}} · con firma: {{s}}", { p: fmtQuantity(row.podWithPhoto), s: fmtQuantity(row.podWithSignature) })}>
                  <span><Rate value={row.podCompletePercent} of={row.podHandovers} /></span>
                </Tooltip>
              </TableCell>
              <TableCell className="numeric-col">
                {row.surveyAverage === null ? EMPTY : `${fmtDecimal(row.surveyAverage, 1)} ★`}
                {row.surveys > 0 && <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>{t("{{n}} respuestas", { n: fmtQuantity(row.surveys) })}</Typography>}
              </TableCell>
              <TableCell className="numeric-col">
                {row.loadChecks === 0 ? EMPTY : `${fmtQuantity(row.loadChecksWithDiscrepancy)} / ${fmtQuantity(row.loadChecks)}`}
              </TableCell>
              <TableCell className="numeric-col">
                {row.kmTripsMeasured === 0 ? EMPTY : `${fmtKm(row.plannedKm)} / ${fmtKm(row.drivenKm)}`}
                {row.kmDeviationPercent !== null && (
                  <Typography variant="caption" color={Math.abs(row.kmDeviationPercent) > 15 ? "error.main" : "text.secondary"} sx={{ display: "block" }}>
                    {`${row.kmDeviationPercent > 0 ? "+" : ""}${fmtDecimal(row.kmDeviationPercent, 1)}%`}
                  </Typography>
                )}
              </TableCell>
              {codVisible && (
                <TableCell>
                  {(row.cod ?? []).length === 0 ? EMPTY : (row.cod ?? []).map((cod) => (
                    <Typography key={cod.currency} variant="body2" sx={{ fontVariantNumeric: "tabular-nums" }}
                      color={cod.difference < 0 ? "error.main" : "text.primary"}>
                      {cod.difference === 0 ? t("Cuadra") : formatMoney(cod.difference, cod.currency)}
                    </Typography>
                  ))}
                </TableCell>
              )}
              <TableCell>
                <Button size="small" startIcon={<ListAltRounded />} onClick={() => onDrill(row)}
                  aria-label={t("Ver viajes de {{name}}", { name: row.driverName ?? row.driverCode ?? "" })}>
                  {t("Ver viajes")}
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

function CarrierTable({ rows }: { rows: CarrierDriverRollup[] }) {
  if (rows.length === 0) {
    return <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>{t("Sin datos en el periodo.")}</Typography>;
  }
  return (
    <TableContainer tabIndex={0}>
      <Table size="small" sx={dataTableSx} aria-label={t("Por transportista")}>
        <TableHead>
          <TableRow>
            <TableCell>{t("Transportista")}</TableCell>
            <TableCell className="numeric-col">{t("Conductores")}</TableCell>
            <TableCell className="numeric-col">{t("Viajes")}</TableCell>
            <TableCell className="numeric-col">{t("Llegada a tiempo")}</TableCell>
            <TableCell className="numeric-col">{t("En ventana")}</TableCell>
            <TableCell className="numeric-col">{t("Entregas completas")}</TableCell>
            <TableCell className="numeric-col">{t("Evidencia completa")}</TableCell>
            <TableCell className="numeric-col">{t("Encuesta")}</TableCell>
            <TableCell className="numeric-col">{t("Puntaje")}</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {[...rows].sort((a, b) => (b.score ?? -1) - (a.score ?? -1)).map((row) => (
            <TableRow key={row.carrierId ?? "OWN"} hover>
              <TableCell sx={{ fontWeight: 600 }}>{row.carrierName ?? t("Flota propia")}</TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.drivers)}</TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.trips)}</TableCell>
              <TableCell className="numeric-col">{row.onTimePercent === null ? EMPTY : fmtPercent(row.onTimePercent, 1)}</TableCell>
              <TableCell className="numeric-col">{row.inWindowPercent === null ? EMPTY : fmtPercent(row.inWindowPercent, 1)}</TableCell>
              <TableCell className="numeric-col">{row.deliverySuccessPercent === null ? EMPTY : fmtPercent(row.deliverySuccessPercent, 1)}</TableCell>
              <TableCell className="numeric-col">{row.podCompletePercent === null ? EMPTY : fmtPercent(row.podCompletePercent, 1)}</TableCell>
              <TableCell className="numeric-col">{row.surveyAverage === null ? EMPTY : `${fmtDecimal(row.surveyAverage, 1)} ★`}</TableCell>
              <TableCell className="numeric-col" sx={{ fontWeight: 800 }}>{row.score === null ? EMPTY : fmtDecimal(row.score, 1)}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

/** Las filas del Excel: los nombres de columna en español, las cifras sin formatear. */
function sheetRows(report: DriverScorecardView, rows: DriverScoreRow[]): (string | number | null)[][] {
  const header = [t("Puesto"), t("Conductor"), t("Transportista"), t("Puntaje"), t("Viajes"), t("Paradas"),
    t("Llegada a tiempo %"), t("En ventana %"), t("Entregas"), t("Completas"), t("Parciales"), t("Fallidas"),
    t("Entregas completas %"), t("Evidencia completa %"), t("Encuesta"), t("Cargas con diferencias"),
    t("Km planificados"), t("Km recorridos")];
  if (report.codVisible) header.push(t("Diferencia de cobranza"));
  return [header, ...rows.map((row) => {
    const line: (string | number | null)[] = [row.rank, row.driverName ?? row.driverCode, row.carrierName ?? t("Flota propia"),
      row.score, row.trips, row.stops, row.onTimePercent, row.inWindowPercent, row.deliveries, row.delivered, row.partial,
      row.failed, row.deliverySuccessPercent, row.podCompletePercent, row.surveyAverage, row.loadChecksWithDiscrepancy,
      row.plannedKm, row.drivenKm];
    if (report.codVisible) line.push((row.cod ?? []).map((cod) => formatMoney(cod.difference, cod.currency, { signed: true })).join(" / ") || null);
    return line;
  })];
}

function TripsDrawer({ companyId, driver, range, onClose }: {
  companyId: string; driver: DriverScoreRow | null; range: { from?: string; to?: string }; onClose: () => void;
}) {
  const tripsQuery = useQuery({
    queryKey: ["driver-scorecard-trips", companyId, driver?.driverId, range.from ?? "", range.to ?? ""],
    queryFn: ({ signal }) => fetchDriverScorecardTrips({ companyId, driverId: driver?.driverId ?? "", ...range, signal }),
    enabled: companyId !== "" && driver !== null,
  });
  const data = tripsQuery.data;
  return (
    <FormDrawer
      open={driver !== null}
      onClose={onClose}
      title={data?.driverName ?? driver?.driverName ?? t("Conductor")}
      subtitle={data ? t("{{n}} viajes · {{from}} → {{to}}", { n: fmtQuantity(data.trips.length), from: fmtDate(data.from), to: fmtDate(data.to) }) : undefined}
      icon={<ListAltRounded />}
      size="lg"
      loading={tripsQuery.isPending && driver !== null}
    >
      {tripsQuery.isError ? (
        <Alert severity="error">{describeApiError(tripsQuery.error as ApiError)}</Alert>
      ) : data && (
        <>
          {data.truncated && <Alert severity="info" sx={{ mb: 2 }}>{t("Se muestran los viajes más recientes. Acota el periodo para verlos todos.")}</Alert>}
          {data.trips.length === 0 ? (
            <Typography variant="body2" color="text.secondary">{t("Sin viajes en el periodo.")}</Typography>
          ) : (
            <TableContainer>
              <Table size="small" sx={dataTableSx}>
                <TableHead>
                  <TableRow>
                    <TableCell>{t("Envío")}</TableCell>
                    <TableCell>{t("Fecha")}</TableCell>
                    <TableCell>{t("Estado")}</TableCell>
                    <TableCell className="numeric-col">{t("A tiempo")}</TableCell>
                    <TableCell className="numeric-col">{t("Entregas")}</TableCell>
                    <TableCell className="numeric-col">{t("Evidencia")}</TableCell>
                    <TableCell className="numeric-col">{t("Km plan / real")}</TableCell>
                    <TableCell className="numeric-col">{t("Encuesta")}</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {data.trips.map((trip) => (
                    <TableRow key={trip.tripId} hover>
                      <TableCell sx={{ fontWeight: 600 }}>
                        <Link component={RouterLink} to={`/trips/${trip.tripId}`}>{trip.shipmentNumber}</Link>
                        {trip.loadDiscrepancy && <Chip size="small" color="warning" variant="outlined" label={t("Carga con diferencias")} sx={{ ml: 0.75 }} />}
                      </TableCell>
                      <TableCell>{fmtDate(trip.planningDate)}</TableCell>
                      <TableCell>{enumLabel("tripStatus", trip.status)}</TableCell>
                      <TableCell className="numeric-col">{trip.arrivalsMeasured === 0 ? EMPTY : `${fmtQuantity(trip.arrivalsOnTime)} / ${fmtQuantity(trip.arrivalsMeasured)}`}</TableCell>
                      <TableCell className="numeric-col">{`${fmtQuantity(trip.delivered)} · ${fmtQuantity(trip.partial)} · ${fmtQuantity(trip.failed)}`}</TableCell>
                      <TableCell className="numeric-col">{trip.podHandovers === 0 ? EMPTY : `${fmtQuantity(trip.podComplete)} / ${fmtQuantity(trip.podHandovers)}`}</TableCell>
                      <TableCell className="numeric-col">{trip.plannedKm === null && trip.drivenKm === null ? EMPTY : `${fmtKm(trip.plannedKm)} / ${fmtKm(trip.drivenKm)}`}</TableCell>
                      <TableCell className="numeric-col">{trip.surveyAverage === null ? EMPTY : `${fmtDecimal(trip.surveyAverage, 1)} ★`}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </>
      )}
    </FormDrawer>
  );
}
