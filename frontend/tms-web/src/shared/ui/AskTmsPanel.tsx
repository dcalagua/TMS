import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { Link as RouterLink } from "react-router-dom";
import {
  Alert, Box, Button, Chip, Collapse, Drawer, IconButton, LinearProgress, TextField, Tooltip, Typography,
} from "@mui/material";
import {
  AutoAwesomeRounded, CloseRounded, DeleteSweepOutlined, ExpandLessRounded, ExpandMoreRounded,
  OpenInNewRounded, SendRounded,
} from "@mui/icons-material";
import { CAPABILITY } from "../api/meApi";
import type { ApiError } from "../api/httpClient";
import { describeApiError } from "../api/problemMessages";
import { askTms, type AskTurn, type AskView } from "../api/intelligenceApi";
import { useCompany } from "../company/CompanyContext";
import { confirmDialog } from "../../lib/ui";
import { t, tp } from "../../lib/i18n";
import { R } from "../../theme";
import { AI_ACCENT, AI_BORDER, AI_GRADIENT, AI_GRADIENT_SOFT, AI_SOFT, AiBadge, AiGlyph } from "./AiInsightCard";
import { registerAskTms } from "./askTmsBus";
import { AiMarkdown } from "./AiMarkdown";

/** Las preguntas de ejemplo: cada una cae en una herramienta del servidor. */
export const SUGGESTED_QUESTIONS = [
  "¿Qué viajes están atrasados hoy y por qué?",
  "¿Cuál transportista tuvo peor puntualidad este mes?",
  "¿Cuánto nos costó atender a cada cliente el mes pasado?",
  "¿Qué facturas tienen diferencias abiertas?",
  "¿Cuántos pedidos entregamos ayer vs. el mismo día de la semana pasada?",
  "¿Qué documentos de flota vencen esta semana?",
  "¿Cuál es la satisfacción promedio de los clientes?",
];

/** El nombre de cada herramienta, en el idioma de quien lee el panel de transparencia. */
const TOOL_LABEL: Record<string, string> = {
  trips_status: "Viajes del día y atrasos",
  carrier_scorecard: "Ranking de transportistas",
  cost_to_serve: "Costo por servir",
  invoice_discrepancies: "Facturas con diferencias",
  delivery_kpis: "Indicadores de entregas",
  fleet_document_expiries: "Vencimientos de documentos de flota",
  delivery_satisfaction: "Satisfacción de clientes",
  order_lookup: "Búsqueda de pedidos",
};

const MAX_QUESTION = 1000;

/** Por qué no hay respuesta, en palabras de este panel (aquí no hay hallazgos por reglas detrás). */
export function askStatusMessage(status: string): string | null {
  switch (status) {
    case "GENERATED":
      return null;
    case "INSTALLATION_DISABLED":
      return t("La asistencia IA no está activada en esta instalación.");
    case "NOT_CONFIGURED":
      return t("La asistencia IA está activada pero falta configurar el proveedor.");
    case "COMPANY_DISABLED":
      return t("La asistencia IA está desactivada para esta empresa. Un administrador puede activarla en Configuración de la empresa.");
    case "BUDGET_EXHAUSTED":
      return t("Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.");
    case "REFUSED":
      return t("El modelo no quiso responder esta pregunta. Pruebe a formularla de otra manera.");
    case "TRUNCATED":
      return t("La pregunta necesitó demasiadas consultas. Pruebe con una pregunta más concreta o un periodo más corto.");
    case "FAILED":
      return t("La IA no respondió a tiempo. Pruebe de nuevo.");
    default:
      return t("La IA no está disponible en este momento.");
  }
}

interface Exchange {
  question: string;
  view?: AskView;
  error?: string;
}

/**
 * «Pregúntale al TMS» (ADR-035, adenda): el botón de la barra superior y su panel lateral. Solo con
 * AI_COPILOT_VIEW; las herramientas que el modelo puede usar las decide el servidor según los
 * permisos de cada familia de datos.
 */
