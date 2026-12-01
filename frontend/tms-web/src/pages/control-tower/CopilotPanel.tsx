import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { Alert, Box, Button, Typography } from "@mui/material";
import { AutoAwesomeRounded, CheckCircleOutlineRounded, ChevronRightRounded } from "@mui/icons-material";
import { CAPABILITY } from "../../shared/api/meApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchControlTowerBriefing, type BriefingFindingView } from "../../shared/api/intelligenceApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { AI_ACCENT, AiInsightCard } from "../../shared/ui/AiInsightCard";
import { StatusChip } from "../../shared/ui/components";
import { t, tp } from "../../lib/i18n";
import { fmtTime } from "../../lib/locale";
import { R } from "../../theme";
import {
  SEVERITY_TONE, aiStatusMessage, findingAction, findingTitle, itemLabel, severityLabel,
} from "./copilotFindings";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import type { ComponentProps } from "react";

/** Cuántos elementos se enseñan por hallazgo; el resto está en la pantalla a la que lleva "Ir". */
const ITEMS_SHOWN = 3;

/**
 * IA-1: el copiloto de la torre de control (ADR-035), arriba de la torre.
 *
 * Los hallazgos los deciden reglas en el servidor y se pintan siempre, con o sin IA. La IA solo
 * redacta el "resumen del turno" y, por hallazgo, por qué importa y qué hacer; si no está, se ve la
 * acción por defecto de cada hallazgo y un aviso que dice por qué no hay texto.
 *
 * No se refresca solo como la torre: cada narración cuesta tokens. El servidor la guarda por
 * situación, así que dos personas mirando el mismo problema leen el mismo texto.
 */
function CopilotPanelView({ date }: { date?: string }) {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const allowed = hasCapability(CAPABILITY.AI_COPILOT_VIEW);

  const query = useQuery({
    queryKey: ["intelligence", "briefing", companyId, date ?? ""],
    queryFn: ({ signal }) => fetchControlTowerBriefing(companyId, date || undefined, signal),
    enabled: allowed && companyId !== "",
    retry: false,
    staleTime: 5 * 60_000,
  });

  if (!allowed) return null;
  const briefing = query.data;

  return (
    <AiInsightCard
      title={t("Copiloto IA · resumen del turno")}
      aiText={briefing?.summary ?? null}
      statusMessage={briefing ? aiStatusMessage(briefing.aiStatus) : null}
      model={briefing?.aiModel}
      cached={briefing?.aiCached}
      loading={query.isFetching}
      onRegenerate={() => void query.refetch()}
      actions={briefing && (
        <Typography variant="caption" color="text.secondary" sx={{ display: { xs: "none", sm: "block" } }}>
          {t("Calculado a las {{time}}", { time: fmtTime(briefing.generatedAt) })}
        </Typography>
      )}
    >
      {query.isError && (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      )}
      {briefing && briefing.findings.length === 0 && (
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, color: "success.main" }}>
          <CheckCircleOutlineRounded fontSize="small" />
          <Typography variant="body2">{t("Sin hallazgos: la operación del día está bajo control.")}</Typography>
        </Box>
      )}
      {briefing && briefing.findings.length > 0 && (
        <Box component="ol" sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1 }}>
          {briefing.findings.map((finding) => <FindingRow key={finding.code} finding={finding} />)}
        </Box>
      )}
    </AiInsightCard>
  );
}

function FindingRow({ finding }: { finding: BriefingFindingView }) {
  const shown = finding.items.slice(0, ITEMS_SHOWN);
  const more = finding.count - shown.length;
  return (
    <Box
      component="li"
      data-testid={`finding-${finding.code}`}
      sx={{
        p: 1.25, border: "1px solid", borderColor: "divider", borderRadius: `${R.md}px`,
        display: "grid", gridTemplateColumns: { xs: "1fr", md: "minmax(0, 1fr) auto" }, gap: 1, alignItems: "start",
      }}
    >
      <Box sx={{ minWidth: 0 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
          <StatusChip label={severityLabel(finding.severity)} tone={SEVERITY_TONE[finding.severity]} />
          <Typography variant="body2" sx={{ fontWeight: 700 }}>{findingTitle(finding.code)}</Typography>
          <Typography variant="body2" color="text.secondary">({finding.count})</Typography>
        </Box>
        {finding.whyItMatters && (
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, display: "flex", gap: 0.5 }}>
            <AutoAwesomeRounded sx={{ fontSize: 14, mt: "3px", color: AI_ACCENT }} aria-label={t("Generado por IA")} />
            <span>{finding.whyItMatters}</span>
          </Typography>
        )}
        <Typography variant="body2" sx={{ mt: 0.5 }}>
          <Box component="span" sx={{ fontWeight: 600 }}>{t("Qué hacer")}: </Box>
          {findingAction(finding)}
        </Typography>
        {shown.length > 0 && (
          <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75, mt: 0.75 }}>
            {shown.map((item, index) => (
              item.link ? (
                <Box
                  key={`${item.reference}-${index}`} component={Link} to={item.link}
                  sx={{ typography: "caption", color: "primary.main", textDecoration: "none", "&:hover": { textDecoration: "underline" } }}
                >
                  {itemLabel(finding.code, item)}
                </Box>
              ) : (
                <Typography key={`${item.reference}-${index}`} variant="caption" color="text.secondary">
                  {itemLabel(finding.code, item)}
                </Typography>
              )
            ))}
            {more > 0 && (
              <Typography variant="caption" color="text.secondary">
                {tp(more, "y {{count}} más", "y {{count}} más")}
              </Typography>
            )}
          </Box>
        )}
      </Box>
      {finding.link && (
        <Button
          component={Link} to={finding.link} size="small" variant="outlined" endIcon={<ChevronRightRounded />}
          sx={{ justifySelf: { xs: "start", md: "end" } }}
        >
          {t("Ir")}
        </Button>
      )}
    </Box>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function CopilotPanel(props: ComponentProps<typeof CopilotPanelView>) {
  return <WidgetBoundary label="el panel de IA"><CopilotPanelView {...props} /></WidgetBoundary>;
}
