import { Box, Button, IconButton, InputAdornment, TextField } from "@mui/material";
import { CloseRounded, QrCodeScannerRounded, SearchRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";

/**
 * Buscar por cliente, pedido o guía, con el botón de escanear al lado: lo primero que el conductor
 * tiene a mano en la ruta. Botones de 48 px, para el pulgar.
 */
export function PortalFinderBar({ value, onChange, onScan, placeholder }: {
  value: string;
  onChange: (next: string) => void;
  onScan: () => void;
  placeholder?: string;
}) {
  return (
    <Box role="search" sx={{ display: "flex", gap: 1, alignItems: "stretch" }}>
      <TextField
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder ?? t("Buscar cliente, pedido o guía")}
        fullWidth
        slotProps={{
          htmlInput: { "aria-label": t("Buscar cliente, pedido o guía"), enterKeyHint: "search", autoCorrect: "off" },
          input: {
            sx: { minHeight: 48, fontSize: 16, bgcolor: "background.paper" },
            startAdornment: <InputAdornment position="start"><SearchRounded /></InputAdornment>,
            endAdornment: value !== "" ? (
              <InputAdornment position="end">
                <IconButton onClick={() => onChange("")} aria-label={t("Limpiar búsqueda")} edge="end">
                  <CloseRounded />
                </IconButton>
              </InputAdornment>
            ) : undefined,
          },
        }}
      />
      <Button
        variant="contained" onClick={onScan} startIcon={<QrCodeScannerRounded />}
        aria-label={t("Escanear pedido o guía")}
        sx={{ minHeight: 48, minWidth: 0, px: 2, fontWeight: 800, textTransform: "none", fontSize: 15, flexShrink: 0 }}
      >
        {t("Escanear")}
      </Button>
    </Box>
  );
}
