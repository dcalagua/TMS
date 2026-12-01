import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import {
  Alert, Box, Button, Table, TableBody, TableCell, TableHead, TableRow, Typography,
} from "@mui/material";
import { RefreshRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  delayRiskKeys, fetchDelayRiskBacktest, fetchDelayRiskTrips, fitDelayRisk, type RiskBand,
} from "../../shared/api/delayRiskApi";
import { AiInsightCard } from "../../shared/ui/AiInsightCard";
import { KeyFacts, LoadingState } from "../../shared/ui/components";
import { bandLabel } from "../../shared/ui/delayRisk";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtNumber, today } from "../../lib/locale";
import { addDays } from "../../lib/dateRange";

const pct = (value: number | null) => (value == null ? "-" : `${Math.round(value * 100)} %`);

/**
 * IA-8 en la configuración de IA (ADR-036): de dónde salen las predicciones de riesgo de retraso, su
 * calibración honesta (entrenada con los días anteriores al periodo y comparada con lo que pasó) y,
 * para quien administra la IA, «Recalcular ahora». Nada aquí cambia un viaje ni avisa a un cliente.
 */
export function DelayRiskCard({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const [fitting, setFitting] = useState(false);
  const to = addDays(today(), -1);
  const from = addDays(to, -29);

  const modelQuery = useQuery({
    // Solo la ficha del modelo: sin paradas (E2), y la misma clave que el mapa en vivo.
    queryKey: delayRiskKeys.trips(companyId, null, { stops: false }),
    queryFn: ({ signal }) => fetchDelayRiskTrips(companyId, null, signal, { stops: false }),
    enabled: companyId !== "",
    retry: false,
  });
  const backtestQuery = useQuery({
    queryKey: delayRiskKeys.backtest(companyId, from, to),
    queryFn: ({ signal }) => fetchDelayRiskBacktest(companyId, from, to, signal),
    enabled: companyId !== "",
    retry: false,
    staleTime: 10 * 60_000,
  });

  async function refit() {
    const ok = await confirmDialog({
      title: t("¿Recalcular el modelo de riesgo?"),
      text: t("Se vuelve a aprender de las paradas atendidas de los últimos meses. Reemplaza el modelo actual; no cambia ningún viaje."),
      confirmLabel: t("Recalcular ahora"),
    });
    if (!ok) return;
    setFitting(true);
    try {
      const fit = await fitDelayRisk(companyId);
      void queryClient.invalidateQueries({ queryKey: ["intelligence", "delay-risk"] });
      void queryClient.invalidateQueries({ queryKey: ["intelligence", "briefing"] });
      notifySuccess(t("Modelo recalculado"), t("Aprendido de {{count}} paradas del historial de la empresa.", { count: fit.sampleSize }));
    } catch (error) {
      notifyError(t("No se pudo recalcular"), describeApiError(error as ApiError));
    } finally {
      setFitting(false);
    }
  }

  const model = modelQuery.data?.model;
  const backtest = backtestQuery.data;
  return (
    <AiInsightCard
      title={t("Riesgo de retraso predictivo")}
      actions={canManage ? (
        <Button size="small" variant="outlined" startIcon={<RefreshRounded />} disabled={fitting} onClick={() => void refit()}>
          {t("Recalcular ahora")}
        </Button>
      ) : undefined}
    >
      <Typography variant="body2" color="text.secondary">
        {t("Un modelo estadístico aprendido de las paradas atendidas de la empresa estima, para cada parada pendiente, la probabilidad de llegar después del cierre de su ventana y por qué. Sin historial suficiente responde la regla sobre la ETA. Nunca mueve un estado ni avisa a un cliente.")}
      </Typography>
      {modelQuery.isPending ? <LoadingState minHeight={60} /> : modelQuery.isError ? (
        <Alert severity="warning">{describeApiError(modelQuery.error as ApiError)}</Alert>
      ) : model && (
        <KeyFacts columns={3} items={[
          { label: t("Origen de la predicción"), value: model.provenance === "HISTORY" ? t("Historial") : t("Regla") },
          { label: t("Muestra"), value: `${fmtNumber(model.sampleSize)} / ${fmtNumber(model.minSamples)}` },
          { label: t("Último ajuste"), value: model.fittedAt ? fmtDateTime(model.fittedAt) : t("Nunca") },
        ]} />
      )}

      <Box>
        <Typography variant="subtitle2" sx={{ fontWeight: 800 }}>{t("Calibración de los últimos 30 días")}</Typography>
        <Typography variant="caption" color="text.secondary" component="div" sx={{ mb: 1 }}>
          {t("Entrenado con los días anteriores al periodo; se compara lo predicho con lo que pasó.")}
        </Typography>
        {backtestQuery.isPending ? <LoadingState minHeight={60} /> : backtestQuery.isError ? (
          <Alert severity="warning">{describeApiError(backtestQuery.error as ApiError)}</Alert>
        ) : backtest && backtest.calibration.stops === 0 ? (
          <Typography variant="body2" color="text.secondary">{t("Sin paradas atendidas en el periodo.")}</Typography>
        ) : backtest && (
          <>
            <Table size="small" aria-label={t("Calibración de los últimos 30 días")}>
              <TableHead>
                <TableRow>
                  <TableCell>{t("Banda")}</TableCell>
                  <TableCell align="right">{t("Paradas")}</TableCell>
                  <TableCell align="right">{t("Predicho")}</TableCell>
                  <TableCell align="right">{t("Real")}</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {backtest.calibration.bands.map((band) => (
                  <TableRow key={band.label}>
                    <TableCell>{bandLabel(band.label as RiskBand)}</TableCell>
                    <TableCell align="right">{fmtNumber(band.stops)}</TableCell>
                    <TableCell align="right">{pct(band.meanPredicted)}</TableCell>
                    <TableCell align="right">{pct(band.actualRate)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
            <Typography variant="caption" color="text.secondary" component="div" sx={{ mt: 0.75 }}>
              {t("Brier del modelo")}: {backtest.calibration.brierScore ?? "-"} · {t("Brier de la media")}: {backtest.calibration.baseRateBrier ?? "-"}
              {" · "}{backtest.provenance === "HISTORY" ? t("Historial") : t("Regla")}
            </Typography>
          </>
        )}
      </Box>
    </AiInsightCard>
  );
}
