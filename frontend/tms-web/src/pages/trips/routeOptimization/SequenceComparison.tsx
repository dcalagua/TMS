import { Alert, Box, Chip, Paper, Tooltip, Typography } from "@mui/material";
import { InfoOutlined, TrendingDownRounded, TrendingUpRounded } from "@mui/icons-material";
import { alpha } from "@mui/material/styles";
import { FONT_DISPLAY } from "../../../theme";
import type { ReactNode } from "react";
import type { SequenceOptimizationView, SequencePlan, SequenceStop } from "../../../shared/api/routeOptimizationApi";
import { RouteComparisonMap, type RoutePoint } from "../../../shared/maps/RouteComparisonMap";
import { fmtKm, fmtMinutes, fmtNumber, fmtTime } from "../../../lib/locale";
import { t } from "../../../lib/i18n";
import { labelOf } from "./sequenceUtils";

/**
 * Lo que comparten el optimizador y el editor manual (ADR-034): el antes y el después de una
 * secuencia, con las mismas cuatro cifras, el mismo mapa y la misma lista de paradas.
 *
 * Las cifras salen del backend y ninguna se recalcula aquí: kilómetros del puerto de rutas,
 * horas del mismo motor de ETA que usa el viaje. Lo único que hace esta pantalla es ponerlas
 * una al lado de la otra.
 */
export function SequenceComparison({ view, afterLabel }: { view: SequenceOptimizationView; afterLabel: string }) {
  const { current, proposed } = view;
  return (
    <Box sx={{ display: "grid", gap: 2 }}>
      <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignItems: "center" }}>
        <ProvenanceChip view={view} />
        {view.departureAssumed && (
          <Tooltip title={t("El viaje no tiene salida planificada: se calculó desde el inicio de jornada por defecto. Las horas son orientativas.")}>
            <Chip size="small" variant="outlined" icon={<InfoOutlined />}
              label={t("Salida supuesta {{time}}", { time: fmtTime(view.departureAt) })} />
          </Tooltip>
        )}
        {view.unlocatedStops > 0 && (
          <Chip size="small" color="warning" variant="outlined"
            label={t("{{count}} parada(s) sin coordenadas quedan al final", { count: view.unlocatedStops })} />
        )}
      </Box>

      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "repeat(2, minmax(0, 1fr))", md: "repeat(4, minmax(0, 1fr))" } }}>
        <KpiCompare label={t("Kilómetros")} before={fmtKm(current.distanceKm)} after={fmtKm(proposed.distanceKm)}
          delta={current.distanceKm - proposed.distanceKm} />
        <KpiCompare label={t("Horas de ruta")} before={fmtMinutes(current.totalMinutes)}
          after={fmtMinutes(proposed.totalMinutes)} delta={current.totalMinutes - proposed.totalMinutes} />
        <KpiCompare label={t("Ventanas incumplidas")} before={String(current.windowViolations)}
          after={String(proposed.windowViolations)} delta={current.windowViolations - proposed.windowViolations} />
        <SavingsCard view={view} />
      </Box>

      <RouteComparisonMap
        origin={view.origin ? {
          id: view.origin.id ?? "origin", label: view.origin.name ?? view.origin.code ?? t("Origen"),
          latitude: view.origin.latitude, longitude: view.origin.longitude,
        } : null}
        before={pointsOf(current)}
        after={pointsOf(proposed)}
        height={300}
      />

      <Box>
        <Typography variant="overline" color="text.secondary" sx={{ fontWeight: 800 }}>{afterLabel}</Typography>
        <StopList plan={proposed} />
      </Box>
    </Box>
  );
}

function pointsOf(plan: SequencePlan): RoutePoint[] {
  return plan.stops.map((stop) => ({
    id: stop.destinationId, label: labelOf(stop), latitude: stop.latitude, longitude: stop.longitude,
  }));
}

/** De dónde salen los kilómetros: una carretera medida o la estimación geodésica (ADR-010). */
export function ProvenanceChip({ view }: { view: Pick<SequenceOptimizationView, "provenance" | "provider"> }) {
  if (view.provenance === "ROAD") {
    return <Chip size="small" color="success" variant="outlined"
      label={t("Distancias por carretera{{provider}}", { provider: view.provider ? ` · ${view.provider}` : "" })} />;
  }
  if (view.provenance === "ESTIMATE") {
    return (
      <Tooltip title={t("Sin proveedor de rutas configurado: las distancias se estiman a partir de las coordenadas. Con un proveedor, el optimizador mejora solo.")}>
        <Chip size="small" color="warning" variant="outlined" icon={<InfoOutlined />} label={t("Distancias estimadas")} />
      </Tooltip>
    );
  }
  return <Chip size="small" variant="outlined" label={t("Sin distancias medibles")} />;
}

