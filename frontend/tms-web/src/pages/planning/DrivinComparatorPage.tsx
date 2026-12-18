import { useMutation } from "@tanstack/react-query";
import { useRef, useState, type ChangeEvent, type ComponentProps, type DragEvent, type ReactNode } from "react";
import {
  Alert, Box, Button, Chip, Collapse, LinearProgress, MenuItem, Paper, Stack, Table, TableBody, TableCell,
  TableContainer, TableHead, TableRow, TextField, Typography,
} from "@mui/material";
import { alpha, useTheme } from "@mui/material/styles";
import {
  CloseRounded, Co2Rounded, CompareArrowsRounded, DownloadRounded, EmojiEventsRounded, LocalShippingRounded,
  PlayArrowRounded, RefreshRounded, RouteRounded, SavingsRounded, ScheduleRounded, SpeedRounded, TuneRounded,
  UploadFileRounded, WarningAmberRounded,
} from "@mui/icons-material";
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import type { ApiError } from "../../shared/api/httpClient";
import { saveDownloadedFile } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  DRIVIN_FIELDS, compareWithDrivin, type DrivinComparisonView, type DrivinField, type DrivinSideView,
} from "../../shared/api/drivinComparisonApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { AppCard, KpiCard, PageHeader, dataTableSx } from "../../shared/ui/components";
import { MultiRouteMap, type MapRoute } from "../../shared/maps/MultiRouteMap";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import { datavizSeries } from "../../theme";
import { t } from "../../lib/i18n";
import { fmtCo2e, fmtKm, formatMoney, fmtNumber, fmtQuantity } from "../../lib/locale";
import { buildXlsx, XLSX_MIME } from "../../lib/xlsx";
import { excelRows, fieldLabel, headline, routeColor, rulerNote, subline } from "./drivinComparison";

const CURRENCY = "PEN";

/**
 * «Comparador Drivin vs EBIM»: el planificador sube la exportación de rutas de Drivin y ve, lado a
 * lado, esas rutas tal cual y el plan de EBIM para las mismas paradas con la misma flota, medidos
 * con la misma regla. No se crea ningún pedido ni viaje: es una simulación en memoria.
 */
