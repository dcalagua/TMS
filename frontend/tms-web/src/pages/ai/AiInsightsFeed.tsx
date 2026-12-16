import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import { Alert, Box, Button, Card, Chip, Divider, Typography } from "@mui/material";
import {
  AutoAwesomeRounded, ChevronRightRounded, ErrorOutlineRounded, InfoOutlined, LightbulbOutlined,
  WarningAmberRounded,
} from "@mui/icons-material";
import { aiHubKeys, fetchAiInsights, type AiInsight, type InsightSeverity } from "../../shared/api/aiHubApi";
import { describeApiError } from "../../shared/api/problemMessages";
import type { ApiError } from "../../shared/api/httpClient";
import { useCompany } from "../../shared/company/CompanyContext";
import { AI_ACCENT } from "../../shared/ui/AiInsightCard";
import { askAi } from "../../shared/ui/askAiBus";
import { EmptyState, LoadingState } from "../../shared/ui/components/states";
import { t } from "../../lib/i18n";
import { formatMoney } from "../../lib/locale";
import { insightQuestion, insightText, insightTitle } from "./aiHubText";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import type { ComponentProps } from "react";

const SEVERITY_ICON: Record<InsightSeverity, typeof InfoOutlined> = {
  CRITICAL: ErrorOutlineRounded,
  HIGH: WarningAmberRounded,
  MEDIUM: InfoOutlined,
  LOW: InfoOutlined,
};

const SEVERITY_COLOR: Record<InsightSeverity, string> = {
  CRITICAL: "error.main",
  HIGH: "warning.main",
  MEDIUM: "info.main",
  LOW: "text.secondary",
};

const SEVERITY_LABEL: Record<InsightSeverity, string> = {
  CRITICAL: "Crítico",
  HIGH: "Alto",
  MEDIUM: "Medio",
  LOW: "Bajo",
};

/**
 * Los avisos proactivos del día (Centro de IA): lo que conviene mirar ahora, de cada familia que la
 * persona puede leer. Cada uno con «Ver» (la pantalla donde se trabaja) y «Preguntar a la IA», que
 * abre «Pregúntale al TMS» con la pregunta escrita - sin enviarla.
 *
 * Exportado para que el inicio pueda incrustarlo: no depende de la página que lo contiene.
 */
function AiInsightsFeedView({ limit = 12, dense = false }: { limit?: number; dense?: boolean }) {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const query = useQuery({
    queryKey: aiHubKeys.insights(companyId),
    queryFn: ({ signal }) => fetchAiInsights(companyId, signal),
    enabled: companyId !== "",
    staleTime: 60_000,
  });

  const recoverable = Object.entries(query.data?.recoverable ?? {});
  const insights = (query.data?.insights ?? []).slice(0, limit);

  return (
    <Card variant="outlined" sx={{ borderTop: "3px solid", borderTopColor: AI_ACCENT, height: "100%" }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.25 }}>
        <LightbulbOutlined sx={{ color: AI_ACCENT }} aria-hidden />
        <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 700, flex: 1 }}>
          {t("Avisos de hoy")}
        </Typography>
        {recoverable.length > 0 && (
          <Chip
            size="small" color="success" variant="outlined"
            label={t("Recuperable: {{amount}}", {
              amount: recoverable.map(([currency, amount]) => formatMoney(amount, currency)).join(" · "),
            })}
          />
        )}
      </Box>
      <Divider />
      {query.isLoading && <LoadingState minHeight={160} label={t("Buscando qué mirar hoy…")} />}
      {query.isError && (
        <Alert severity="warning" sx={{ m: 2 }}>{describeApiError(query.error as ApiError)}</Alert>
      )}
      {query.data && insights.length === 0 && (
        <EmptyState title={t("Nada urgente")} message={t("No hay avisos para hoy en lo que usted puede ver.")} />
      )}
      {insights.length > 0 && (
        <Box component="ul" sx={{ listStyle: "none", m: 0, p: 0 }} aria-label={t("Avisos de hoy")}>
          {insights.map((insight, index) => (
            <InsightRow key={`${insight.kind}-${insight.reference}-${index}`} insight={insight} dense={dense} />
          ))}
        </Box>
      )}
      {query.data && query.data.unavailable.length > 0 && !dense && (
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", px: 2, py: 1 }}>
          {t("Algunas fuentes no se muestran porque su usuario no tiene permiso para verlas.")}
        </Typography>
      )}
    </Card>
  );
}

function InsightRow({ insight, dense }: { insight: AiInsight; dense: boolean }) {
  const Icon = SEVERITY_ICON[insight.severity] ?? InfoOutlined;
  return (
    <Box
      component="li" data-testid="ai-insight"
      sx={{
        display: "flex", gap: 1.25, alignItems: "flex-start", px: 2, py: dense ? 1 : 1.25,
        borderBottom: "1px solid", borderColor: "divider", "&:last-of-type": { borderBottom: "none" },
      }}
    >
      <Icon sx={{ color: SEVERITY_COLOR[insight.severity], mt: 0.25, fontSize: 20 }} aria-hidden />
      <Box sx={{ flex: 1, minWidth: 0 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, flexWrap: "wrap" }}>
          <Typography variant="body2" sx={{ fontWeight: 700 }}>{insightTitle(insight)}</Typography>
          <Chip
            size="small" label={t(SEVERITY_LABEL[insight.severity])}
            sx={{ height: 18, fontSize: 11, color: SEVERITY_COLOR[insight.severity] }} variant="outlined"
          />
        </Box>
        <Typography variant="body2" color="text.secondary" sx={{ mt: 0.25 }}>{insightText(insight)}</Typography>
        <Box sx={{ display: "flex", gap: 0.75, mt: 0.75, flexWrap: "wrap" }}>
          {insight.link && (
            <Button
              size="small" variant="outlined" component={RouterLink} to={insight.link}
              endIcon={<ChevronRightRounded />} sx={{ textTransform: "none", py: 0.1 }}
            >
              {t("Ver")}
            </Button>
          )}
          <Button
            size="small" startIcon={<AutoAwesomeRounded sx={{ fontSize: 16 }} />}
            onClick={() => askAi(insightQuestion(insight))}
            sx={{ textTransform: "none", py: 0.1, color: AI_ACCENT }}
          >
            {t("Preguntar a la IA")}
          </Button>
        </Box>
      </Box>
    </Box>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function AiInsightsFeed(props: ComponentProps<typeof AiInsightsFeedView>) {
  return <WidgetBoundary label="el panel de IA"><AiInsightsFeedView {...props} /></WidgetBoundary>;
}
