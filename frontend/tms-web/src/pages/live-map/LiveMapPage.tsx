import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { memo, useEffect, useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  Box, Button, ButtonBase, Chip, MenuItem, Stack, TextField, Typography,
} from "@mui/material";
import { PauseRounded, PlayArrowRounded, SatelliteAltRounded, SearchRounded } from "@mui/icons-material";
import {
  fetchLiveFleet, fetchLiveFleetTrip, liveFleetKey, liveFleetTripKey, LIVE_MARKER_STATES,
  type LiveMarkerState, type LiveVehicle,
} from "../../shared/api/liveFleetApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { LiveFleetMap } from "../../shared/maps/LiveFleetMap";
import type { DelayRiskTrip } from "../../shared/api/delayRiskApi";
import { DelayRiskBadge } from "../../shared/ui/DelayRiskBadge";
import { canReadDelayRisk, useDelayRisk } from "../../shared/ui/useDelayRisk";
import { EmptyState, PageHeader, QueryErrorState, StaleDataNotice } from "../../shared/ui/components";
import { useWindowedRows } from "../../shared/ui/useWindowedRows";
import { t, tp } from "../../lib/i18n";
import { fmtTime } from "../../lib/locale";
import { LiveVehiclePanel } from "./LiveVehiclePanel";
import {
  EMPTY_LIVE_FILTERS, LIVE_STATE_COLOR, LIVE_STATE_LABEL, LIVE_STATE_ORDER, carriersOf, countByState, filterVehicles,
  formatAge, secondsSince, sortVehicles, stoppedLabel, toMapRoute, toMapVehicles, type LiveFilters,
} from "./liveMap";

const DEFAULT_REFRESH_SECONDS = 25;
/** Cada cuánto avanza el «hace X» de las filas de la lista. */
const ROW_CLOCK_MS = 10_000;
/** El `gap: 0.75` de la lista de vehículos, en píxeles. */
const ROW_GAP_PX = 6;

/** Un reloj que avanza cada segundo, para «Actualizado hace Xs». */
export function useNow(intervalMs = 1000): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), intervalMs);
    return () => window.clearInterval(timer);
  }, [intervalMs]);
  return now;
}

/**
 * «Mapa en vivo» (ADR-033): la flota en ruta sobre el mapa, con su estado contra la ventana de la
 * próxima parada. Consulta el servidor cada `refreshSeconds` (sin canal push) y dice cuándo fue la
 * última vez; se puede pausar. Pulsar un camión abre su panel: resumen, próxima parada y ETA,
 * acceso al viaje y a «Compartir seguimiento», y su ruta planificada y recorrida en el mapa.
 */