export function AskTmsButton({ iconSx, variant = "icon" }: { iconSx?: object; variant?: "icon" | "pill" }) {
  const { hasCapability, selected } = useCompany();
  const [open, setOpen] = useState(false);
  /** La pregunta que llegó desde fuera (paleta de comandos, inicio), pendiente de enviarse. */
  const [autoAsk, setAutoAsk] = useState<string | null>(null);
  const available = Boolean(selected) && hasCapability(CAPABILITY.AI_COPILOT_VIEW);

  // Diseño v2: el botón se registra como el panel al que la paleta de comandos puede mandar una
  // pregunta. Sin capability no se registra, y la paleta no ofrece «Preguntar a la IA».
  useEffect(() => {
    if (!available) return undefined;
    registerAskTms((question) => {
      setOpen(true);
      if (question && question.trim()) setAutoAsk(question.trim());
    });
    return () => registerAskTms(null);
  }, [available]);

  if (!available) return null;
  return (
    <>
      {variant === "pill" ? (
        <Button
          onClick={() => setOpen(true)} aria-label={t("Pregúntale al TMS")}
          startIcon={<AutoAwesomeRounded />}
          sx={{
            height: 36, px: 1.5, borderRadius: 999, fontWeight: 700, fontSize: 13, whiteSpace: "nowrap",
            color: AI_ACCENT, background: AI_GRADIENT_SOFT, border: "1px solid", borderColor: AI_BORDER,
            "&:hover": { background: AI_SOFT, borderColor: AI_ACCENT },
            "& .MuiButton-startIcon svg": { fontSize: 18 },
          }}
        >
          {t("Preguntar a la IA")}
        </Button>
      ) : (
        <Tooltip title={t("Pregúntale al TMS")}>
          <IconButton onClick={() => setOpen(true)} sx={{ ...iconSx, color: AI_ACCENT }} aria-label={t("Pregúntale al TMS")}>
            <AutoAwesomeRounded />
          </IconButton>
        </Tooltip>
      )}
      <AskTmsPanel open={open} onClose={() => setOpen(false)} autoAsk={autoAsk} onAutoAsked={() => setAutoAsk(null)} />
    </>
  );
}

/**
 * La conversación vive solo en el estado de este componente: el servidor no guarda nada y recibe
 * el historial con cada pregunta. Cambiar de empresa la vacía, porque sus respuestas eran de otra.
 */
