import { useMutation, useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  Alert, Box, Button, Chip, FormControlLabel, LinearProgress, MenuItem, Paper, Stack, Switch, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, TextField, Tooltip, Typography,
} from "@mui/material";
import {
  CloseRounded, EmojiEventsRounded, LocalShippingRounded, PlayArrowRounded, RouteRounded, ScheduleRounded,
  ScienceRounded, SavingsRounded, Co2Rounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchOrigins } from "../../shared/api/originsApi";
import { fetchPlanningRuns, type PlanningRunView } from "../../shared/api/planningApi";
import { fetchVehicleTypes } from "../../shared/api/vehicleTypesApi";
import {
  simulateFleet, type FleetScenarioResult, type FleetSimulationView,
} from "../../shared/api/fleetSimulationApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { AppCard, EmptyState, KpiCard, PageHeader, dataTableSx } from "../../shared/ui/components";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { t } from "../../lib/i18n";
import { fmtCo2e, fmtDate, fmtKm, fmtMinutes, formatMoney, fmtNumber, fmtQuantity, toIsoDate } from "../../lib/locale";
import { FleetSimulationChart } from "./FleetSimulationChart";
import {
  MAX_SCENARIOS, buildScenarios, costUnavailableLabel, defaultForm, headline, invalidReasonLabel, scenarioCount,
  scenarioLabel, type SimulatorForm,
} from "./fleetSimulation";

/** Los planes en borrador de la semana anterior a las dos siguientes: lo que se puede simular. */
function runWindow(): { from: string; to: string } {
  const from = new Date();
  from.setDate(from.getDate() - 7);
  const to = new Date();
  to.setDate(to.getDate() + 14);
  return { from: toIsoDate(from), to: toIsoDate(to) };
}

/**
 * «Simulador de flota» (ADR-040): el día de un plan, planificado por el optimizador con otras
 * flotas, ventanas o depósitos, lado a lado. Responde «¿con cuántos camiones atiendo todo a
 * tiempo y cuánto me cuesta cada opción?» con los pedidos y la flota de ese día, no con una cifra
 * de folleto. No guarda nada: para aplicar un plan se usa el auto-plan del tablero, como siempre.
 */
