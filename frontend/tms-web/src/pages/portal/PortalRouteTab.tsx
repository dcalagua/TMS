import { useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, AlertTitle, Box, Button, Chip, IconButton, Paper, Skeleton, Typography } from "@mui/material";
import {
  ArrowDownwardRounded, ArrowUpwardRounded, CloudOffRounded, DirectionsRounded, NavigationRounded, PhoneRounded,
  SwapVertRounded, WhatsApp,
} from "@mui/icons-material";
import {
  fetchPortalRoute, googleMapsUrl, previewStopSequence, saveStopSequence, wazeUrl, whatsAppUrl,
  type PortalRoute, type RouteStop, type StopSequencePreview,
} from "../../shared/api/driverRouteApi";
import { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { ErrorState } from "../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtKm, fmtMinutes, fmtTime } from "../../lib/locale";
import { R } from "../../theme";
import { usePortalOffline } from "./offline/offlineContext";
import { portalTripKey } from "./portalReport";
import { DriverRouteMap } from "./DriverRouteMap";
import {
  blockerText, composeOrder, moveStop, pendingIds, portalRouteKey, sameOrder, signed, stopTone,
} from "./driverRoute";

const STATUS_LABEL: Record<RouteStop["status"], string> = {
  PENDING: "Pendiente",
  ARRIVED: "En la parada",
  IN_SERVICE: "Descargando",
  COMPLETED: "Atendida",
  SKIPPED: "Omitida",
  FAILED: "No atendida",
};

/**
 * «Mapa y orden» (ADR-045): el viaje en un mapa y, con el viaje en ruta, el orden de las paradas
 * pendientes. El conductor las sube o las baja, ve el impacto (km, minutos, ventanas que incumpliría)
 * que calcula el servidor, y guarda el orden - o, si la empresa lo pide, lo envía a la oficina para que lo
 * apruebe.
 *
 * Solo en línea: el impacto y la versión del viaje vienen del servidor, así que sin señal se ve la última
 * copia del mapa y el cambio de orden queda desactivado, diciéndolo.
 */
export function PortalRouteTab({ companyId, tripId, canReorder }: {
  companyId: string;
  tripId: string;
  /** `portal.stop:execute`. */
  canReorder: boolean;
}) {
  const { online } = usePortalOffline();
  const routeQuery = useQuery({
    queryKey: portalRouteKey(companyId, tripId),
    queryFn: ({ signal }) => fetchPortalRoute(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "" && online,
  });
  const route = routeQuery.data;

  if (!route) {
    if (!online) {
      return (
        <Alert severity="info" icon={<CloudOffRounded />} role="status">
          {t("Sin conexión. El mapa y el orden de las paradas necesitan señal.")}
        </Alert>
      );
    }
    if (routeQuery.isError) {
      return <ErrorState message={describeApiError(routeQuery.error)} onRetry={() => void routeQuery.refetch()} />;
    }
    return (
      <Box role="status" aria-label={t("Cargando el mapa...")} sx={{ display: "grid", gap: 1.5 }}>
        <Skeleton variant="rounded" height={300} sx={{ borderRadius: `${R.md}px` }} />
        <Skeleton variant="rounded" height={72} sx={{ borderRadius: `${R.md}px` }} />
      </Box>
    );
  }
  // Una versión nueva del viaje empieza de cero: un orden a medio probar ya no corresponde.
  return (
    <RouteEditor key={`${route.tripVersion}:${route.reorder.proposal?.id ?? ""}`} companyId={companyId} route={route}
      online={online} canReorder={canReorder} onReload={() => void routeQuery.refetch()} />
  );
}

function RouteEditor({ companyId, route, online, canReorder, onReload }: {
  companyId: string;
  route: PortalRoute;
  online: boolean;
  canReorder: boolean;
  onReload: () => void;
}) {
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<string[] | null>(null);
  const [preview, setPreview] = useState<StopSequencePreview | null>(null);
  const [busy, setBusy] = useState(false);
  // Una clave por intento de guardar este orden: un reintento tras un corte no lo guarda dos veces.
  const keyRef = useRef<string | null>(null);

  const current = pendingIds(route);
  const shown = composeOrder(route, draft);
  const changed = draft !== null && !sameOrder(draft, current);
  const editable = canReorder && route.reorder.allowed && online;
  const approval = route.reorder.requiresApproval;

  function edit(next: string[] | null) {
    setDraft(next);
    setPreview(null);
    keyRef.current = null;
  }

  async function showImpact() {
    if (!draft) return;
    setBusy(true);
    try {
      setPreview(await previewStopSequence(companyId, route.tripId, draft));
    } catch (error) {
      failed(error);
    } finally {
      setBusy(false);
    }
  }

  async function save() {
    if (!draft || !preview) return;
    const confirmed = await confirmDialog({
      title: approval ? t("¿Enviar la propuesta a la oficina?") : t("¿Guardar el nuevo orden?"),
      text: approval
        ? t("La oficina la revisará. Hasta que la apruebe, sigue el orden actual.")
        : t("Tus paradas pendientes quedarán en este orden y la oficina lo verá en el chat. Recorrido: {{before}} → {{after}}.",
          { before: fmtKm(preview.before.distanceKm), after: fmtKm(preview.after.distanceKm) }),
      confirmLabel: approval ? t("Enviar propuesta") : t("Guardar orden"),
    });
    if (!confirmed) return;
    keyRef.current ??= crypto.randomUUID();
    setBusy(true);
    try {
      const result = await saveStopSequence(companyId, route.tripId, draft, route.tripVersion, keyRef.current);
      queryClient.setQueryData(portalRouteKey(companyId, route.tripId), result.route);
      void queryClient.invalidateQueries({ queryKey: portalTripKey(companyId, route.tripId) });
      if (result.outcome === "PROPOSED") {
        notifySuccess(t("Propuesta enviada"), t("La oficina la verá en el viaje y en el chat."));
      } else {
        notifySuccess(t("Orden guardado"), t("Sigue la ruta en el nuevo orden."));
      }
      edit(null);
    } catch (error) {
      failed(error);
    } finally {
      setBusy(false);
    }
  }

  function failed(error: unknown) {
    notifyError(t("No se pudo cambiar el orden"), describeApiError(error));
    if (error instanceof ApiError && error.status === 409) {
      edit(null);
      onReload();
    }
  }

  const proposal = route.reorder.proposal;
  return (
    <Box sx={{ display: "grid", gap: 1.5 }}>
      <DriverRouteMap route={route} stops={shown} draft={changed} />

      {!online && (
        <Alert severity="info" icon={<CloudOffRounded />} role="status">
          {t("Sin conexión: el mapa es la última copia y el orden no se puede cambiar hasta recuperar señal.")}
        </Alert>
      )}
      {proposal?.status === "PENDING" && (
        <Alert severity="info" role="status">
          {t("Enviaste un nuevo orden a la oficina a las {{time}}. Hasta que lo apruebe, sigue el orden actual.",
            { time: fmtTime(proposal.createdAt) })}
        </Alert>
      )}
      {proposal?.status === "REJECTED" && (
        <Alert severity="warning" role="status">
          <AlertTitle sx={{ fontWeight: 800 }}>{t("La oficina rechazó tu orden")}</AlertTitle>
          {proposal.decisionReason}
        </Alert>
      )}
      {proposal?.status === "APPROVED" && route.sequenceSource === "DRIVER" && (
        <Alert severity="success" role="status">{t("La oficina aprobó tu orden. Las paradas ya están así.")}</Alert>
      )}
      {canReorder && online && !route.reorder.allowed && route.reorder.blockers.length > 0 && (
        <Alert severity="info" role="status">{blockerText(route.reorder.blockers[0])}</Alert>
      )}

      {editable && draft === null && (
        <Button variant="outlined" startIcon={<SwapVertRounded />} onClick={() => edit(current)}
          sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", borderRadius: `${R.pill}px` }}>
          {approval ? t("Proponer otro orden") : t("Cambiar orden")}
        </Button>
      )}

      <Box role="list" aria-label={t("Paradas en orden")} sx={{ display: "grid", gap: 1 }}>
        {shown.map((stop, index) => {
          const position = draft?.indexOf(stop.stopId) ?? -1;
          return (
            <RouteStopCard key={stop.stopId} stop={stop} number={index + 1}
              editing={draft !== null && stop.movable}
              canUp={position > 0} canDown={position >= 0 && draft !== null && position < draft.length - 1}
              onMove={(direction) => draft && edit(moveStop(draft, stop.stopId, direction))} />
          );
        })}
      </Box>

      {draft !== null && (
        <Paper variant="outlined" sx={{ p: 1.5, borderRadius: `${R.lg}px`, display: "grid", gap: 1 }}>
          {preview && <ImpactSummary preview={preview} stops={route.stops} />}
          <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
            {!preview ? (
              <Button variant="contained" disabled={!changed || busy} onClick={() => void showImpact()}
                sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", flex: 1 }}>
                {t("Ver impacto")}
              </Button>
            ) : (
              <Button variant="contained" disabled={busy || !preview.changed} onClick={() => void save()}
                sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", flex: 1 }}>
                {approval ? t("Enviar propuesta") : t("Guardar orden")}
              </Button>
            )}
            <Button variant="text" disabled={busy} onClick={() => edit(null)}
              sx={{ minHeight: 48, fontWeight: 700, textTransform: "none" }}>
              {t("Descartar")}
            </Button>
          </Box>
          {!changed && <Typography variant="body2" color="text.secondary">{t("Sube o baja las paradas pendientes.")}</Typography>}
        </Paper>
      )}
    </Box>
  );
}

function ImpactSummary({ preview, stops }: { preview: StopSequencePreview; stops: RouteStop[] }) {
  const names = new Map(stops.map((stop) => [stop.stopId, stop.locationName ?? stop.locationCode ?? t("Parada")]));
  const atRisk = preview.windowsNewlyAtRisk.map((id) => names.get(id) ?? t("Parada"));
  return (
    <Box role="region" aria-label={t("Impacto del nuevo orden")} sx={{ display: "grid", gap: 0.5 }}>
      <Typography sx={{ fontWeight: 800 }}>{t("Impacto del nuevo orden")}</Typography>
      <Typography>
        {t("Recorrido: {{before}} → {{after}} ({{delta}})", {
          before: fmtKm(preview.before.distanceKm), after: fmtKm(preview.after.distanceKm),
          delta: signed(preview.deltaKm, fmtKm),
        })}
      </Typography>
      <Typography>
        {t("Tiempo: {{before}} → {{after}} ({{delta}})", {
          before: fmtMinutes(preview.before.totalMinutes), after: fmtMinutes(preview.after.totalMinutes),
          delta: signed(preview.deltaMinutes, fmtMinutes),
        })}
      </Typography>
      <Typography>
        {t("Ventanas incumplidas: {{before}} → {{after}}", {
          before: preview.before.windowViolations, after: preview.after.windowViolations,
        })}
      </Typography>
      {atRisk.length > 0 && (
        <Alert severity="warning" role="status">
          {t("Llegarías fuera de ventana a: {{names}}", { names: atRisk.join(", ") })}
        </Alert>
      )}
      {preview.provenance === "ESTIMATE" && (
        <Typography variant="body2" color="text.secondary">
          {t("Distancias estimadas en línea recta: el recorrido real por calles será algo mayor.")}
        </Typography>
      )}
    </Box>
  );
}

function RouteStopCard({ stop, number, editing, canUp, canDown, onMove }: {
  stop: RouteStop;
  number: number;
  editing: boolean;
  canUp: boolean;
  canDown: boolean;
  onMove: (direction: -1 | 1) => void;
}) {
  const name = stop.locationName ?? stop.locationCode ?? t("Parada {{n}}", { n: number });
  const tone = stopTone(stop.status);
  const located = stop.latitude != null && stop.longitude != null;
  const whatsApp = whatsAppUrl(stop.contactPhone);
  const slot = stop.windowStart || stop.windowEnd
    ? `${stop.windowStart?.slice(0, 5) ?? "…"}–${stop.windowEnd?.slice(0, 5) ?? "…"}` : null;
  const toneColor = tone === "done" ? "success.main" : tone === "failed" ? "error.main"
    : tone === "here" ? "info.main" : tone === "skipped" ? "warning.main" : "text.primary";
  return (
    <Paper role="listitem" aria-label={name} variant="outlined"
      sx={{ p: 1.25, borderRadius: `${R.md}px`, display: "grid", gap: 0.75, opacity: tone === "pending" || tone === "here" ? 1 : 0.8 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
        <Box aria-hidden sx={{
          width: 32, height: 32, borderRadius: "50%", display: "grid", placeItems: "center", fontWeight: 800,
          border: "2px solid", borderColor: toneColor, color: tone === "pending" ? toneColor : "#fff",
          bgcolor: tone === "pending" ? "transparent" : toneColor, flexShrink: 0,
        }}>
          {number}
        </Box>
        <Box sx={{ minWidth: 0, flex: 1 }}>
          <Typography sx={{ fontWeight: 800, lineHeight: 1.2 }} noWrap>{name}</Typography>
          {stop.address && <Typography variant="body2" color="text.secondary" noWrap>{stop.address}</Typography>}
        </Box>
        {stop.status !== "PENDING" && <Chip size="small" label={t(STATUS_LABEL[stop.status])} />}
        {editing && (
          <Box sx={{ display: "flex", gap: 0.5 }}>
            <IconButton aria-label={t("Subir {{name}}", { name })} disabled={!canUp} onClick={() => onMove(-1)}
              sx={{ width: 48, height: 48, border: "1px solid", borderColor: "divider" }}>
              <ArrowUpwardRounded />
            </IconButton>
            <IconButton aria-label={t("Bajar {{name}}", { name })} disabled={!canDown} onClick={() => onMove(1)}
              sx={{ width: 48, height: 48, border: "1px solid", borderColor: "divider" }}>
              <ArrowDownwardRounded />
            </IconButton>
          </Box>
        )}
      </Box>
      {(slot || stop.eta) && (
        <Typography variant="body2" sx={{ color: stop.eta?.missesWindow ? "error.main" : "text.secondary" }}>
          {slot && t("Ventana {{window}}", { window: slot })}
          {slot && stop.eta?.arrivalAt && " · "}
          {stop.eta?.arrivalAt && (stop.eta.source === "FALLBACK"
            ? t("llegada aprox. {{time}}", { time: fmtTime(stop.eta.arrivalAt) })
            : t("llegada {{time}}", { time: fmtTime(stop.eta.arrivalAt) }))}
          {stop.eta?.missesWindow && ` · ${t("fuera de ventana")}`}
        </Typography>
      )}
      {!editing && (located || stop.contactPhone) && (
        <Box sx={{ display: "flex", gap: 0.75, flexWrap: "wrap" }}>
          {located && (
            <>
              <Button component="a" href={googleMapsUrl(stop.latitude as number, stop.longitude as number)}
                target="_blank" rel="noopener noreferrer" size="small" variant="outlined"
                startIcon={<DirectionsRounded />} aria-label={t("Abrir {{name}} en Google Maps", { name })}
                sx={{ minHeight: 40, textTransform: "none", fontWeight: 700 }}>
                {t("Google Maps")}
              </Button>
              <Button component="a" href={wazeUrl(stop.latitude as number, stop.longitude as number)}
                target="_blank" rel="noopener noreferrer" size="small" variant="outlined"
                startIcon={<NavigationRounded />} aria-label={t("Abrir {{name}} en Waze", { name })}
                sx={{ minHeight: 40, textTransform: "none", fontWeight: 700 }}>
                {t("Waze")}
              </Button>
            </>
          )}
          {whatsApp && (
            <Button component="a" href={whatsApp} target="_blank" rel="noopener noreferrer" size="small"
              variant="outlined" startIcon={<WhatsApp />}
              aria-label={t("WhatsApp a {{phone}}", { phone: stop.contactPhone ?? "" })}
              sx={{ minHeight: 40, textTransform: "none", fontWeight: 700 }}>
              {t("WhatsApp")}
            </Button>
          )}
          {stop.contactPhone && (
            <Button component="a" href={`tel:${stop.contactPhone.replace(/[^0-9+]/g, "")}`} size="small"
              variant="outlined" startIcon={<PhoneRounded />}
              aria-label={t("Llamar a {{phone}}", { phone: stop.contactPhone })}
              sx={{ minHeight: 40, textTransform: "none", fontWeight: 700 }}>
              {t("Llamar")}
            </Button>
          )}
        </Box>
      )}
    </Paper>
  );
}
