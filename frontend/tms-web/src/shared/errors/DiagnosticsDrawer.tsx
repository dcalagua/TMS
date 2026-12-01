import { useEffect, useState, useSyncExternalStore } from "react";
import { Box, Button, Chip, Drawer, IconButton, Stack, Tooltip, Typography } from "@mui/material";
import { CloseRounded, ContentCopyRounded, DeleteSweepRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { toast } from "../../lib/ui";
import { useConnectivity } from "../api/connectivity";
import {
  clearClientErrors, getClientErrors, subscribeClientErrors, type ClientErrorKind,
} from "./clientErrorLog";
import { diagnosticsReport, isDiagnosticsShortcut } from "./diagnostics";

const KIND_LABEL: Record<ClientErrorKind, string> = {
  "render": "Pantalla",
  "widget": "Bloque",
  "uncaught": "Sin capturar",
  "unhandled-rejection": "Promesa",
  "api": "API",
  "chunk-load": "Descarga",
  "network": "Red",
  "query": "Consulta",
};

function openedByUrl(): boolean {
  try {
    const params = new URLSearchParams(window.location.search);
    return params.get("diagnostico") === "1" || params.get("diagnostics") === "1";
  } catch {
    return false;
  }
}

/**
 * El cajón oculto de diagnóstico: los últimos errores del navegador, para soporte.
 *
 * No está en ningún menú a propósito. Se abre con `Ctrl+Alt+Shift+D` o con `?diagnostico=1` en la
 * URL, cuando soporte se lo pide a alguien al teléfono; «Copiar informe» deja en el portapapeles
 * un JSON con los errores y sus códigos de referencia.
 */
export function DiagnosticsDrawer() {
  const [open, setOpen] = useState(openedByUrl);
  const entries = useSyncExternalStore(subscribeClientErrors, getClientErrors, getClientErrors);
  const connectivity = useConnectivity();

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (!isDiagnosticsShortcut(event)) return;
      event.preventDefault();
      setOpen((value) => !value);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(diagnosticsReport(entries, connectivity.online));
      toast(t("Informe copiado al portapapeles"), "success");
    } catch {
      toast(t("No se pudo copiar el informe"), "error");
    }
  };

  return (
    <Drawer anchor="right" open={open} onClose={() => setOpen(false)}
      slotProps={{ paper: { sx: { width: { xs: "100%", sm: 460 } }, "aria-labelledby": "diagnostics-title" } as object }}>
      <Box sx={{ p: 2, display: "flex", alignItems: "center", gap: 1, borderBottom: "1px solid", borderColor: "divider" }}>
        <Typography id="diagnostics-title" variant="h6" component="h2" sx={{ flex: 1 }}>{t("Diagnóstico")}</Typography>
        <Tooltip title={t("Cerrar")}>
          <IconButton onClick={() => setOpen(false)} aria-label={t("Cerrar")}><CloseRounded /></IconButton>
        </Tooltip>
      </Box>
      <Box sx={{ p: 2, display: "grid", gap: 1.5 }}>
        <Typography variant="body2" color="text.secondary">
          {t("Los últimos errores de este navegador. No se envían a ningún sitio: copia el informe y pégalo en el ticket de soporte.")}
        </Typography>
        <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: "wrap" }}>
          <Chip size="small" color={connectivity.online && !connectivity.serverUnreachable ? "success" : "warning"}
            label={!connectivity.online ? t("Sin conexión") : connectivity.serverUnreachable ? t("Servidor sin respuesta") : t("En línea")} />
          <Chip size="small" label={t("{{n}} registrados", { n: entries.length })} />
        </Stack>
        <Stack direction="row" spacing={1}>
          <Button size="small" variant="outlined" startIcon={<ContentCopyRounded />} onClick={() => void copy()}>
            {t("Copiar informe")}
          </Button>
          <Button size="small" startIcon={<DeleteSweepRounded />} onClick={clearClientErrors} disabled={entries.length === 0}>
            {t("Vaciar")}
          </Button>
        </Stack>
        {entries.length === 0 ? (
          <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: "center" }}>
            {t("Sin errores registrados en esta sesión.")}
          </Typography>
        ) : (
          <Box component="ol" aria-label={t("Errores registrados")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1 }}>
            {entries.map((entry) => (
              <Box component="li" key={entry.id} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 1.5, p: 1.25 }}>
                <Stack direction="row" spacing={1} sx={{ alignItems: "center", mb: 0.5 }}>
                  <Chip size="small" variant="outlined" label={t(KIND_LABEL[entry.kind])} />
                  <Typography variant="caption" color="text.secondary">{fmtDateTime(entry.at)}</Typography>
                  {entry.status !== null && <Typography variant="caption" color="text.secondary">HTTP {entry.status}</Typography>}
                </Stack>
                <Typography variant="body2" sx={{ fontWeight: 600, wordBreak: "break-word" }}>{entry.message}</Typography>
                <Typography variant="caption" color="text.secondary" sx={{ display: "block", wordBreak: "break-all" }}>
                  {entry.route}{entry.scope ? ` · ${entry.scope}` : ""}{entry.code ? ` · ${entry.code}` : ""}
                </Typography>
                {entry.correlationId && (
                  <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                    {t("Código de referencia")}: <Box component="code" sx={{ userSelect: "all" }}>{entry.correlationId}</Box>
                  </Typography>
                )}
                {(entry.stack || entry.componentStack) && (
                  <Box component="details" sx={{ mt: 0.5 }}>
                    <Box component="summary" sx={{ cursor: "pointer", fontSize: 12, color: "text.secondary" }}>{t("Detalle técnico")}</Box>
                    <Box component="pre" sx={{ fontSize: 11, whiteSpace: "pre-wrap", wordBreak: "break-all", maxHeight: 220, overflow: "auto", m: 0, mt: 0.5 }}>
                      {[entry.stack, entry.componentStack].filter(Boolean).join("\n")}
                    </Box>
                  </Box>
                )}
              </Box>
            ))}
          </Box>
        )}
      </Box>
    </Drawer>
  );
}
