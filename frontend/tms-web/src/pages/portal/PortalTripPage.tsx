import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useNavigate, useParams, useSearchParams } from "react-router-dom";
import {
  Alert, Badge, Box, Button, ButtonBase, CircularProgress, Fab, IconButton, LinearProgress, Paper, Skeleton, Tab, Tabs,
  Typography,
} from "@mui/material";
import {
  ArrowBackRounded, ChevronRightRounded, CloudUploadRounded, ContentCopyRounded, DirectionsRounded, ErrorOutlineRounded,
  LockRounded,
  PersonRounded, PhotoCameraRounded, PlaceRounded, RefreshRounded, ScheduleRounded, SkipNextRounded, TripOriginRounded,
  LocalShippingRounded, ReportProblemRounded, PhoneRounded, SpeakerNotesRounded,
} from "@mui/icons-material";
import type { PortalStopTransition } from "../../shared/api/portalApi";
import { fetchPortalTrip, portalTripPhase } from "../../shared/api/portalApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { DocumentStatusChip } from "../../shared/ui/DocumentStatusChip";
import { EmptyState, ErrorState, StatusChip } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess, notifyWithAction, promptDialog, toast } from "../../lib/ui";
import { authorizationLabel, logisticsDocumentLabel } from "../../shared/ui/logisticsDocumentLabel";
import { R } from "../../theme";
import { DocumentReportDrawer, type SaveOutcome } from "./DocumentReportDrawer";
import { PositionSharingCard } from "./PositionSharing";
import { OfflineBanner } from "./OfflineBanner";
import { RouteChangeBanner } from "./RouteChangeBanner";
import { usePortalOffline } from "./offline/offlineContext";
import {
  applyOutboxOverlay, nextPendingDocument, type ShownDocument, type ShownOrder, type ShownTripDetail,
} from "./offline/overlay";
import { PortalDeliveryDrawer } from "./PortalDeliveryDrawer";
import { PortalCollectionDrawer } from "./PortalCollectionDrawer";
import { PortalCollectionTasks } from "./PortalCollectionTasks";
import { PortalProblemDrawer } from "./PortalProblemDrawer";
import { StopExecution, TripIncidents } from "./PortalStopExecution";
import {
  ExecutionRejectedError, PORTAL_DELIVERY_REPORT, PORTAL_STOP_ACTIONS, PORTAL_STOP_EXECUTE, usePortalExecution,
  type ExecutionOutcome,
} from "./portalExecution";
import { usePortalQuery } from "./offline/usePortalQuery";
import { describeLoadError, portalTripKey } from "./portalReport";
import { PORTAL_BAR_HEIGHT, SAFE_AREA, directionsUrl, PORTAL_PAGE_GRID } from "./portalUi";
import { arrivalPosition } from "./arrivalPosition";
import { PortalTripChat, usePortalUnread } from "./PortalTripChat";
import { PortalLoadCheckCard, PortalLoadCheckDrawer, usePortalLoadCheck } from "./PortalLoadCheck";
import { StopLocationProposal, usePortalProposals } from "./PortalLocationProposal";
import { PortalFinderBar } from "./PortalFinderBar";
import { ScanCodeSheet } from "./ScanCodeSheet";
import { filterStops, findStopByCode } from "./stopFinder";
import { nextStep } from "./nextStep";
import { PortalTripStartCard, StartPendingChip, parseOdometer } from "./PortalTripStart";
import { PortalRouteTab } from "./PortalRouteTab";
import { StopWhatsAppButton } from "./StopWhatsAppButton";

type ShownStop = ShownTripDetail["stops"][number];

/**
 * Un viaje del transportista: las paradas en orden, como una línea de tiempo, y en cada una los
 * documentos que hay que entregar. Tocar un documento abre la hoja para reportarlo; el botón
 * flotante abre directamente el siguiente pendiente.
 *
 * Lo que espera en la cola del teléfono se enseña ya aplicado y marcado «Pendiente de
 * sincronizar» (ADR-019 §1). Sin señal, se enseña la última copia leída, con su hora.
 *
 * El servidor agrupa los documentos por parada; los de un pedido que no casó con ninguna llegan
 * en un último grupo sin parada, y se enseñan aparte en lugar de esconderse.
 *
 * Desde V70, mientras el viaje está en ruta, cada parada se trabaja desde aquí: «Llegué»,
 * «Empecé la descarga», «Terminé la parada» o «No se pudo atender»; el resultado de cada pedido
 * con sus fotos y firma; y las incidencias. Con los mismos servicios que la oficina, y con la
 * misma cola sin señal que los documentos.
 */
