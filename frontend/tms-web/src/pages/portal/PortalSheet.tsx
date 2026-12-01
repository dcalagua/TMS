import { useRef, type ReactNode } from "react";
import { Box, Button, Drawer, IconButton, Typography, useMediaQuery, useTheme } from "@mui/material";
import { AddAPhotoRounded, CloseRounded } from "@mui/icons-material";
import { downscalePhoto, photoProblem } from "../../lib/images";
import { t } from "../../lib/i18n";
import { R } from "../../theme";
import { READABLE_INPUTS, SAFE_AREA } from "./portalUi";

/**
 * La hoja del portal para las acciones del conductor de V82 (chat, carga): por abajo en el
 * teléfono y por la derecha en una pantalla ancha, con cabecera fija y pie fijo — la misma forma
 * que las hojas de entrega e incidencia.
 */
export function PortalSheet({ title, subtitle, onClose, busy = false, footer, children, labelId }: {
  title: string;
  subtitle?: ReactNode;
  onClose: () => void;
  busy?: boolean;
  footer?: ReactNode;
  children: ReactNode;
  labelId: string;
}) {
  const theme = useTheme();
  const wide = useMediaQuery(theme.breakpoints.up("sm"));
  return (
    <Drawer
      anchor={wide ? "right" : "bottom"}
      open
      onClose={() => { if (!busy) onClose(); }}
      sx={{ zIndex: (th) => th.zIndex.drawer + 2 }}
      slotProps={{
        paper: {
          role: "dialog",
          "aria-labelledby": labelId,
          sx: {
            display: "flex", flexDirection: "column", backgroundImage: "none", ...READABLE_INPUTS,
            ...(wide
              ? { width: 520, maxWidth: "100%", height: "100%" }
              : {
                height: `calc(100dvh - ${SAFE_AREA.top} - 12px)`,
                borderTopLeftRadius: `${R.xl}px`, borderTopRightRadius: `${R.xl}px`,
                pl: SAFE_AREA.left, pr: SAFE_AREA.right,
              }),
          },
        },
      }}
    >
      <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1, px: 2, pt: 1.5, pb: 1.5, borderBottom: "1px solid", borderColor: "divider", flexShrink: 0 }}>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography id={labelId} component="h2" sx={{ fontWeight: 800, fontSize: 19, lineHeight: 1.25 }}>{title}</Typography>
          {subtitle && <Typography component="div" color="text.secondary" sx={{ fontSize: 15, mt: 0.25 }}>{subtitle}</Typography>}
        </Box>
        <IconButton onClick={onClose} aria-label={t("Cerrar")} disabled={busy} sx={{ width: 48, height: 48, mt: -0.5 }}>
          <CloseRounded />
        </IconButton>
      </Box>
      {children}
      {footer && (
        <Box sx={{
          flexShrink: 0, borderTop: "1px solid", borderColor: "divider", bgcolor: "background.paper",
          px: 2, pt: 1.5, pb: `calc(${SAFE_AREA.bottom} + 12px)`, display: "grid", gap: 1,
        }}>
          {footer}
        </Box>
      )}
    </Drawer>
  );
}

/**
 * Un botón que abre la cámara (o la galería) y devuelve una foto ya reducida. Rechaza lo que no es
 * una imagen o pesa demasiado con la frase que se enseña al conductor.
 */
export function PhotoPickerButton({ onPicked, onProblem, disabled, label }: {
  onPicked: (photo: Blob) => void;
  onProblem: (message: string) => void;
  disabled?: boolean;
  label: string;
}) {
  const input = useRef<HTMLInputElement>(null);
  async function picked(file: File | undefined) {
    if (!file) return;
    let photo: Blob = file;
    try { photo = await downscalePhoto(file); } catch { /* se envía tal cual */ }
    const problem = photoProblem(photo);
    if (problem === "type") { onProblem(t("La foto no es JPEG, PNG ni WebP. Vuelve a tomarla.")); return; }
    if (problem === "size") { onProblem(t("La foto pesa más de 6 MB. Vuelve a tomarla.")); return; }
    onPicked(photo);
  }
  return (
    <>
      <input
        ref={input} type="file" accept="image/*" capture="environment" hidden
        data-testid="photo-input"
        onChange={(event) => { void picked(event.target.files?.[0]); event.target.value = ""; }}
      />
      <Button
        variant="outlined" startIcon={<AddAPhotoRounded />} disabled={disabled}
        onClick={() => input.current?.click()}
        sx={{ minHeight: 48, fontWeight: 800, textTransform: "none" }}
      >
        {label}
      </Button>
    </>
  );
}