export function LiveMapPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const [paused, setPaused] = useState(false);
  const [filters, setFilters] = useState<LiveFilters>(EMPTY_LIVE_FILTERS);
  // «Ver en el mapa» desde una incidencia llega con `?trip=<id>`: ese camión abre ya seleccionado.
  const [searchParams] = useSearchParams();
  const [selectedId, setSelectedId] = useState<string | null>(() => searchParams.get("trip"));
  const now = useNow();

  const fleetQuery = useQuery({
    queryKey: liveFleetKey(companyId),
    queryFn: ({ signal }) => fetchLiveFleet(companyId, signal),
    enabled: companyId !== "",
    placeholderData: keepPreviousData,
    refetchInterval: (query) => (paused ? false : (query.state.data?.refreshSeconds ?? DEFAULT_REFRESH_SECONDS) * 1000),
    // El mapa muestra el ahora: al volver a la pestaña se refresca (salvo en pausa).
    refetchOnWindowFocus: !paused,
  });
  const tripQuery = useQuery({
    queryKey: liveFleetTripKey(companyId, selectedId ?? ""),
    queryFn: ({ signal }) => fetchLiveFleetTrip(companyId, selectedId!, signal),
    enabled: companyId !== "" && selectedId !== null,
    placeholderData: keepPreviousData,
    refetchInterval: paused ? false : (fleetQuery.data?.refreshSeconds ?? DEFAULT_REFRESH_SECONDS) * 1000,
    refetchOnWindowFocus: !paused,
  });

  // ADR-036: el riesgo de retraso predicho por viaje. Informa; nunca cambia el viaje ni avisa al cliente.
  // Una insignia por viaje: sin paradas (E2), que son el grueso de la respuesta.
  const risk = useDelayRisk(companyId, null, typeof hasPermission === "function" && canReadDelayRisk(hasPermission),
    paused ? false : 60_000, { stops: false });

  const vehicles = useMemo(() => fleetQuery.data?.vehicles ?? [], [fleetQuery.data]);
  const visible = useMemo(() => sortVehicles(filterVehicles(vehicles, filters)), [vehicles, filters]);
  const counts = useMemo(() => countByState(vehicles), [vehicles]);
  const carriers = useMemo(() => carriersOf(vehicles), [vehicles]);
  const mapVehicles = useMemo(() => toMapVehicles(visible, risk.byTrip), [visible, risk.byTrip]);
  const openVehicle = selectedId ? vehicles.find((vehicle) => vehicle.tripId === selectedId) ?? null : null;
  const detail = selectedId && tripQuery.data?.vehicle.tripId === selectedId ? tripQuery.data : undefined;
  const route = useMemo(() => toMapRoute(detail), [detail]);
  const unmapped = visible.length - mapVehicles.length;

  // Un viaje que dejó de estar en ruta (completado) desaparece de la lista: se cierra su panel.
  useEffect(() => {
    if (selectedId && fleetQuery.data && !fleetQuery.data.vehicles.some((v) => v.tripId === selectedId)) {
      setSelectedId(null);
    }
  }, [selectedId, fleetQuery.data]);

  // La lista de vehículos no se repinta cada segundo: con 300 filas, el reloj de «hace 12 s» era
  // una ráfaga de renders por segundo. Las filas avanzan cada 10 s (y son `memo`); la cabecera
  // («Actualizado hace…») sigue al segundo.
  const rowNow = Math.floor(now / ROW_CLOCK_MS) * ROW_CLOCK_MS;
  const windowed = useWindowedRows(visible.length, { estimate: 92, gap: ROW_GAP_PX });
  const updatedAge = fleetQuery.dataUpdatedAt ? formatAge(secondsSince(fleetQuery.dataUpdatedAt, now)) : null;
  const meta = (
    <Stack sx={{ alignItems: "center" }} direction="row" spacing={1}>
      <Box aria-hidden sx={{
        width: 8, height: 8, borderRadius: "50%", bgcolor: paused ? "text.disabled" : "success.main",
        animation: paused ? "none" : "tmsPulse 2s infinite",
        "@keyframes tmsPulse": { "0%": { opacity: 1 }, "50%": { opacity: 0.3 }, "100%": { opacity: 1 } },
      }} />
      <Typography variant="caption" color="text.secondary" role="status" aria-live="off">
        {paused ? t("Actualización en pausa")
          : fleetQuery.isFetching && !updatedAge ? t("Actualizando...")
            : updatedAge ? t("Actualizado hace {{age}}", { age: updatedAge }) : ""}
      </Typography>
    </Stack>
  );

  if (fleetQuery.isError && !fleetQuery.data) {
    return <QueryErrorState error={fleetQuery.error} onRetry={() => void fleetQuery.refetch()} />;
  }

  return (
    <Box>
      <PageHeader
        title={t("Mapa en vivo")}
        subtitle={t("Dónde está cada vehículo en ruta y cómo va contra la ventana de su próxima parada. Se actualiza solo; una posición informa y nunca cierra una parada.")}
        icon={<SatelliteAltRounded />}
        meta={meta}
        onRefresh={() => { void fleetQuery.refetch(); if (selectedId) void tripQuery.refetch(); }}
        refreshing={fleetQuery.isFetching}
        actions={(
          <Button variant="outlined" onClick={() => setPaused((p) => !p)}
            startIcon={paused ? <PlayArrowRounded /> : <PauseRounded />}>
            {paused ? t("Reanudar") : t("Pausar")}
          </Button>
        )}
      />

      {fleetQuery.isError && (
        <StaleDataNotice updatedAt={fleetQuery.dataUpdatedAt} onRetry={() => void fleetQuery.refetch()}
          message={t("No se pudo actualizar el mapa. Las posiciones son de hace {{age}}.", { age: updatedAge ?? "—" })} />
      )}

      <Stack direction="row" spacing={1} sx={{ mb: 1.5, flexWrap: "wrap" }} useFlexGap>
        {LIVE_STATE_ORDER.map((state) => (
          <StateChip key={state} state={state} count={counts[state]} active={filters.state === state}
            onClick={() => setFilters({ ...filters, state: filters.state === state ? "" : state })} />
        ))}
      </Stack>

      <Box sx={{
        display: "grid", gap: 1.5,
        gridTemplateColumns: { xs: "1fr", md: "360px 1fr" },
        height: { md: "calc(100dvh - 260px)" }, minHeight: { md: 520 },
      }}>
        <Box sx={{
          order: { xs: 2, md: 1 }, minHeight: 0, display: "flex", flexDirection: "column",
          border: "1px solid", borderColor: "divider", borderRadius: "10px", bgcolor: "background.paper", p: 1.5,
        }}>
          {openVehicle ? (
            <Box sx={{ overflowY: "auto", minHeight: 0 }}>
              <LiveVehiclePanel vehicle={openVehicle} detail={detail} loading={tripQuery.isFetching && !detail}
                companyId={companyId} now={now} onBack={() => setSelectedId(null)}
                risk={risk.byTrip.get(openVehicle.tripId)} />
            </Box>
          ) : (
            <>
              <Stack spacing={1} sx={{ mb: 1 }}>
                <TextField size="small" value={filters.q} onChange={(e) => setFilters({ ...filters, q: e.target.value })}
                  placeholder={t("Placa, envío, conductor o transportista")}
                  slotProps={{ input: { startAdornment: <SearchRounded fontSize="small" sx={{ mr: 1, color: "text.secondary" }} /> },
                    htmlInput: { "aria-label": t("Buscar") } }} />
                <Stack direction="row" spacing={1}>
                  <TextField select size="small" fullWidth value={filters.carrierId} label={t("Transportista")}
                    onChange={(e) => setFilters({ ...filters, carrierId: e.target.value })}>
                    <MenuItem value="">{t("Todos los transportistas")}</MenuItem>
                    {carriers.map((carrier) => <MenuItem key={carrier.id} value={carrier.id}>{carrier.name}</MenuItem>)}
                  </TextField>
                  <TextField select size="small" fullWidth value={filters.state} label={t("Estado")}
                    onChange={(e) => setFilters({ ...filters, state: e.target.value as LiveMarkerState | "" })}>
                    <MenuItem value="">{t("Todos los estados")}</MenuItem>
                    {LIVE_MARKER_STATES.map((state) => <MenuItem key={state} value={state}>{t(LIVE_STATE_LABEL[state])}</MenuItem>)}
                  </TextField>
                </Stack>
                <Typography variant="caption" color="text.secondary">
                  {t("Vehículos en ruta")}: {visible.length}/{vehicles.length}
                  {unmapped > 0 && ` · ${tp(unmapped, "{{count}} sin posición: no aparecen en el mapa.", "{{count}} sin posición: no aparecen en el mapa.")}`}
                </Typography>
              </Stack>
              <Box component="ul" aria-label={t("Vehículos en ruta")} ref={windowed.containerRef}
                sx={{ listStyle: "none", m: 0, p: 0, overflowY: "auto", minHeight: 0, flex: 1, display: "grid", gap: 0.75, alignContent: "start" }}>
                {fleetQuery.isPending ? null : vehicles.length === 0 ? (
                  <EmptyState title={t("Ningún vehículo en ruta")}
                    message={t("Cuando un viaje sale (despachado), aparece aquí con su última posición.")} />
                ) : visible.length === 0 ? (
                  <Typography variant="body2" color="text.secondary">{t("Ningún vehículo coincide con los filtros.")}</Typography>
                ) : (
                  <>
                    {/* Más de 200 vehículos: solo se pintan los visibles (los huecos restan el
                        `gap` de la rejilla, que ya se suma a cada uno). */}
                    {windowed.padTop > 0 && <Box component="li" aria-hidden sx={{ height: windowed.padTop - ROW_GAP_PX }} />}
                    {visible.slice(windowed.start, windowed.end).map((vehicle, index) => (
                      <Box component="li" key={vehicle.tripId} ref={index === 0 ? windowed.measureRef : undefined}>
                        <VehicleRow vehicle={vehicle} now={rowNow} risk={risk.byTrip.get(vehicle.tripId)}
                          onOpen={setSelectedId} />
                      </Box>
                    ))}
                    {windowed.padBottom > 0 && <Box component="li" aria-hidden sx={{ height: windowed.padBottom - ROW_GAP_PX }} />}
                  </>
                )}
              </Box>
            </>
          )}
        </Box>
        <Box sx={{ order: { xs: 1, md: 2 }, minHeight: 0 }}>
          <LiveFleetMap vehicles={mapVehicles} selectedId={selectedId} onSelect={setSelectedId} route={route}
            height="100%" />
        </Box>
      </Box>
    </Box>
  );
}

