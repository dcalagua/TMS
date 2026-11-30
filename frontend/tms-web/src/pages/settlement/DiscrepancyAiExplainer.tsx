import { useMutation } from "@tanstack/react-query";
import { Alert, Box, Button, Typography } from "@mui/material";
import { AutoAwesomeRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  explainDiscrepancy, type DiscrepancyExplanationView, type DiscrepancyRecommendation,
} from "../../shared/api/intelligenceApi";
import { AI_ACCENT, AiInsightCard } from "../../shared/ui/AiInsightCard";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import type { StatusTone } from "../../theme";
import { aiStatusMessage } from "../control-tower/copilotFindings";

const RECOMMENDATION: Record<DiscrepancyRecommendation, { label: string; tone: StatusTone }> = {
  APPROVE: { label: "Aceptar la diferencia", tone: "done" },
  REJECT: { label: "Rechazar", tone: "overdue" },
  REQUEST_CREDIT_NOTE: { label: "Pedir nota de crédito", tone: "inProgress" },
  INVESTIGATE: { label: "Investigar antes de decidir", tone: "open" },
};

const BASELINE_REASON: Record<string, string> = {
  OVERBILLED: "El transportista facturó por encima de lo esperado.",
  UNDERBILLED: "El transportista facturó por debajo de lo esperado.",
  DUPLICATE: "La factura parece duplicada.",
  CURRENCY_MISMATCH: "La moneda de la factura no coincide con la esperada.",
  NO_TRIP_MATCH: "La línea no coincide con ningún envío.",
  NOT_RATED: "El envío no tiene costo esperado (sin tarifa).",
  PENALTY_REVIEW: "Hay una penalidad que revisar.",
  NO_DIFFERENCE: "No hay diferencia de importe que explicar.",
  ALREADY_RESOLVED: "La diferencia ya fue resuelta.",
};

const CONFIDENCE: Record<string, string> = { LOW: "baja", MEDIUM: "media", HIGH: "alta" };

function recommendationLabel(value: DiscrepancyRecommendation): string {
  return t(RECOMMENDATION[value]?.label ?? value);
}

/**
 * IA-3: "Explicar con IA" en una diferencia de factura (ADR-030). Quien lo monta decide si se
 * ve (`AI_COPILOT_VIEW`); el servidor vuelve a exigir el permiso.
 *
 * Recomienda y no toca nada: la decisión sigue en los botones Aceptar / Rechazar de la diferencia,
 * con los permisos de quien los pulsa. Siempre enseña la recomendación por reglas; la de la IA va
 * al lado, con su confianza, y si las dos no coinciden eso ya es información para quien decide.
 */
export function DiscrepancyAiExplainer({ companyId, discrepancyId }: { companyId: string; discrepancyId: string }) {
  const mutation = useMutation({ mutationFn: () => explainDiscrepancy(companyId, discrepancyId) });

  if (mutation.isIdle) {
    return (
      <Button
        size="small" variant="text" startIcon={<AutoAwesomeRounded />} onClick={() => mutation.mutate()}
        sx={{ color: AI_ACCENT, alignSelf: "start" }}
      >
        {t("Explicar con IA")}
      </Button>
    );
  }

  const error = mutation.error as ApiError | null;
  const explanation = mutation.data;
  return (
    <Box sx={{ mt: 1 }}>
      <AiInsightCard
        title={t("Explicación IA")}
        aiText={explanation?.summary ?? null}
        statusMessage={explanation ? aiStatusMessage(explanation.aiStatus) : null}
        model={explanation?.aiModel}
        cached={explanation?.aiCached}
        loading={mutation.isPending}
        onRegenerate={() => mutation.mutate()}
      >
        {error && (
          <Alert severity="warning">
            {error.status === 429
              ? t("Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.")
              : describeApiError(error)}
          </Alert>
        )}
        {explanation && <ExplanationBody explanation={explanation} />}
      </AiInsightCard>
    </Box>
  );
}

function ExplanationBody({ explanation }: { explanation: DiscrepancyExplanationView }) {
  const baseline = RECOMMENDATION[explanation.baselineRecommendation];
  return (
    <Box sx={{ display: "grid", gap: 1 }}>
      {explanation.likelyCauses.length > 0 && (
        <Box>
          <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 700 }}>{t("Causas probables")}</Typography>
          <Box component="ul" sx={{ m: 0, pl: 2.5 }}>
            {explanation.likelyCauses.map((cause) => (
              <Typography component="li" variant="body2" key={cause}>{cause}</Typography>
            ))}
          </Box>
        </Box>
      )}
      <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1, alignItems: "center" }}>
        {explanation.recommendation && (
          <>
            <Typography variant="body2" sx={{ fontWeight: 700 }}>{t("Sugerencia IA")}:</Typography>
            <StatusChip
              label={recommendationLabel(explanation.recommendation)}
              tone={RECOMMENDATION[explanation.recommendation]?.tone ?? "neutral"}
            />
            {explanation.confidence && (
              <Typography variant="caption" color="text.secondary">
                {t("confianza {{level}}", { level: t(CONFIDENCE[explanation.confidence] ?? explanation.confidence) })}
              </Typography>
            )}
          </>
        )}
      </Box>
      <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1, alignItems: "center" }}>
        <Typography variant="body2" color="text.secondary">{t("Por reglas")}:</Typography>
        <StatusChip label={recommendationLabel(explanation.baselineRecommendation)} tone={baseline?.tone ?? "neutral"} />
        <Typography variant="caption" color="text.secondary">
          {t(BASELINE_REASON[explanation.baselineReason] ?? explanation.baselineReason)}
        </Typography>
      </Box>
      <Typography variant="caption" color="text.secondary">
        {t("Es una recomendación: la decisión la toma usted con los botones Aceptar o Rechazar.")}
      </Typography>
    </Box>
  );
}
