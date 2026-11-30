import type { ReactNode } from "react";
import { Alert, Box, Button, Card, CardContent, Chip, Divider, LinearProgress, Typography } from "@mui/material";
import { AutoAwesomeRounded, RefreshRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";

/** El acento de todo lo que redacta la IA: el mismo violeta en cada pantalla, para reconocerlo. */
export const AI_ACCENT = "#7E4FB0";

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
 * Reutilizable por las siguientes funciones de IA: solo cambian el título, el texto y el contenido.
 */
export function AiInsightCard({
  title, aiText, statusMessage, model, cached, loading = false, onRegenerate, regenerateLabel, actions, children,
}: AiInsightCardProps) {
  return (
    <Card
      variant="outlined"
      sx={{ borderTop: "3px solid", borderTopColor: AI_ACCENT, position: "relative", overflow: "hidden" }}
      aria-busy={loading}
    >
      <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 1.5, px: 2, py: 1.25 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, minWidth: 0 }}>
          <AutoAwesomeRounded sx={{ fontSize: 20, color: AI_ACCENT }} aria-hidden />
          <Typography component="h2" variant="subtitle1" noWrap sx={{ fontWeight: 700 }}>{title}</Typography>
          <Chip
            size="small" label={t("IA")}
            sx={{ height: 20, fontWeight: 700, bgcolor: `${AI_ACCENT}1F`, color: AI_ACCENT }}
          />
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
      {loading ? <LinearProgress sx={{ height: 2, "& .MuiLinearProgress-bar": { bgcolor: AI_ACCENT } }} /> : <Divider />}
      <CardContent sx={{ p: 2, "&:last-child": { pb: 2 }, display: "grid", gap: 1.5 }}>
        {aiText && (
          <Box
            sx={{
              p: 1.5, borderRadius: 1, bgcolor: `${AI_ACCENT}0F`, borderLeft: "3px solid", borderLeftColor: AI_ACCENT,
            }}
          >
            <Typography variant="body2" sx={{ whiteSpace: "pre-line" }}>{aiText}</Typography>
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
