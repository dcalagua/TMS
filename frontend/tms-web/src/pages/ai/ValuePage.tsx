import { useEffect, useMemo, useState, type ReactNode } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link as RouterLink } from "react-router-dom";
import {
  Alert, Box, Button, Card, Chip, ClickAwayListener, Divider, IconButton, InputAdornment, TextField, Tooltip,
  Typography,
} from "@mui/material";
import { alpha } from "@mui/material/styles";
import {
  AltRouteRounded, AutoAwesomeRounded, ChecklistRounded, Co2Rounded, DescriptionOutlined, DownloadRounded,
  HelpOutlineRounded, ReceiptLongRounded, SavingsOutlined, ScheduleRounded, SentimentSatisfiedAltRounded,
  TextSnippetOutlined, TuneRounded,
} from "@mui/icons-material";
import {
  aiHubKeys, fetchAiHubSettings, fetchValueReport, updateAiHubSettings, type AiValueAssumptions, type ValueMetric,
  type ValueReport,
} from "../../shared/api/aiHubApi";
import type { ApiError } from "../../shared/api/httpClient";
import { saveDownloadedFile } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import { AI_ACCENT } from "../../shared/ui/AiInsightCard";
import { DateRangeFilter, ErrorState, FormDrawer, LoadingState, PageHeader } from "../../shared/ui/components";
import { buildXlsx, XLSX_MIME } from "../../lib/xlsx";
import { lastDays } from "../../lib/dateRange";
import { notifyError, toast } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtDecimal, fmtMoney } from "../../lib/locale";
import { R } from "../../theme";
import { ValueTrendChart } from "./ValueTrendChart";
import { METRIC_LABEL, UNAVAILABLE_TEXT, formulaOf, metricValueText, valueReportRows } from "./aiHubText";

const MAX_DAYS = 366;
const SETTINGS_MANAGE = "intelligence.settings:manage";

const METRIC_ICON: Record<string, ReactNode> = {
  OPTIMIZATION_SAVINGS: <AltRouteRounded />,
  INVOICE_RECOVERED: <ReceiptLongRounded />,
  KM_SAVED: <AltRouteRounded />,
  CO2_AVOIDED: <Co2Rounded />,
  PLANNING_HOURS_SAVED: <ScheduleRounded />,
  DOCUMENTS_READ: <DescriptionOutlined />,
  ORDER_INTAKES: <TextSnippetOutlined />,
  CUSTOMER_SATISFACTION: <SentimentSatisfiedAltRounded />,
};

/** El orden de las baldosas: primero el dinero, luego lo físico, luego el tiempo y el cliente. */
const ORDER = ["OPTIMIZATION_SAVINGS", "INVOICE_RECOVERED", "KM_SAVED", "CO2_AVOIDED", "PLANNING_HOURS_SAVED",
  "DOCUMENTS_READ", "ORDER_INTAKES", "CUSTOMER_SATISFACTION"];

/**
 * «Valor generado» (ADR-035, adenda «AI hub»): lo que TMS y su IA ahorraron en un periodo, calculado
 * de forma determinista con los datos de la empresa. Cada cifra dice cómo se calcula y de dónde sale;
 * lo que es una suposición de la empresa se marca como tal y se edita en «Supuestos».
 */
export function ValuePage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const defaults = useMemo(() => lastDays(90), []);
  const [range, setRange] = useState(defaults);
  const [assumptionsOpen, setAssumptionsOpen] = useState(false);

  const query = useQuery({
    queryKey: aiHubKeys.value(companyId, range.from, range.to),
    queryFn: ({ signal }) => fetchValueReport(companyId, range.from, range.to, signal),
    enabled: companyId !== "",
  });
  const report = query.data;

  const exportExcel = () => {
    if (!report) return;
    const bytes = buildXlsx(valueReportRows(report), t("Valor generado"));
    saveDownloadedFile(
      { blob: new Blob([bytes as Uint8Array<ArrayBuffer>], { type: XLSX_MIME }), fileName: null },
      `tms-valor-generado-${report.from}-${report.to}.xlsx`,
    );
  };

  return (
    <Box>
      <PageHeader
        title={t("Valor generado")}
        subtitle={t("Lo que TMS y su IA ahorraron, calculado con sus propios datos. Pase el ratón por «¿Cómo se calcula?».")}
        icon={<SavingsOutlined />}
        filters={
          <DateRangeFilter
            label={t("Periodo")} required maxDays={MAX_DAYS}
            from={range.from} to={range.to} defaultFrom={defaults.from} defaultTo={defaults.to}
            onChange={(from, to) => setRange({ from, to })}
          />
        }
        onRefresh={() => void query.refetch()}
        refreshing={query.isFetching}
        actions={
          <>
            <Button variant="outlined" startIcon={<TuneRounded />} onClick={() => setAssumptionsOpen(true)}>
              {t("Supuestos")}
            </Button>
            <Button variant="contained" startIcon={<DownloadRounded />} onClick={exportExcel} disabled={!report}>
              {t("Exportar a Excel")}
            </Button>
          </>
        }
      />

      {query.isLoading && <LoadingState label={t("Calculando el valor generado…")} />}
      {query.isError && (
        <ErrorState message={describeApiError(query.error as ApiError)} onRetry={() => void query.refetch()} />
      )}
      {report && <Report report={report} />}

      <AssumptionsDrawer
        open={assumptionsOpen} onClose={() => setAssumptionsOpen(false)} companyId={companyId}
        editable={hasPermission(SETTINGS_MANAGE)}
      />
    </Box>
  );
}