export function DrivinComparatorPage() {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [file, setFile] = useState<File | null>(null);
  const [costPerKm, setCostPerKm] = useState("3.50");
  const [mapping, setMapping] = useState<Partial<Record<DrivinField, string>>>({});
  const fileInput = useRef<HTMLInputElement | null>(null);
  const abort = useRef<AbortController | null>(null);

  const comparison = useMutation<DrivinComparisonView, ApiError, { file: File; mapping: Partial<Record<DrivinField, string>> }>({
    mutationFn: (input) => {
      abort.current = new AbortController();
      return compareWithDrivin(companyId, input.file, {
        costPerKm: Number(costPerKm.replace(",", ".")) || null, mapping: input.mapping, signal: abort.current.signal,
      });
    },
  });
  const view = comparison.data;

  const pickFile = (picked: File | undefined) => {
    if (!picked) return;
    setFile(picked);
    setMapping({});
    comparison.reset();
  };
  const run = (overrides: Partial<Record<DrivinField, string>> = mapping) => {
    if (file) comparison.mutate({ file, mapping: overrides });
  };

  return (
    <>
      <PageHeader
        icon={<CompareArrowsRounded />}
        title={t("Comparador Drivin vs EBIM")}
        subtitle={t("Suba la exportación de rutas de Drivin: EBIM mide esas rutas y planifica las mismas paradas con la misma flota, con la misma regla. No se guarda nada.")}
        actions={view ? (
          <Button variant="outlined" startIcon={<DownloadRounded />} onClick={() => exportExcel(view)}>
            {t("Exportar a Excel")}
          </Button>
        ) : undefined}
      />

      <Box sx={{ display: "grid", gap: 2 }}>
        <AppCard title={t("1. Exportación de Drivin")}>
          <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", md: "1fr 260px" }, alignItems: "start" }}>
            <Paper
              variant="outlined"
              onDragOver={(event: DragEvent) => event.preventDefault()}
              onDrop={(event: DragEvent) => { event.preventDefault(); pickFile(event.dataTransfer.files?.[0]); }}
              onClick={() => fileInput.current?.click()}
              sx={{ p: 3, textAlign: "center", borderStyle: "dashed", borderWidth: 2, cursor: "pointer" }}
            >
              <UploadFileRounded color="action" sx={{ fontSize: 40 }} />
              <Typography sx={{ fontWeight: 600, mt: 1 }}>
                {file ? file.name : t("Arrastre aquí la exportación de rutas de Drivin (.xlsx o .csv), o haga clic para elegirla")}
              </Typography>
              <Typography variant="caption" color="text.secondary">
                {t("Una fila por parada: ruta o patente, secuencia, cliente, coordenadas o dirección; ventanas, servicio y peso si los tiene. Hasta 2.000 paradas.")}
              </Typography>
              <input ref={fileInput} hidden type="file" accept=".xlsx,.csv" data-testid="drivin-file"
                onChange={(event: ChangeEvent<HTMLInputElement>) => { pickFile(event.target.files?.[0]); event.target.value = ""; }} />
            </Paper>
            <Stack spacing={1.5}>
              <TextField size="small" label={t("Costo por km (S/)")} value={costPerKm}
                onChange={(event) => setCostPerKm(event.target.value)}
                helperText={t("Se aplica igual a ambos planes.")} />
              {comparison.isPending ? (
                <Button variant="outlined" color="inherit" startIcon={<CloseRounded />} onClick={() => abort.current?.abort()}>
                  {t("Cancelar")}
                </Button>
              ) : (
                <Button variant="contained" size="large" startIcon={<PlayArrowRounded />} disabled={!file || companyId === ""}
                  onClick={() => run()}>
                  {t("Comparar con EBIM")}
                </Button>
              )}
            </Stack>
          </Box>
        </AppCard>

        {comparison.isPending && (
          <Paper variant="outlined" sx={{ p: 2 }}>
            <LinearProgress aria-label={t("Comparando")} />
            <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
              {t("Midiendo las rutas de Drivin y optimizando con EBIM... puede tardar hasta un minuto.")}
            </Typography>
          </Paper>
        )}
        {comparison.isError && comparison.error.name !== "AbortError" && (
          <Alert severity="error">{describeApiError(comparison.error)}</Alert>
        )}

        {view && !comparison.isPending && (
          <ComparisonResults view={view} onRemap={(next) => { setMapping(next); run(next); }} />
        )}
      </Box>
    </>
  );
}

