import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import {
  Alert, Box, Button, Card, Chip, Divider, FormControlLabel, LinearProgress, Switch, Table, TableBody, TableCell,
  TableHead, TableRow, Tooltip, Typography,
} from "@mui/material";
import {
  AutoAwesomeRounded, ChevronRightRounded, InsightsRounded, NotificationsActiveOutlined, PowerSettingsNewRounded,
  PsychologyOutlined, RadarOutlined, SavingsOutlined, TipsAndUpdatesOutlined, VisibilityOutlined,
} from "@mui/icons-material";
import {
  aiHubKeys, fetchAiHub, runProactiveScan, updateAiHubSettings, type AiCapability, type AiHubView,
} from "../../shared/api/aiHubApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import { AI_ACCENT, AI_GRADIENT, aiAlpha } from "../../shared/ui/AiInsightCard";
import { askAi } from "../../shared/ui/askAiBus";
import { ErrorState, LoadingState } from "../../shared/ui/components";
import { notifyError, toast } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtDateTime, formatMoney, fmtNumber, fmtPercent } from "../../lib/locale";
import { R } from "../../theme";
import { AiInsightsFeed } from "./AiInsightsFeed";
import { AiValueSummaryCard } from "./AiValueSummaryCard";
import { CAPABILITY_TEXT, reasonText } from "./aiHubText";

const SETTINGS_MANAGE = "intelligence.settings:manage";

/** Los cuatro verbos de la IA de TMS, cada uno con sus capacidades. */
const PILLARS: { key: string; label: string; icon: typeof VisibilityOutlined; codes: string[] }[] = [
  { key: "reads", label: "Lee", icon: VisibilityOutlined, codes: ["DOCUMENT_READER", "ORDER_INTAKE", "ADDRESS_NORMALIZER", "DRIVER_ASSISTANT"] },
  { key: "explains", label: "Explica", icon: PsychologyOutlined, codes: ["CONTROL_TOWER_COPILOT", "DISCREPANCY_EXPLAINER", "ASK_TMS"] },
  { key: "predicts", label: "Predice", icon: RadarOutlined, codes: ["DELAY_RISK", "PROACTIVE_ALERTS"] },
  { key: "proposes", label: "Propone", icon: TipsAndUpdatesOutlined, codes: ["ROUTE_OPTIMIZATION", "ROUTE_STOP_ASSISTANT"] },
];

const FEATURE_NAME: Record<string, string> = {
  CONTROL_TOWER_BRIEFING: "Copiloto de la torre de control",
  SETTLEMENT_DISCREPANCY_EXPLANATION: "Explicar discrepancias de facturas",
  DOCUMENT_READER: "Lector de documentos",
  ADDRESS_NORMALIZER: "Normalización de direcciones",
  ASK_TMS: "Pregúntale al TMS",
  ORDER_INTAKE: "Crear pedidos desde texto",
  DRIVER_INCIDENT_ASSIST: "Asistente de voz del conductor",
  ROUTE_STOP_SEQUENCE: "Asistente de secuencia de rutas",
  SMART_IMPORT_MAPPING: "Importación inteligente",
};

/**
 * «Centro de IA» (ADR-035, adenda «AI hub»): todo lo que la IA de TMS hace por esta empresa en una
 * sola pantalla - qué capacidades hay y dónde viven, si están activas y por qué, qué conviene mirar
 * hoy, cuánto se usó contra el cupo y qué valor generó. Nada aquí llama al modelo.
 */
