import { useEffect, useState } from "react";
import {
  Alert, Box, Button, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, Typography,
} from "@mui/material";
import { DownloadRounded } from "@mui/icons-material";
import { saveDownloadedFile, type DownloadedFile } from "../api/httpClient";
import { t } from "../../lib/i18n";

interface VideoPlayerDialogProps {
  title: string;
  /** Trae los bytes por la API (bearer + `X-Company-Id`): un video de evidencia no tiene URL (ADR-006). */
  load: (signal: AbortSignal) => Promise<DownloadedFile>;
  fallbackName: string;
  onClose: () => void;
}

/**
 * Ver un video de evidencia en la oficina (V89): la entrega grabada en la puerta o la incidencia.
 * Se descarga una vez por la API, se reproduce desde un object URL que se revoca al cerrar, y se
 * puede guardar. Nunca un enlace del almacén.
 */
export function VideoPlayerDialog({ title, load, fallbackName, onClose }: VideoPlayerDialogProps) {
  const [file, setFile] = useState<DownloadedFile | null>(null);
  const [url, setUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    let created: string | null = null;
    load(controller.signal)
      .then((downloaded) => {
        if (controller.signal.aborted) return;
        setFile(downloaded);
        if (typeof URL.createObjectURL === "function") {
          created = URL.createObjectURL(downloaded.blob);
          setUrl(created);
        }
      })
      .catch(() => { if (!controller.signal.aborted) setFailed(true); });
    return () => {
      controller.abort();
      if (created) URL.revokeObjectURL(created);
    };
    // Solo al abrir: `load` cambia en cada render del padre, y el video es el mismo mientras el diálogo vive.
  }, []);

  return (
    <Dialog open onClose={onClose} maxWidth="md" fullWidth aria-labelledby="video-player-title">
      <DialogTitle id="video-player-title">{title}</DialogTitle>
      <DialogContent sx={{ display: "grid", placeItems: "center", minHeight: 200 }}>
        {failed ? (
          <Alert severity="error" sx={{ width: "100%" }}>{t("No se pudo abrir el video.")}</Alert>
        ) : url ? (
          <Box component="video" src={url} controls autoPlay playsInline aria-label={title}
            sx={{ width: "100%", maxHeight: "70vh", bgcolor: "#000", borderRadius: 1 }} />
        ) : (
          <Box sx={{ display: "grid", placeItems: "center", gap: 1 }}>
            <CircularProgress size={28} />
            <Typography variant="body2" color="text.secondary">{t("Cargando video…")}</Typography>
          </Box>
        )}
      </DialogContent>
      <DialogActions>
        <Button startIcon={<DownloadRounded />} disabled={!file}
          onClick={() => file && saveDownloadedFile(file, fallbackName)}>
          {t("Descargar")}
        </Button>
        <Button variant="contained" onClick={onClose}>{t("Cerrar")}</Button>
      </DialogActions>
    </Dialog>
  );
}