export function AskTmsPanel({ open, onClose, autoAsk, onAutoAsked }: {
  open: boolean; onClose: () => void;
  /** Una pregunta que llegó escrita desde fuera: se envía una vez al abrirse el panel. */
  autoAsk?: string | null; onAutoAsked?: () => void;
}) {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [exchanges, setExchanges] = useState<Exchange[]>([]);
  const [draft, setDraft] = useState("");
  const [pending, setPending] = useState(false);
  const threadEnd = useRef<HTMLDivElement | null>(null);

  useEffect(() => { setExchanges([]); setDraft(""); }, [companyId]);
  useEffect(() => { threadEnd.current?.scrollIntoView?.({ block: "end" }); }, [exchanges, pending]);

  const send = async (raw: string) => {
    const question = raw.trim().slice(0, MAX_QUESTION);
    if (!question || pending || !companyId) return;
    // Solo los intercambios que tuvieron respuesta: el historial alterna pregunta y respuesta.
    const history: AskTurn[] = exchanges.flatMap((exchange) => exchange.view?.answer
      ? [{ role: "user" as const, content: exchange.question }, { role: "assistant" as const, content: exchange.view.answer }]
      : []);
    setExchanges((current) => [...current, { question }]);
    setDraft("");
    setPending(true);
    try {
      const view = await askTms(companyId, question, history);
      setExchanges((current) => current.map((exchange, index) =>
        index === current.length - 1 ? { ...exchange, view } : exchange));
    } catch (error) {
      const apiError = error as ApiError;
      const message = apiError?.status === 429
        ? askStatusMessage("BUDGET_EXHAUSTED") ?? ""
        : describeApiError(apiError);
      setExchanges((current) => current.map((exchange, index) =>
        index === current.length - 1 ? { ...exchange, error: message } : exchange));
    } finally {
      setPending(false);
    }
  };

  // La pregunta escrita en la paleta de comandos: se envía en cuanto el panel está abierto.
  useEffect(() => {
    if (!open || !autoAsk || pending || !companyId) return;
    onAutoAsked?.();
    void send(autoAsk);
    // `send` cambia en cada render; lo que dispara el envío es la pregunta pendiente.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, autoAsk, companyId]);

  const clear = async () => {
    if (exchanges.length === 0) return;
    const ok = await confirmDialog({
      title: t("¿Borrar la conversación?"),
      text: t("Las preguntas y respuestas de este panel se perderán. No se guardan en ningún sitio."),
      confirmLabel: t("Borrar"),
    });
    if (ok) setExchanges([]);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      void send(draft);
    }
  };

  return (
    <Drawer
      anchor="right" open={open} onClose={onClose}
      slotProps={{ paper: { sx: { width: { xs: "100%", sm: 460 }, display: "flex", flexDirection: "column" } } }}
    >
      <Box sx={{
        position: "relative", display: "flex", alignItems: "center", gap: 1.25, px: 2, pt: 1.75, pb: 1.5,
        borderBottom: "1px solid", borderColor: "divider", background: AI_GRADIENT_SOFT,
        "&::before": { content: '""', position: "absolute", inset: "0 0 auto 0", height: 3, background: AI_GRADIENT },
      }}>
        <AiGlyph size={30} />
        <Typography component="h2" variant="subtitle1" sx={{ fontWeight: 800, flex: 1, letterSpacing: "-0.01em" }}>{t("Pregúntale al TMS")}</Typography>
        <AiBadge />
        <Tooltip title={t("Nueva conversación")}>
          <span>
            <IconButton size="small" onClick={() => void clear()} disabled={exchanges.length === 0 || pending} aria-label={t("Nueva conversación")}>
              <DeleteSweepOutlined fontSize="small" />
            </IconButton>
          </span>
        </Tooltip>
        <IconButton size="small" onClick={onClose} aria-label={t("Cerrar")}>
          <CloseRounded fontSize="small" />
        </IconButton>
      </Box>

      <Box sx={{ flex: 1, overflowY: "auto", px: 2, py: 1.5, display: "grid", gap: 1.5, alignContent: "start" }} aria-live="polite">
        <Typography variant="body2" color="text.secondary">
          {t("Pregunte en lenguaje natural por su operación. Solo consulta: no cambia nada.")}
        </Typography>

        {exchanges.length === 0 && (
          <Box>
            <Typography variant="caption" color="text.secondary">{t("Pruebe con una de estas preguntas:")}</Typography>
            <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75, mt: 0.75 }}>
              {SUGGESTED_QUESTIONS.map((question) => (
                <Chip
                  key={question} label={t(question)} variant="outlined" size="small" clickable
                  onClick={() => void send(t(question))} disabled={pending}
                  sx={{
                    height: "auto", py: 0.6, fontWeight: 600, borderColor: AI_BORDER,
                    "&:hover": { bgcolor: AI_SOFT },
                    "& .MuiChip-label": { whiteSpace: "normal" },
                  }}
                />
              ))}
            </Box>
          </Box>
        )}

        {exchanges.map((exchange, index) => (
          <ExchangeView key={index} exchange={exchange} onNavigate={onClose} />
        ))}

        {pending && (
          <Box>
            <Typography variant="caption" color="text.secondary">{t("Consultando los datos…")}</Typography>
            <LinearProgress sx={{ mt: 0.5, bgcolor: AI_SOFT, "& .MuiLinearProgress-bar": { background: AI_GRADIENT } }} />
          </Box>
        )}
        <div ref={threadEnd} />
      </Box>

      <Box sx={{ borderTop: "1px solid", borderColor: "divider", p: 1.5, display: "flex", gap: 1, alignItems: "flex-end" }}>
        <TextField
          fullWidth multiline maxRows={4} size="small" value={draft}
          onChange={(event) => setDraft(event.target.value.slice(0, MAX_QUESTION))}
          onKeyDown={onKeyDown}
          placeholder={t("Escriba su pregunta…")}
          helperText={t("Intro para enviar · Mayús+Intro para salto de línea")}
          slotProps={{ htmlInput: { "aria-label": t("Escriba su pregunta…"), maxLength: MAX_QUESTION } }}
          disabled={!companyId}
        />
        <Tooltip title={t("Enviar pregunta")}>
          <span>
            <IconButton
              onClick={() => void send(draft)} disabled={pending || draft.trim() === ""}
              aria-label={t("Enviar pregunta")} sx={{ color: AI_ACCENT, mb: 2.5 }}
            >
              <SendRounded />
            </IconButton>
          </span>
        </Tooltip>
      </Box>
    </Drawer>
  );
}