export function AiHubPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const query = useQuery({
    queryKey: aiHubKeys.hub(companyId),
    queryFn: ({ signal }) => fetchAiHub(companyId, signal),
    enabled: companyId !== "",
  });

  if (query.isLoading) return <LoadingState label={t("Cargando el Centro de IA…")} />;
  if (query.isError || !query.data) {
    return <ErrorState message={describeApiError(query.error as ApiError)} onRetry={() => void query.refetch()} />;
  }
  const hub = query.data;
  const byCode = new Map(hub.capabilities.map((capability) => [capability.code, capability]));
  const admin = hasPermission(SETTINGS_MANAGE);

  return (
    <Box sx={{ display: "grid", gap: 3 }}>
      <Hero hub={hub} />

      {PILLARS.map((pillar) => {
        const capabilities = pillar.codes.map((code) => byCode.get(code)).filter((c): c is AiCapability => Boolean(c));
        if (capabilities.length === 0) return null;
        const Icon = pillar.icon;
        return (
          <Box key={pillar.key} component="section" aria-labelledby={`pillar-${pillar.key}`}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 1, mb: 1.25 }}>
              <Icon sx={{ color: AI_ACCENT }} aria-hidden />
              <Typography id={`pillar-${pillar.key}`} component="h2" variant="h6" sx={{ fontWeight: 800 }}>
                {t(pillar.label)}
              </Typography>
            </Box>
            <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "repeat(2, minmax(0, 1fr))", lg: "repeat(4, minmax(0, 1fr))" } }}>
              {capabilities.map((capability) => <CapabilityCard key={capability.code} capability={capability} />)}
            </Box>
          </Box>
        );
      })}

      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", lg: "minmax(0, 3fr) minmax(0, 2fr)" }, alignItems: "start" }}>
        <AiInsightsFeed />
        <Box sx={{ display: "grid", gap: 2 }}>
          <AiValueSummaryCard />
          <UsageCard hub={hub} />
          <ProactiveCard hub={hub} admin={admin} companyId={companyId} />
          <FeatureSwitchesCard hub={hub} />
        </Box>
      </Box>
    </Box>
  );
}

function Hero({ hub }: { hub: AiHubView }) {
  const on = hub.availability === "ENABLED";
  return (
    <Box
      component="header"
      sx={(theme) => ({
        borderRadius: `${R.xl}px`, p: { xs: 2.5, md: 4 }, position: "relative", overflow: "hidden",
        border: "1px solid", borderColor: aiAlpha(0.35),
        background: `linear-gradient(135deg, ${aiAlpha(theme.palette.mode === "dark" ? 0.32 : 0.14)} 0%, ${aiAlpha(0.02)} 70%)`,
      })}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, mb: 1 }}>
        <AutoAwesomeRounded sx={{ color: AI_ACCENT }} aria-hidden />
        <Typography variant="overline" sx={{ color: AI_ACCENT, fontWeight: 800, letterSpacing: "0.12em" }}>
          {t("Centro de IA")}
        </Typography>
        <Chip
          size="small" color={on ? "success" : "default"} variant={on ? "filled" : "outlined"}
          label={on ? t("IA activa") : t("IA generativa desactivada")} sx={{ ml: 1 }}
        />
      </Box>
      <Typography component="h1" sx={{ fontSize: { xs: 26, md: 36 }, fontWeight: 800, lineHeight: 1.15, letterSpacing: "-0.02em", maxWidth: 860 }}>
        {t("IA que lee, explica, predice y propone — usted decide")}
      </Typography>
      <Typography color="text.secondary" sx={{ mt: 1.25, maxWidth: 760 }}>
        {t("Las reglas deciden, la IA lo explica y una persona actúa: ninguna función de IA cambia un pedido, un viaje o una factura por su cuenta. Las predicciones y la optimización funcionan aunque la IA generativa esté apagada.")}
      </Typography>
      <Box sx={{ display: "flex", gap: 1, mt: 2.5, flexWrap: "wrap" }}>
        <Button
          variant="contained" startIcon={<AutoAwesomeRounded />}
          onClick={() => askAi(t("¿Qué debería revisar primero hoy?"))}
          sx={{ background: AI_GRADIENT, color: "#fff", "&:hover": { background: AI_GRADIENT, filter: "brightness(1.06)" } }}
        >
          {t("Preguntar a la IA")}
        </Button>
        <Button component={RouterLink} to="/value" variant="outlined" startIcon={<SavingsOutlined />} sx={{ borderColor: AI_ACCENT, color: AI_ACCENT }}>
          {t("Valor generado")}
        </Button>
      </Box>
      {!on && (
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1.5 }}>
          {hub.availability === "COMPANY_DISABLED"
            ? t("La IA generativa está desactivada para esta empresa: un administrador puede activarla en Configuración de la empresa.")
            : hub.availability === "NOT_CONFIGURED"
              ? t("La IA generativa está activada pero falta configurar el proveedor.")
              : t("La IA generativa no está activada en esta instalación.")}
        </Typography>
      )}
    </Box>
  );
}