function Report({ report }: { report: ValueReport }) {
  const metrics = [...report.metrics].sort((a, b) => ORDER.indexOf(a.code) - ORDER.indexOf(b.code));
  const others = Object.entries(report.otherCurrencyRecovered);
  return (
    <Box sx={{ display: "grid", gap: 2.5 }}>
      <Box
        sx={(theme) => ({
          borderRadius: `${R.xl}px`, p: { xs: 2.5, md: 3.5 }, border: "1px solid", borderColor: alpha(AI_ACCENT, 0.35),
          background: `linear-gradient(135deg, ${alpha(AI_ACCENT, theme.palette.mode === "dark" ? 0.3 : 0.12)} 0%, ${alpha(AI_ACCENT, 0.02)} 75%)`,
          display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", md: "minmax(0, 2fr) minmax(0, 1fr)" }, alignItems: "center",
        })}
      >
        <Box>
          <Typography variant="overline" sx={{ color: AI_ACCENT, fontWeight: 800 }}>{t("Ahorro estimado del periodo")}</Typography>
          <Typography data-testid="value-total" sx={{ fontSize: { xs: 38, md: 52 }, fontWeight: 800, lineHeight: 1.05, letterSpacing: "-0.03em", fontVariantNumeric: "tabular-nums" }}>
            {fmtMoney(report.totalMoney, report.currency)}
          </Typography>
          <Typography color="text.secondary" sx={{ mt: 0.75 }}>
            {t("Suma de las cifras en {{currency}} que se pueden valorizar. Más {{hours}} h de trabajo de oficina ahorradas (estimación).", {
              currency: report.currency, hours: fmtDecimal(report.totalHours, 1),
            })}
          </Typography>
          {others.length > 0 && (
            <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.5 }}>
              {t("Recuperado en otras monedas (no se suma): {{list}}", {
                list: others.map(([code, amount]) => fmtMoney(amount, code)).join(" · "),
              })}
            </Typography>
          )}
        </Box>
        <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", justifyContent: { md: "flex-end" } }}>
          <Button component={RouterLink} to="/ai" startIcon={<AutoAwesomeRounded />} sx={{ color: AI_ACCENT }}>
            {t("Centro de IA")}
          </Button>
        </Box>
      </Box>

      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "repeat(2, minmax(0, 1fr))", lg: "repeat(4, minmax(0, 1fr))" } }}>
        {metrics.map((metric) => <MetricTile key={metric.code} metric={metric} report={report} />)}
      </Box>

      <Card variant="outlined">
        <Box sx={{ px: 2, py: 1.25 }}>
          <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 700 }}>
            {report.bucketing === "WEEK" ? t("Ahorro por semana") : t("Ahorro por mes")}
          </Typography>
          <Typography variant="caption" color="text.secondary">
            {t("En {{currency}}. Las horas solo se valorizan si hay un costo por hora en los supuestos.", { currency: report.currency })}
          </Typography>
        </Box>
        <Divider />
        <Box sx={{ p: 2 }}>
          <ValueTrendChart points={report.trend} currency={report.currency} />
        </Box>
      </Card>

      <Alert severity="info" icon={<ChecklistRounded />}>
        <strong>{t("Lo que no medimos")}:</strong>{" "}
        {t("las entregas tardías evitadas. Nadie observa el retraso que no ocurrió, y el modelo de riesgo predice: no registra lo que una persona hizo con la predicción. Preferimos no mostrar una cifra que no podemos defender.")}
      </Alert>
    </Box>
  );
}

