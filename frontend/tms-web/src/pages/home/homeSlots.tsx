import { useQuery } from "@tanstack/react-query";
import { Box } from "@mui/material";
import { aiHubKeys, fetchValueReport } from "../../shared/api/aiHubApi";
import { CAPABILITY } from "../../shared/api/meApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { lastDays } from "../../lib/dateRange";
import { AiInsightsFeed } from "../ai/AiInsightsFeed";
import { AiValueSummaryCard } from "../ai/AiValueSummaryCard";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";

/** El periodo de «Valor generado» en el inicio: el mismo que la tarjeta por defecto, misma caché. */
const VALUE_DAYS = 30;

/**
 * Los widgets del Centro de IA en el inicio (diseño v2 + ADR-035, adenda «AI hub»):
 * `AiValueSummaryCard` — lo que TMS y su IA ahorraron — y `AiInsightsFeed` — el hilo de hallazgos.
 *
 * Solo con `AI_COPILOT_VIEW`, igual que sus pantallas (`/ai`, `/value`): sin la capability no se
 * pintan ni se piden.
 */
function HomeAiWidgetsView() {
  const { hasCapability, status } = useCompany();
  if (status !== "ready" || !hasCapability(CAPABILITY.AI_COPILOT_VIEW)) return null;
  return (
    <Box
      component="section"
      data-slot="ai-value"
      sx={{ display: "grid", gap: 2, alignItems: "start", gridTemplateColumns: { xs: "1fr", lg: "minmax(0,1fr) minmax(0,1.2fr)" } }}
    >
      <AiValueSummaryCard days={VALUE_DAYS} />
      <AiInsightsFeed limit={5} dense />
    </Box>
  );
}

/**
 * Los KPI de valor que el inicio enseña en su fila: «Km ahorrados» sale del informe de «Valor
 * generado» (métrica `KM_SAVED`), con la misma clave de caché que `AiValueSummaryCard`, así que la
 * tarjeta y la cifra no cuestan dos consultas. `undefined` = sin acceso: la tarjeta dice dónde se
 * mide en lugar de inventarse una cifra; `null` = el backend no pudo medirla en el periodo.
 */
export function useHomeValueKpis(): { kmSaved: number | null | undefined; loading: boolean } {
  const { selected, status, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const allowed = status === "ready" && companyId !== "" && hasCapability(CAPABILITY.AI_COPILOT_VIEW);
  const range = lastDays(VALUE_DAYS);
  const query = useQuery({
    queryKey: aiHubKeys.value(companyId, range.from, range.to),
    queryFn: ({ signal }) => fetchValueReport(companyId, range.from, range.to, signal),
    enabled: allowed,
    staleTime: 5 * 60_000,
    retry: false,
  });
  if (!allowed || query.isError) return { kmSaved: undefined, loading: false };
  const metric = query.data?.metrics.find((entry) => entry.code === "KM_SAVED");
  return {
    kmSaved: query.data ? (metric && metric.available ? metric.value : null) : undefined,
    loading: query.isPending,
  };
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function HomeAiWidgets() {
  return <WidgetBoundary label="el panel de IA"><HomeAiWidgetsView /></WidgetBoundary>;
}