/** Lo que devuelve la comparación: titular, indicadores, gráfico, mapas, tabla y mapeo. */
export function ComparisonResults({ view, onRemap }: { view: DrivinComparisonView; onRemap?: (mapping: Partial<Record<DrivinField, string>>) => void }) {
  const theme = useTheme();
  const { drivin, ebim, savings } = view;
  const winning = savings.kmPercent > 0 || savings.vehicles > 0;
  const drivinRoutes = toMapRoutes(drivin);
  const ebimRoutes = toMapRoutes(ebim);
  const depot = { latitude: view.depotLatitude, longitude: view.depotLongitude, label: t("Depósito") };

  return (
    <>
      <Paper
        variant="outlined"
        sx={{
          p: { xs: 2, md: 3 }, borderRadius: 3,
          background: `linear-gradient(135deg, ${alpha(theme.palette.success.main, 0.16)}, ${alpha(theme.palette.primary.main, 0.08)})`,
          borderColor: alpha(theme.palette.success.main, 0.4),
        }}
      >
        <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}>
          <EmojiEventsRounded sx={{ fontSize: 48, color: winning ? "success.main" : "text.secondary" }} />
          <Box>
            <Typography variant="h4" component="h2" sx={{ fontWeight: 800, lineHeight: 1.15 }} data-testid="drivin-headline">
              {headline(view)}
            </Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>{subline(view)}</Typography>
          </Box>
        </Stack>
        <Stack direction="row" spacing={1} sx={{ mt: 1.5, flexWrap: "wrap", gap: 1 }}>
          <Chip size="small" icon={<SpeedRounded />} label={t("Optimizado en {{s}} s", { s: fmtNumber(view.optimisationMillis / 1000, { maximumFractionDigits: 1 }) })} />
          <Chip size="small" variant="outlined" label={view.distanceMode === "ROAD" ? t("Distancias por carretera") : t("Distancias estimadas")} />
          {view.excludedStops.length > 0 && (
            <Chip size="small" color="warning" variant="outlined"
              label={t("{{n}} sin coordenadas (fuera de ambos planes)", { n: view.excludedStops.length })} />
          )}
        </Stack>
      </Paper>

      {view.warnings.length > 0 && (
        <Alert severity="info" icon={<WarningAmberRounded />}>
          {view.warnings.map((warning) => <div key={warning}>{warning}</div>)}
        </Alert>
      )}

      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr 1fr", md: "repeat(3, 1fr)", xl: "repeat(6, 1fr)" } }}>
        <KpiCard title={t("Kilómetros")} icon={<RouteRounded />} color="success.main" value={fmtKm(ebim.km)}
          sub={compare(fmtKm(drivin.km), savings.kmPercent)} />
        <KpiCard title={t("Horas de ruta")} icon={<ScheduleRounded />} value={`${fmtNumber(ebim.hours, { maximumFractionDigits: 1 })} h`}
          sub={compare(`${fmtNumber(drivin.hours, { maximumFractionDigits: 1 })} h`, savings.hoursPercent)} />
        <KpiCard title={t("Camiones usados")} icon={<LocalShippingRounded />} color="success.main" value={fmtQuantity(ebim.vehiclesUsed)}
          sub={t("Drivin: {{v}} · {{d}}", { v: fmtQuantity(drivin.vehiclesUsed), d: savings.vehicles > 0 ? t("{{n}} menos", { n: savings.vehicles }) : t("igual") })} />
        <KpiCard title={t("Paradas tarde")} icon={<WarningAmberRounded />} value={fmtQuantity(ebim.lateStops)}
          sub={t("Drivin: {{v}}", { v: fmtQuantity(drivin.lateStops) })} />
        <KpiCard title={t("Uso de capacidad")} icon={<TuneRounded />}
          value={ebim.utilisationPercent === null ? "—" : `${fmtNumber(ebim.utilisationPercent, { maximumFractionDigits: 0 })} %`}
          sub={t("Drivin: {{v}}", { v: drivin.utilisationPercent === null ? "—" : `${fmtNumber(drivin.utilisationPercent, { maximumFractionDigits: 0 })} %` })} />
        <KpiCard title={t("Costo estimado")} icon={<SavingsRounded />} color="success.main"
          value={ebim.cost === null ? "—" : formatMoney(ebim.cost, CURRENCY)}
          sub={drivin.cost === null ? t("Indique un costo por km") : compare(formatMoney(drivin.cost, CURRENCY), savings.costPercent ?? 0)} />
      </Box>
      <Typography variant="caption" color="text.secondary" sx={{ mt: -1 }}>
        <Co2Rounded sx={{ fontSize: 14, verticalAlign: "middle", mr: 0.5 }} />
        {t("CO₂ estimado: Drivin {{d}} · EBIM {{e}} · {{s}} menos (factor {{f}} kg CO₂e/km, igual para ambos)", {
          d: fmtCo2e(drivin.co2Kg), e: fmtCo2e(ebim.co2Kg), s: fmtCo2e(savings.co2Kg),
          f: fmtNumber(view.co2KgPerKm, { maximumFractionDigits: 2 }),
        })}
      </Typography>

      <AppCard title={t("Kilómetros por camión")}>
        <KmPerRouteChart drivin={drivin} ebim={ebim} />
      </AppCard>

      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", lg: "1fr 1fr" } }}>
        <AppCard title={t("Rutas de Drivin ({{n}})", { n: drivin.routes.length })}>
          <MultiRouteMap routes={drivinRoutes} depot={depot} ariaLabel={t("Mapa de las rutas de Drivin")} />
        </AppCard>
        <AppCard title={t("Rutas de EBIM ({{n}})", { n: ebim.routes.length })}>
          <MultiRouteMap routes={ebimRoutes} depot={depot} ariaLabel={t("Mapa de las rutas de EBIM")} />
        </AppCard>
      </Box>

      <TableContainer component={Paper} variant="outlined">
        <Table size="small" sx={dataTableSx} aria-label={t("Detalle por ruta")}>
          <TableHead>
            <TableRow>
              <TableCell>{t("Plan")}</TableCell>
              <TableCell>{t("Ruta")}</TableCell>
              <TableCell>{t("Vehículo")}</TableCell>
              <TableCell className="numeric-col">{t("Paradas")}</TableCell>
              <TableCell className="numeric-col">{t("Km")}</TableCell>
              <TableCell className="numeric-col">{t("Horas")}</TableCell>
              <TableCell className="numeric-col">{t("Tarde")}</TableCell>
              <TableCell className="numeric-col">{t("Carga")}</TableCell>
              <TableCell className="numeric-col">{t("Uso")}</TableCell>
              <TableCell className="numeric-col">{t("Km según Drivin")}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {([["Drivin", drivin, drivinRoutes], ["EBIM", ebim, ebimRoutes]] as const).map(([label, plan, colored]) =>
              plan.routes.map((route, index) => (
                <TableRow key={`${label}-${route.routeId}`}>
                  <TableCell sx={{ fontWeight: 700 }}>{label}</TableCell>
                  <TableCell>
                    <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
                      <Box aria-hidden sx={{ width: 10, height: 10, borderRadius: "50%", bgcolor: colored[index]?.color }} />
                      {route.routeId}
                    </Box>
                  </TableCell>
                  <TableCell>{route.vehicle ?? "—"}</TableCell>
                  <TableCell className="numeric-col">{fmtQuantity(route.stops)}</TableCell>
                  <TableCell className="numeric-col">{fmtKm(route.km)}</TableCell>
                  <TableCell className="numeric-col">{fmtNumber(route.minutes / 60, { maximumFractionDigits: 1 })}</TableCell>
                  <TableCell className="numeric-col" sx={{ color: route.lateStops > 0 ? "warning.main" : undefined, fontWeight: 700 }}>
                    {fmtQuantity(route.lateStops)}
                  </TableCell>
                  <TableCell className="numeric-col">{route.loadKg === null ? "—" : `${fmtNumber(route.loadKg, { maximumFractionDigits: 0 })} kg`}</TableCell>
                  <TableCell className="numeric-col">{route.utilisationPercent === null ? "—" : `${fmtNumber(route.utilisationPercent, { maximumFractionDigits: 0 })} %`}</TableCell>
                  <TableCell className="numeric-col">{route.reportedKm === null ? "—" : fmtKm(route.reportedKm)}</TableCell>
                </TableRow>
              )))}
          </TableBody>
        </Table>
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", px: 2, py: 1 }} data-testid="drivin-ruler">
          {rulerNote(view)}{" "}
          {t("Rutas abiertas desde el depósito, mismo tiempo de servicio y misma hora de salida; «Km según Drivin» es la cifra del archivo y no se usa para comparar.")}
          {view.excludedStops.length > 0 && " " + t("{{n}} paradas sin coordenadas quedaron fuera de ambos planes por igual.", { n: view.excludedStops.length })}
        </Typography>
      </TableContainer>

      {onRemap && <MappingReview view={view} onRemap={onRemap} />}
    </>
  );
}

