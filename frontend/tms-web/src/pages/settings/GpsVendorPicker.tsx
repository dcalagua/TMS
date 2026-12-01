import { useState } from "react";
import { Alert, Avatar, Box, ButtonBase, InputAdornment, Stack, TextField, Typography, alpha } from "@mui/material";
import { SearchRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { R } from "../../theme";
import { providerName } from "./gpsProviders";
import { searchVendors, vendorInitials, type GpsVendor } from "./gpsVendorCatalogue";

/**
 * Paso «Elija su proveedor» del alta de una conexión GPS. Perú primero (donde está la mayoría de los
 * clientes), luego las plataformas globales y el webhook genérico. Elegir solo preselecciona el tipo de
 * conexión y el nombre: el resto del formulario es el de siempre.
 */
export function GpsVendorPicker({ onChoose }: { onChoose: (vendor: GpsVendor) => void }) {
  const [query, setQuery] = useState("");
  const found = searchVendors(query);
  const peru = found.filter((vendor) => vendor.region === "PE");
  const global = found.filter((vendor) => vendor.region === "GLOBAL");

  return (
    <Stack spacing={2}>
      <Typography variant="body2" color="text.secondary">
        {t("La conexión se configura con los datos que entrega su proveedor; si su proveedor no aparece, use el webhook genérico.")}
      </Typography>
      <TextField
        size="small" fullWidth value={query} placeholder={t("Buscar proveedor…")}
        onChange={(event) => setQuery(event.target.value)}
        slotProps={{
          htmlInput: { "aria-label": t("Buscar proveedor") },
          input: { startAdornment: <InputAdornment position="start"><SearchRounded fontSize="small" /></InputAdornment> },
        }}
      />
      {peru.length > 0 && <VendorGroup title={t("Proveedores en Perú")} vendors={peru} onChoose={onChoose} />}
      {global.length > 0 && <VendorGroup title={t("Plataformas globales")} vendors={global} onChoose={onChoose} />}
      {found.length === 0 && (
        <Typography variant="body2" color="text.secondary">
          {t("Ningún proveedor coincide. Use «Otro proveedor (webhook genérico)».")}
        </Typography>
      )}
      <Alert severity="info" variant="outlined">
        {t("En Perú, los vehículos de carga y distribución de mercancías transmiten su GPS a la SUTRAN a través de su proveedor. Esa transmisión la sigue haciendo su proveedor: la conexión con TMS es aparte y no la reemplaza.")}
      </Alert>
    </Stack>
  );
}

function VendorGroup({ title, vendors, onChoose }: { title: string; vendors: GpsVendor[]; onChoose: (vendor: GpsVendor) => void }) {
  return (
    <Box component="section" aria-label={title}>
      <Typography sx={{ fontSize: 11, fontWeight: 800, letterSpacing: ".1em", textTransform: "uppercase", color: "text.secondary", mb: 1 }}>
        {title}
      </Typography>
      <Box sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr" } }}>
        {vendors.map((vendor) => (
          <ButtonBase
            key={vendor.id}
            onClick={() => onChoose(vendor)}
            aria-label={t("Elegir {{name}}", { name: t(vendor.name) })}
            sx={(theme) => ({
              display: "flex", alignItems: "flex-start", gap: 1.25, p: 1.25, textAlign: "left", borderRadius: `${R.md}px`,
              border: `1px solid ${theme.palette.divider}`, justifyContent: "flex-start",
              "&:hover, &:focus-visible": { borderColor: theme.palette.primary.main, bgcolor: alpha(theme.palette.primary.main, 0.06) },
            })}
          >
            <Avatar variant="rounded" sx={(theme) => ({
              width: 34, height: 34, fontSize: 13, fontWeight: 800,
              bgcolor: alpha(theme.palette.primary.main, 0.12), color: "primary.main",
            })}>
              {vendorInitials(vendor.name)}
            </Avatar>
            <Box sx={{ minWidth: 0 }}>
              <Typography variant="body2" sx={{ fontWeight: 700 }}>{t(vendor.name)}</Typography>
              <Typography variant="caption" color="text.secondary" component="p">{t(vendor.summary)}</Typography>
              <Typography variant="caption" sx={{ color: "primary.main", fontWeight: 600 }}>
                {vendor.provider === "GENERIC_WEBHOOK"
                  ? t("Webhook firmado (el proveedor envía las posiciones)")
                  : t("Plataforma {{name}} (TMS consulta)", { name: providerName(vendor.provider) })}
              </Typography>
            </Box>
          </ButtonBase>
        ))}
      </Box>
    </Box>
  );
}