function CapabilityCard({ capability }: { capability: AiCapability }) {
  const text = CAPABILITY_TEXT[capability.code] ?? { name: capability.code, what: "", where: "" };
  const metered = capability.kind === "LANGUAGE_MODEL";
  return (
    <Card
      variant="outlined" data-testid={`capability-${capability.code}`}
      sx={{ p: 2, display: "flex", flexDirection: "column", gap: 1, height: "100%", opacity: capability.on ? 1 : 0.85 }}
    >
      <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1 }}>
        <Typography component="h3" variant="subtitle2" sx={{ fontWeight: 800, flex: 1, lineHeight: 1.3 }}>
          {t(text.name)}
        </Typography>
        <Tooltip title={reasonText(capability)}>
          <Chip
            size="small" label={capability.on ? t("ON") : t("OFF")}
            color={capability.on ? "success" : "default"} variant={capability.on ? "filled" : "outlined"}
            sx={{ fontWeight: 800, height: 20 }}
          />
        </Tooltip>
      </Box>
      <Typography variant="body2" color="text.secondary" sx={{ flex: 1 }}>{t(text.what)}</Typography>
      <Typography variant="caption" color="text.secondary">{reasonText(capability)}</Typography>
      <Box sx={{ display: "flex", gap: 1.5, flexWrap: "wrap" }}>
        <Typography variant="caption">
          <strong>{t("Último uso")}:</strong> {capability.lastUsedAt ? fmtDateTime(capability.lastUsedAt) : t("nunca")}
        </Typography>
        {capability.callsThisMonth !== null && (
          <Typography variant="caption">
            <strong>{metered ? t("Llamadas este mes") : t("Viajes este mes")}:</strong> {fmtNumber(capability.callsThisMonth)}
          </Typography>
        )}
      </Box>
      <Divider />
      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
        <Typography variant="caption" color="text.secondary" sx={{ flex: 1, minWidth: 0 }} noWrap>{t(text.where)}</Typography>
        {capability.code === "ASK_TMS" ? (
          <Button size="small" onClick={() => askAi(t("¿Qué debería revisar primero hoy?"))} sx={{ textTransform: "none", color: AI_ACCENT }}>
            {t("Abrir")}
          </Button>
        ) : capability.link && capability.accessible ? (
          <Button
            size="small" component={RouterLink} to={capability.link} endIcon={<ChevronRightRounded />}
            sx={{ textTransform: "none", color: AI_ACCENT }}
          >
            {t("Abrir")}
          </Button>
        ) : capability.link ? (
          <Typography variant="caption" color="text.disabled">{t("Sin permiso")}</Typography>
        ) : null}
      </Box>
    </Card>
  );
}

