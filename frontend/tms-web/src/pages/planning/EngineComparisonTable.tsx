import { useQuery } from "@tanstack/react-query";
import {
  Alert, Box, Chip, LinearProgress, Paper, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography,
} from "@mui/material";
import { compareEngines } from "../../shared/api/routeOptimizationApi";
import { bestByKm } from "../trips/routeOptimization/sequenceUtils";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { dataTableSx } from "../../shared/ui/components";
import { fmtKm, fmtMinutes, fmtNumber, fmtQuantity } from "../../lib/locale";
import { t } from "../../lib/i18n";
import { PLANNING_ENGINE_LABEL, type PlanningEngineName } from "../../shared/api/planningApi";

export interface EngineComparisonTableProps {
  companyId: string;
  runId: string;
  engines: string[];
  /** El motor seleccionado en el drawer, resaltado en la tabla. */
  selected: string;
}

/**
 * Los motores de planificación comparados sobre el mismo día y medidos con la misma regla
 * (ADR-034, `GET /planning/runs/{id}/auto-plan/comparison`): kilómetros, viajes, utilización y
 * pedidos con retraso, y el ahorro de kilómetros frente a `HEURISTIC_V1`.
 *
 * Es la respuesta a «¿cuánto ahorra el optimizador hoy?» con los pedidos y la flota de hoy, no con
 * una cifra de folleto. No escribe nada.
 */
/**
 * Dentro del panel de planificación la tabla tiene ~700 px para ocho columnas: las cabeceras se
 * parten en dos renglones en vez de cortarse («SIN ASIG…»), y el motor ocupa lo justo.
 */
const ENGINE_TABLE_SX = {
  "& thead tr th": { whiteSpace: "normal", lineHeight: 1.25, verticalAlign: "bottom" },
  "& td, & th": { px: 1.25 },
} as const;

export function EngineComparisonTable({ companyId, runId, engines, selected }: EngineComparisonTableProps) {
  const comparison = useQuery({
    queryKey: ["auto-plan-comparison", companyId, runId, engines.join(",")],
    queryFn: ({ signal }) => compareEngines(companyId, runId, engines, signal),
    staleTime: Infinity,
    refetchOnWindowFocus: false,
  });

  if (comparison.isPending) {
    return (
      <Box>
        <LinearProgress aria-label={t("Comparando motores")} />
        <Typography variant="caption" color="text.secondary">{t("Comparando motores sobre los pedidos de este día...")}</Typography>
      </Box>
    );
  }
  if (comparison.isError) {
    return <Alert severity="warning">{describeApiError(comparison.error as ApiError)}</Alert>;
  }
  const rows = comparison.data.engines;
  const best = bestByKm(rows);

  return (
    <TableContainer component={Paper} variant="outlined">
      <Table size="small" sx={{ ...(dataTableSx as object), ...ENGINE_TABLE_SX }} aria-label={t("Comparación de motores")}>
        <TableHead>
          <TableRow>
            <TableCell>{t("Motor")}</TableCell>
            <TableCell className="numeric-col">{t("Kilómetros")}</TableCell>
            <TableCell className="numeric-col">{t("Ahorro")}</TableCell>
            <TableCell className="numeric-col">{t("Viajes")}</TableCell>
            <TableCell className="numeric-col">{t("Uso peso")}</TableCell>
            <TableCell className="numeric-col">{t("Horas")}</TableCell>
            <TableCell className="numeric-col">{t("Con retraso")}</TableCell>
            <TableCell className="numeric-col">{t("Sin asignar")}</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((row) => (
            <TableRow key={row.engine} selected={row.engine === selected}>
              <TableCell sx={{ fontWeight: 700 }}>
                <Box sx={{ display: "flex", gap: 0.75, alignItems: "center", flexWrap: "wrap" }}>
                  {t(PLANNING_ENGINE_LABEL[row.engine as PlanningEngineName] ?? row.engine)}
                  {best === row.engine && rows.length > 1 && (
                    <Chip size="small" color="success" label={t("Menos km")} />
                  )}
                </Box>
              </TableCell>
              <TableCell className="numeric-col">{fmtKm(row.totalDistanceKm)}</TableCell>
              <TableCell className="numeric-col" sx={{
                fontWeight: 800, color: (row.distanceSavingPercent ?? 0) > 0 ? "success.main" : undefined,
              }}>
                {row.distanceSavingPercent === null ? "—" : `${fmtNumber(row.distanceSavingPercent, { maximumFractionDigits: 1 })} %`}
              </TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.trips)}</TableCell>
              <TableCell className="numeric-col">
                {row.weightUtilizationPercent === null ? "—" : `${fmtNumber(row.weightUtilizationPercent, { maximumFractionDigits: 1 })} %`}
              </TableCell>
              <TableCell className="numeric-col">{fmtMinutes(row.totalDurationMinutes)}</TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.lateOrders)}</TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.unplannedOrders)}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      {rows.some((row) => row.distanceEstimated) && (
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", px: 2, py: 1 }}>
          {t("Distancias estimadas por coordenadas. Todas las filas usan la misma regla, así que la comparación es válida.")}
        </Typography>
      )}
    </TableContainer>
  );
}