/** El mapeo de columnas que se usó, para corregirlo y volver a comparar. */
function MappingReview({ view, onRemap }: { view: DrivinComparisonView; onRemap: (mapping: Partial<Record<DrivinField, string>>) => void }) {
  const [open, setOpen] = useState(false);
  const current = Object.fromEntries(view.mapping.map((line) => [line.field, line.column])) as Partial<Record<DrivinField, string>>;
  const [draft, setDraft] = useState<Partial<Record<DrivinField, string>>>(current);
  return (
    <AppCard title={t("Mapeo de columnas ({{n}} reconocidas)", { n: view.mapping.length })}
      actions={<Button size="small" startIcon={<TuneRounded />} onClick={() => setOpen((v) => !v)}>{open ? t("Ocultar") : t("Revisar")}</Button>}>
      <Typography variant="body2" color="text.secondary">
        {t("El preset «Drivin rutas» reconoció las columnas del archivo. Si alguna quedó mal, corríjala y vuelva a comparar.")}
      </Typography>
      <Collapse in={open}>
        <Box sx={{ display: "grid", gap: 1.5, mt: 2, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr", lg: "repeat(3, 1fr)" } }}>
          {DRIVIN_FIELDS.map((field) => (
            <TextField key={field} select size="small" label={fieldLabel(field)} value={draft[field] ?? ""}
              onChange={(event) => setDraft((d) => ({ ...d, [field]: event.target.value }))}>
              <MenuItem value="">{t("— Sin columna —")}</MenuItem>
              {view.headers.map((header) => <MenuItem key={header} value={header}>{header}</MenuItem>)}
            </TextField>
          ))}
        </Box>
        <Button sx={{ mt: 2 }} variant="contained" startIcon={<RefreshRounded />}
          onClick={() => onRemap(Object.fromEntries(DRIVIN_FIELDS.map((field) => [field, draft[field] ?? ""])))}>
          {t("Volver a comparar")}
        </Button>
      </Collapse>
    </AppCard>
  );
}

function toMapRoutes(plan: DrivinSideView): MapRoute[] {
  return plan.routes.map((route, index) => ({
    id: route.routeId, label: route.vehicle ?? route.routeId, color: routeColor(index), path: route.path,
    stopNames: route.stopNames,
  }));
}

function compare(drivinValue: string, savedPercent: number): string {
  if (savedPercent > 0) return t("Drivin: {{v}} · −{{p}} %", { v: drivinValue, p: fmtNumber(savedPercent, { maximumFractionDigits: 0 }) });
  if (savedPercent < 0) return t("Drivin: {{v}} · +{{p}} %", { v: drivinValue, p: fmtNumber(-savedPercent, { maximumFractionDigits: 0 }) });
  return t("Drivin: {{v}}", { v: drivinValue });
}

function exportExcel(view: DrivinComparisonView) {
  const bytes = buildXlsx(excelRows(view), t("Drivin vs EBIM"));
  saveDownloadedFile({ blob: new Blob([bytes as Uint8Array<ArrayBuffer>], { type: XLSX_MIME }), fileName: null }, "comparador-drivin-vs-ebim.xlsx");
}

/** Km de cada camión, de mayor a menor, en Drivin y en EBIM: los que EBIM no necesitó quedan en cero. */
function KmPerRouteChartView({ drivin, ebim, height = 280 }: { drivin: DrivinSideView; ebim: DrivinSideView; height?: number }) {
  const theme = useTheme();
  const colors = datavizSeries(theme.palette.mode === "dark" ? "dark" : "light");
  const a = [...drivin.routes].map((r) => r.km).sort((x, y) => y - x);
  const b = [...ebim.routes].map((r) => r.km).sort((x, y) => y - x);
  const data = Array.from({ length: Math.max(a.length, b.length) }, (_, index) => ({
    label: t("Camión {{n}}", { n: index + 1 }), drivin: a[index] ?? 0, ebim: b[index] ?? 0,
  }));
  return (
    <Box sx={{ width: "100%", height }} role="img" aria-label={t("Kilómetros por camión, Drivin y EBIM")}>
      <ResponsiveContainer>
        <BarChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }} barGap={2}>
          <CartesianGrid strokeDasharray="3 3" vertical={false} stroke={theme.palette.divider} />
          <XAxis dataKey="label" interval={0} tickLine={false} axisLine={{ stroke: theme.palette.divider }}
            tick={{ fontSize: 11, fill: theme.palette.text.secondary }} />
          <YAxis tickLine={false} axisLine={false} width={44} tick={{ fontSize: 11, fill: theme.palette.text.secondary }} />
          <Tooltip formatter={(value) => fmtKm(Number(value))} />
          <Legend verticalAlign="top" align="left" height={28} iconType="square" iconSize={10} />
          <Bar dataKey="drivin" name="Drivin" fill={colors[1] ?? "#9e9e9e"} radius={[4, 4, 0, 0]} maxBarSize={26} isAnimationActive={false} />
          <Bar dataKey="ebim" name="EBIM" fill={colors[0]} radius={[4, 4, 0, 0]} maxBarSize={26} isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </Box>
  );
}

function KmPerRouteChart(props: ComponentProps<typeof KmPerRouteChartView>): ReactNode {
  return <WidgetBoundary label="el gráfico"><KmPerRouteChartView {...props} /></WidgetBoundary>;
}

