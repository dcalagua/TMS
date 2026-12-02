import { useState, type ReactNode } from "react";
import { useQueries, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import {
  Badge, Box, Button, Card, CardActionArea, CircularProgress, IconButton, Skeleton, Tab, Tabs, ToggleButton, ToggleButtonGroup,
  Typography,
} from "@mui/material";
import {
  ArrowDownwardRounded, AssignmentTurnedInRounded, ChevronRightRounded, CloudUploadRounded, DescriptionRounded,
  LocalShippingRounded, PersonRounded, PlaceRounded, PointOfSaleRounded, RefreshRounded, ScheduleRounded, SearchOffRounded, TripOriginRounded,
} from "@mui/icons-material";
import {
  fetchPortalTrip, fetchPortalTrips, portalTripPhase, type PortalStop, type PortalTripPhase, type PortalTripSummary,
} from "../../shared/api/portalApi";
import { notifyError, notifySuccess } from "../../lib/ui";
import { PortalFinderBar } from "./PortalFinderBar";
import { ScanCodeSheet } from "./ScanCodeSheet";
import { filterStops, findStopByCode, scannedCandidates, sameCode, tripMatches } from "./stopFinder";
import { useCompany } from "../../shared/company/CompanyContext";
import { EmptyState, ErrorState, StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { R } from "../../theme";
import { OfflineBanner } from "./OfflineBanner";
import { ProgressRing } from "./ProgressRing";
import { ShareLocationBanner } from "./PositionSharing";
import { usePortalOffline } from "./offline/offlineContext";
import { hasQueuedStart, queuedByTrip } from "./offline/overlay";
import { usePrefetchUpcoming } from "./offline/prefetchUpcoming";
import { StartPendingChip } from "./PortalTripStart";
import { PORTAL_DELIVERY_REPORT } from "./portalExecution";
import { usePortalQuery } from "./offline/usePortalQuery";
import { describeLoadError, portalTripsKey } from "./portalReport";
import { PORTAL_BAR_HEIGHT, PORTAL_PAGE_GRID, SAFE_AREA } from "./portalUi";
import { usePullToRefresh } from "./usePullToRefresh";

const DAY_OPTIONS = [7, 14, 30] as const;

/** ADR-044: las tres secciones de «Mis viajes», en el orden de las pestañas. */
export const PORTAL_SECTIONS: { phase: PortalTripPhase; label: string }[] = [
  { phase: "UPCOMING", label: "Próximos" },
  { phase: "ON_ROAD", label: "En ruta" },
  { phase: "FINISHED", label: "Finalizados" },
];

/**
 * La pestaña que se abre sola: «En ruta» si hay algo en la carretera, si no «Próximos», si no
 * «Finalizados». Elegir una a mano la deja fija mientras la pantalla siga abierta.
 */
export function defaultSection(counts: Record<PortalTripPhase, number>): PortalTripPhase {
  if (counts.ON_ROAD > 0) return "ON_ROAD";
  if (counts.UPCOMING > 0) return "UPCOMING";
  if (counts.FINISHED > 0) return "FINISHED";
  return "ON_ROAD";
}
const DAYS_KEY = "tms.portal.days";
const PENDING_KEY = "tms.portal.pendingOnly";

function readNumber(key: string, fallback: number): number {
  try {
    const value = Number(window.localStorage.getItem(key));
    return (DAY_OPTIONS as readonly number[]).includes(value) ? value : fallback;
  } catch { return fallback; }
}

function readFlag(key: string): boolean {
  try { return window.localStorage.getItem(key) === "1"; } catch { return false; }
}

function store(key: string, value: string): void {
  try { window.localStorage.setItem(key, value); } catch { /* noop */ }
}

const SEGMENT_SX = {
  minHeight: 48, flex: 1, textTransform: "none", fontWeight: 800, fontSize: 16,
  "&.Mui-selected, &.Mui-selected:hover": { bgcolor: "primary.main", color: "primary.contrastText" },
} as const;

/**
 * Los viajes del transportista (ADR-018 §3; ADR-044: visibles desde que la oficina los confirma,
 * haya o no almacén que confirme el despacho), en tres pestañas: «Próximos» (aún no salen),
 * «En ruta» y «Finalizados». Un conductor (`CARRIER_DRIVER`) solo recibe los suyos: lo filtra el
 * servidor. Cada tarjeta dice cuántos de sus documentos están reportados y qué falta. «Pendientes» deja
 * los que tienen un documento por reportar o un pedido sin entrega registrada en ese viaje.
 *
 * Un transportista no ve borradores ni viajes cancelados, ni nada que no le asignaron: lo filtra
 * el servidor. Aquí se elige si mirar solo lo pendiente —lo que se mira al empezar el reparto— y
 * la ventana de días. Sin señal se enseña la última lista leída en este teléfono, con su hora
 * (ADR-019 §1). Tirar hacia abajo recarga.
 */
export function PortalTripsPage() {
  const navigate = useNavigate();
  const { selected, hasPermission } = useCompany();
  const { entries } = usePortalOffline();
  const companyId = selected?.id ?? "";
  const [days, setDays] = useState(() => readNumber(DAYS_KEY, 14));
  const [pendingOnly, setPendingOnly] = useState(() => readFlag(PENDING_KEY));

  const tripsQuery = usePortalQuery({
    queryKey: [...portalTripsKey(companyId), days, pendingOnly],
    companyId,
    snapshotKey: `trips:${days}:${pendingOnly}`,
    fetcher: (signal) => fetchPortalTrips(companyId, { days, pendingOnly }, signal),
    enabled: companyId !== "",
    keepPrevious: true,
  });
  const pull = usePullToRefresh(() => tripsQuery.refetch());

  const trips = tripsQuery.data?.data ?? [];
  const queued = queuedByTrip(entries, companyId);
  // Un «Iniciar viaje» en cola ya cuenta el viaje «En ruta» (ADR-044), como lo enseña su detalle.
  const phaseOf = (trip: PortalTripSummary): PortalTripPhase => {
    const phase = portalTripPhase(trip);
    return phase === "UPCOMING" && hasQueuedStart(entries, trip.tripId) ? "ON_ROAD" : phase;
  };
  const counts: Record<PortalTripPhase, number> = { UPCOMING: 0, ON_ROAD: 0, FINISHED: 0 };
  trips.forEach((trip) => { counts[phaseOf(trip)] += 1; });
  const [chosenSection, setChosenSection] = useState<PortalTripPhase | null>(null);
  const section = chosenSection ?? defaultSection(counts);
  const sectionTrips = trips.filter((trip) => phaseOf(trip) === section);
  // Sin señal, un viaje próximo se abre de la copia del teléfono: se guarda al leer la lista.
  usePrefetchUpcoming(companyId, trips, tripsQuery.data !== undefined && tripsQuery.data.savedAt === null);

  // El buscador: por cliente, pedido o guía en todos los viajes de la lista. Las paradas están en el
  // detalle de cada viaje, que se pide solo al buscar (los primeros FINDER_MAX viajes).
  const queryClient = useQueryClient();
  const [query, setQuery] = useState("");
  const [scanOpen, setScanOpen] = useState(false);
  const searching = query.trim() !== "";
  const finderTrips = trips.slice(0, FINDER_MAX);
  const detailOptions = (tripId: string) => ({
    queryKey: ["portal-finder", companyId, tripId],
    queryFn: ({ signal }: { signal?: AbortSignal }) => fetchPortalTrip(companyId, tripId, signal),
    staleTime: 60_000,
  });
  const details = useQueries({
    queries: finderTrips.map((trip) => ({ ...detailOptions(trip.tripId), enabled: searching && companyId !== "" })),
  });
  const lookingUp = searching && details.some((detail) => detail.isPending && detail.fetchStatus === "fetching");
  const results = searching
    ? finderTrips.flatMap((trip, index) => {
      const stops = (details[index]?.data?.stops ?? []).filter((stop) => stop.stopId !== null);
      const hits = filterStops(stops, query);
      const own = tripMatches(trip, query);
      return own || hits.length > 0 ? [{ trip, stops: hits.length === stops.length ? [] : hits }] : [];
    })
    : [];

  function openTrip(tripId: string, focus?: string) {
    navigate(focus ? `/portal/trips/${tripId}?q=${encodeURIComponent(focus)}` : `/portal/trips/${tripId}`);
  }

  /** Un código escaneado: directo a la parada del viaje que lo lleva. */
  async function onScanned(code: string) {
    setScanOpen(false);
    const candidates = scannedCandidates(code);
    const byShipment = trips.find((trip) => candidates.some((candidate) => sameCode(candidate, trip.shipmentNumber)));
    if (byShipment) { openTrip(byShipment.tripId); return; }
    for (const trip of finderTrips) {
      try {
        const detail = await queryClient.fetchQuery(detailOptions(trip.tripId));
        const hit = findStopByCode(detail.stops, code);
        if (hit) {
          notifySuccess(
            hit.match.kind === "order" ? t("Pedido {{code}}", { code: hit.match.code }) : t("Guía {{code}}", { code: hit.match.code }),
            `${trip.shipmentNumber} · ${hit.stop.destinationName ?? ""}`,
          );
          openTrip(trip.tripId, hit.query);
          return;
        }
      } catch { /* sin señal o sin acceso a ese viaje: se sigue con el siguiente */ }
    }
    setQuery(code);
    notifyError(t("Ninguno de tus viajes lleva ese código"), code);
  }

  return (
    <Box {...pull.handlers} sx={PORTAL_PAGE_GRID}>
      <Box aria-hidden={!pull.refreshing} sx={{
        height: pull.refreshing ? 48 : pull.pull, overflow: "hidden", display: "grid", placeItems: "center",
        transition: pull.pull === 0 ? "height .2s ease" : "none", mt: pull.pull || pull.refreshing ? 0 : -2,
      }}>
        {pull.refreshing
          ? <CircularProgress size={28} aria-label={t("Recargando")} />
          : <ArrowDownwardRounded color="primary" sx={{
              fontSize: 28, opacity: pull.progress, transform: `rotate(${pull.progress >= 1 ? 180 : 0}deg)`, transition: "transform .15s",
            }} />}
      </Box>

      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
        <Typography component="h1" sx={{ fontWeight: 800, fontSize: 24, flex: 1 }}>{t("Mis viajes")}</Typography>
        {/* V98: lo cobrado del día y lo que hay que rendir. */}
        {hasPermission(PORTAL_DELIVERY_REPORT) && (
          <Button
            variant="outlined" color="success" startIcon={<PointOfSaleRounded />} onClick={() => navigate("/portal/cash")}
            sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", whiteSpace: "nowrap" }}
          >
            {t("Mi caja")}
          </Button>
        )}
        <IconButton
          onClick={() => void tripsQuery.refetch()} aria-label={t("Recargar")} disabled={tripsQuery.isFetching}
          sx={{ width: 48, height: 48 }}
        >
          {tripsQuery.isFetching && !tripsQuery.isPending ? <CircularProgress size={22} /> : <RefreshRounded />}
        </IconButton>
      </Box>

      <OfflineBanner savedAt={tripsQuery.data?.savedAt ?? null} />

      {/* Anclado bajo la barra del portal: al bajar por la lista el buscador y «Escanear» siguen a mano. */}
      {trips.length > 0 && (
        <Box sx={{
          position: "sticky", top: `calc(${SAFE_AREA.top} + ${PORTAL_BAR_HEIGHT}px)`, zIndex: 2,
          mx: -2, px: 2, py: 1, bgcolor: "background.default", borderBottom: "1px solid", borderColor: "divider",
        }}>
          <PortalFinderBar value={query} onChange={setQuery} onScan={() => setScanOpen(true)} />
        </Box>
      )}
      {scanOpen && <ScanCodeSheet onClose={() => setScanOpen(false)} onCode={(code) => void onScanned(code)} />}

      <ToggleButtonGroup
        exclusive fullWidth value={pendingOnly ? "pending" : "all"}
        onChange={(_e, next: "pending" | "all" | null) => {
          if (next === null) return;
          setPendingOnly(next === "pending");
          store(PENDING_KEY, next === "pending" ? "1" : "0");
        }}
        aria-label={t("Qué viajes ver")}
        sx={{ bgcolor: "background.paper" }}
      >
        <ToggleButton value="pending" sx={SEGMENT_SX}>{t("Pendientes")}</ToggleButton>
        <ToggleButton value="all" sx={SEGMENT_SX}>{t("Todos")}</ToggleButton>
      </ToggleButtonGroup>

      <ToggleButtonGroup
        exclusive fullWidth size="small" value={days}
        onChange={(_e, next: number | null) => { if (next !== null) { setDays(next); store(DAYS_KEY, String(next)); } }}
        aria-label={t("Días")}
        sx={{ bgcolor: "background.paper" }}
      >
        {DAY_OPTIONS.map((option) => (
          <ToggleButton key={option} value={option} sx={{ ...SEGMENT_SX, minHeight: 44, fontSize: 15, fontWeight: 700 }}>
            {t("{{n}} días", { n: option })}
          </ToggleButton>
        ))}
      </ToggleButtonGroup>

      {tripsQuery.isPending ? (
        <Box role="status" aria-label={t("Cargando viajes...")} sx={{ display: "grid", gap: 1.5 }}>
          {[0, 1, 2].map((i) => <TripCardSkeleton key={i} />)}
        </Box>
      ) : tripsQuery.isError ? (
        <ErrorState message={describeLoadError(tripsQuery.error)} onRetry={() => void tripsQuery.refetch()} />
      ) : trips.length === 0 ? (
        <EmptyState
          icon={<LocalShippingRounded />}
          title={pendingOnly ? t("Nada pendiente") : t("Aún no tienes viajes")}
          message={pendingOnly
            ? t("No tienes documentos por reportar ni entregas por registrar en los viajes de estos días.")
            : t("Los viajes aparecen aquí cuando la oficina los confirma a tu transportista. Si esperas uno, tira hacia abajo para recargar o pregunta en la oficina.")}
        />
      ) : searching ? (
        <FinderResults results={results} lookingUp={lookingUp} query={query.trim()} queued={queued} onOpen={openTrip} />
      ) : (
        <>
        {trips.filter((trip) => trip.status === "IN_TRANSIT").map((trip) => (
          <ShareLocationBanner key={`share-${trip.tripId}`}
            trip={{ tripId: trip.tripId, companyId, shipmentNumber: trip.shipmentNumber }}
            gpsReporting={trip.locationFeed?.gpsReporting} />
        ))}
        <Tabs
          value={section} onChange={(_e, next: PortalTripPhase) => setChosenSection(next)} variant="fullWidth"
          aria-label={t("Secciones de mis viajes")}
          sx={{ minHeight: 48, borderBottom: "1px solid", borderColor: "divider" }}
        >
          {PORTAL_SECTIONS.map(({ phase, label }) => (
            <Tab key={phase} value={phase} sx={{ minHeight: 48, fontWeight: 800, fontSize: 15, textTransform: "none", px: 0.5 }}
              label={(
                <Badge color="primary" badgeContent={counts[phase]} invisible={counts[phase] === 0}>
                  <span style={{ paddingRight: counts[phase] > 0 ? 14 : 0 }}>{t(label)}</span>
                </Badge>
              )} />
          ))}
        </Tabs>
        {sectionTrips.length === 0 ? (
          <EmptyState
            icon={<LocalShippingRounded />}
            title={section === "UPCOMING" ? t("Sin viajes próximos") : section === "ON_ROAD" ? t("Ningún viaje en ruta") : t("Sin viajes finalizados")}
            message={section === "UPCOMING"
              ? t("Aquí aparecen los viajes que la oficina ya confirmó y aún no salen.")
              : section === "ON_ROAD"
                ? t("Cuando un viaje sale, pasa a esta pestaña.")
                : t("Los viajes cerrados de estos días aparecen aquí.")}
          />
        ) : (
        <Box component="ul" aria-label={t("Mis viajes")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1.5 }}>
          {sectionTrips.map((trip) => (
            <Box component="li" key={trip.tripId}>
              <PortalTripCard trip={trip} queued={queued.get(trip.tripId) ?? 0}
                startQueued={portalTripPhase(trip) === "UPCOMING" && hasQueuedStart(entries, trip.tripId)}
                onOpen={() => navigate(`/portal/trips/${trip.tripId}`)} />
            </Box>
          ))}
        </Box>
        )}
        </>
      )}
    </Box>
  );
}

const FINDER_MAX = 20;

/** Lo encontrado: el viaje y, debajo, las paradas que coinciden, cada una un atajo a su parada. */
function FinderResults({ results, lookingUp, query, queued, onOpen }: {
  results: { trip: PortalTripSummary; stops: PortalStop[] }[];
  lookingUp: boolean;
  query: string;
  queued: Map<string, number>;
  onOpen: (tripId: string, focus?: string) => void;
}) {
  if (results.length === 0) {
    return lookingUp ? (
      <Box role="status" sx={{ display: "flex", alignItems: "center", gap: 1.5, py: 2 }}>
        <CircularProgress size={22} />
        <Typography sx={{ fontSize: 15 }}>{t("Buscando en tus viajes...")}</Typography>
      </Box>
    ) : (
      <EmptyState
        icon={<SearchOffRounded />}
        title={t("Sin resultados para «{{query}}»", { query })}
        message={t("Busca por el nombre del cliente, el número de pedido, la guía, la placa o el número de envío.")}
      />
    );
  }
  return (
    <Box component="ul" aria-label={t("Resultados de la búsqueda")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1.5 }}>
      {results.map(({ trip, stops }) => (
        <Box component="li" key={trip.tripId} sx={{ display: "grid", gap: 0.75 }}>
          <PortalTripCard trip={trip} queued={queued.get(trip.tripId) ?? 0}
            onOpen={() => onOpen(trip.tripId, stops.length > 0 ? query : undefined)} />
          {stops.map((stop) => {
            const customers = [...new Set((stop.orders ?? []).map((order) => order.customerName).filter(Boolean))].join(", ");
            return (
              <Card key={stop.stopId} variant="outlined" sx={{ borderRadius: `${R.md}px`, ml: 2 }}>
                <CardActionArea onClick={() => onOpen(trip.tripId, query)} sx={{ p: 1.5, display: "flex", gap: 1.25, minHeight: 56 }}
                  aria-label={t("Ir a la parada {{n}} de {{trip}}", { n: stop.sequence ?? "", trip: trip.shipmentNumber })}>
                  <Box sx={{
                    width: 32, height: 32, borderRadius: "50%", bgcolor: "primary.main", color: "primary.contrastText",
                    display: "grid", placeItems: "center", fontWeight: 800, flexShrink: 0,
                  }}>
                    {stop.sequence ?? <PlaceRounded sx={{ fontSize: 18 }} />}
                  </Box>
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography sx={{ fontWeight: 800, fontSize: 16 }} noWrap>{stop.destinationName ?? t("Parada")}</Typography>
                    <Typography color="text.secondary" sx={{ fontSize: 14 }} noWrap>
                      {[customers, (stop.orders ?? []).map((order) => order.orderNumber).join(", ")].filter(Boolean).join(" · ")}
                    </Typography>
                  </Box>
                  <ChevronRightRounded color="action" />
                </CardActionArea>
              </Card>
            );
          })}
        </Box>
      ))}
      {lookingUp && (
        <Box role="status" sx={{ display: "flex", alignItems: "center", gap: 1, color: "text.secondary" }}>
          <CircularProgress size={18} />
          <Typography sx={{ fontSize: 14 }}>{t("Buscando en tus viajes...")}</Typography>
        </Box>
      )}
    </Box>
  );
}

