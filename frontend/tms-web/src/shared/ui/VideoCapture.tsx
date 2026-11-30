import { useEffect, useState, type ChangeEvent } from "react";
import { Box, Button, LinearProgress, Typography } from "@mui/material";
import { DeleteOutlineRounded, VideocamRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { fmtMegabytes } from "../../lib/videos";
import { R } from "../../theme";

interface VideoCaptureProps {
  value: File | null;
  onChange: (next: File | null) => void;
  disabled?: boolean;
  /** Mensaje de validación bajo el control. */
  error?: string | null;
  /** 0..1 mientras se sube; `null` cuando no. */
  progress?: number | null;
}

/**
 * «Grabar video» (V88): `accept="video/*"` con `capture="environment"` abre la cámara trasera del
 * teléfono en modo video; en un ordenador deja elegir un archivo. Un video, sin recortar ni
 * recomprimir (el navegador no puede hacerlo bien): la vista previa es un object URL que se revoca
 * al quitarlo o al cerrar.
 */
export function VideoCapture({ value, onChange, disabled = false, error, progress = null }: VideoCaptureProps) {
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);

  useEffect(() => {
    if (!value || typeof URL.createObjectURL !== "function") {
      setPreviewUrl(null);
      return undefined;
    }
    const url = URL.createObjectURL(value);
    setPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [value]);

  function pick(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0] ?? null;
    // Se limpia para que volver a elegir el mismo video vuelva a disparar `change`.
    event.target.value = "";
    if (file) onChange(file);
  }

  return (
    <Box sx={{ display: "grid", gap: 1 }}>
      {value && (
        <Box sx={{ border: "1px solid", borderColor: error ? "error.main" : "divider", borderRadius: `${R.md}px`, p: 1, display: "grid", gap: 1 }}>
          {previewUrl && (
            <Box component="video" src={previewUrl} controls playsInline preload="metadata"
              aria-label={t("Video")} sx={{ width: "100%", maxHeight: 220, borderRadius: `${R.sm}px`, bgcolor: "#000" }} />
          )}
          <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
            <Typography sx={{ flex: 1, fontSize: 15, fontWeight: 700 }}>
              {t("Video listo · {{size}}", { size: fmtMegabytes(value.size) })}
            </Typography>
            <Button color="inherit" startIcon={<DeleteOutlineRounded />} onClick={() => onChange(null)} disabled={disabled}>
              {t("Quitar video")}
            </Button>
          </Box>
          {progress !== null && (
            <Box role="status" aria-live="polite">
              <LinearProgress variant="determinate" value={Math.round(progress * 100)} />
              <Typography color="text.secondary" sx={{ fontSize: 13, mt: 0.5 }}>
                {t("Subiendo video… {{percent}} %", { percent: Math.round(progress * 100) })}
              </Typography>
            </Box>
          )}
        </Box>
      )}
      <Button
        component="label" variant="outlined" fullWidth startIcon={<VideocamRounded />} disabled={disabled}
        sx={{ minHeight: 52, fontSize: 16, fontWeight: 700 }}
      >
        {value ? t("Grabar otro video") : t("Grabar video")}
        <input
          type="file" hidden accept="video/*" capture="environment" onChange={pick}
          aria-label={t("Grabar video")} data-testid="video-input" disabled={disabled}
        />
      </Button>
      {error
        ? <Typography color="error" sx={{ fontSize: 15, fontWeight: 700 }}>{error}</Typography>
        : <Typography color="text.secondary" sx={{ fontSize: 14 }}>
          {t("Un video corto (hasta 1 minuto) de lo que entregaste o encontraste.")}
        </Typography>}
    </Box>
  );
}
