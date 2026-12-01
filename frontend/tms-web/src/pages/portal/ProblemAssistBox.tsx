import { useEffect, useRef, useState } from "react";
import { Alert, Box, Button, Chip, CircularProgress, IconButton, TextField, Typography } from "@mui/material";
import {
  AutoAwesomeRounded, CheckRounded, CloudOffRounded, MicRounded, StopRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import {
  classifyPortalProblem, type ProblemClassificationView, type ProblemContext,
} from "../../shared/api/intelligenceApi";
import { AI_ACCENT } from "../../shared/ui/AiInsightCard";
import { enumLabel } from "../../lib/enums";
import { getLang, t } from "../../lib/i18n";
import { R } from "../../theme";
import { usePortalOffline } from "./offline/offlineContext";
import { haptic } from "./offline/network";
import { WidgetBoundary } from "../../shared/errors/WidgetBoundary";
import type { ComponentProps } from "react";

/** Lo mínimo de la Web Speech API que se usa: sin dependencia nueva y sin tipos del DOM que no todos traen. */
interface SpeechRecognitionLike {
  lang: string;
  interimResults: boolean;
  continuous: boolean;
  onresult: ((event: { resultIndex: number; results: ArrayLike<ArrayLike<{ transcript: string }> & { isFinal: boolean }> }) => void) | null;
  onerror: ((event: { error: string }) => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
}

type SpeechRecognitionCtor = new () => SpeechRecognitionLike;

/** El reconocedor de voz del navegador, o null donde no existe (Firefox, la mayoría de WebViews). */
function speechRecognitionCtor(): SpeechRecognitionCtor | null {
  if (typeof window === "undefined") return null;
  const candidate = window as unknown as { SpeechRecognition?: SpeechRecognitionCtor; webkitSpeechRecognition?: SpeechRecognitionCtor };
  return candidate.SpeechRecognition ?? candidate.webkitSpeechRecognition ?? null;
}

const URGENCY_LABEL: Record<string, string> = { HIGH: "Urgente", MEDIUM: "Importante", LOW: "Informativo" };
const URGENCY_COLOR: Record<string, "error" | "warning" | "info"> = { HIGH: "error", MEDIUM: "warning", LOW: "info" };

interface ProblemAssistBoxProps {
  companyId: string;
  tripId: string;
  stopId: string | null;
  context: ProblemContext;
  /** Las opciones que ofrece el formulario: una sugerencia fuera de ellas no se aplica. */
  options: readonly string[];
  /** Aplica la sugerencia al formulario: el conductor la revisa y envía con el botón de siempre. */
  onApply: (category: string, description: string) => void;
}

/**
 * IA-6 «Contar el problema» (ADR-035): el conductor cuenta qué pasó —escribiendo o con el
 * micrófono— y la IA sugiere la opción del formulario, una descripción limpia y la urgencia.
 *
 * Solo sugiere: no registra nada. «Usar sugerencia» rellena el formulario y el conductor envía con
 * la acción de siempre, que funciona sin señal. Sin señal el asistente no está («Sin señal») y el
 * reporte se hace a mano como antes; nunca bloquea.
 */
function ProblemAssistBoxView({ companyId, tripId, stopId, context, options, onApply }: ProblemAssistBoxProps) {
  const offline = usePortalOffline();
  const [text, setText] = useState("");
  const [listening, setListening] = useState(false);
  const [asking, setAsking] = useState(false);
  const [suggestion, setSuggestion] = useState<ProblemClassificationView | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const recognition = useRef<SpeechRecognitionLike | null>(null);
  const Speech = speechRecognitionCtor();

  useEffect(() => () => recognition.current?.stop(), []);

  function toggleMic() {
    if (!Speech) return;
    if (listening) { recognition.current?.stop(); return; }
    const recognizer = new Speech();
    // El dictado en el idioma de la app, no siempre en español.
    recognizer.lang = getLang() === "en" ? "en-US" : "es-PE";
    recognizer.interimResults = false;
    recognizer.continuous = false;
    const before = text.trim();
    recognizer.onresult = (event) => {
      let heard = "";
      for (let index = 0; index < event.results.length; index += 1) heard += event.results[index][0].transcript;
      setText([before, heard.trim()].filter(Boolean).join(" ").slice(0, 2000));
    };
    recognizer.onerror = (event) => {
      setListening(false);
      setMessage(event.error === "not-allowed" || event.error === "service-not-allowed"
        ? t("El navegador no dio permiso para usar el micrófono.")
        : t("No se entendió. Pruebe otra vez o escríbalo."));
    };
    recognizer.onend = () => setListening(false);
    recognition.current = recognizer;
    setMessage(null);
    setListening(true);
    haptic(15);
    recognizer.start();
  }

  async function ask() {
    if (text.trim() === "" || asking || !offline.online) return;
    recognition.current?.stop();
    setAsking(true);
    setMessage(null);
    setSuggestion(null);
    try {
      const answer = await classifyPortalProblem(companyId, tripId, { context, text: text.trim(), stopId });
      if (answer.aiStatus === "GENERATED" && answer.category && options.includes(answer.category)) {
        setSuggestion(answer);
        haptic([20, 30, 20]);
      } else {
        setMessage(t("El asistente no está disponible ahora. Elija la opción a mano."));
      }
    } catch (error) {
      const status = (error as ApiError).status;
      setMessage(status === 429
        ? t("Se agotó el cupo del asistente por hoy. Elija la opción a mano.")
        : t("El asistente no está disponible ahora. Elija la opción a mano."));
    } finally {
      setAsking(false);
    }
  }

  const label = (category: string) => enumLabel(context === "DELIVERY" ? "deliveryResult" : "tripExceptionType", category);

  return (
    <Box
      role="group" aria-labelledby="assist-title"
      sx={{ border: "1px solid", borderColor: AI_ACCENT, borderRadius: `${R.md}px`, p: 1.5, display: "grid", gap: 1 }}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
        <AutoAwesomeRounded sx={{ color: AI_ACCENT }} />
        <Typography id="assist-title" component="h3" sx={{ fontWeight: 800, fontSize: 17, flex: 1 }}>
          {t("Contar el problema")}
        </Typography>
        {!offline.online && <Chip size="small" icon={<CloudOffRounded />} label={t("Sin señal")} />}
      </Box>
      <Box sx={{ display: "flex", gap: 1, alignItems: "flex-start" }}>
        <TextField
          fullWidth multiline minRows={2} value={text} onChange={(event) => setText(event.target.value.slice(0, 2000))}
          placeholder={t("Ej.: «llegué y el local estaba cerrado, nadie contesta»")}
          slotProps={{ htmlInput: { "aria-label": t("Qué pasó, con tus palabras") } }}
        />
        {Speech && (
          <IconButton
            onClick={toggleMic} aria-pressed={listening}
            aria-label={listening ? t("Dejar de escuchar") : t("Dictar con el micrófono")}
            sx={{ width: 52, height: 52, flexShrink: 0, bgcolor: listening ? "error.main" : "action.hover",
              color: listening ? "error.contrastText" : "text.primary", "&:hover": { bgcolor: listening ? "error.dark" : "action.selected" } }}
          >
            {listening ? <StopRounded /> : <MicRounded />}
          </IconButton>
        )}
      </Box>
      {listening && <Typography color="error" sx={{ fontSize: 14, fontWeight: 700 }}>{t("Escuchando... hable ahora")}</Typography>}
      <Button
        variant="outlined" onClick={() => void ask()} disabled={!offline.online || asking || text.trim() === ""}
        startIcon={asking ? <CircularProgress size={18} color="inherit" /> : offline.online ? <AutoAwesomeRounded /> : <CloudOffRounded />}
        sx={{ minHeight: 48, fontSize: 16, fontWeight: 700, color: AI_ACCENT, borderColor: AI_ACCENT }}
      >
        {!offline.online ? t("Sin señal") : asking ? t("Pensando...") : t("Sugerir qué elegir")}
      </Button>
      {message && <Alert severity="info" sx={{ fontSize: 15 }}>{message}</Alert>}
      {suggestion && suggestion.category && (
        <Box sx={{ bgcolor: "action.hover", borderRadius: `${R.sm}px`, p: 1.25, display: "grid", gap: 0.75 }} data-testid="assist-suggestion">
          <Box sx={{ display: "flex", gap: 0.75, flexWrap: "wrap", alignItems: "center" }}>
            <Typography sx={{ fontWeight: 800, fontSize: 16 }}>{label(suggestion.category)}</Typography>
            {suggestion.urgency && (
              <Chip size="small" color={URGENCY_COLOR[suggestion.urgency]} label={t(URGENCY_LABEL[suggestion.urgency])} />
            )}
          </Box>
          {suggestion.description && <Typography sx={{ fontSize: 15 }}>{suggestion.description}</Typography>}
          <Typography variant="caption" color="text.secondary">{t("Generado por IA · verifique antes de enviar")}</Typography>
          <Button
            variant="contained" startIcon={<CheckRounded />}
            onClick={() => { haptic(15); onApply(suggestion.category!, suggestion.description ?? ""); setSuggestion(null); }}
            sx={{ minHeight: 48, fontSize: 16, fontWeight: 800 }}
          >
            {t("Usar sugerencia")}
          </Button>
        </Box>
      )}
    </Box>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function ProblemAssistBox(props: ComponentProps<typeof ProblemAssistBoxView>) {
  return <WidgetBoundary label="el asistente de IA"><ProblemAssistBoxView {...props} /></WidgetBoundary>;
}
