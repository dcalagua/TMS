import { useState } from "react";
import { Link } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import {
  Alert, Box, Button, Chip, Divider, IconButton, LinearProgress, List, ListItemButton, ListItemText, Menu, Stack,
  Tooltip, Typography,
} from "@mui/material";
import {
  AltRouteRounded, ArrowBackRounded, FlagRounded, GpsFixedRounded, GpsOffRounded, OpenInNewRounded, PhoneIphoneRounded,
  ReportProblemRounded, SendToMobileRounded, ShareRounded,
} from "@mui/icons-material";
import { liveFleetKey, type LiveOrderRef, type LiveTripDetail, type LiveVehicle } from "../../shared/api/liveFleetApi";
import type { DelayRiskTrip } from "../../shared/api/delayRiskApi";
import { DelayRiskBadge } from "../../shared/ui/DelayRiskBadge";
import { provenanceText, riskSummary } from "../../shared/ui/delayRisk";
import { useCompany } from "../../shared/company/CompanyContext";
import { EnRouteOptimizationDrawer } from "../trips/dynamicPlanning/EnRouteOptimizationDrawer";
import { t, tp } from "../../lib/i18n";
import { fmtDateTime, fmtTime } from "../../lib/locale";
import { enumLabel } from "../../lib/enums";
import { ShareTrackingDrawer } from "../trips/ShareTrackingDrawer";
import {
  LIVE_STATE_COLOR, LIVE_STATE_LABEL, formatAge, isDeviceSource, secondsSince, sourceLabel, stoppedLabel, windowTime,
} from "./liveMap";
import { sendTripMessage } from "../../shared/api/driverAppApi";
import { confirmDialog, notifyError, toast } from "../../lib/ui";

/** El texto fijo que recibe el conductor en su chat (y como aviso en el teléfono, ADR-039). */
export const ASK_LOCATION_MESSAGE = "Por favor, comparte tu ubicación desde la app: el camión no está enviando posición.";

/**
 * El panel lateral de un vehículo del mapa en vivo (ADR-033): quién es, dónde está y desde cuándo,
 * su próxima parada con la hora estimada y de dónde sale esa hora, el avance de paradas y las
 * acciones que llevan a otro sitio (el viaje con su línea de tiempo, compartir el seguimiento con
 * el cliente - ADR-029). El mapa observa: lo único que cambia el viaje es «Reoptimizar en ruta»
 * (ADR-037), que abre una propuesta y la aplica una persona, nunca la posición.
 */
