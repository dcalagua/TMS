import { IconButton } from "@mui/material";
import { WhatsApp } from "@mui/icons-material";
import { whatsAppUrl } from "../../shared/api/driverRouteApi";
import { t } from "../../lib/i18n";

/**
 * «WhatsApp» al contacto de la parada, al lado de «Llamar» (ADR-045): `https://wa.me/<dígitos>`. Nada si el
 * teléfono no da un número que WhatsApp entienda.
 */
export function StopWhatsAppButton({ phone }: { phone: string }) {
  const href = whatsAppUrl(phone);
  if (!href) return null;
  return (
    <IconButton component="a" href={href} target="_blank" rel="noopener noreferrer"
      aria-label={t("WhatsApp a {{phone}}", { phone })} sx={{ width: 40, height: 40, color: "success.main" }}>
      <WhatsApp />
    </IconButton>
  );
}
