import { useState } from "react";
import { Link as RouterLink } from "react-router-dom";
import { Box, Button, Typography } from "@mui/material";
import {
  AltRouteRounded, CheckRounded, EditLocationAltRounded, GavelRounded, MapRounded, OpenInNewRounded,
} from "@mui/icons-material";
import type { TripDetailView, TripExceptionType } from "../../shared/api/planningApi";
import { EnRouteOptimizationDrawer } from "../trips/dynamicPlanning/EnRouteOptimizationDrawer";
import { TripChatButton } from "../trips/TripChatDrawer";
import { R, T } from "../../theme";
import { t } from "../../lib/i18n";

/**
 * Qué hacer con una incidencia, según su tipo.
 *
 * Un reclamo de carga es para mercadería que faltó o llegó dañada y se le cobra al transportista; no
 * tiene sentido frente a una demora por tráfico. Cada tipo trae entonces sus pasos y sus acciones, y
 * el reclamo es la acción principal solo donde corresponde (diferencias de carga, entregas rechazadas)
 * o queda como secundaria («si hubo daño en la mercadería»). Lo usan el Centro de incidencias y el
 * espacio del viaje, para que el mismo tipo diga lo mismo en los dos lugares.
 */

type ClaimRole = "primary" | "secondary" | "hidden";

interface Playbook {
  steps: string[];
  claim: ClaimRole;
  map: boolean;
  reoptimize: boolean;
  location: boolean;
}

const PLAYBOOKS: Record<TripExceptionType, Playbook> = {
  TRAFFIC_DELAY: {
    steps: [
      "Revisa la hora estimada de las paradas pendientes y cuál ventana horaria está en riesgo.",
      "Si conviene, usa «Reoptimizar en ruta» para reordenar las paradas pendientes desde donde está el camión.",
      "Tu cliente recibe «Cambio de hora estimada» automáticamente si ese aviso está activo.",
      "Escribe al conductor y marca «Resolver» cuando el tráfico se normalice.",
    ],
    claim: "hidden", map: true, reoptimize: true, location: false,
  },
  VEHICLE_BREAKDOWN: {
    steps: [
      "Confirma con el conductor dónde está y si el camión puede seguir.",
      "Coordina el transbordo o un vehículo de reemplazo; las paradas pendientes se pueden reordenar o pasar a otro camión.",
      "Marca «Resolver» cuando la carga vuelva a moverse.",
    ],
    claim: "secondary", map: true, reoptimize: true, location: false,
  },
  LOAD_DISCREPANCY: {
    steps: [
      "Revisa la verificación de carga y sus evidencias (fotos, cantidades).",
      "Si falta mercadería o llegó dañada, abre el reclamo al transportista.",
      "Marca «Resolver» cuando quede aclarada la diferencia.",
    ],
    claim: "primary", map: false, reoptimize: false, location: false,
  },
  DELIVERY_REJECTED: {
    steps: [
      "Revisa el motivo del rechazo y las evidencias de la entrega.",
      "Si fue por faltante o daño, abre el reclamo al transportista.",
      "Coordina con el cliente la reposición y marca «Resolver».",
    ],
    claim: "primary", map: false, reoptimize: false, location: false,
  },
  DELIVERY_FAILED: {
    steps: [
      "Revisa el motivo con el conductor.",
      "Reprograma: la entrega fallida se puede reabrir para un segundo intento desde la parada del viaje.",
      "Avisa al cliente la nueva fecha y marca «Resolver».",
    ],
    claim: "secondary", map: false, reoptimize: false, location: false,
  },
  CUSTOMER_CLOSED: {
    steps: [
      "Confirma con el cliente su horario de recepción.",
      "Reprograma la entrega: se puede reabrir para un segundo intento desde la parada del viaje.",
      "Si el horario cambió, actualiza la ventana del destino y marca «Resolver».",
    ],
    claim: "secondary", map: false, reoptimize: false, location: false,
  },
  ADDRESS_NOT_FOUND: {
    steps: [
      "Pide al conductor la ubicación real o una referencia.",
      "Corrige la ubicación del destino (o aprueba la que propuso el conductor en «Ubicaciones propuestas»).",
      "Marca «Resolver» cuando el conductor llegue.",
    ],
    claim: "hidden", map: true, reoptimize: false, location: true,
  },
  OTHER: {
    steps: [
      "Lee el detalle y habla con el conductor.",
      "Marca «Resolver» con lo que se hizo.",
    ],
    claim: "secondary", map: false, reoptimize: false, location: false,
  },
};

export function playbookFor(type: string): Playbook {
  return PLAYBOOKS[type as TripExceptionType] ?? PLAYBOOKS.OTHER;
}

/** ¿El reclamo es la acción principal para este tipo? (la tabla del centro solo muestra esa). */
export function claimIsPrimary(type: string): boolean {
  return playbookFor(type).claim === "primary";
}