function Line({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <Typography sx={{ display: "flex", alignItems: "center", gap: 1, fontSize: 15, minWidth: 0, "& svg": { fontSize: 19, color: "text.secondary", flexShrink: 0 } }}>
      {icon}
      <Box component="span" sx={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{children}</Box>
    </Typography>
  );
}

function PortalTripCard({ trip, queued, onOpen, startQueued = false }: {
  trip: PortalTripSummary; queued: number; onOpen: () => void; startQueued?: boolean;
}) {
  const reported = trip.documentCount - trip.pendingCount;
  const upcoming = portalTripPhase(trip) === "UPCOMING";
  return (
    <Card variant="outlined" sx={{ borderRadius: `${R.lg}px` }}>
      <CardActionArea onClick={onOpen} aria-label={t("Abrir viaje {{n}}", { n: trip.shipmentNumber })}
        sx={{ p: 2, display: "grid", gap: 1.5, minHeight: 64 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
          <Box sx={{ flex: 1, minWidth: 0 }}>
            <Typography sx={{ fontWeight: 800, fontSize: 20, lineHeight: 1.2, fontVariantNumeric: "tabular-nums" }}>{trip.shipmentNumber}</Typography>
            <Typography color="text.secondary" sx={{ fontSize: 14, display: "flex", alignItems: "center", gap: 0.5, mt: 0.25 }}>
              <ScheduleRounded sx={{ fontSize: 17 }} />
              {trip.dispatchedAt
                ? t("Despachado {{when}}", { when: fmtDateTime(trip.dispatchedAt) })
                : upcoming
                  ? (trip.plannedDepartureAt
                    ? t("Sale {{when}}", { when: fmtDateTime(trip.plannedDepartureAt) })
                    : t("Aún no despacha"))
                  : t("Despacho sin hora")}
            </Typography>
          </Box>
          {/* El anillo cuenta entregas registradas; los documentos van como texto, bajo la ubicación. */}
          {trip.orderCount !== undefined && (
            <ProgressRing
              done={trip.recordedOrderCount ?? 0} total={trip.orderCount}
              label={t("{{done}} de {{total}} entregas registradas", { done: trip.recordedOrderCount ?? 0, total: trip.orderCount })}
            />
          )}
          <ChevronRightRounded color="action" />
        </Box>

        <Box sx={{ display: "grid", gap: 0.5 }}>
          <Line icon={<LocalShippingRounded />}>{trip.vehicleLicensePlate ?? t("Sin placa")}</Line>
          <Line icon={<PersonRounded />}>{trip.driverName ?? t("Sin conductor")}</Line>
          {trip.originName && <Line icon={<TripOriginRounded />}>{trip.originName}</Line>}
          <Line icon={<DescriptionRounded />}>
            {trip.documentCount === 0
              ? t("Sin documentos")
              : t("{{done}} de {{total}} documentos reportados", { done: reported, total: trip.documentCount })}
          </Line>
        </Box>

        <Box sx={{ display: "flex", gap: 0.75, flexWrap: "wrap", alignItems: "center" }}>
          {trip.pendingCount > 0 && <StatusChip size="medium" tone="neutral" label={t("{{n}} pendientes", { n: trip.pendingCount })} />}
          {trip.rejectedCount > 0 && <StatusChip size="medium" tone="overdue" label={t("{{n}} rechazados", { n: trip.rejectedCount })} />}
          {trip.notDeliveredCount > 0 && <StatusChip size="medium" tone="inProgress" label={t("{{n}} no entregados", { n: trip.notDeliveredCount })} />}
          {startQueued && <StartPendingChip />}
          {queued > 0 && <StatusChip size="medium" tone="open" icon={<CloudUploadRounded />} label={t("{{n}} por sincronizar", { n: queued })} />}
          {trip.returnedCount > 0 && (
            <StatusChip size="medium" tone="done" icon={<AssignmentTurnedInRounded />}
              label={t("Cargo recibido: {{n}}", { n: trip.returnedCount })} />
          )}
          <Typography color="text.secondary" sx={{ fontSize: 14, ml: "auto" }}>
            {trip.stopCount === 1 ? t("1 parada") : t("{{n}} paradas", { n: trip.stopCount })}
          </Typography>
        </Box>
      </CardActionArea>
    </Card>
  );
}

function TripCardSkeleton() {
  return (
    <Card variant="outlined" sx={{ borderRadius: `${R.lg}px`, p: 2, display: "grid", gap: 1.5 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
        <Box sx={{ flex: 1 }}>
          <Skeleton variant="text" width="45%" sx={{ fontSize: 22 }} />
          <Skeleton variant="text" width="65%" />
        </Box>
        <Skeleton variant="circular" width={60} height={60} />
      </Box>
      <Skeleton variant="text" width="50%" />
      <Skeleton variant="text" width="40%" />
      <Box sx={{ display: "flex", gap: 1 }}>
        <Skeleton variant="rounded" width={96} height={32} sx={{ borderRadius: 16 }} />
        <Skeleton variant="rounded" width={110} height={32} sx={{ borderRadius: 16 }} />
      </Box>
    </Card>
  );
}