function ExchangeView({ exchange, onNavigate }: { exchange: Exchange; onNavigate: () => void }) {
  const view = exchange.view;
  const status = view ? askStatusMessage(view.aiStatus) : null;
  return (
    <Box sx={{ display: "grid", gap: 1 }}>
      <Box sx={{ justifySelf: "end", maxWidth: "85%", bgcolor: "action.selected", borderRadius: `${R.md}px`, px: 1.5, py: 1 }}>
        <Typography variant="caption" color="text.secondary">{t("Usted")}</Typography>
        <Typography variant="body2" sx={{ whiteSpace: "pre-wrap" }}>{exchange.question}</Typography>
      </Box>

      {exchange.error && <Alert severity="warning">{exchange.error}</Alert>}
      {view && !view.answer && status && <Alert severity="info">{status}</Alert>}

      {view?.answer && (
        <Box
          data-testid="ask-answer"
          sx={{ border: "1px solid", borderColor: AI_BORDER, background: AI_GRADIENT_SOFT, borderRadius: `${R.md}px`, px: 1.5, py: 1.25, display: "grid", gap: 1 }}
        >
          <AiMarkdown text={view.answer} />
          <Typography variant="caption" sx={{ display: "flex", alignItems: "center", gap: 0.5, color: AI_ACCENT }}>
            <AutoAwesomeRounded sx={{ fontSize: 14 }} aria-hidden />
            {t("Generado por IA · verifique los datos")}
          </Typography>
        </Box>
      )}

      {view && view.links.length > 0 && (
        <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75, alignItems: "center" }}>
          <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600 }}>{t("Ver datos")}:</Typography>
          {view.links.map((link) => (
            <Button
              key={link.path} component={RouterLink} to={link.path} size="small" variant="outlined"
              endIcon={<OpenInNewRounded sx={{ fontSize: 14 }} />} onClick={onNavigate}
              sx={{ textTransform: "none", py: 0.25 }}
            >
              {t(link.label)}
            </Button>
          ))}
        </Box>
      )}

      {view && view.toolsUsed.length > 0 && <ToolsUsed view={view} />}
    </Box>
  );
}

function ToolsUsed({ view }: { view: AskView }) {
  const [open, setOpen] = useState(false);
  return (
    <Box>
      <Button
        size="small" onClick={() => setOpen((value) => !value)} aria-expanded={open}
        endIcon={open ? <ExpandLessRounded /> : <ExpandMoreRounded />}
        sx={{ textTransform: "none", color: "text.secondary", px: 0.5 }}
      >
        {t("Herramientas consultadas ({{count}})", { count: view.toolsUsed.length })}
      </Button>
      <Collapse in={open} unmountOnExit>
        <Box component="ul" sx={{ m: 0, pl: 2.5, display: "grid", gap: 0.5 }}>
          {view.toolsUsed.map((use, index) => (
            <Box component="li" key={index} sx={{ typography: "caption" }}>
              <Box component="span" sx={{ fontWeight: 700 }}>{t(TOOL_LABEL[use.name] ?? use.name)}</Box>
              {Object.keys(use.params).length > 0 && (
                <Box component="span" sx={{ color: "text.secondary", fontFamily: "monospace" }}>
                  {" "}{Object.entries(use.params).map(([key, value]) => `${key}=${String(value)}`).join(" · ")}
                </Box>
              )}
              <Box component="span" sx={{ color: use.error ? "warning.main" : "text.secondary" }}>
                {" — "}{use.error ? t("sin acceso o con error") : tp(use.rowCount, "{{count}} fila", "{{count}} filas")}
              </Box>
            </Box>
          ))}
        </Box>
      </Collapse>
    </Box>
  );
}
