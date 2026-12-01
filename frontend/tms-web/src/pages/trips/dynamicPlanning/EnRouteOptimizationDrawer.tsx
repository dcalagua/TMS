import { useMutation, useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, Typography } from "@mui/material";
import { AltRouteRounded, CheckRounded, ForumRounded, LockRounded } from "@mui/icons-material";
import {
  applyEnRoute, proposeEnRoute, type EnRouteOptimizationView, type VehicleStartView,
} from "../../../shared/api/dynamicPlanningApi";
import type { TripDetailView } from "../../../shared/api/planningApi";
import type { ApiError } from "../../../shared/api/httpClient";
import { describeApiError } from "../../../shared/api/problemMessages";
import { FormDrawer } from "../../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../../lib/ui";
import { fmtKm, fmtTime } from "../../../lib/locale";
import { enumLabel } from "../../../lib/enums";
import { t } from "../../../lib/i18n";
import { SequenceComparison } from "../routeOptimization/SequenceComparison";

export interface EnRouteOptimizationDrawerProps {
  companyId: string;
  tripId: string;
  /** `planning.trip:manage`: sin ella se ve la propuesta y no se aplica. */
  canApply: boolean;
  onClose: () => void;
  onApplied: (detail: TripDetailView) => void;
}

/** De dónde parte el cálculo, dicho como lo diría un despachador. */
export function startLabel(start: VehicleStartView): string {
  switch (start.source) {
    case "AT_STOP":
      return t("En {{place}}, al terminar su servicio ({{time}})", { place: start.label ?? t("la parada"), time: fmtTime(start.at) });
    case "LIVE_POSITION":
      return t("Última posición del camión ({{time}})", { time: fmtTime(start.positionRecordedAt ?? start.at) });
    case "LAST_STOP":
      return t("Última parada cerrada: {{place}} (sin posición reciente)", { place: start.label ?? "-" });
    case "ORIGIN":
      return t("Origen: {{place}} (sin posición ni paradas cerradas)", { place: start.label ?? "-" });
    default:
      return t("Salida planificada ({{time}})", { time: fmtTime(start.at) });
  }
}

/**
 * «Reoptimizar en ruta» (ADR-037): el mejor orden de las paradas que le quedan a un camión que ya
 * salió, calculado desde donde está ahora. Las paradas hechas o en curso no se mueven.
 *
 * Propone, no aplica. «Aplicar» pasa por `confirmDialog` y manda la versión del viaje y las paradas
 * pendientes tal como estaban: si el conductor cerró una mientras tanto, el backend lo rechaza en vez
 * de reordenar sobre una foto vieja. Al aplicar, el conductor recibe un mensaje en el chat del viaje.
 */
