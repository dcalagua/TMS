import type { ReactNode } from "react";
import { Alert, Box, Divider, Typography } from "@mui/material";
import { RouteRounded } from "@mui/icons-material";
import { RoutingProvenanceBadge } from "../../shared/maps/RoutingProvenanceBadge";
import { WorkspaceCard, WorkspaceCardScroll } from "./WorkspaceCard";
import type { TripRouteMetrics } from "../../shared/api/planningApi";
import { fmtDecimal } from "../../lib/locale";
import { t } from "../../lib/i18n";

/**
 * Cuánto conduce el viaje y cuánto tarda (migración V38).
 *
 * <h2>Por qué dice de dónde salen las cifras</h2>
 * Sin un proveedor de rutas configurado, la distancia es una estimación: línea recta entre
 * coordenadas por un factor de carretera. Es útil — antes de V38 el producto no sabía responder
 * "cuánto conduce este viaje" en absoluto — pero no es una medición, y un número sin esa etiqueta
 * acaba usado para prometerle una hora a un cliente.
 *
 * <h2>Por qué los tramos no medidos se cuentan en voz alta</h2>
 * Un destino sin coordenadas no rompe la pantalla: se pierde ese tramo y el total sale corto. Un
 * total corto y silencioso es peor que uno que dice cuánto le falta.
 */
export function TripRouteCard({ routing, tools }: {
  routing: TripRouteMetrics;
  /** ADR-034: «Optimizar secuencia» y «Editar ruta», cuando el viaje aún admite reordenarse. */
  tools?: ReactNode;
}) {
  const hasLegs = routing.legs.length > 0;
  const drivingMinutes = routing.legs.reduce(
    (sum, leg) => sum + (Number.isFinite(leg.travelMinutes) ? leg.travelMinutes : 0), 0);

  return (
    <WorkspaceCard
      icon={<RouteRounded />}
      title={t("Recorrido")}
      cardMaxHeight={320}
      actions={
        // ADR-010 adenda: «Distancia por carretera» cuando todos los tramos los midió un proveedor
        // de rutas (OSRM), «Estimación en línea recta» en cuanto uno solo es una estimación.
        hasLegs ? <RoutingProvenanceBadge estimated={routing.estimated} provider={routing.provider} /> : null
      }
    >
      {tools && <Box sx={{ mb: 1.5 }}>{tools}</Box>}
      {!hasLegs ? (
        <Typography variant="body2" color="text.secondary">
          {t("Este viaje todavía no tiene paradas con coordenadas para medir.")}
        </Typography>
      ) : (
        <>
          <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: "repeat(2, minmax(0, 1fr))" }}>
            <Box>
              <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                {t("Distancia")}
              </Typography>
              <Typography sx={{ fontSize: 16, fontVariantNumeric: "tabular-nums", fontWeight: 800 }}>
                {fmtDecimal(routing.totalDistanceKm)} {t("km")}
              </Typography>
            </Box>
            <Box>
              <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                {t("Tiempo de conducción")}
              </Typography>
              <Typography sx={{ fontSize: 16, fontVariantNumeric: "tabular-nums", fontWeight: 800 }}>
                {formatMinutes(drivingMinutes)}
              </Typography>
            </Box>
          </Box>

          {!routing.complete && (
            <Alert severity="warning" variant="outlined" sx={{ mt: 2 }}>
              {t("{{count}} tramo(s) sin medir porque falta la coordenada de una ubicación. La distancia mostrada es menor que la real.", {
                count: routing.unmeasurableLegs,
              })}
            </Alert>
          )}

          <Divider sx={{ mt: 1.5, mb: 0.5 }} />
          {/* Solo los tramos se desplazan: la distancia y el tiempo totales quedan siempre a la vista. */}
          <WorkspaceCardScroll>
            {routing.legs.map((leg) => (
              <Box
                key={`${leg.fromStopSequence ?? "origin"}-${leg.toStopSequence}`}
                sx={{
                  display: "flex", alignItems: "baseline", justifyContent: "space-between", gap: 1.5,
                  py: 0.6, "& + &": { borderTop: "1px solid", borderColor: "divider" },
                }}
              >
                <Typography variant="body2" sx={{ minWidth: 0, fontSize: 12.5 }}>
                  {leg.fromLabel} → {leg.toLabel}
                </Typography>
                <Typography
                  variant="caption"
                  color="text.secondary"
                  sx={{ fontVariantNumeric: "tabular-nums", whiteSpace: "nowrap" }}
                >
                  {fmtDecimal(leg.distanceKm)} {t("km")} · {formatMinutes(leg.travelMinutes)}
                  {/* Con un proveedor configurado, un tramo que no pudo medir se estima: se dice aquí. */}
                  {leg.estimated && routing.legs.some((l) => !l.estimated) ? ` · ${t("línea recta")}` : ""}
                </Typography>
              </Box>
            ))}
          </WorkspaceCardScroll>

          <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1.25 }}>
            {t("Solo conducción. El tiempo de servicio en cada parada no está incluido.")}
          </Typography>
        </>
      )}
    </WorkspaceCard>
  );
}

/** `95` → `1 h 35 min`. Horas y minutos porque nadie lee un viaje en minutos sueltos. */
function formatMinutes(minutes: number): string {
  if (!Number.isFinite(minutes) || minutes <= 0) return t("0 min");
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return t("{{m}} min", { m: rest });
  if (rest === 0) return t("{{h}} h", { h: hours });
  return t("{{h}} h {{m}} min", { h: hours, m: rest });
}