function KpiCompare({ label, before, after, delta }: { label: string; before: string; after: string; delta: number }) {
  const better = delta > 0.0005;
  const worse = delta < -0.0005;
  return (
    <Paper variant="outlined" sx={{ p: 1.5, minWidth: 0 }}>
      <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>{label}</Typography>
      <Typography sx={{ fontFamily: FONT_DISPLAY, fontSize: 20, fontWeight: 800, letterSpacing: "-0.02em", fontVariantNumeric: "tabular-nums" }}>{after}</Typography>
      <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
        {better && <TrendingDownRounded fontSize="small" color="success" />}
        {worse && <TrendingUpRounded fontSize="small" color="error" />}
        <Typography variant="caption" color="text.secondary" sx={{ fontVariantNumeric: "tabular-nums" }}>
          {t("antes {{value}}", { value: before })}
        </Typography>
      </Box>
    </Paper>
  );
}

function SavingsCard({ view }: { view: SequenceOptimizationView }) {
  const positive = view.savingsKm > 0.0005;
  const tone = positive ? "success.main" : "text.secondary";
  return (
    // Diseño v2: el ahorro es la cifra que se viene a buscar — fondo de éxito suave y la cifra en grande.
    <Paper variant="outlined" sx={(th) => ({
      p: 1.5, minWidth: 0, borderColor: positive ? alpha(th.palette.success.main, 0.5) : "divider",
      bgcolor: positive ? alpha(th.palette.success.main, th.palette.mode === "dark" ? 0.14 : 0.07) : undefined,
    })}>
      <Typography variant="caption" color="text.secondary" sx={{ display: "block", fontWeight: 700 }}>{t("Ahorro")}</Typography>
      <Typography sx={{ fontFamily: FONT_DISPLAY, fontSize: 24, fontWeight: 800, letterSpacing: "-0.03em", fontVariantNumeric: "tabular-nums", color: tone }}>
        {`${fmtNumber(view.savingsPercent, { maximumFractionDigits: 1 })} %`}
      </Typography>
      <Typography variant="caption" color="text.secondary" sx={{ fontVariantNumeric: "tabular-nums" }}>
        {fmtKm(view.savingsKm)}
        {view.savingsMinutes !== 0
          ? ` · ${fmtMinutes(Math.abs(view.savingsMinutes))} ${view.savingsMinutes > 0 ? t("menos") : t("más")}`
          : ""}
      </Typography>
    </Paper>
  );
}

export function StopList({ plan, renderActions }: {
  plan: SequencePlan;
  renderActions?: (stop: SequenceStop, index: number) => ReactNode;
}) {
  if (plan.stops.length === 0) {
    return <Alert severity="info">{t("Este viaje no tiene paradas.")}</Alert>;
  }
  return (
    <Box component="ol" sx={{ listStyle: "none", m: 0, p: 0, display: "grid" }}>
      {plan.stops.map((stop, index) => (
        <Box component="li" key={stop.destinationId} sx={{
          display: "flex", alignItems: "center", gap: 1.25, py: 0.9,
          "& + &": { borderTop: "1px solid", borderColor: "divider" },
        }}>
          <Box sx={{
            width: 26, height: 26, borderRadius: "50%", flexShrink: 0, display: "grid", placeItems: "center",
            border: "2px solid", borderColor: stop.missesWindow ? "error.main" : "primary.main",
            fontSize: 12, fontWeight: 800,
          }}>
            {index + 1}
          </Box>
          <Box sx={{ minWidth: 0, flex: 1 }}>
            <Typography variant="body2" sx={{ fontWeight: 700 }} noWrap>{labelOf(stop)}</Typography>
            <Typography variant="caption" color="text.secondary" sx={{ fontVariantNumeric: "tabular-nums" }}>
              {stop.etaArrivalAt ? t("Llega {{time}}", { time: fmtTime(stop.etaArrivalAt) }) : t("Sin ETA")}
              {stop.windowStart || stop.windowEnd
                ? ` · ${t("ventana {{from}}–{{to}}", { from: stop.windowStart?.slice(0, 5) ?? "…", to: stop.windowEnd?.slice(0, 5) ?? "…" })}`
                : ""}
              {stop.legKm !== null ? ` · ${fmtKm(stop.legKm)}` : ""}
              {stop.waitMinutes > 0 ? ` · ${t("espera {{m}}", { m: fmtMinutes(stop.waitMinutes) })}` : ""}
            </Typography>
          </Box>
          {stop.missesWindow && <Chip size="small" color="error" variant="outlined" label={t("Fuera de ventana")} />}
          {renderActions?.(stop, index)}
        </Box>
      ))}
    </Box>
  );
}