export function FleetSimulatorPage() {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [searchParams, setSearchParams] = useSearchParams();
  const runId = searchParams.get("run") ?? "";
  const [range] = useState(runWindow);

  const runsQuery = useQuery({
    queryKey: ["fleet-sim-runs", companyId, range],
    queryFn: ({ signal }) => fetchPlanningRuns({
      companyId, status: "DRAFT", planningDateFrom: range.from, planningDateTo: range.to,
      sort: "planningDate,asc", size: 100, signal,
    }),
    enabled: companyId !== "",
  });
  const originsQuery = useQuery({
    queryKey: ["fleet-sim-origins", companyId],
    queryFn: ({ signal }) => fetchOrigins({ companyId, size: 200, active: true, sort: "code,asc", signal }),
    enabled: companyId !== "",
  });
  const typesQuery = useQuery({
    queryKey: ["fleet-sim-vehicle-types", companyId],
    queryFn: ({ signal }) => fetchVehicleTypes({ companyId, size: 200, active: true, sort: "code,asc", signal }),
    enabled: companyId !== "",
  });

  const runs = runsQuery.data?.content ?? [];
  const run: PlanningRunView | undefined = runs.find((r) => r.id === runId);
  const [form, setForm] = useState<SimulatorForm>(() => defaultForm(4));
  const patch = (next: Partial<SimulatorForm>) => setForm((current) => ({ ...current, ...next }));

  const abort = useRef<AbortController | null>(null);
  const simulation = useMutation<FleetSimulationView, ApiError>({
    mutationFn: () => {
      abort.current = new AbortController();
      return simulateFleet(companyId, runId, { scenarios: buildScenarios(form) }, abort.current.signal);
    },
  });
  const result = simulation.data;

  // Al cambiar de plan, la simulación anterior deja de describir lo que se ve.
  const resetSimulation = simulation.reset;
  useEffect(() => { resetSimulation(); }, [runId, resetSimulation]);

  const depots = (originsQuery.data?.content ?? []).filter((origin) => origin.id !== run?.originId);
  const count = scenarioCount(form);
  const sentence = result ? headline(result) : null;
  const best = result?.scenarios.find((s) => s.recommended);

  return (
    <>
      <PageHeader
        icon={<ScienceRounded />}
        tint={ICON_TINTS["/planning/fleet-simulator"]}
        title={t("Simulador de flota")}
        subtitle={t("¿Con cuántos camiones atiendes el día a tiempo y cuánto cuesta cada opción? Se simula con el optimizador; nada se guarda.")}
      />

      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", lg: "340px 1fr" }, alignItems: "start" }}>
        <AppCard title={t("Escenarios")}>
          <Stack spacing={2}>
            <TextField
              select size="small" fullWidth label={t("Plan a simular")} value={run ? runId : ""}
              onChange={(event) => setSearchParams(event.target.value ? { run: event.target.value } : {})}
              helperText={runsQuery.isSuccess && runs.length === 0
                ? t("No hay planes en borrador entre {{from}} y {{to}}.", { from: fmtDate(range.from), to: fmtDate(range.to) })
                : t("Planes en borrador: sus pedidos elegibles y su flota libre.")}
            >
              {runs.map((option) => (
                <MenuItem key={option.id} value={option.id}>
                  {option.planNumber} · {fmtDate(option.planningDate)} · {option.originCode ?? option.originName ?? ""}
                </MenuItem>
              ))}
            </TextField>

            <Box>
              <FormControlLabel control={<Switch checked={form.sweep} onChange={(_, on) => patch({ sweep: on })} />}
                label={<Typography variant="subtitle2" component="span">{t("Tamaño de flota")}</Typography>} />
              {form.sweep && (
                <Stack spacing={1.5} sx={{ mt: 1 }}>
                  <Stack direction="row" spacing={1}>
                    <TextField size="small" type="number" label={t("Desde")} value={form.sweepFrom}
                      slotProps={{ htmlInput: { min: 1, max: 200 } }}
                      onChange={(event) => patch({ sweepFrom: clamp(Number(event.target.value), 1, 200) })} />
                    <TextField size="small" type="number" label={t("Hasta")} value={form.sweepTo}
                      slotProps={{ htmlInput: { min: 1, max: 200 } }}
                      onChange={(event) => patch({ sweepTo: clamp(Number(event.target.value), 1, 200) })} />
                  </Stack>
                  <TextField select size="small" fullWidth label={t("Tipo de camión")} value={form.vehicleTypeId}
                    onChange={(event) => patch({ vehicleTypeId: event.target.value })}
                    helperText={t("Si faltan camiones, se suman copias de uno real: se costean como él.")}>
                    <MenuItem value="">{t("El más común de la flota libre")}</MenuItem>
                    {(typesQuery.data?.content ?? []).map((type) => (
                      <MenuItem key={type.id} value={type.id}>{type.code} · {type.name}</MenuItem>
                    ))}
                  </TextField>
                </Stack>
              )}
            </Box>

            <Box>
              <FormControlLabel control={<Switch checked={form.widen} onChange={(_, on) => patch({ widen: on })} />}
                label={<Typography variant="subtitle2" component="span">{t("Ventanas horarias más amplias")}</Typography>} />
              {form.widen && (
                <TextField select size="small" fullWidth sx={{ mt: 1 }} label={t("Abrir cada ventana")}
                  value={form.widenMinutes} onChange={(event) => patch({ widenMinutes: Number(event.target.value) })}>
                  {[15, 30, 60, 90].map((m) => (
                    <MenuItem key={m} value={m}>{t("{{m}} min antes y después", { m })}</MenuItem>
                  ))}
                </TextField>
              )}
            </Box>

            <Box>
              <FormControlLabel
                control={<Switch checked={form.secondDepot} onChange={(_, on) => patch({ secondDepot: on })} />}
                label={<Typography variant="subtitle2" component="span">{t("Segundo depósito")}</Typography>} />
              {form.secondDepot && (
                <Stack spacing={1.5} sx={{ mt: 1 }}>
                  <TextField select size="small" fullWidth label={t("Depósito")} value={form.depotId}
                    onChange={(event) => patch({ depotId: event.target.value })}>
                    {depots.map((origin) => (
                      <MenuItem key={origin.id} value={origin.id}>{origin.code} · {origin.name}</MenuItem>
                    ))}
                  </TextField>
                  <TextField size="small" type="number" label={t("Camiones que salen de él")}
                    value={form.vehiclesAtDepot} slotProps={{ htmlInput: { min: 1, max: 200 } }}
                    onChange={(event) => patch({ vehiclesAtDepot: clamp(Number(event.target.value), 1, 200) })} />
                </Stack>
              )}
            </Box>

            <Stack direction="row" spacing={1} sx={{ alignItems: "center", justifyContent: "space-between" }}>
              <Chip size="small" variant="outlined"
                label={t("{{n}} escenarios (máx. {{max}})", { n: count, max: MAX_SCENARIOS })} />
              {simulation.isPending ? (
                <Button variant="outlined" color="inherit" startIcon={<CloseRounded />}
                  onClick={() => abort.current?.abort()}>{t("Cancelar")}</Button>
              ) : (
                <Button variant="contained" startIcon={<PlayArrowRounded />} disabled={!run}
                  onClick={() => simulation.mutate()}>{t("Simular")}</Button>
              )}
            </Stack>
          </Stack>
        </AppCard>

        <Box sx={{ minWidth: 0, display: "grid", gap: 2 }}>
          {simulation.isPending && (
            <Paper variant="outlined" sx={{ p: 2 }}>
              <LinearProgress aria-label={t("Simulando")} />
              <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                {t("Simulando {{n}} escenarios con el optimizador... puede tardar hasta un minuto.", { n: count })}
              </Typography>
            </Paper>
          )}
          {simulation.isError && simulation.error.name !== "AbortError" && (
            <Alert severity="error">{describeApiError(simulation.error)}</Alert>
          )}
          {!result && !simulation.isPending && (
            <Paper variant="outlined">
              <EmptyState icon={<LocalShippingRounded />} title={t("Elige un plan y los escenarios")}
                message={t("La flota actual se simula siempre como base. Cada escenario cambia una sola cosa.")} />
            </Paper>
          )}
          {result && <FleetSimulationResults view={result} sentence={sentence} best={best} />}
        </Box>
      </Box>
    </>
  );
}