export function EnRouteOptimizationDrawer({ companyId, tripId, canApply, onClose, onApplied }: EnRouteOptimizationDrawerProps) {
  const proposal = useQuery({
    queryKey: ["trip-en-route-proposal", companyId, tripId],
    queryFn: ({ signal }) => proposeEnRoute(companyId, tripId, signal),
    staleTime: Infinity,
    gcTime: 0,
    refetchOnWindowFocus: false,
  });

  const apply = useMutation({
    mutationFn: (view: EnRouteOptimizationView) => applyEnRoute(companyId, tripId, {
      pendingDestinationIds: view.comparison.proposed.destinationIds,
      version: view.comparison.tripVersion,
      source: "OPTIMIZED",
    }),
    onSuccess: (detail, view) => {
      notifySuccess(t("Paradas reordenadas en ruta"),
        t("{{shipment}}: {{before}} → {{after}} en lo que queda. El conductor ya tiene el aviso en el chat.", {
          shipment: view.comparison.shipmentNumber, before: fmtKm(view.comparison.current.distanceKm),
          after: fmtKm(view.comparison.proposed.distanceKm),
        }));
      onApplied(detail);
      onClose();
    },
    onError: (error) => notifyError(t("No se pudo reordenar"), describeApiError(error as ApiError)),
  });

  const view = proposal.data;
  const comparison = view ? {
    ...view.comparison,
    origin: view.comparison.origin
      ? { ...view.comparison.origin, name: t("Camión ahora") }
      : null,
  } : null;

  async function confirmAndApply() {
    if (!view) return;
    const confirmed = await confirmDialog({
      title: t("¿Reordenar las paradas pendientes?"),
      text: t("El envío {{shipment}} pasará de {{before}} a {{after}} en lo que le queda. Se recalculan las ETA desde donde está el camión, el conductor recibe el nuevo orden en el chat y se avisa a los clientes cuya hora cambió.", {
        shipment: view.comparison.shipmentNumber, before: fmtKm(view.comparison.current.distanceKm),
        after: fmtKm(view.comparison.proposed.distanceKm),
      }),
      confirmLabel: t("Aplicar"),
    });
    if (confirmed) apply.mutate(view);
  }

  return (
    <FormDrawer
      open
      loading={proposal.isPending}
      icon={<AltRouteRounded />}
      title={t("Reoptimizar en ruta")}
      subtitle={view ? t("Envío {{shipment}} · solo las paradas pendientes, desde donde está el camión.", { shipment: view.comparison.shipmentNumber }) : undefined}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button color="inherit" sx={{ color: "text.secondary" }} onClick={onClose}>{t("Cerrar")}</Button>
          <Button
            variant="contained" startIcon={<CheckRounded />}
            disabled={!canApply || !view || !view.comparison.applicable || !view.comparison.improved || apply.isPending}
            onClick={() => void confirmAndApply()}
          >
            {apply.isPending ? t("Aplicando...") : t("Aplicar")}
          </Button>
        </>
      }
    >
      {proposal.isError && <Alert severity="error">{describeApiError(proposal.error as ApiError)}</Alert>}
      {view && comparison && (
        <Box sx={{ display: "grid", gap: 2 }}>
          <Alert severity="info" icon={<AltRouteRounded />}>
            <Typography variant="body2" sx={{ fontWeight: 700 }}>{t("Desde")}: {startLabel(view.start)}</Typography>
            {view.start.source === "LIVE_POSITION" && (
              <Typography variant="caption" component="div">
                {t("La posición solo dice desde dónde se calcula: nada se cierra ni se mueve solo. Lo decides tú.")}
              </Typography>
            )}
          </Alert>
          {!view.comparison.applicable && (
            <Alert severity="info">{t("Quedan menos de dos paradas pendientes o el viaje no está en ruta: solo se muestra la comparación.")}</Alert>
          )}
          {view.comparison.applicable && !view.comparison.improved && (
            <Alert severity="success">{t("El orden que lleva el conductor ya es el mejor que encontró el optimizador.")}</Alert>
          )}
          {view.comparison.improved && (
            <Alert severity="success" icon={<AltRouteRounded />}>
              {t("Ahorra {{km}} en lo que queda y deja {{windows}} ventana(s) en riesgo (antes {{before}}).", {
                km: fmtKm(view.comparison.savingsKm), windows: view.windowsAtRiskAfter, before: view.windowsAtRiskBefore,
              })}
            </Alert>
          )}
          {view.fixedStops.length > 0 && (
            <Box>
              <Typography variant="overline" color="text.secondary" sx={{ fontWeight: 800 }}>
                {t("Hechas o en curso (no se mueven)")}
              </Typography>
              <Box sx={{ display: "flex", gap: 0.75, flexWrap: "wrap" }}>
                {view.fixedStops.map((stop) => (
                  <Chip key={stop.destinationId} size="small" variant="outlined" icon={<LockRounded />}
                    label={`${stop.sequence}. ${stop.name ?? stop.code ?? "-"} · ${enumLabel("stopExecutionStatus", stop.executionStatus)}`} />
                ))}
              </Box>
            </Box>
          )}
          <SequenceComparison view={comparison}
            afterLabel={view.comparison.improved ? t("Paradas pendientes, nuevo orden") : t("Paradas pendientes")} />
          <Typography variant="caption" color="text.secondary" sx={{ display: "flex", gap: 0.75, alignItems: "center" }}>
            <ForumRounded fontSize="inherit" />
            {t("Al aplicar, el conductor recibe un mensaje en el chat del viaje y ve «La oficina reordenó tus paradas» en el portal.")}
          </Typography>
        </Box>
      )}
    </FormDrawer>
  );
}