function StateChip({ state, count, active, onClick }: { state: LiveMarkerState; count: number; active: boolean; onClick: () => void }) {
  const color = LIVE_STATE_COLOR[state];
  return (
    <Chip
      onClick={onClick}
      aria-pressed={active}
      label={`${t(LIVE_STATE_LABEL[state])} · ${count}`}
      icon={<Box component="span" aria-hidden sx={{ width: 10, height: 10, borderRadius: "50%", bgcolor: color, ml: "8px !important" }} />}
      variant={active ? "filled" : "outlined"}
      sx={{ fontWeight: 700, ...(active ? { bgcolor: color, color: "#fff" } : { borderColor: color }) }}
    />
  );
}

const VehicleRow = memo(function VehicleRow({ vehicle, now, risk, onOpen }: {
  vehicle: LiveVehicle; now: number; risk: DelayRiskTrip | undefined; onOpen: (tripId: string) => void;
}) {
  const color = LIVE_STATE_COLOR[vehicle.state];
  const next = vehicle.nextStop;
  const stopped = stoppedLabel(vehicle);
  return (
    <ButtonBase onClick={() => onOpen(vehicle.tripId)} sx={{
      width: "100%", display: "block", textAlign: "left", p: 1, borderRadius: "8px",
      border: "1px solid", borderColor: "divider", borderLeft: `4px solid ${color}`,
      "&:hover": { borderColor: "primary.main", borderLeftColor: color },
    }}>
      <Stack sx={{ justifyContent: "space-between" }} direction="row" spacing={1}>
        <Typography variant="body2" sx={{ fontWeight: 800 }} noWrap>{vehicle.vehiclePlate ?? vehicle.shipmentNumber}</Typography>
        <Stack direction="row" spacing={0.75} sx={{ alignItems: "center", minWidth: 0 }}>
          {risk && (
            <DelayRiskBadge probability={risk.probability} band={risk.band} provenance={risk.provenance}
              sampleSize={risk.sampleSize}
              factors={risk.factors} expectedDelayMinutes={risk.expectedDelayMinutes} />
          )}
          <Typography variant="caption" sx={{ color, fontWeight: 800 }} noWrap>{t(LIVE_STATE_LABEL[vehicle.state])}</Typography>
        </Stack>
      </Stack>
      <Typography variant="caption" color="text.secondary" component="div" noWrap>
        {[vehicle.shipmentNumber, vehicle.carrierName, vehicle.driverName].filter(Boolean).join(" · ")}
      </Typography>
      <Typography variant="caption" component="div" noWrap>
        {next ? `${next.sequence}. ${next.name ?? "-"}${next.etaAt ? ` · ETA ${fmtTime(next.etaAt)}` : ""}` : t("Sin paradas pendientes")}
        {" · "}{vehicle.stopsDone}/{vehicle.stopsTotal}
      </Typography>
      <Stack direction="row" spacing={0.75} sx={{ alignItems: "center" }}>
        <Typography variant="caption" color="text.secondary" component="div">
          {vehicle.position
            ? t("hace {{age}}", { age: formatAge(secondsSince(vehicle.position.recordedAt, now)) })
            : t("Sin posición todavía")}
        </Typography>
        {stopped && <Chip size="small" color="warning" variant="outlined" label={stopped} sx={{ height: 20 }} />}
      </Stack>
    </ButtonBase>
  );
});
