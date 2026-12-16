import { useTheme } from "@mui/material/styles";
import { Box } from "@mui/material";
import {
  Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from "recharts";
import type { ValueTrendPoint } from "../../shared/api/aiHubApi";
import { datavizSeries } from "../../theme";
import { EmptyState } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDate, formatMoney } from "../../lib/locale";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import type { ComponentProps } from "react";

/**
 * El dinero ahorrado por tramo (semana o mes), apilado por origen: rutas optimizadas, facturas
 * recuperadas y horas valorizadas. Un solo eje (dinero en la moneda del informe); los kilómetros y
 * el CO₂ van en sus baldosas, no aquí, porque otra escala en la misma gráfica contaría una historia
 * que los datos no cuentan. Leyenda siempre: la identidad no depende solo del color.
 */
function ValueTrendChartView({ points, currency, height = 300 }: {
  points: ValueTrendPoint[];
  currency: string;
  height?: number;
}) {
  const theme = useTheme();
  const colors = datavizSeries(theme.palette.mode === "dark" ? "dark" : "light");
  if (points.length === 0) {
    return <EmptyState title={t("Sin datos")} message={t("No hay tramos en el periodo elegido.")} />;
  }
  const data = points.map((point) => ({
    label: fmtDate(point.start),
    optimization: point.optimizationMoney ?? 0,
    recovered: point.recoveredMoney ?? 0,
    labor: point.laborMoney ?? 0,
  }));
  const series = [
    { key: "optimization", label: t("Rutas optimizadas") },
    { key: "recovered", label: t("Facturas recuperadas") },
    { key: "labor", label: t("Horas valorizadas") },
  ];
  return (
    <Box sx={{ width: "100%", height }} role="img" aria-label={t("Ahorro por tramo")}>
      <ResponsiveContainer>
        <BarChart data={data} margin={{ top: 8, right: 8, left: 8, bottom: 0 }}>
          <CartesianGrid vertical={false} stroke={theme.palette.divider} />
          <XAxis dataKey="label" tickLine={false} axisLine={false} fontSize={12} />
          <YAxis tickLine={false} axisLine={false} fontSize={12} width={72}
            tickFormatter={(value: number) => formatMoney(value, currency)} />
          <Tooltip formatter={(value) => formatMoney(Number(value), currency)} />
          <Legend />
          {series.map((entry, index) => (
            <Bar key={entry.key} dataKey={entry.key} name={entry.label} stackId="money" fill={colors[index % colors.length]}
              radius={index === series.length - 1 ? [4, 4, 0, 0] : undefined} />
          ))}
        </BarChart>
      </ResponsiveContainer>
    </Box>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function ValueTrendChart(props: ComponentProps<typeof ValueTrendChartView>) {
  return <WidgetBoundary label="el gráfico"><ValueTrendChartView {...props} /></WidgetBoundary>;
}