function UsageCard({ hub }: { hub: AiHubView }) {
  const usage = hub.usage;
  const budget = usage.dailyTokenBudget;
  const percent = budget > 0 ? Math.min(100, (usage.tokensUsedToday / budget) * 100) : 0;
  return (
    <Card variant="outlined">
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.25 }}>
        <InsightsRounded sx={{ color: AI_ACCENT }} aria-hidden />
        <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 700 }}>{t("Uso y cupo")}</Typography>
      </Box>
      <Divider />
      <Box sx={{ p: 2, display: "grid", gap: 1.5 }}>
        <Box>
          <Box sx={{ display: "flex", justifyContent: "space-between", gap: 1 }}>
            <Typography variant="body2">{t("Tokens hoy")}</Typography>
            <Typography variant="body2" sx={{ fontVariantNumeric: "tabular-nums" }} data-testid="ai-tokens-today">
              {budget > 0
                ? t("{{used}} de {{budget}} ({{pct}})", { used: fmtNumber(usage.tokensUsedToday), budget: fmtNumber(budget), pct: fmtPercent(percent) })
                : t("{{used}} (sin tope)", { used: fmtNumber(usage.tokensUsedToday) })}
            </Typography>
          </Box>
          <LinearProgress
            variant="determinate" value={percent} aria-label={t("Tokens hoy")}
            sx={{ mt: 0.75, height: 8, borderRadius: 4, bgcolor: aiAlpha(0.12), "& .MuiLinearProgress-bar": { bgcolor: percent >= 90 ? "error.main" : AI_ACCENT } }}
          />
          <Typography variant="caption" color="text.secondary">{t("El cupo diario se renueva a las 00:00 UTC.")}</Typography>
        </Box>
        <Box sx={{ display: "flex", gap: 2, flexWrap: "wrap" }}>
          <Typography variant="body2"><strong>{t("Este mes")}:</strong> {t("{{tokens}} tokens en {{calls}} llamadas", { tokens: fmtNumber(usage.tokensThisMonth), calls: fmtNumber(usage.callsThisMonth) })}</Typography>
          <Typography variant="body2">
            <strong>{t("Costo estimado")}:</strong>{" "}
            {usage.costPerMillionTokens === null
              ? t("configure el precio por millón de tokens en los supuestos")
              : t("{{today}} hoy · {{month}} este mes", { today: formatMoney(usage.estimatedCostToday, usage.costCurrency), month: formatMoney(usage.estimatedCostThisMonth, usage.costCurrency) })}
          </Typography>
        </Box>
        {usage.byFeatureThisMonth.length > 0 ? (
          <Table size="small" aria-label={t("Uso por función este mes")}>
            <TableHead>
              <TableRow>
                <TableCell>{t("Función")}</TableCell>
                <TableCell align="right">{t("Llamadas")}</TableCell>
                <TableCell align="right">{t("Tokens")}</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {usage.byFeatureThisMonth.map((row) => (
                <TableRow key={row.feature}>
                  <TableCell>{t(FEATURE_NAME[row.feature] ?? row.feature)}</TableCell>
                  <TableCell align="right">{fmtNumber(row.calls)}</TableCell>
                  <TableCell align="right">{fmtNumber(row.tokens)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        ) : (
          <Typography variant="body2" color="text.secondary">{t("Ninguna función de IA generativa se usó este mes.")}</Typography>
        )}
      </Box>
    </Card>
  );
}

function ProactiveCard({ hub, admin, companyId }: { hub: AiHubView; admin: boolean; companyId: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [lastScan, setLastScan] = useState<string | null>(null);

  const toggle = async (enabled: boolean) => {
    setBusy(true);
    try {
      await updateAiHubSettings(companyId, { proactiveAlerts: enabled });
      await queryClient.invalidateQueries({ queryKey: aiHubKeys.hub(companyId) });
      toast(enabled ? t("Alertas proactivas activadas") : t("Alertas proactivas desactivadas"));
    } catch (error) {
      notifyError(t("No se pudo guardar"), describeApiError(error as ApiError));
    } finally {
      setBusy(false);
    }
  };

  const scan = async () => {
    setBusy(true);
    try {
      const result = await runProactiveScan(companyId);
      setLastScan(result.enabled
        ? t("Revisado: {{risks}} viajes con riesgo alto y {{critical}} con hallazgos críticos. Cada viaje avisa una vez al día.", { risks: result.delayRisks, critical: result.criticalFindings })
        : t("Las alertas proactivas están desactivadas para esta empresa."));
      await queryClient.invalidateQueries({ queryKey: ["notifications", companyId] });
    } catch (error) {
      notifyError(t("No se pudo revisar"), describeApiError(error as ApiError));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card variant="outlined">
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.25 }}>
        <NotificationsActiveOutlined sx={{ color: AI_ACCENT }} aria-hidden />
        <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 700, flex: 1 }}>{t("Alertas proactivas")}</Typography>
        <Chip size="small" label={hub.proactive.enabled ? t("ON") : t("OFF")} color={hub.proactive.enabled ? "success" : "default"} />
      </Box>
      <Divider />
      <Box sx={{ p: 2, display: "grid", gap: 1 }}>
        <Typography variant="body2" color="text.secondary">
          {t("La campana avisa cuando un viaje en ruta tiene riesgo alto de retraso o el copiloto encuentra algo crítico. Solo a la oficina, nunca al cliente, y una vez por viaje y día.")}
        </Typography>
        <Typography variant="caption" color="text.secondary">
          {hub.proactive.scheduled
            ? t("Revisión automática cada {{n}} min.", { n: hub.proactive.intervalMinutes })
            : t("La revisión automática no está activada en esta instalación: use «Revisar ahora».")}
        </Typography>
        {admin && (
          <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
            <FormControlLabel
              control={<Switch checked={hub.proactive.enabled} disabled={busy} onChange={(event) => void toggle(event.target.checked)} />}
              label={t("Activadas para esta empresa")}
            />
            <Button size="small" variant="outlined" disabled={busy || !hub.proactive.enabled} onClick={() => void scan()}>
              {t("Revisar ahora")}
            </Button>
          </Box>
        )}
        {lastScan && <Alert severity="info">{lastScan}</Alert>}
      </Box>
    </Card>
  );
}

