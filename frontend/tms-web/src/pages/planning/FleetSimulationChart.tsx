import { useTheme } from "@mui/material/styles";
import { Box, Paper, Typography } from "@mui/material";
import {
  Bar, BarChart, CartesianGrid, Cell, LabelList, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from "recharts";
import type { FleetScenarioResult } from "../../shared/api/fleetSimulationApi";
import { t } from "../../lib/i18n";
import { fmtKm, formatMoney, fmtQuantity } from "../../lib/locale";
import { scenarioLabel } from "./fleetSimulation";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import type { ComponentProps } from "react";

export interface FleetSimulationChartProps {
  scenarios: FleetScenarioResult[];
  /** «service»: paradas tarde y sin asignar. «cost»: costo por día (o km cuando no hay costo). */
  measure: "service" | "cost";
}

/**
 * Los escenarios como columnas, el recomendado resaltado (ADR-040).
 *
 * Dos gráficas y no una con dos ejes: paradas y soles no comparten escala, y un segundo eje Y
 * haría que se crucen donde el dato no se cruza. El color sigue a la serie (tarde, sin asignar,
 * costo), nunca al escenario; el recomendado se marca con opacidad plena y su etiqueta, los demás
 * quedan atenuados - así la identidad nunca depende solo del color.
 */
function FleetSimulationChartView({ scenarios, measure }: FleetSimulationChartProps) {
  const theme = useTheme();
  const solved = scenarios.filter((s) => s.status === "SOLVED");
  const priced = solved.length > 0 && solved.every((s) => s.estimatedCost !== null)
    && new Set(solved.map((s) => s.currency)).size === 1;
  const currency = priced ? solved[0].currency : null;

  const data = solved.map((s) => ({
    id: s.id,
    label: chartLabel(s),
    recommended: s.recommended,
    late: s.lateOrders,
    unplanned: s.unplannedOrders,
    value: priced ? s.estimatedCost ?? 0 : s.totalDistanceKm ?? 0,
  }));

  const series = measure === "service"
    ? [
        { key: "late", name: t("Paradas tarde"), color: theme.palette.warning.main },
        { key: "unplanned", name: t("Sin asignar"), color: theme.palette.error.main },
      ]
    : [{ key: "value", name: priced ? t("Costo por día") : t("Kilómetros"), color: theme.palette.primary.main }];
  const format = (value: number) => measure === "service" ? fmtQuantity(value)
    : priced ? formatMoney(value, currency) : fmtKm(value);

  if (measure === "service" && data.length > 0 && data.every((row) => row.late === 0 && row.unplanned === 0)) {
    return (
      <Box sx={{ py: 4, textAlign: "center", color: "text.secondary" }}>
        <Typography sx={{ fontWeight: 700 }}>{t("Todos los escenarios atienden el día a tiempo")}</Typography>
        <Typography variant="caption">{t("Ninguna parada tarde ni sin asignar.")}</Typography>
      </Box>
    );
  }

  // Barras horizontales: el nombre del escenario se lee entero a la izquierda y el valor al final
  // de la barra. Con columnas, los nombres largos se pisaban en el eje.
  const rowHeight = measure === "service" ? 46 : 40;
  const height = Math.max(160, data.length * rowHeight + (series.length > 1 ? 56 : 24));
  const labelColor = theme.palette.text.primary;

  return (
    <Box sx={{ width: "100%", height }} role="img"
      aria-label={measure === "service" ? t("Paradas tarde y sin asignar por escenario") : t("Costo por escenario")}>
      <ResponsiveContainer>
        <BarChart data={data} layout="vertical" margin={{ top: 4, right: 96, left: 4, bottom: 4 }} barGap={3}
          barCategoryGap="22%">
          <CartesianGrid strokeDasharray="3 3" horizontal={false} stroke={theme.palette.divider} />
          <XAxis type="number" hide allowDecimals={false} domain={[0, (max: number) => (max > 0 ? max : 1)]} />
          <YAxis
            type="category" dataKey="label" width={170} tickLine={false} axisLine={false} interval={0}
            tick={(props: { x: number | string; y: number | string; payload: { value: string; index: number } }) => {
              const row = data[props.payload.index];
              return (
                <text x={Number(props.x) - 8} y={Number(props.y)} dy={4} textAnchor="end" fontSize={12}
                  fill={row?.recommended ? labelColor : theme.palette.text.secondary}
                  fontWeight={row?.recommended ? 800 : 500}>
                  {row?.recommended ? "★ " : ""}{props.payload.value}
                </text>
              );
            }}
          />
          <Tooltip
            cursor={{ fill: theme.palette.action.hover }}
            content={({ active, payload, label }) => {
              if (!active || !payload?.length) return null;
              return (
                <Paper variant="outlined" sx={{ px: 1.5, py: 1, boxShadow: 3 }}>
                  <Typography variant="caption" sx={{ fontWeight: 800, display: "block", mb: 0.5 }}>{label}</Typography>
                  {payload.map((entry) => (
                    <Box key={String(entry.dataKey)} sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
                      <Box sx={{ width: 9, height: 9, borderRadius: "2px", bgcolor: entry.color, flexShrink: 0 }} />
                      <Typography variant="caption" color="text.secondary">{entry.name}</Typography>
                      <Typography variant="caption" sx={{ fontWeight: 700, ml: "auto", pl: 1.5, fontVariantNumeric: "tabular-nums" }}>
                        {format(Number(entry.value))}
                      </Typography>
                    </Box>
                  ))}
                </Paper>
              );
            }}
          />
          {series.length > 1 && (
            <Legend verticalAlign="top" align="right" height={28} iconType="square" iconSize={10}
              formatter={(value) => (
                <Typography component="span" variant="caption" sx={{ color: "text.secondary" }}>{value}</Typography>
              )} />
          )}
          {series.map((entry) => (
            <Bar key={entry.key} dataKey={entry.key} name={entry.name} fill={entry.color} radius={[0, 4, 4, 0]}
              maxBarSize={measure === "service" ? 14 : 22} isAnimationActive={false} minPointSize={2}>
              {data.map((row) => (
                <Cell key={row.id} fillOpacity={row.recommended ? 1 : 0.55} />
              ))}
              <LabelList dataKey={entry.key} position="right" offset={8}
                formatter={(value: unknown) => format(Number(value))}
                style={{ fontSize: 11.5, fontWeight: 700, fill: labelColor, fontVariantNumeric: "tabular-nums" }} />
            </Bar>
          ))}
        </BarChart>
      </ResponsiveContainer>
    </Box>
  );
}

/** El nombre del escenario para el eje: sin el código del tipo de camión, que es el mismo en todos. */
function chartLabel(result: FleetScenarioResult): string {
  if (result.kind === "CURRENT_FLEET") return t("Hoy · {{n}} camiones", { n: result.fleetSize });
  if (result.kind === "FLEET_SIZE") return t("{{n}} camiones", { n: result.requestedVehicles ?? result.fleetSize });
  const full = scenarioLabel(result);
  return full.length > 26 ? full.slice(0, 25) + "…" : full;
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function FleetSimulationChart(props: ComponentProps<typeof FleetSimulationChartView>) {
  return <WidgetBoundary label="el gráfico"><FleetSimulationChartView {...props} /></WidgetBoundary>;
}