export function PortalTripPage() {
  const { tripId = "" } = useParams();
  const navigate = useNavigate();
  const { selected, hasPermission } = useCompany();
  const { entries } = usePortalOffline();
  const companyId = selected?.id ?? "";
  const [openDocumentId, setOpenDocumentId] = useState<string | null>(null);
  // El buscador de paradas: llega relleno (`?q=`) cuando se escaneó desde «Mis viajes».
  const [searchParams] = useSearchParams();
  const [query, setQuery] = useState(() => searchParams.get("q") ?? "");
  const [scanOpen, setScanOpen] = useState(false);
  const [focusStopId, setFocusStopId] = useState<string | null>(null);

  /** Lleva la parada a la vista y la resalta un momento; si el buscador la ocultaba, se limpia. */
  const goToStop = useCallback((stopId: string) => {
    setQuery("");
    setFocusStopId(stopId);
    window.setTimeout(() => document.getElementById(`stop-${stopId}`)?.scrollIntoView({ behavior: "smooth", block: "start" }), 60);
    window.setTimeout(() => setFocusStopId((current) => (current === stopId ? null : current)), 2600);
  }, []);
  const [deliveryFor, setDeliveryFor] = useState<{ stopId: string; stopLabel: string; order: ShownOrder } | null>(null);
  // V93: «Registrar cobro» de un pedido ya entregado.
  const [collectFor, setCollectFor] = useState<{ stopId: string; stopLabel: string; order: ShownOrder } | null>(null);
  const [problem, setProblem] = useState<{ mode: "incident" | "fail"; stop: { id: string; label: string } | null } | null>(null);
  const [busy, setBusy] = useState(false);
  // V82: la ruta o el chat con la oficina; y la hoja de la confirmación de carga.
  const [tab, setTab] = useState<"route" | "map" | "chat">("route");
  const [loadCheckOpen, setLoadCheckOpen] = useState(false);
  const unreadMessages = usePortalUnread(companyId, tripId);
  const loadCheck = usePortalLoadCheck(companyId, tripId);
  const proposalsQuery = usePortalProposals(companyId, tripId);

  const tripQuery = usePortalQuery({
    queryKey: portalTripKey(companyId, tripId),
    companyId,
    snapshotKey: `trip:${tripId}`,
    fetcher: (signal) => fetchPortalTrip(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
  });

  const served = tripQuery.data;
  const detail = useMemo(
    () => (served ? applyOutboxOverlay(served.data, entries.filter((entry) => entry.companyId === companyId)) : null),
    [served, entries, companyId],
  );
  const documents = useMemo(() => detail?.stops.flatMap((stop) => stop.documents) ?? [], [detail]);
  const openDocument = openDocumentId === null ? null : documents.find((doc) => doc.documentId === openDocumentId) ?? null;
  const nextPending = detail ? nextPendingDocument(detail) : null;
  const shownStops = useMemo(() => (detail ? filterStops(detail.stops, query) : []), [detail, query]);

  /** Un código leído o escrito: se queda solo su parada a la vista, y se dice qué se encontró. */
  const onScanned = useCallback((code: string) => {
    setScanOpen(false);
    if (!detail) return;
    const hit = findStopByCode(detail.stops, code);
    if (!hit) {
      setQuery(code);
      notifyError(t("Este viaje no lleva ese código"), code);
      return;
    }
    setQuery(hit.query);
    notifySuccess(
      hit.match.kind === "order" ? t("Pedido {{code}}", { code: hit.match.code }) : t("Guía {{code}}", { code: hit.match.code }),
      stopLabelOf(hit.stop),
    );
    window.setTimeout(() => document.getElementById("portal-stops")?.scrollIntoView({ behavior: "smooth", block: "start" }), 50);
  }, [detail]);

  function saved(outcome: SaveOutcome, document: { documentId: string }) {
    const next = detail ? nextPendingDocument(detail, document.documentId) : null;
    const message = outcome === "queued"
      ? t("Guardado sin conexión. Se enviará al recuperar señal.")
      : t("Reporte enviado");
    const severity = outcome === "queued" ? "info" : "success";
    if (next) {
      notifyWithAction(message, { label: t("Siguiente documento"), onClick: () => setOpenDocumentId(next.documentId) }, severity);
    } else {
      toast(message, severity, outcome === "sent" ? t("No quedan documentos pendientes en este viaje.") : undefined);
    }
  }

  const trip = detail?.trip;
  const onTheRoad = trip?.status === "IN_TRANSIT";
  // ADR-044: un viaje «Próximo» (confirmado, aún sin salir) se lee entero; se puede revisar la carga,
  // escribir a la oficina e iniciarlo, pero las paradas esperan a que esté en ruta.
  const upcoming = trip ? portalTripPhase(trip) === "UPCOMING" : false;
  const canExecute = onTheRoad && hasPermission(PORTAL_STOP_EXECUTE);
  const canCheckLoad = (onTheRoad || upcoming) && hasPermission(PORTAL_STOP_EXECUTE);
  const canReport = onTheRoad && hasPermission(PORTAL_DELIVERY_REPORT);
  // «Siguiente parada»: la primera sin terminar (o el siguiente documento si ya no quedan paradas).
  const next = detail ? nextStep(detail.stops, { onTheRoad, canReport, nextDocument: nextPending }) : null;
  const run = usePortalExecution(companyId, tripId, trip?.shipmentNumber ?? null);

  function executed(outcome: ExecutionOutcome, message: string) {
    toast(outcome === "queued" ? t("Guardado sin conexión. Se enviará al recuperar señal.") : message,
      outcome === "queued" ? "info" : "success");
  }

  async function transition(stop: ShownTripDetail["stops"][number], move: PortalStopTransition) {
    if (!stop.stopId) return;
    // V82: con la confirmación de carga obligatoria, ninguna parada empieza antes (el servidor
    // también lo rechaza); se abre la hoja para hacerla.
    if (loadCheck.blocksStops) {
      toast(t("Primero confirma la carga del viaje."), "warning");
      setLoadCheckOpen(true);
      return;
    }
    const label = stopLabelOf(stop);
    if (move === "fail") { setProblem({ mode: "fail", stop: { id: stop.stopId, label } }); return; }
    if (move === "complete" && stop.orders.some((order) => !order.delivery)) {
      const confirmed = await confirmDialog({
        title: t("¿Terminar la parada?"),
        text: t("Hay pedidos de esta parada sin resultado de entrega. Podrás registrarlo después mientras el viaje siga en ruta."),
        confirmLabel: t("Terminar igual"),
        cancelLabel: t("Volver"),
      });
      if (!confirmed) return;
    }
    const action = PORTAL_STOP_ACTIONS.find((candidate) => candidate.transition === move);
    const at = new Date().toISOString();
    setBusy(true);
    try {
      // V75: con «Llegué» va la ubicación del teléfono, si el navegador la da. Sin permiso o sin
      // señal la llegada se guarda igual; la hora es la del toque, no la de la respuesta del GPS.
      const position = move === "arrive" ? await arrivalPosition() : null;
      const outcome = await run({ type: "STOP", stopId: stop.stopId, transition: move, occurredAt: at,
        ...(position ? { latitude: position.latitude, longitude: position.longitude } : {}) },
        `${t(action?.label ?? move)} · ${label}`, crypto.randomUUID(), at);
      executed(outcome, t("Parada actualizada"));
    } catch (error) {
      notifyError(error instanceof ExecutionRejectedError ? error.message : t("No se pudo guardar."));
    } finally {
      setBusy(false);
    }
  }

  /**
   * «Iniciar viaje» (ADR-044): la confirmación lleva el kilometraje opcional. La hora es la del toque;
   * la posición, la del teléfono si la da. Va por la misma cola que las paradas, delante de ellas.
   */
  async function startTrip() {
    if (!trip) return;
    const answer = await promptDialog({
      title: t("¿Iniciar el viaje {{n}}?", { n: trip.shipmentNumber }),
      text: t("La oficina verá el viaje en ruta y se avisará a los clientes. Si quieres, anota el kilometraje del camión."),
      inputLabel: t("Kilometraje al salir (opcional)"),
      inputPlaceholder: t("Ej.: 125430"),
      maxLength: 12,
      confirmLabel: t("Iniciar viaje"),
      cancelLabel: t("Volver"),
    });
    if (answer === null) return;
    const odometerKm = parseOdometer(answer);
    if (odometerKm === undefined) {
      notifyError(t("El kilometraje no es válido"), t("Escribe solo números, sin letras ni negativos."));
      return;
    }
    const at = new Date().toISOString();
    setBusy(true);
    try {
      const position = await arrivalPosition();
      const outcome = await run({ type: "START", startedAt: at,
        ...(position ? { latitude: position.latitude, longitude: position.longitude } : {}),
        ...(odometerKm !== null ? { odometerKm } : {}) },
        t("Inicio del viaje"), crypto.randomUUID(), at);
      executed(outcome, t("Viaje iniciado"));
    } catch (error) {
      notifyError(error instanceof ExecutionRejectedError ? error.message : t("No se pudo guardar."));
    } finally {
      setBusy(false);
    }
  }

  const reported = trip ? trip.documentCount - trip.pendingCount : 0;
  const progress = trip && trip.documentCount > 0 ? Math.round((reported / trip.documentCount) * 100) : 0;

  return (
    <Box sx={PORTAL_PAGE_GRID}>
      {/* Cabecera fija bajo la barra: de qué viaje se trata y cuánto falta, siempre a la vista. */}
      <Box sx={{
        position: "sticky", top: `calc(${SAFE_AREA.top} + ${PORTAL_BAR_HEIGHT}px)`, zIndex: 2,
        mx: -2, mt: -2, px: 2, pt: 1, pb: 1.25, bgcolor: "background.default",
        borderBottom: "1px solid", borderColor: "divider",
      }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
          <IconButton onClick={() => navigate("/portal")} aria-label={t("Volver")} edge="start" sx={{ width: 48, height: 48 }}>
            <ArrowBackRounded />
          </IconButton>
          <Box sx={{ flex: 1, minWidth: 0 }}>
            <Typography component="h1" noWrap sx={{ fontWeight: 800, fontSize: 20, lineHeight: 1.2 }}>
              {trip?.shipmentNumber ?? t("Viaje")}
            </Typography>
            {trip && (
              <Typography color="text.secondary" sx={{ fontSize: 14, fontWeight: 600, fontVariantNumeric: "tabular-nums" }}>
                {t("{{done}} de {{total}} documentos reportados", { done: reported, total: trip.documentCount })}
                {trip.pendingCount > 0 && ` · ${t("{{n}} pendientes", { n: trip.pendingCount })}`}
              </Typography>
            )}
          </Box>
          <IconButton onClick={() => void tripQuery.refetch()} aria-label={t("Recargar")} disabled={tripQuery.isFetching} sx={{ width: 48, height: 48 }}>
            {tripQuery.isFetching && !tripQuery.isPending ? <CircularProgress size={22} /> : <RefreshRounded />}
          </IconButton>
        </Box>
        {trip && (
          <LinearProgress
            variant="determinate" value={progress} color={progress === 100 ? "success" : "primary"}
            aria-label={t("Documentos reportados")}
            sx={{ height: 8, borderRadius: 8, mt: 1 }}
          />
        )}
        {/* El buscador va en la cabecera fija: a mitad de la ruta sigue a mano, sin volver arriba. */}
        {tab === "route" && detail && detail.stops.length > 0 && (
          <Box sx={{ mt: 1.25 }}>
            <PortalFinderBar value={query} onChange={setQuery} onScan={() => setScanOpen(true)} />
          </Box>
        )}
      </Box>

      {tripQuery.isPending ? (
        <Box role="status" aria-label={t("Cargando viaje...")} sx={{ display: "grid", gap: 1.5 }}>
          <Skeleton variant="rounded" height={88} sx={{ borderRadius: `${R.lg}px` }} />
          {[0, 1, 2].map((i) => <Skeleton key={i} variant="rounded" height={96} sx={{ borderRadius: `${R.md}px` }} />)}
        </Box>
      ) : tripQuery.isError || !detail || !trip ? (
        <ErrorState message={describeLoadError(tripQuery.error)} onRetry={() => void tripQuery.refetch()} />
      ) : (
        <>
          <OfflineBanner savedAt={served?.savedAt ?? null} />
          <RouteChangeBanner tripId={trip.tripId} change={detail.routeChange} onOpenChat={() => setTab("chat")} />
          {canExecute && (
            <PositionSharingCard onTheRoad={onTheRoad} gpsReporting={trip.locationFeed?.gpsReporting}
              trip={{ tripId: trip.tripId, companyId, shipmentNumber: trip.shipmentNumber }} />
          )}

          <Paper variant="outlined" sx={{ p: 1.5, borderRadius: `${R.lg}px`, display: "grid", gap: 0.5 }}>
            <InfoLine icon={<ScheduleRounded />}>
              {trip.dispatchedAt
                ? t("Despachado {{when}}", { when: fmtDateTime(trip.dispatchedAt) })
                : upcoming
                  ? (trip.plannedDepartureAt
                    ? t("Salida planificada {{when}}", { when: fmtDateTime(trip.plannedDepartureAt) })
                    : t("Aún no despacha"))
                  : t("Despacho sin hora")}
            </InfoLine>
            {detail.startPendingSync && <Box><StartPendingChip /></Box>}
            <InfoLine icon={<LocalShippingRounded />}>{trip.vehicleLicensePlate ?? t("Sin placa")}</InfoLine>
            <InfoLine icon={<PersonRounded />}>{trip.driverName ?? t("Sin conductor")}</InfoLine>
            {trip.originName && <InfoLine icon={<TripOriginRounded />}>{trip.originName}</InfoLine>}
          </Paper>

          <Tabs
            value={tab} onChange={(_, value: "route" | "map" | "chat") => setTab(value)} variant="fullWidth"
            aria-label={t("Secciones del viaje")}
            sx={{ minHeight: 48, borderBottom: "1px solid", borderColor: "divider" }}
          >
            <Tab value="route" label={t("Ruta")} sx={{ minHeight: 48, fontWeight: 800, fontSize: 16, textTransform: "none" }} />
            {/* ADR-045: el mapa del viaje y el orden de las paradas pendientes. */}
            <Tab value="map" label={t("Mapa y orden")} sx={{ minHeight: 48, fontWeight: 800, fontSize: 16, textTransform: "none" }} />
            <Tab
              value="chat"
              label={(
                <Badge color="error" badgeContent={unreadMessages} invisible={unreadMessages === 0}>
                  <span style={{ paddingRight: unreadMessages > 0 ? 12 : 0 }}>{t("Chat con oficina")}</span>
                </Badge>
              )}
              sx={{ minHeight: 48, fontWeight: 800, fontSize: 16, textTransform: "none" }}
            />
          </Tabs>

          {tab === "chat" ? (
            <PortalTripChat companyId={companyId} tripId={tripId} shipmentNumber={trip.shipmentNumber}
              canWrite={hasPermission(PORTAL_STOP_EXECUTE)} />
          ) : tab === "map" ? (
            <PortalRouteTab companyId={companyId} tripId={tripId} canReorder={hasPermission(PORTAL_STOP_EXECUTE)} />
          ) : (
          <>
          {(onTheRoad || upcoming) && (
            <PortalLoadCheckCard state={loadCheck} canExecute={canCheckLoad} onOpen={() => setLoadCheckOpen(true)} />
          )}

          {upcoming && (
            <PortalTripStartCard
              start={detail.start} plannedDepartureAt={trip.plannedDepartureAt}
              loadCheckDone={loadCheck.done} permitted={hasPermission(PORTAL_STOP_EXECUTE)} busy={busy}
              onStart={() => void startTrip()}
            />
          )}

          {!detail.evidenceEnabled && (
            <Alert severity="warning" sx={{ fontSize: 15 }}>
              {t("Este sistema no tiene dónde guardar fotos: por ahora solo se pueden reportar rechazos y no entregas.")}
            </Alert>
          )}

          {canExecute && (
            <Button
              variant="outlined" color="warning" startIcon={<ReportProblemRounded />}
              onClick={() => setProblem({ mode: "incident", stop: null })}
              sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", justifySelf: "start" }}
            >
              {t("Reportar incidencia del viaje")}
            </Button>
          )}
          <TripIncidents incidents={detail.incidents} />

          {query.trim() !== "" && detail.stops.length > 0 && (
            <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
              <Typography sx={{ fontSize: 15, fontWeight: 700, flex: 1 }} role="status">
                {t("{{shown}} de {{total}} paradas coinciden con «{{query}}»", {
                  shown: shownStops.length, total: detail.stops.length, query: query.trim(),
                })}
              </Typography>
              <Button onClick={() => setQuery("")} sx={{ minHeight: 44, fontWeight: 800, textTransform: "none" }}>
                {t("Ver todas")}
              </Button>
            </Box>
          )}

          {detail.stops.length === 0 ? (
            <EmptyState title={t("Sin documentos")} message={t("Este viaje no lleva documentos que reportar.")} />
          ) : shownStops.length === 0 ? (
            <EmptyState
              title={t("Ninguna parada coincide")}
              message={t("Prueba con otra parte del nombre del cliente, el número de pedido o el de la guía.")}
            />
          ) : (
            <Box component="ol" id="portal-stops" aria-label={t("Paradas")} sx={{ listStyle: "none", m: 0, p: 0, scrollMarginTop: 240 }}>
              {shownStops.map((stop, index) => (
                <StopStep
                  key={stop.stopId ?? `unassigned-${index}`}
                  stop={stop}
                  focused={stop.stopId !== null && stop.stopId === focusStopId}
                  last={index === shownStops.length - 1}
                  onOpen={(doc) => setOpenDocumentId(doc.documentId)}
                  execution={stop.stopId === null ? null : (
                    <>
                      <StopExecution
                        stop={stop} canExecute={canExecute} canReport={canReport} busy={busy}
                        onTransition={(move) => void transition(stop, move)}
                        onDelivery={(order) => stop.stopId && setDeliveryFor({ stopId: stop.stopId, stopLabel: stopLabelOf(stop), order })}
                        onCollect={(order) => stop.stopId && setCollectFor({ stopId: stop.stopId, stopLabel: stopLabelOf(stop), order })}
                        onIncident={() => stop.stopId && setProblem({ mode: "incident", stop: { id: stop.stopId, label: stopLabelOf(stop) } })}
                      />
                      {/* V98: deudas que se cobran en esta parada sin entrega. */}
                      <PortalCollectionTasks
                        companyId={companyId} tripId={tripId} shipmentNumber={trip.shipmentNumber}
                        stop={stop} stopLabel={stopLabelOf(stop)} canCollect={canReport}
                        evidenceEnabled={detail.evidenceEnabled}
                        onSaved={(outcome) => executed(outcome, t("Cobro registrado"))}
                      />
                      <StopLocationProposal
                        companyId={companyId} tripId={tripId} shipmentNumber={trip.shipmentNumber}
                        stopId={stop.stopId} stopLabel={stopLabelOf(stop)}
                        proposals={proposalsQuery.data?.data ?? []} canPropose={canExecute}
                      />
                    </>
                  )}
                />
              ))}
            </Box>
          )}
          </>
          )}
        </>
      )}

      {tab === "route" && next && !openDocument && !deliveryFor && !collectFor && !problem && !loadCheckOpen && (
        <Fab
          variant="extended" color="primary"
          onClick={() => {
            if (next.kind === "document") { setOpenDocumentId(next.document.documentId); return; }
            if (!next.stop.stopId) return;
            goToStop(next.stop.stopId);
            if (next.kind === "delivery") {
              setDeliveryFor({ stopId: next.stop.stopId, stopLabel: stopLabelOf(next.stop), order: next.order });
            }
          }}
          aria-label={next.kind === "document"
            ? t("Siguiente pendiente: {{doc}}", { doc: `${logisticsDocumentLabel(next.document.documentType, next.document.fiscal, true)} ${next.document.documentNumber}` })
            : next.kind === "delivery"
              ? t("Registrar la entrega de {{order}} en {{stop}}", { order: next.order.orderNumber, stop: stopLabelOf(next.stop) })
              : t("Ir a {{stop}}", { stop: stopLabelOf(next.stop) })}
          sx={{
            position: "fixed", zIndex: 3, right: `calc(${SAFE_AREA.right} + 16px)`, bottom: `calc(${SAFE_AREA.bottom} + 20px)`,
            height: 56, px: 2.5, fontSize: 17, fontWeight: 800, textTransform: "none", gap: 1,
          }}
        >
          <SkipNextRounded />
          {next.kind === "document" ? t("Siguiente documento") : t("Siguiente parada")}
        </Fab>
      )}

      {openDocument && detail && (
        <DocumentReportDrawer
          key={openDocument.documentId}
          companyId={companyId}
          tripId={tripId}
          shipmentNumber={detail.trip.shipmentNumber}
          document={openDocument}
          evidenceEnabled={detail.evidenceEnabled}
          onClose={() => setOpenDocumentId(null)}
          onSaved={saved}
        />
      )}

      {scanOpen && <ScanCodeSheet onClose={() => setScanOpen(false)} onCode={onScanned} />}

      {deliveryFor && detail && (
        <PortalDeliveryDrawer
          key={`${deliveryFor.stopId}|${deliveryFor.order.orderId}`}
          companyId={companyId}
          tripId={tripId}
          shipmentNumber={detail.trip.shipmentNumber}
          stopId={deliveryFor.stopId}
          stopLabel={deliveryFor.stopLabel}
          order={deliveryFor.order}
          evidenceEnabled={detail.evidenceEnabled}
          onClose={() => setDeliveryFor(null)}
          onSaved={(outcome) => executed(outcome, t("Entrega registrada"))}
        />
      )}

      {collectFor && collectFor.order.cashOnDelivery && detail && (
        <PortalCollectionDrawer
          key={`${collectFor.stopId}|${collectFor.order.orderId}|cod`}
          companyId={companyId}
          tripId={tripId}
          shipmentNumber={detail.trip.shipmentNumber}
          stopId={collectFor.stopId}
          stopLabel={collectFor.stopLabel}
          order={{ ...collectFor.order, cashOnDelivery: collectFor.order.cashOnDelivery }}
          evidenceEnabled={detail.evidenceEnabled}
          onClose={() => setCollectFor(null)}
          onSaved={(outcome) => executed(outcome, t("Cobro registrado"))}
        />
      )}

      {loadCheckOpen && detail && (
        <PortalLoadCheckDrawer
          companyId={companyId}
          tripId={tripId}
          shipmentNumber={detail.trip.shipmentNumber}
          stops={detail.stops}
          photosEnabled={detail.evidenceEnabled && (loadCheck.view?.photosEnabled ?? true)}
          onClose={() => setLoadCheckOpen(false)}
          onSaved={(outcome) => executed(outcome, t("Carga confirmada"))}
        />
      )}

      {problem && detail && (
        <PortalProblemDrawer
          companyId={companyId}
          tripId={tripId}
          shipmentNumber={detail.trip.shipmentNumber}
          mode={problem.mode}
          stop={problem.stop}
          onClose={() => setProblem(null)}
          evidenceEnabled={detail.evidenceEnabled}
          onSaved={(outcome) => executed(outcome, problem.mode === "fail" ? t("Parada actualizada") : t("Incidencia reportada"))}
        />
      )}
    </Box>
  );
}

/** «Parada 2 · Bodega San Martín»: como se nombra una parada fuera de su tarjeta. */
function stopLabelOf(stop: ShownStop): string {
  const number = stop.sequence !== null ? t("Parada {{n}}", { n: stop.sequence }) : t("Parada");
  return stop.destinationName ? `${number} · ${stop.destinationName}` : number;
}

function InfoLine({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <Typography sx={{ display: "flex", alignItems: "center", gap: 1, fontSize: 15, "& svg": { fontSize: 19, color: "text.secondary" } }}>
      {icon}
      {children}
    </Typography>
  );
}

function StopStep({ stop, last, onOpen, execution, focused = false }: {
  stop: ShownStop; last: boolean; onOpen: (doc: ShownDocument) => void; execution: ReactNode; focused?: boolean;
}) {
  const unassigned = stop.stopId === null;
  const title = unassigned
    ? t("Documentos sin parada")
    : stop.destinationName ?? (stop.sequence !== null ? t("Parada {{n}}", { n: stop.sequence }) : t("Parada"));
  const done = stop.documents.filter((doc) => doc.status !== "PENDING").length;
  // Atendida (V70), o con todos sus documentos reportados: el riel se pinta en verde.
  const complete = stop.executionStatus === "COMPLETED"
    || (stop.documents.length > 0 && done === stop.documents.length);
  const navigation = unassigned ? null : directionsUrl(stop);

  return (
    <Box component="li" aria-label={title} id={stop.stopId ? `stop-${stop.stopId}` : undefined}
      aria-current={focused ? "step" : undefined}
      sx={{
        display: "grid", gridTemplateColumns: "40px minmax(0, 1fr)", columnGap: 1.25, scrollMarginTop: 250,
        borderRadius: 3, transition: "background-color .4s ease, box-shadow .4s ease",
        ...(focused && { bgcolor: "action.selected", boxShadow: (theme) => `0 0 0 3px ${theme.palette.primary.main}` }),
      }}>
      {/* El riel de la línea de tiempo: el número de la parada y el trazo hasta la siguiente. */}
      <Box aria-hidden sx={{ display: "flex", flexDirection: "column", alignItems: "center" }}>
        <Box sx={{
          width: 36, height: 36, borderRadius: "50%", flexShrink: 0, display: "grid", placeItems: "center",
          bgcolor: complete ? "success.main" : unassigned ? "action.disabledBackground" : "primary.main",
          color: complete ? "success.contrastText" : unassigned ? "text.primary" : "primary.contrastText",
          fontWeight: 800, fontSize: 16,
        }}>
          {stop.sequence ?? <PlaceRounded sx={{ fontSize: 20 }} />}
        </Box>
        {!last && <Box sx={{ flex: 1, width: 3, borderRadius: 2, bgcolor: complete ? "success.main" : "divider", my: 0.5 }} />}
      </Box>

      <Box sx={{ pb: last ? 0 : 3, display: "grid", gap: 1, minWidth: 0 }}>
        <Box sx={{ minHeight: 36, display: "grid", alignContent: "center" }}>
          {!unassigned && stop.sequence !== null && stop.destinationName && (
            <Typography color="text.secondary" sx={{ fontSize: 13, fontWeight: 700, textTransform: "uppercase", letterSpacing: ".06em" }}>
              {t("Parada {{n}}", { n: stop.sequence })}
            </Typography>
          )}
          <Typography component="h2" sx={{ fontWeight: 800, fontSize: 18, lineHeight: 1.25 }}>{title}</Typography>
          {unassigned ? (
            <Typography color="text.secondary" sx={{ fontSize: 14 }}>
              {t("Su pedido no coincide con ninguna parada del viaje.")}
            </Typography>
          ) : stop.address && (
            <Typography color="text.secondary" sx={{ fontSize: 15 }}>{stop.address}</Typography>
          )}
        </Box>

        {!unassigned && <DeliveryContact stop={stop} />}

        <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
          <Typography sx={{ fontSize: 14, fontWeight: 700, color: complete ? "success.main" : "text.secondary", fontVariantNumeric: "tabular-nums" }}>
            {t("{{done}} de {{total}} documentos reportados", { done, total: stop.documents.length })}
          </Typography>
          {navigation && (
            <Button
              component="a" href={navigation} target="_blank" rel="noopener noreferrer"
              variant="outlined" startIcon={<DirectionsRounded />}
              aria-label={t("Cómo llegar a {{place}}", { place: title })}
              sx={{ ml: "auto", minHeight: 44, fontWeight: 800, fontSize: 15, borderRadius: `${R.pill}px` }}
            >
              {t("Cómo llegar")}
            </Button>
          )}
        </Box>

        {execution}

        <Box sx={{ display: "grid", gap: 1 }}>
          {stop.documents.map((doc) => <DocumentRow key={doc.documentId} doc={doc} onOpen={() => onOpen(doc)} />)}
        </Box>
      </Box>
    </Box>
  );
}

/**
 * Quién recibe en el destino y qué debe saber el conductor al llegar (V75), tal como la oficina lo
 * dejó en la ubicación. El teléfono es un enlace: en el teléfono del conductor, un toque llama.
 */
function DeliveryContact({ stop }: { stop: ShownStop }) {
  const { contactName, contactPhone, deliveryInstructions } = stop;
  if (!contactName && !contactPhone && !deliveryInstructions) return null;
  return (
    <Box
      aria-label={t("Contacto de entrega")}
      sx={{ display: "grid", gap: 0.75, p: 1.25, borderRadius: `${R.md}px`, bgcolor: "action.hover" }}
    >
      {(contactName || contactPhone) && (
        <InfoLine icon={<PersonRounded />}>
          <span>{contactName ?? t("Contacto")}</span>
          {contactPhone && (
            <Button
              component="a" href={`tel:${contactPhone.replace(/[^0-9+]/g, "")}`} size="small"
              startIcon={<PhoneRounded />} aria-label={t("Llamar a {{phone}}", { phone: contactPhone })}
              sx={{ ml: "auto", minHeight: 40, fontWeight: 800, fontVariantNumeric: "tabular-nums" }}
            >
              {contactPhone}
            </Button>
          )}
          {contactPhone && (
            <StopWhatsAppButton phone={contactPhone} />
          )}
        </InfoLine>
      )}
      {deliveryInstructions && (
        <InfoLine icon={<SpeakerNotesRounded />}>
          <span style={{ whiteSpace: "pre-line" }}>{deliveryInstructions}</span>
        </InfoLine>
      )}
    </Box>
  );
}

function DocumentRow({ doc, onOpen }: { doc: ShownDocument; onOpen: () => void }) {
  const typeLabel = logisticsDocumentLabel(doc.documentType, doc.fiscal, true);
  const closed = !doc.editable;
  // ADR-028: la clave de acceso de una guía ecuatoriana, a mano para un control en carretera. Fuera
  // del ButtonBase: un botón de copiar dentro de otro botón no se puede pulsar solo.
  const authorization = doc.fiscal?.authorizationNumber ?? null;
  const authorizationName = authorizationLabel(doc.fiscal?.fiscalCountry);

  async function copyAuthorization(value: string) {
    try {
      await navigator.clipboard.writeText(value);
      notifySuccess(t("Copiado al portapapeles"));
    } catch {
      notifyError(t("No se pudo copiar"));
    }
  }
  return (
    <Paper variant="outlined" sx={{
      borderRadius: `${R.md}px`, overflow: "hidden",
      borderLeft: "5px solid", borderLeftColor: doc.status === "PENDING" ? "divider"
        : doc.status === "DELIVERED" ? "success.main" : doc.status === "REJECTED" ? "error.main" : "warning.main",
    }}>
      <ButtonBase
        onClick={onOpen}
        aria-label={`${typeLabel} ${doc.documentNumber}`}
        sx={{ width: "100%", minHeight: 72, textAlign: "left", display: "flex", alignItems: "center", gap: 1, px: 1.5, py: 1.25 }}
      >
        <Box sx={{ flex: 1, minWidth: 0, display: "grid", gap: 0.4 }}>
          <Box sx={{ display: "flex", alignItems: "baseline", gap: 1, flexWrap: "wrap" }}>
            <Typography sx={{ fontWeight: 800, fontSize: 16 }}>{typeLabel}</Typography>
            <Typography sx={{ fontWeight: 700, fontSize: 16, fontVariantNumeric: "tabular-nums" }}>{doc.documentNumber}</Typography>
          </Box>
          {doc.customerName && <Typography sx={{ fontSize: 15 }}>{doc.customerName}</Typography>}
          {doc.orderNumbers.length > 0 && (
            <Typography color="text.secondary" sx={{ fontSize: 14 }}>
              {t("Pedidos")}: {doc.orderNumbers.join(", ")}
            </Typography>
          )}
          <Box sx={{ display: "flex", gap: 0.75, alignItems: "center", flexWrap: "wrap", mt: 0.5 }}>
            <DocumentStatusChip status={doc.status} />
            {doc.pendingSync && <StatusChip tone="inProgress" icon={<CloudUploadRounded />} label={t("Pendiente de sincronizar")} />}
            {doc.syncFailed && <StatusChip tone="overdue" icon={<ErrorOutlineRounded />} label={t("No se pudo sincronizar")} />}
            {doc.reasonCode && (
              <Typography color="text.secondary" sx={{ fontSize: 14 }}>{enumLabel("documentDeliveryReason", doc.reasonCode)}</Typography>
            )}
            {doc.evidence.length > 0 && (
              <Typography color="text.secondary" sx={{ fontSize: 14, display: "flex", alignItems: "center", gap: 0.25 }}
                aria-label={t("{{n}} fotos o firmas", { n: doc.evidence.length })}>
                <PhotoCameraRounded sx={{ fontSize: 16 }} /> {doc.evidence.length}
              </Typography>
            )}
          </Box>
          {closed && (
            <Typography sx={{ fontSize: 14, fontWeight: 700, color: "text.secondary", display: "flex", alignItems: "center", gap: 0.5, mt: 0.25 }}>
              <LockRounded sx={{ fontSize: 17 }} /> {t("Cerrado por oficina")}
            </Typography>
          )}
        </Box>
        {closed ? <LockRounded color="disabled" /> : <ChevronRightRounded color="action" />}
      </ButtonBase>
      {authorization && (
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.5, px: 1.5, pb: 1, borderTop: "1px dashed", borderColor: "divider", pt: 0.75 }}>
          <Box sx={{ flex: 1, minWidth: 0 }}>
            <Typography color="text.secondary" sx={{ fontSize: 13, fontWeight: 700 }}>{authorizationName}</Typography>
            <Typography sx={{ fontFamily: "monospace", fontSize: 13, wordBreak: "break-all" }}>{authorization}</Typography>
          </Box>
          <IconButton
            aria-label={t("Copiar {{what}}", { what: authorizationName.toLowerCase() })}
            onClick={() => void copyAuthorization(authorization)}
            sx={{ width: 44, height: 44 }}
          >
            <ContentCopyRounded />
          </IconButton>
        </Box>
      )}
    </Paper>
  );
}
