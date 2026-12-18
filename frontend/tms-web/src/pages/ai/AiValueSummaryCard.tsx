import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import { Box, Button, Card, Divider, Skeleton, Typography } from "@mui/material";
import { ChevronRightRounded, SavingsOutlined } from "@mui/icons-material";
import { aiHubKeys, fetchValueReport, type ValueReport } from "../../shared/api/aiHubApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { AI_ACCENT } from "../../shared/ui/AiInsightCard";
import { lastDays } from "../../lib/dateRange";
import { t } from "../../lib/i18n";
import { fmtDecimal, fmtKm, formatMoney } from "../../lib/locale";

function metricValue(report: ValueReport | undefined, code: string): number | null {
  const metric = report?.metrics.find((entry) => entry.code === code);
  return metric && metric.available ? metric.value : null;
}

/**
 * «Valor generado» en una tarjeta: lo que TMS y su IA ahorraron en los últimos `days` días, con el
 * enlace a la página completa donde cada cifra dice cómo se calcula. Exportada para el inicio.
 */
export function AiValueSummaryCard({ days = 30 }: { days?: number }) {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const range = lastDays(days);
  const query = useQuery({
    queryKey: aiHubKeys.value(companyId, range.from, range.to),
    queryFn: ({ signal }) => fetchValueReport(companyId, range.from, range.to, signal),
    enabled: companyId !== "",
    staleTime: 5 * 60_000,
  });
  const report = query.data;
  const co2 = metricValue(report, "CO2_AVOIDED");

  return (
    <Card variant="outlined" sx={{ borderTop: "3px solid", borderTopColor: AI_ACCENT, height: "100%" }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.25 }}>
        <SavingsOutlined sx={{ color: AI_ACCENT }} aria-hidden />
        <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 700, flex: 1 }}>
          {t("Valor generado · últimos {{n}} días", { n: days })}
        </Typography>
      </Box>
      <Divider />
      <Box sx={{ p: 2, display: "grid", gap: 1.5 }}>
        <Box>
          <Typography variant="caption" color="text.secondary">{t("Ahorro estimado")}</Typography>
          <Typography data-testid="ai-value-total" sx={{ fontSize: 32, fontWeight: 800, lineHeight: 1.1, fontVariantNumeric: "tabular-nums" }}>
            {report ? formatMoney(report.totalMoney, report.currency) : <Skeleton width={160} />}
          </Typography>
        </Box>
        <Box sx={{ display: "grid", gridTemplateColumns: "repeat(3, minmax(0, 1fr))", gap: 1 }}>
          <Figure label={t("Km ahorrados")} value={report ? fmtKm(metricValue(report, "KM_SAVED")) : null} />
          <Figure label={t("Horas ahorradas")} value={report ? `${fmtDecimal(report.totalHours, 1)} h` : null} />
          <Figure label={t("CO₂ evitado")} value={report ? (co2 === null ? "—" : `${fmtDecimal(co2, 1)} kg`) : null} />
        </Box>
        <Button
          component={RouterLink} to="/value" size="small" endIcon={<ChevronRightRounded />}
          sx={{ justifySelf: "start", textTransform: "none", color: AI_ACCENT }}
        >
          {t("Ver cómo se calcula")}
        </Button>
      </Box>
    </Card>
  );
}

function Figure({ label, value }: { label: string; value: string | null }) {
  return (
    <Box sx={{ minWidth: 0 }}>
      <Typography variant="caption" color="text.secondary" noWrap sx={{ display: "block" }}>{label}</Typography>
      <Typography variant="subtitle1" component="p" sx={{ fontWeight: 700, fontVariantNumeric: "tabular-nums" }} noWrap>
        {value ?? <Skeleton width={60} />}
      </Typography>
    </Box>
  );
}