/** Lo que devuelve una simulación: la frase, los indicadores del recomendado, las gráficas y la tabla. */
export function FleetSimulationResults({ view, sentence, best }: { view: FleetSimulationView; sentence: string | null; best?: FleetScenarioResult }) {
  const onTime = view.recommendation === "ALL_ON_TIME_FEWEST_VEHICLES";
  const baseline = view.scenarios.find((s) => s.id === view.baselineId);
  return (
    <>
      {sentence && (
        <Alert severity={onTime ? "success" : "warning"} icon={<EmojiEventsRounded />}
          sx={{ "& .MuiAlert-message": { width: "100%" } }}>
          <Typography sx={{ fontWeight: 800 }}>{sentence}</Typography>
          <Typography variant="caption" color="text.secondary" component="div">
            {t("{{orders}} pedidos del {{date}} · flota libre {{fleet}} · {{seconds}} s de cálculo",
              { orders: view.orders, date: fmtDate(view.planningDate), fleet: view.availableVehicles,
                seconds: fmtNumber(view.elapsedMillis / 1000, { maximumFractionDigits: 1 }) })}
            {view.excludedByCalendar > 0 && " · " + t("{{n}} fuera del calendario de ese día", { n: view.excludedByCalendar })}
          </Typography>
        </Alert>
      )}
      {view.budgetExhausted && (
        <Alert severity="info">{t("Algún escenario no terminó dentro del tiempo máximo. Simula menos escenarios a la vez.")}</Alert>
      )}
      {view.scenarios.some((s) => s.costIncompleteTrips > 0) && (
        <Alert severity="warning">
          {t("El costo de los escenarios marcados «Costo incompleto» puede quedarse corto: alguna tarifa cobra algo que no se pudo calcular porque falta un dato. Revisa que las paradas tengan coordenadas, los pedidos su peso, volumen y pallets, y las unidades sus medidas.")}
        </Alert>
      )}

      {best && (
        <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr 1fr", md: "repeat(5, 1fr)" } }}>
          <KpiCard title={t("Camiones")} icon={<LocalShippingRounded />}
            value={fmtQuantity(best.vehiclesUsed)} sub={delta(best.vehiclesUsedDeltaVsBaseline, baseline, (v) => fmtQuantity(v))} />
          <KpiCard title={t("Kilómetros")} icon={<RouteRounded />} value={fmtKm(best.totalDistanceKm)}
            sub={delta(best.distanceDeltaKmVsBaseline, baseline, (v) => fmtKm(v))} />
          <KpiCard title={t("Horas de ruta")} icon={<ScheduleRounded />} value={fmtMinutes(best.totalDurationMinutes)} />
          <KpiCard title={t("Costo por día")} icon={<SavingsRounded />}
            value={best.estimatedCost === null ? "—" : formatMoney(best.estimatedCost, best.currency)}
            sub={best.estimatedCost === null ? costUnavailableLabel(best.costUnavailable)
              : delta(best.costDeltaVsBaseline, baseline, (v) => formatMoney(v, best.currency))} />
          <KpiCard title={t("CO₂ estimado")} icon={<Co2Rounded />} value={fmtCo2e(best.co2Kg)}
            sub={best.co2Kg === null ? t("Falta factor de emisión") : undefined} />
        </Box>
      )}

      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", xl: "1fr 1fr" } }}>
        <AppCard title={t("Paradas fuera de hora")}>
          <FleetSimulationChart scenarios={view.scenarios} measure="service" />
        </AppCard>
        <AppCard title={view.scenarios.every((s) => s.status !== "SOLVED" || s.estimatedCost !== null)
          ? t("Costo por día") : t("Kilómetros por escenario")}>
          <FleetSimulationChart scenarios={view.scenarios} measure="cost" />
        </AppCard>
      </Box>

      <TableContainer component={Paper} variant="outlined">
        <Table size="small" sx={dataTableSx} aria-label={t("Comparación de escenarios")}>
          <TableHead>
            <TableRow>
              <TableCell>{t("Escenario")}</TableCell>
              <TableCell className="numeric-col">{t("Camiones")}</TableCell>
              <TableCell className="numeric-col">{t("Viajes")}</TableCell>
              <TableCell className="numeric-col">{t("Kilómetros")}</TableCell>
              <TableCell className="numeric-col">{t("Horas")}</TableCell>
              <TableCell className="numeric-col">{t("Uso peso")}</TableCell>
              <TableCell className="numeric-col">{t("Tarde")}</TableCell>
              <TableCell className="numeric-col">{t("Sin asignar")}</TableCell>
              <TableCell className="numeric-col">{t("Costo/día")}</TableCell>
              <TableCell className="numeric-col">{t("vs hoy")}</TableCell>
              <TableCell className="numeric-col">{t("CO₂")}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {view.scenarios.map((s) => (
              <TableRow key={s.id} selected={s.recommended}>
                <TableCell sx={{ fontWeight: 700 }}>
                  <Box sx={{ display: "flex", gap: 0.75, alignItems: "center", flexWrap: "wrap" }}>
                    {scenarioLabel(s)}
                    {s.recommended && <Chip size="small" color="success" label={t("Recomendado")} />}
                    {s.id === view.baselineId && <Chip size="small" variant="outlined" label={t("Hoy")} />}
                    {s.virtualVehicles > 0 && (
                      <Tooltip title={t("Camiones que no existen: copias de uno real, costeadas como él.")}>
                        <Chip size="small" variant="outlined" label={t("+{{n}} simulados", { n: s.virtualVehicles })} />
                      </Tooltip>
                    )}
                    {s.costIncompleteTrips > 0 && (
                      <Tooltip title={t("{{n}} de {{total}} viajes con algún cargo sin calcular.", { n: s.costIncompleteTrips, total: s.trips })}>
                        <Chip size="small" color="warning" variant="outlined" label={t("Costo incompleto")} />
                      </Tooltip>
                    )}
                    {s.status === "TIMED_OUT" && <Chip size="small" color="warning" label={t("Sin tiempo")} />}
                    {s.status === "INVALID" && (
                      <Chip size="small" color="error" variant="outlined" label={invalidReasonLabel(s.invalidReason)} />
                    )}
                  </Box>
                </TableCell>
                {s.status === "SOLVED" ? (
                  <>
                    <TableCell className="numeric-col">{fmtQuantity(s.vehiclesUsed)} / {fmtQuantity(s.fleetSize)}</TableCell>
                    <TableCell className="numeric-col">{fmtQuantity(s.trips)}</TableCell>
                    <TableCell className="numeric-col">{fmtKm(s.totalDistanceKm)}</TableCell>
                    <TableCell className="numeric-col">{fmtMinutes(s.totalDurationMinutes)}</TableCell>
                    <TableCell className="numeric-col">
                      {s.weightUtilizationPercent === null ? "—" : `${fmtNumber(s.weightUtilizationPercent, { maximumFractionDigits: 0 })} %`}
                    </TableCell>
                    <TableCell className="numeric-col" sx={{ color: s.lateOrders > 0 ? "warning.main" : undefined, fontWeight: 700 }}>
                      {fmtQuantity(s.lateOrders)}
                    </TableCell>
                    <TableCell className="numeric-col" sx={{ color: s.unplannedOrders > 0 ? "error.main" : undefined, fontWeight: 700 }}>
                      {fmtQuantity(s.unplannedOrders)}
                    </TableCell>
                    <TableCell className="numeric-col">
                      {s.estimatedCost === null
                        ? <Tooltip title={costUnavailableLabel(s.costUnavailable)}><span>—</span></Tooltip>
                        : formatMoney(s.estimatedCost, s.currency)}
                    </TableCell>
                    <TableCell className="numeric-col" sx={{
                      fontWeight: 700,
                      color: (s.costDeltaVsBaseline ?? 0) < 0 ? "success.main" : (s.costDeltaVsBaseline ?? 0) > 0 ? "error.main" : undefined,
                    }}>
                      {s.id === view.baselineId || s.costDeltaVsBaseline === null ? "—" : formatMoney(s.costDeltaVsBaseline, s.currency, { signed: true })}
                    </TableCell>
                    <TableCell className="numeric-col">{fmtCo2e(s.co2Kg)}</TableCell>
                  </>
                ) : (
                  <TableCell colSpan={10} sx={{ color: "text.secondary" }}>
                    {s.status === "TIMED_OUT" ? t("No terminó dentro del tiempo máximo.") : invalidReasonLabel(s.invalidReason)}
                  </TableCell>
                )}
              </TableRow>
            ))}
          </TableBody>
        </Table>
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", px: 2, py: 1 }}>
          {view.distanceEstimated
            ? t("Distancias estimadas por coordenadas. Todos los escenarios usan la misma regla, así que la comparación es válida.")
            : t("Distancias por carretera.")}
          {" "}
          {t("Cada búsqueda tuvo {{s}} s como máximo.", { s: view.scenarioTimeLimitSeconds })}
        </Typography>
      </TableContainer>
    </>
  );
}

function delta(value: number | null, baseline: FleetScenarioResult | undefined, format: (v: number) => string): string | undefined {
  if (value === null || value === 0 || !baseline) return value === 0 ? t("igual que hoy") : undefined;
  return value < 0 ? t("{{v}} menos que hoy", { v: format(-value) }) : t("{{v}} más que hoy", { v: format(value) });
}

function clamp(value: number, min: number, max: number): number {
  if (Number.isNaN(value)) return min;
  return Math.min(max, Math.max(min, Math.round(value)));
}
