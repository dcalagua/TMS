import type { ReactNode } from "react";
import { Alert, Box, Button, Card, CardContent, LinearProgress, Typography } from "@mui/material";
import { AutoAwesomeRounded, RefreshRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { WidgetBoundary } from "../errors/WidgetBoundary";
import type { ComponentProps } from "react";

/**
 * El acento de todo lo que redacta la IA: el mismo violeta en cada pantalla, para reconocerlo.
 *
 * Diseño v2: es una variable CSS (`--tms-ai`) que el proveedor del tema reescribe con el modo, así
 * que pasa AA como texto en claro (#6D4AE0) y en oscuro (#B9A4FF). Para fondos translúcidos usar
 * `AI_SOFT` / `aiAlpha()`, nunca concatenar un sufijo hex: una variable no admite `${AI_ACCENT}1F`.
 */
export const AI_ACCENT = "var(--tms-ai)";
/** Fondo suave de una superficie de IA (8 % en claro, 14 % en oscuro). */
export const AI_SOFT = "var(--tms-ai-soft)";
/** Borde de una superficie de IA. */
export const AI_BORDER = "var(--tms-ai-border)";
/** El degradado IA (violeta → petróleo): solo bordes, baldosas e iconos de superficies de IA. */
export const AI_GRADIENT = "var(--tms-ai-gradient)";
/** El mismo degradado muy rebajado, para el fondo de una tarjeta de IA. */
export const AI_GRADIENT_SOFT = "var(--tms-ai-gradient-soft)";

/** El acento IA a una opacidad dada (0-1), para fondos y bordes. */
export function aiAlpha(opacity: number): string {
  return `color-mix(in srgb, var(--tms-ai) ${Math.round(opacity * 100)}%, transparent)`;
}

/** La baldosa del icono de IA: el destello blanco sobre el degradado. Decorativa. */
export function AiGlyph({ size = 28 }: { size?: number }) {
  return (
    <Box aria-hidden sx={{
      width: size, height: size, flexShrink: 0, borderRadius: `${Math.round(size * 0.32)}px`,
      display: "grid", placeItems: "center", background: AI_GRADIENT, color: "#fff",
      boxShadow: "0 4px 12px -4px rgba(91,63,208,.55)",
      "& svg": { fontSize: Math.round(size * 0.6) },
    }}>
      <AutoAwesomeRounded />
    </Box>
  );
}

/** La pastilla «IA» que acompaña a todo título de una superficie de IA. */
export function AiBadge({ label }: { label?: string }) {
  return (
    <Box component="span" sx={{
      display: "inline-flex", alignItems: "center", height: 20, px: 0.85, borderRadius: 999,
      fontSize: 10.5, fontWeight: 800, letterSpacing: ".06em", color: AI_ACCENT,
      bgcolor: AI_SOFT, border: "1px solid", borderColor: AI_BORDER, flexShrink: 0,
    }}>
      {label ?? t("IA")}
    </Box>
  );
}

export interface AiInsightCardProps {
  title: string;
  /** Texto redactado por el modelo. Se pinta resaltado y con el aviso de verificación. */
  aiText?: string | null;
  /** Por qué no hay texto de la IA (desactivada, cupo agotado...). Se pinta como aviso informativo. */
  statusMessage?: string | null;
  model?: string | null;
  cached?: boolean;
  loading?: boolean;
  /** Vuelve a pedir la respuesta. Sin él no hay botón. */
  onRegenerate?: () => void;
  regenerateLabel?: string;
  actions?: ReactNode;
  /** Lo determinista: hallazgos, cifras. Se pinta siempre, haya IA o no. */
  children?: ReactNode;
}

/**
 * La tarjeta común de toda función de IA (ADR-035): el icono, el acento violeta, el aviso
 * "Generado por IA · verifique antes de actuar" pegado a cada texto del modelo, y el estado cuando
 * no lo hay. El contenido determinista (`children`) se pinta siempre debajo: la IA añade palabras,
 * nunca quita datos.
 *
 * Diseño v2: un filo superior con el degradado IA y la baldosa del destello. Ninguna otra tarjeta
 * del producto lleva ese degradado, así que «esto lo escribió un modelo» se reconoce sin leer.
 *
 * Reutilizable por las siguientes funciones de IA: solo cambian el título, el texto y el contenido.
 */
function AiInsightCardView({
  title, aiText, statusMessage, model, cached, loading = false, onRegenerate, regenerateLabel, actions, children,
}: AiInsightCardProps) {
  return (
    <Card
      variant="outlined"
      sx={{
        position: "relative", overflow: "hidden", borderColor: AI_BORDER,
        "&:hover": { borderColor: AI_BORDER },
        "&::before": { content: '""', position: "absolute", inset: "0 0 auto 0", height: 3, background: AI_GRADIENT },
      }}
      aria-busy={loading}
    >
      <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 1.5, px: 2, pt: 1.75, pb: 1.25, flexWrap: "wrap" }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.25, minWidth: 0 }}>
          <AiGlyph size={28} />
          <Typography component="h2" variant="subtitle1" noWrap sx={{ fontWeight: 800, letterSpacing: "-0.01em" }}>{title}</Typography>
          <AiBadge />
        </Box>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexShrink: 0 }}>
          {actions}
          {onRegenerate && (
            <Button
              size="small" startIcon={<RefreshRounded />} onClick={onRegenerate} disabled={loading}
              sx={{ color: AI_ACCENT }}
            >
              {regenerateLabel ?? t("Regenerar")}
            </Button>
          )}
        </Box>
      </Box>
      {loading
        ? <LinearProgress sx={{ height: 2, bgcolor: AI_SOFT, "& .MuiLinearProgress-bar": { background: AI_GRADIENT } }} />
        : <Box aria-hidden sx={{ height: "1px", bgcolor: "divider" }} />}
      <CardContent sx={{ p: 2, "&:last-child": { pb: 2 }, display: "grid", gap: 1.5 }}>
        {aiText && (
          <Box sx={{ p: 1.75, borderRadius: "12px", background: AI_GRADIENT_SOFT, border: "1px solid", borderColor: AI_BORDER }}>
            <Typography variant="body2" sx={{ whiteSpace: "pre-line", fontSize: 13.5, lineHeight: 1.6 }}>{aiText}</Typography>
            <AiDisclaimer model={model} cached={cached} />
          </Box>
        )}
        {!aiText && statusMessage && (
          <Alert severity="info" variant="outlined" sx={{ py: 0 }}>{statusMessage}</Alert>
        )}
        {children}
      </CardContent>
    </Card>
  );
}

/** El aviso que acompaña a cada texto del modelo. Exportado para los textos sueltos de un hallazgo. */
export function AiDisclaimer({ model, cached, text }: { model?: string | null; cached?: boolean; text?: string }) {
  return (
    <Typography
      variant="caption" color="text.secondary"
      sx={{ display: "flex", alignItems: "center", gap: 0.5, mt: 0.75 }}
    >
      <AutoAwesomeRounded sx={{ fontSize: 13, color: AI_ACCENT }} aria-hidden />
      {text ?? t("Generado por IA · verifique antes de actuar")}
      {model ? ` · ${model}` : ""}
      {cached ? ` · ${t("en caché")}` : ""}
    </Typography>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function AiInsightCard(props: ComponentProps<typeof AiInsightCardView>) {
  return <WidgetBoundary label="el panel de IA"><AiInsightCardView {...props} /></WidgetBoundary>;
}