export function LiveVehiclePanel({ vehicle, detail, loading, companyId, now, onBack, risk }: {
  vehicle: LiveVehicle;
  detail: LiveTripDetail | undefined;
  loading: boolean;
  companyId: string;
  now: number;
  onBack: () => void;
  /** ADR-036: el riesgo de retraso predicho del viaje, si la persona puede leerlo. */
  risk?: DelayRiskTrip;
}) {
  const [shareAnchor, setShareAnchor] = useState<HTMLElement | null>(null);
  const [sharing, setSharing] = useState<LiveOrderRef | null>(null);
  const [reoptimizing, setReoptimizing] = useState(false);
  const { hasPermission } = useCompany();
  const queryClient = useQueryClient();
  const pendingStops = detail?.stops.filter((stop) => stop.executionStatus === "PENDING").length ?? 0;
  const canReoptimize = hasPermission("planning.trip:read") && pendingStops >= 2;
  const color = LIVE_STATE_COLOR[vehicle.state];
  const next = vehicle.nextStop;
  const orders = detail?.nextStopOrders ?? [];
  const source = vehicle.position ? sourceLabel(vehicle.position.source) : null;
  const fromPhone = vehicle.position ? isDeviceSource(vehicle.position.source) : false;
  const canMessage = hasPermission("planning.trip:execute");
  const silent = vehicle.signal !== "LIVE";
  const [asking, setAsking] = useState(false);

  async function askLocation() {
    const ok = await confirmDialog({
      title: t("¿Pedir la ubicación al conductor?"),
      text: t("Le llega este mensaje en el chat del viaje: «{{message}}»", { message: t(ASK_LOCATION_MESSAGE) }),
      confirmLabel: t("Enviar mensaje"),
    });
    if (!ok) return;
    setAsking(true);
    try {
      await sendTripMessage(companyId, vehicle.tripId,
        { body: t(ASK_LOCATION_MESSAGE), sentAt: new Date().toISOString(), photo: null }, crypto.randomUUID());
      toast(t("Mensaje enviado al conductor"));
    } catch {
      notifyError(t("No se pudo enviar el mensaje"), t("Revisa la conexión e inténtalo de nuevo."));
    } finally {
      setAsking(false);
    }
  }
  const progress = vehicle.stopsTotal > 0 ? (vehicle.stopsDone / vehicle.stopsTotal) * 100 : 0;

  const etaLine = (() => {
    if (!next) return t("Sin paradas pendientes");
    if (!next.etaAt) return t("Sin ETA");
    if (next.etaBasis === "AT_STOP") return `${t("En la parada desde")} ${fmtTime(next.etaAt)}`;
    return `${fmtTime(next.etaAt)} · ${next.etaBasis === "LIVE_POSITION" ? t("estimada desde la última posición") : t("según el plan")}`;
  })();

  function share(event: React.MouseEvent<HTMLElement>) {
    if (orders.length === 1) setSharing(orders[0]);
    else setShareAnchor(event.currentTarget);
  }

  return (
    <Box sx={{ display: "grid", gap: 1.5, alignContent: "start" }}>
      <Stack sx={{ alignItems: "center" }} direction="row" spacing={1}>
        <Tooltip title={t("Volver a la lista")}>
          <IconButton onClick={onBack} aria-label={t("Volver a la lista")} size="small"><ArrowBackRounded /></IconButton>
        </Tooltip>
        <Box sx={{ minWidth: 0, flex: 1 }}>
          <Typography variant="subtitle1" component="h2" noWrap sx={{ fontWeight: 800 }}>
            {vehicle.vehiclePlate ?? vehicle.shipmentNumber}
          </Typography>
          <Typography variant="caption" color="text.secondary" noWrap component="div">
            {[vehicle.shipmentNumber, vehicle.carrierName, vehicle.driverName].filter(Boolean).join(" · ")}
          </Typography>
        </Box>
        <Chip size="small" label={t(LIVE_STATE_LABEL[vehicle.state])}
          sx={{ bgcolor: color, color: "#fff", fontWeight: 800 }} />
      </Stack>
      {loading && <LinearProgress />}

      <Box>
        <Typography variant="overline" color="text.secondary">{t("Última posición")}</Typography>
        {vehicle.position ? (
          <Stack sx={{ alignItems: "center" }} direction="row" spacing={1}>
            <GpsFixedRounded fontSize="small" color={vehicle.signal === "LIVE" ? "success" : "disabled"} />
            <Typography variant="body2">
              {t("hace {{age}}", { age: formatAge(secondsSince(vehicle.position.recordedAt, now)) })}
              {" · "}{t(source!.text, { provider: source!.provider ?? "" })}
              {vehicle.position.speedKph != null && ` · ${Math.round(vehicle.position.speedKph)} km/h`}
            </Typography>
          </Stack>
        ) : (
          <Stack sx={{ alignItems: "center" }} direction="row" spacing={1}>
            <GpsOffRounded fontSize="small" color="disabled" />
            <Typography variant="body2" color="text.secondary">{t("Sin posición todavía")}</Typography>
          </Stack>
        )}
        <Stack direction="row" spacing={0.75} sx={{ mt: 0.75, flexWrap: "wrap", rowGap: 0.75 }}>
          {vehicle.position && (
            <Chip size="small" variant="outlined"
              icon={fromPhone ? <PhoneIphoneRounded /> : <GpsFixedRounded />}
              label={fromPhone ? t("Celular del conductor") : t("GPS del camión")} />
          )}
          {stoppedLabel(vehicle) && (
            <Chip size="small" color="warning" label={stoppedLabel(vehicle)}
              title={vehicle.stoppedSince ? t("Sin moverse desde las {{time}}", { time: fmtTime(vehicle.stoppedSince) }) : undefined} />
          )}
          {vehicle.vehicleHasGps !== undefined && (
            <Chip size="small" variant="outlined" color={vehicle.vehicleHasGps ? "default" : "warning"}
              label={vehicle.vehicleHasGps ? t("Camión con GPS propio") : t("Camión sin GPS: depende del celular")} />
          )}
        </Stack>
        {silent && canMessage && (
          <Button size="small" variant="outlined" startIcon={<SendToMobileRounded />} disabled={asking}
            onClick={() => void askLocation()} sx={{ mt: 1 }}>
            {t("Pedir ubicación al conductor")}
          </Button>
        )}
      </Box>

      <Divider />
      <Box>
        <Typography variant="overline" color="text.secondary">{t("Próxima parada")}</Typography>
        {next ? (
          <>
            <Typography variant="body1" sx={{ fontWeight: 700 }}>
              {next.sequence}. {next.name ?? "-"}
            </Typography>
            <Typography variant="body2">{t("Llegada estimada")}: {etaLine}</Typography>
            {next.windowEnd && (
              <Typography variant="caption" color="text.secondary" component="div">
                {t("Ventana {{from}}–{{to}}", { from: windowTime(next.windowStart) || "--:--", to: windowTime(next.windowEnd) })}
              </Typography>
            )}
            {next.minutesLate > 0 && (
              <Typography variant="body2" sx={{ color: LIVE_STATE_COLOR.LATE, fontWeight: 700 }}>
                {t("{{minutes}} min tarde", { minutes: next.minutesLate })}
              </Typography>
            )}
          </>
        ) : (
          <Typography variant="body2" color="text.secondary">{t("Sin paradas pendientes")}</Typography>
        )}
      </Box>

      {risk && risk.probability != null && risk.band && (
        <Box aria-label={t("Riesgo de retraso")} role="group">
          <Stack direction="row" spacing={1} sx={{ alignItems: "center", mb: 0.5 }}>
            <Typography variant="overline" color="text.secondary">{t("Riesgo de retraso")}</Typography>
            <DelayRiskBadge probability={risk.probability} band={risk.band} provenance={risk.provenance}
              sampleSize={risk.sampleSize} factors={risk.factors} expectedDelayMinutes={risk.expectedDelayMinutes} />
          </Stack>
          <Typography variant="body2" data-testid="delay-risk-summary">
            {riskSummary(risk.probability, risk.factors)}
          </Typography>
          {risk.worstStopSequence != null && (
            <Typography variant="caption" color="text.secondary" component="div">
              {t("Parada")} {risk.worstStopSequence}. {risk.worstStopName ?? "-"}
              {risk.expectedDelayMinutes != null && risk.expectedDelayMinutes > 0
                && ` · ${t("Retraso esperado: {{m}} min", { m: risk.expectedDelayMinutes })}`}
            </Typography>
          )}
          <Typography variant="caption" color="text.secondary" component="div">
            {provenanceText(risk.provenance, risk.sampleSize)}
          </Typography>
        </Box>
      )}

      <Box>
        <Typography variant="body2" sx={{ mb: 0.5 }}>
          {t("{{done}} de {{total}} paradas", { done: vehicle.stopsDone, total: vehicle.stopsTotal })}
        </Typography>
        <LinearProgress variant="determinate" value={progress} sx={{ height: 8, borderRadius: 4 }} />
      </Box>
      {vehicle.openIncidents > 0 && (
        <Alert severity="warning" icon={<ReportProblemRounded />}>
          {tp(vehicle.openIncidents, "{{count}} incidencia abierta", "{{count}} incidencias abiertas")}
        </Alert>
      )}

      <Stack sx={{ flexWrap: "wrap" }} direction="row" spacing={1} useFlexGap>
        <Button component={Link} to={`/trips/${vehicle.tripId}`} variant="contained" size="small" startIcon={<OpenInNewRounded />}>
          {t("Ver viaje y línea de tiempo")}
        </Button>
        <Button variant="outlined" size="small" startIcon={<ShareRounded />} disabled={orders.length === 0} onClick={share}>
          {t("Compartir seguimiento")}
        </Button>
        {canReoptimize && (
          <Button variant="outlined" size="small" startIcon={<AltRouteRounded />} onClick={() => setReoptimizing(true)}>
            {t("Reoptimizar en ruta")}
          </Button>
        )}
        <Menu anchorEl={shareAnchor} open={shareAnchor !== null} onClose={() => setShareAnchor(null)}>
          {orders.map((order) => (
            <ListItemButton key={order.orderId} onClick={() => { setShareAnchor(null); setSharing(order); }}>
              <ListItemText primary={order.orderNumber} secondary={order.customerName} />
            </ListItemButton>
          ))}
        </Menu>
      </Stack>

      {detail && detail.stops.length > 0 && (
        <Box>
          <Typography variant="overline" color="text.secondary">{t("Paradas")}</Typography>
          <List dense disablePadding>
            {detail.stops.map((stop) => (
              <Box key={stop.stopId} sx={{ display: "flex", gap: 1, alignItems: "baseline", py: 0.4 }}>
                <FlagRounded fontSize="inherit" sx={{ color: ["COMPLETED", "SKIPPED", "FAILED"].includes(stop.executionStatus) ? "success.main" : "text.disabled" }} />
                <Box sx={{ minWidth: 0, flex: 1 }}>
                  <Typography variant="body2" noWrap>{stop.sequence}. {stop.name ?? "-"}</Typography>
                  <Typography variant="caption" color="text.secondary">
                    {enumLabel("stopExecutionStatus", stop.executionStatus)}
                    {stop.actualArrivalAt ? ` · ${fmtDateTime(stop.actualArrivalAt)}` : stop.plannedEtaAt ? ` · ETA ${fmtTime(stop.plannedEtaAt)}` : ""}
                  </Typography>
                </Box>
              </Box>
            ))}
          </List>
        </Box>
      )}

      {reoptimizing && (
        <EnRouteOptimizationDrawer companyId={companyId} tripId={vehicle.tripId}
          canApply={hasPermission("planning.trip:manage")} onClose={() => setReoptimizing(false)}
          onApplied={() => { void queryClient.invalidateQueries({ queryKey: liveFleetKey(companyId) }); }} />
      )}
      {sharing && (
        <ShareTrackingDrawer companyId={companyId} orderId={sharing.orderId} orderNumber={sharing.orderNumber}
          stopLabel={next ? `${t("Parada")} ${next.sequence} ${next.name ?? ""}` : vehicle.shipmentNumber}
          onClose={() => setSharing(null)} />
      )}
    </Box>
  );
}