export interface IncidentPlaybookProps {
  companyId: string;
  exceptionId: string;
  exceptionType: string;
  open: boolean;
  /** El viaje, si ya se tiene: habilita el mapa, el chat y «Reoptimizar en ruta». */
  trip: Pick<TripDetailView, "trip" | "stops"> | null;
  canResolve: boolean;
  canClaim: boolean;
  canChat: boolean;
  canReoptimize: boolean;
  canApplyReoptimization: boolean;
  busy?: boolean;
  onResolve: () => void;
  onChanged?: () => void;
  /** En el Centro de incidencias, un enlace al espacio completo del viaje. */
  showTripLink?: boolean;
}

export function IncidentPlaybook(props: IncidentPlaybookProps) {
  const [reoptimizing, setReoptimizing] = useState(false);
  const playbook = playbookFor(props.exceptionType);
  const trip = props.trip?.trip ?? null;
  const inTransit = trip?.status === "IN_TRANSIT";
  const pending = (props.trip?.stops ?? []).filter((stop) => stop.executionStatus === "PENDING").length;
  const showReoptimize = props.open && playbook.reoptimize && props.canReoptimize && inTransit && pending >= 2;
  const showMap = playbook.map && inTransit && trip !== null;
  const claimAllowed = props.canClaim && trip?.carrierId != null && playbook.claim !== "hidden";
  const claimTo = `/settlement/claims?fromException=${props.exceptionId}`;

  return (
    <Box sx={{ display: "grid", gap: 1.25 }}>
      {props.open && (
        <Box component="section" aria-label={t("¿Qué hacer?")} sx={{
          border: "1px solid", borderColor: "divider", borderRadius: `${R.md}px`, p: 1.5, bgcolor: "action.hover",
        }}>
          <Typography sx={{ fontSize: T.micro, fontWeight: 800, letterSpacing: ".08em", textTransform: "uppercase", color: "text.secondary", mb: 0.75 }}>
            {t("¿Qué hacer?")}
          </Typography>
          <Box component="ol" sx={{ m: 0, pl: 2.5, display: "grid", gap: 0.5 }}>
            {playbook.steps.map((step) => (
              <Typography key={step} component="li" variant="body2">{t(step)}</Typography>
            ))}
          </Box>
        </Box>
      )}

      <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignItems: "center" }}>
        {claimAllowed && playbook.claim === "primary" && (
          <Button size="small" variant="contained" startIcon={<GavelRounded />} component={RouterLink} to={claimTo}
            title={t("Reclamo al transportista por faltante o daño")}>
            {t("Abrir reclamo")}
          </Button>
        )}
        {showReoptimize && (
          <Button size="small" variant="contained" startIcon={<AltRouteRounded />} onClick={() => setReoptimizing(true)}>
            {t("Reoptimizar en ruta")}
          </Button>
        )}
        {showMap && trip && (
          <Button size="small" variant="outlined" startIcon={<MapRounded />} component={RouterLink} to={`/live-map?trip=${trip.id}`}>
            {t("Ver en el mapa")}
          </Button>
        )}
        {playbook.location && (
          <Button size="small" variant="outlined" startIcon={<EditLocationAltRounded />} component={RouterLink} to="/masters/location-proposals">
            {t("Ubicaciones propuestas")}
          </Button>
        )}
        {trip && props.open && (
          <TripChatButton companyId={props.companyId} tripId={trip.id} shipmentNumber={trip.shipmentNumber} canWrite={props.canChat} />
        )}
        {props.open && props.canResolve && (
          <Button size="small" variant="outlined" startIcon={<CheckRounded />} disabled={props.busy} onClick={props.onResolve}>
            {t("Resolver")}
          </Button>
        )}
        {props.showTripLink && trip && (
          <Button size="small" startIcon={<OpenInNewRounded />} component={RouterLink} to={`/trips/${trip.id}`}>
            {t("Abrir el viaje")}
          </Button>
        )}
      </Box>

      {claimAllowed && playbook.claim === "secondary" && (
        <Typography variant="caption" color="text.secondary">
          {t("Si hubo daño o faltante en la mercadería:")}{" "}
          <Button size="small" startIcon={<GavelRounded fontSize="small" />} component={RouterLink} to={claimTo}
            sx={{ verticalAlign: "baseline", py: 0, minHeight: 0 }}>
            {t("Abrir reclamo")}
          </Button>
        </Typography>
      )}

      {reoptimizing && trip && (
        <EnRouteOptimizationDrawer companyId={props.companyId} tripId={trip.id} canApply={props.canApplyReoptimization}
          onClose={() => setReoptimizing(false)} onApplied={() => props.onChanged?.()} />
      )}
    </Box>
  );
}