/**
 * Los interruptores del operador por función (ADR-035, adenda «Evals e interruptores»): apagar UNA
 * función de IA que se porta mal sin apagar las demás. Se cambian en la configuración del servidor
 * (`tms.ai.features.<código>.enabled`), no aquí: esta tarjeta solo los muestra.
 */
function FeatureSwitchesCard({ hub }: { hub: AiHubView }) {
  const switches = hub.featureSwitches ?? [];
  if (switches.length === 0) return null;
  const off = switches.filter((featureSwitch) => !featureSwitch.enabled);
  return (
    <Card variant="outlined" data-testid="ai-feature-switches">
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.25 }}>
        <PowerSettingsNewRounded sx={{ color: AI_ACCENT }} aria-hidden />
        <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 700, flex: 1 }}>{t("Interruptores por función")}</Typography>
        <Chip
          size="small" color={off.length === 0 ? "success" : "warning"}
          label={off.length === 0 ? t("Todas activas") : t("{{n}} apagadas", { n: off.length })}
        />
      </Box>
      <Divider />
      <Box sx={{ p: 2, display: "grid", gap: 1 }}>
        <Typography variant="body2" color="text.secondary">
          {t("El operador de la instalación puede apagar una sola función de IA sin apagar las demás. Se cambia en la configuración del servidor, no en esta pantalla.")}
        </Typography>
        {off.length > 0 && (
          <Alert severity="warning">
            {t("Apagadas por el operador: {{names}}.", { names: off.map((featureSwitch) => t(FEATURE_NAME[featureSwitch.feature] ?? featureSwitch.feature)).join(", ") })}
          </Alert>
        )}
        <Table size="small" aria-label={t("Interruptores por función")}>
          <TableBody>
            {switches.map((featureSwitch) => (
              <TableRow key={featureSwitch.feature}>
                <TableCell sx={{ pl: 0 }}>
                  <Typography variant="body2">{t(FEATURE_NAME[featureSwitch.feature] ?? featureSwitch.feature)}</Typography>
                  {!featureSwitch.enabled && (
                    <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "monospace" }}>{featureSwitch.property}=false</Typography>
                  )}
                </TableCell>
                <TableCell align="right" sx={{ pr: 0 }}>
                  <Chip
                    size="small" label={featureSwitch.enabled ? t("ON") : t("OFF")}
                    color={featureSwitch.enabled ? "success" : "default"} variant={featureSwitch.enabled ? "filled" : "outlined"}
                    sx={{ fontWeight: 800, height: 20 }}
                    data-testid={`feature-switch-${featureSwitch.feature}`}
                  />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Box>
    </Card>
  );
}
