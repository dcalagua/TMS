import { useQuery } from "@tanstack/react-query";
import { Alert, Box, LinearProgress, Rating, Typography } from "@mui/material";
import { SentimentSatisfiedAltRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchDeliverySurveySummary, type DeliverySurveySummary } from "../../shared/api/customerNotificationsApi";
import { AppCard, LoadingState, SectionHeader } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtDecimal, fmtQuantity } from "../../lib/locale";
import { formatScore } from "../settings/customerNotifications";

const STARS = ["5", "4", "3", "2", "1"] as const;

/**
 * «Satisfacción de entrega» en Reportes y KPIs (ADR-032): lo que los clientes contestaron en el enlace
 * de seguimiento después de recibir su pedido. Un 5 es promotor, un 4 neutro y de 1 a 3 detractor; el
 * puntaje es el porcentaje de promotores menos el de detractores, calculado por el backend.
 */
export function DeliverySatisfactionSection({ companyId, from, to }: { companyId: string; from: string; to: string }) {
  const query = useQuery({
    queryKey: ["delivery-survey-summary", companyId, from, to],
    queryFn: ({ signal }) => fetchDeliverySurveySummary(companyId, { from, to }, signal),
    enabled: companyId !== "" && from !== "" && to !== "",
  });

  return (
    <Box component="section" aria-label={t("Satisfacción de entrega")} sx={{ mb: 3 }}>
      <SectionHeader title={t("Satisfacción de entrega")} level={2} />
      {query.isPending ? (
        <LoadingState minHeight={120} />
      ) : query.isError ? (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      ) : query.data.count === 0 ? (
        <AppCard>
          <Typography variant="body2" color="text.secondary">
            {t("Todavía no hay encuestas en este periodo. El cliente la responde desde el enlace de seguimiento cuando recibe su pedido.")}
          </Typography>
        </AppCard>
      ) : (
        <SatisfactionBody summary={query.data} />
      )}
    </Box>
  );
}

function SatisfactionBody({ summary }: { summary: DeliverySurveySummary }) {
  const max = Math.max(1, ...STARS.map((star) => summary.distribution[star] ?? 0));
  return (
    <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", md: "minmax(0,1fr) minmax(0,1fr) minmax(0,1.4fr)" } }}>
      <AppCard>
        <Typography variant="overline" color="text.secondary" component="p">{t("Calificación promedio")}</Typography>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.5, flexWrap: "wrap" }}>
          <Typography variant="h3" component="p" sx={{ fontWeight: 800, fontVariantNumeric: "tabular-nums" }}>
            {summary.averageRating === null ? "—" : fmtDecimal(summary.averageRating, 1)}
          </Typography>
          <Rating value={summary.averageRating ?? 0} precision={0.1} readOnly
            aria-label={t("{{value}} de 5 estrellas", { value: summary.averageRating === null ? "-" : fmtDecimal(summary.averageRating, 1) })} />
        </Box>
        <Typography variant="body2" color="text.secondary">
          {t("{{n}} respuestas", { n: fmtQuantity(summary.count) })}
        </Typography>
        <Box sx={{ mt: 2, display: "flex", alignItems: "center", gap: 1 }}>
          <SentimentSatisfiedAltRounded color="success" aria-hidden />
          <Typography variant="body2">
            {t("Puntaje de recomendación")}: <strong>{formatScore(summary.score)}</strong>
          </Typography>
        </Box>
        <Typography variant="caption" color="text.secondary" component="p">
          {t("{{p}} promotores · {{n}} neutros · {{d}} detractores", {
            p: fmtQuantity(summary.promoters), n: fmtQuantity(summary.passives), d: fmtQuantity(summary.detractors),
          })}
        </Typography>
      </AppCard>

      <AppCard>
        <Typography variant="overline" color="text.secondary" component="p">{t("Distribución")}</Typography>
        <Box component="ul" aria-label={t("Distribución de calificaciones")} sx={{ listStyle: "none", p: 0, m: 0, display: "grid", gap: 0.75 }}>
          {STARS.map((star) => {
            const value = summary.distribution[star] ?? 0;
            return (
              <Box component="li" key={star} sx={{ display: "grid", gridTemplateColumns: "36px 1fr 40px", alignItems: "center", gap: 1 }}>
                <Typography variant="body2" sx={{ fontVariantNumeric: "tabular-nums" }}>{star} ★</Typography>
                <LinearProgress
                  variant="determinate" value={(value / max) * 100}
                  aria-label={t("{{star}} estrellas: {{n}}", { star, n: value })}
                  color={star === "5" ? "success" : star === "4" ? "info" : "warning"}
                  sx={{ height: 8, borderRadius: 4 }}
                />
                <Typography variant="body2" sx={{ textAlign: "right", fontVariantNumeric: "tabular-nums" }}>{fmtQuantity(value)}</Typography>
              </Box>
            );
          })}
        </Box>
      </AppCard>

      <AppCard>
        <Typography variant="overline" color="text.secondary" component="p">{t("Comentarios recientes")}</Typography>
        {summary.recent.filter((entry) => entry.comment).length === 0 ? (
          <Typography variant="body2" color="text.secondary">{t("Sin comentarios en este periodo.")}</Typography>
        ) : (
          <Box component="ul" sx={{ listStyle: "none", p: 0, m: 0, display: "grid", gap: 1.25 }}>
            {summary.recent.filter((entry) => entry.comment).slice(0, 5).map((entry) => (
              <Box component="li" key={`${entry.orderId}-${entry.createdAt}`}>
                <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
                  <Rating value={entry.rating} readOnly size="small" aria-label={t("{{value}} de 5 estrellas", { value: entry.rating })} />
                  <Typography variant="caption" color="text.secondary">{entry.orderNumber} · {fmtDateTime(entry.createdAt)}</Typography>
                </Box>
                <Typography variant="body2" sx={{ overflowWrap: "anywhere" }}>«{entry.comment}»</Typography>
              </Box>
            ))}
          </Box>
        )}
      </AppCard>
    </Box>
  );
}