function MetricTile({ metric, report }: { metric: ValueMetric; report: ValueReport }) {
  const [open, setOpen] = useState(false);
  const formula = formulaOf(metric, report);
  const secondary = metric.available && metric.unit !== "MONEY" && metric.money !== null
    ? fmtMoney(metric.money, metric.currency ?? report.currency) : null;
  const help = (
    <Box sx={{ p: 0.5, maxWidth: 340 }}>
      <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>{t("¿Cómo se calcula?")}</Typography>
      {metric.available ? (
        <Typography variant="body2" sx={{ mt: 0.5 }}>{formula.formula}</Typography>
      ) : (
        <Typography variant="body2" sx={{ mt: 0.5 }}>{t(UNAVAILABLE_TEXT[metric.unavailableReason ?? ""] ?? "—")}</Typography>
      )}
      {formula.source && (
        <Typography variant="caption" sx={{ display: "block", mt: 0.75 }}><strong>{t("Fuente")}:</strong> {formula.source}</Typography>
      )}
      {formula.assumptions.length > 0 && (
        <Typography variant="caption" sx={{ display: "block", mt: 0.5 }}>
          <strong>{t("Suposiciones")}:</strong> {formula.assumptions.join(" · ")}
        </Typography>
      )}
    </Box>
  );
  return (
    <Card variant="outlined" data-testid={`value-metric-${metric.code}`} sx={{ p: 2, display: "flex", flexDirection: "column", gap: 1, height: "100%" }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
        <Box aria-hidden sx={{ width: 30, height: 30, borderRadius: "8px", display: "grid", placeItems: "center", bgcolor: alpha(AI_ACCENT, 0.12), color: AI_ACCENT, "& svg": { fontSize: 18 } }}>
          {METRIC_ICON[metric.code] ?? <SavingsOutlined />}
        </Box>
        <Typography variant="body2" sx={{ fontWeight: 700, color: "text.secondary", flex: 1, lineHeight: 1.3 }}>
          {t(METRIC_LABEL[metric.code] ?? metric.code)}
        </Typography>
        <ClickAwayListener onClickAway={() => setOpen(false)}>
          <span>
            <Tooltip
              title={help} open={open} onOpen={() => setOpen(true)} onClose={() => setOpen(false)}
              enterTouchDelay={0} placement="top" arrow
            >
              <IconButton size="small" aria-label={t("¿Cómo se calcula?")} onClick={() => setOpen((value) => !value)}>
                <HelpOutlineRounded fontSize="small" />
              </IconButton>
            </Tooltip>
          </span>
        </ClickAwayListener>
      </Box>
      <Typography sx={{ fontSize: 28, fontWeight: 800, letterSpacing: "-0.02em", fontVariantNumeric: "tabular-nums", color: metric.available ? "text.primary" : "text.disabled" }}>
        {metricValueText(metric, report.currency)}
      </Typography>
      {secondary && <Typography variant="body2" color="text.secondary">{t("Valorizado en {{amount}}", { amount: secondary })}</Typography>}
      {!metric.available && (
        <Typography variant="caption" color="text.secondary">{t(UNAVAILABLE_TEXT[metric.unavailableReason ?? ""] ?? "—")}</Typography>
      )}
      <Box sx={{ mt: "auto", display: "flex", gap: 0.75, flexWrap: "wrap" }}>
        {metric.assumption && (
          <Chip size="small" variant="outlined" color="warning" label={t("Incluye una suposición")} sx={{ height: 20 }} />
        )}
        {metric.available && !metric.assumption && (
          <Chip size="small" variant="outlined" color="success" label={t("Medido")} sx={{ height: 20 }} />
        )}
      </Box>
    </Card>
  );
}

type Draft = Record<keyof AiValueAssumptions, string>;

const FIELDS: { key: keyof AiValueAssumptions; label: string; help: string; suffix?: string }[] = [
  { key: "currency", label: "Moneda del informe", help: "Código ISO de 3 letras (PEN, USD...)." },
  { key: "costPerKm", label: "Costo por km", help: "Vacío: se usa el promedio de los perfiles de costo de flota propia." },
  { key: "planningMinutesPerOptimizedTrip", label: "Minutos de planificación ahorrados por viaje optimizado", help: "Tiempo que el planificador no dedica a ordenar paradas a mano.", suffix: "min" },
  { key: "minutesPerDocumentRead", label: "Minutos ahorrados por documento leído por IA", help: "Tiempo de digitar una factura, guía o cargo.", suffix: "min" },
  { key: "minutesPerOrderIntake", label: "Minutos ahorrados por lectura de pedidos desde texto", help: "Tiempo de pasar un correo o WhatsApp a pedidos.", suffix: "min" },
  { key: "hourlyLaborCost", label: "Costo de una hora de oficina", help: "Vacío: las horas se muestran sin valorizar." },
  { key: "fallbackEmissionFactorKgPerKm", label: "Factor de emisión por defecto", help: "Para tipos de vehículo sin factor propio. Vacío: esos km no cuentan en el CO₂.", suffix: "kg CO₂e/km" },
  { key: "aiCostPerMillionTokens", label: "Precio por millón de tokens", help: "Para estimar el costo de la IA generativa en el Centro de IA." },
  { key: "aiCostCurrency", label: "Moneda del precio de tokens", help: "Código ISO de 3 letras." },
];

const TEXT_FIELDS: (keyof AiValueAssumptions)[] = ["currency", "aiCostCurrency"];

function toDraft(assumptions: AiValueAssumptions): Draft {
  const draft = {} as Draft;
  for (const field of FIELDS) {
    const value = assumptions[field.key];
    draft[field.key] = value === null || value === undefined ? "" : String(value);
  }
  return draft;
}

function AssumptionsDrawer({ open, onClose, companyId, editable }: {
  open: boolean; onClose: () => void; companyId: string; editable: boolean;
}) {
  const queryClient = useQueryClient();
  const settings = useQuery({
    queryKey: aiHubKeys.settings(companyId),
    queryFn: ({ signal }) => fetchAiHubSettings(companyId, signal),
    enabled: open && companyId !== "",
  });
  const [draft, setDraft] = useState<Draft | null>(null);
  const [saving, setSaving] = useState(false);
  useEffect(() => {
    if (open && settings.data) setDraft(toDraft(settings.data.assumptions));
  }, [open, settings.data]);

  const save = async () => {
    if (!draft) return;
    const assumptions: Record<string, string | number | null> = {};
    for (const field of FIELDS) {
      const raw = draft[field.key].trim();
      assumptions[field.key] = TEXT_FIELDS.includes(field.key) ? (raw || null) : raw === "" ? null : Number(raw.replace(",", "."));
    }
    setSaving(true);
    try {
      await updateAiHubSettings(companyId, { assumptions: assumptions as Partial<AiValueAssumptions> });
      await queryClient.invalidateQueries({ queryKey: ["intelligence"] });
      toast(t("Supuestos guardados"));
      onClose();
    } catch (error) {
      notifyError(t("No se pudieron guardar los supuestos"), describeApiError(error as ApiError));
    } finally {
      setSaving(false);
    }
  };

  return (
    <FormDrawer
      open={open} onClose={onClose} title={t("Supuestos del valor generado")} icon={<TuneRounded />}
      subtitle={t("Se muestran como suposiciones junto a cada cifra que los usa. Las mediciones (km, diferencias rechazadas, calificaciones) nunca salen de aquí.")}
      loading={settings.isLoading}
      footer={editable ? (
        <>
          <Button onClick={onClose}>{t("Cancelar")}</Button>
          <Button variant="contained" onClick={() => void save()} disabled={saving || !draft}>{t("Guardar")}</Button>
        </>
      ) : undefined}
    >
      {!editable && (
        <Alert severity="info" sx={{ mb: 2 }}>{t("Solo un administrador de IA puede cambiar los supuestos.")}</Alert>
      )}
      {settings.isError && <Alert severity="warning">{describeApiError(settings.error as ApiError)}</Alert>}
      {draft && (
        <Box sx={{ display: "grid", gap: 2 }}>
          {FIELDS.map((field) => (
            <TextField
              key={field.key} size="small" label={t(field.label)} helperText={t(field.help)}
              value={draft[field.key]} disabled={!editable}
              onChange={(event) => setDraft({ ...draft, [field.key]: event.target.value })}
              slotProps={{
                htmlInput: TEXT_FIELDS.includes(field.key) ? { maxLength: 3 } : { inputMode: "decimal" },
                input: field.suffix ? { endAdornment: <InputAdornment position="end">{field.suffix}</InputAdornment> } : undefined,
              }}
            />
          ))}
        </Box>
      )}
    </FormDrawer>
  );
}
