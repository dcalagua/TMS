import { useTheme } from "@mui/material/styles";
import { Box, Paper, Typography } from "@mui/material";
import {
  Bar, BarChart, CartesianGrid, Cell, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from "recharts";
import type { FleetScenarioResult } from "../../shared/api/fleetSimulationApi";
import { datavizSeries } from "../../theme";
import { t } from "../../lib/i18n";
import { fmtKm, fmtMoney, fmtQuantity } from "../../lib/locale";
import { scenarioLabel } from "./fleetSimulation";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import type { ComponentProps } from "react";

export interface FleetSimulationChartProps {
  scenarios: FleetScenarioResult[];
  /** «service»: paradas tarde y sin asignar. «cost»: costo por día (o km cuando no hay costo). */
  measure: "service" | "cost";
  height?: number;
}

/**
 * Los escenarios como columnas, el recomendado resaltado (ADR-040).
 *
 * Dos gráficas y no una con dos ejes: paradas y soles no comparten escala, y un segundo eje Y
 * haría que se crucen donde el dato no se cruza. El color sigue a la serie (tarde, sin asignar,
 * costo), nunca al escenario; el recomendado se marca con opacidad plena y su etiqueta, los demás
 * quedan atenuados - así la identidad nunca depende solo del color.
 */
function FleetSimulationChartView({ scenarios, measure, height = 260 }: FleetSimulationChartProps) {
  const theme = useTheme();
  const colors = datavizSeries(theme.palette.mode === "dark" ? "dark" : "light");
  const solved = scenarios.filter((s) => s.status === "SOLVED");
  const priced = solved.length > 0 && solved.every((s) => s.estimatedCost !== null)
    && new Set(solved.map((s) => s.currency)).size === 1;
  const currency = priced ? solved[0].currency : null;

  const data = solved.map((s) => ({
    id: s.id,
    label: (s.recommended ? "★ " : "") + scenarioLabel(s),
    recommended: s.recommended,
    late: s.lateOrders,
    unplanned: s.unplannedOrders,
    value: priced ? s.estimatedCost ?? 0 : s.totalDistanceKm ?? 0,
  }));

  const series = measure === "service"
    ? [{ key: "late", name: t("Paradas tarde"), color: colors[0] }, { key: "unplanned", name: t("Sin asignar"), color: colors[1] }]
    : [{ key: "value", name: priced ? t("Costo por día") : t("Kilómetros"), color: colors[2] ?? colors[0] }];
  const format = (value: number) => measure === "service" ? fmtQuantity(value)
    : priced ? fmtMoney(value, currency) : fmtKm(value);

  return (
    <Box sx={{ width: "100%", height }} role="img"
      aria-label={measure === "service" ? t("Paradas tarde y sin asignar por escenario") : t("Costo por escenario")}>
      <ResponsiveContainer>
        <BarChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }} barGap={2}>
          <CartesianGrid strokeDasharray="3 3" vertical={false} stroke={theme.palette.divider} />
          <XAxis dataKey="label" interval={0} tickLine={false} axisLine={{ stroke: theme.palette.divider }}
            tick={{ fontSize: 11, fill: theme.palette.text.secondary }} height={40} />
          <YAxis tickLine={false} axisLine={false} width={measure === "cost" ? 72 : 36}
            allowDecimals={false} tick={{ fontSize: 11, fill: theme.palette.text.secondary }}
            tickFormatter={(value: number) => measure === "service" ? fmtQuantity(value)
              : fmtQuantity(Math.round(value))} />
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
                      <Typography variant="caption" sx={{ fontWeight: 700, ml: "auto", fontVariantNumeric: "tabular-nums" }}>
                        {format(Number(entry.value))}
                      </Typography>
                    </Box>
                  ))}
                </Paper>
              );
            }}
          />
          {series.length > 1 && (
            <Legend verticalAlign="top" align="left" height={30} iconType="square" iconSize={10}
              wrapperStyle={{ paddingLeft: 8 }}
              formatter={(value) => (
                <Typography component="span" variant="caption" sx={{ color: "text.secondary" }}>{value}</Typography>
              )} />
          )}
          {series.map((entry) => (
            <Bar key={entry.key} dataKey={entry.key} name={entry.name} fill={entry.color} radius={[4, 4, 0, 0]}
              maxBarSize={28} isAnimationActive={false}>
              {data.map((row) => (
                <Cell key={row.id} fillOpacity={row.recommended ? 1 : 0.45} />
              ))}
            </Bar>
          ))}
        </BarChart>
      </ResponsiveContainer>
    </Box>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function FleetSimulationChart(props: ComponentProps<typeof FleetSimulationChartView>) {
  return <WidgetBoundary label="el gráfico"><FleetSimulationChartView {...props} /></WidgetBoundary>;
}
