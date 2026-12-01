import { useEffect } from "react";
import { Link as RouterLink, useParams } from "react-router-dom";
import { Box, CircularProgress, Link, Typography } from "@mui/material";
import { proofOfDeliveryUrl } from "../../shared/api/trackingLinksApi";
import { ProductLockup } from "../../shared/ui/EbimLogo";
import { t } from "../../lib/i18n";

/**
 * `/t/:token/constancia` (ADR-041 §3): el enlace que lleva el mensaje «Entregado». Va directo al PDF de
 * la «Constancia de entrega» que el servidor genera para ese mismo token —sin sesión, con las mismas
 * reglas que el seguimiento: un enlace muerto o un pedido aún no entregado responde 404—. Si el
 * navegador no navega, queda un enlace a mano y otro al seguimiento.
 */
export function TrackingProofOfDeliveryPage() {
  const { token = "" } = useParams<{ token: string }>();
  const url = proofOfDeliveryUrl(token);

  useEffect(() => {
    window.location.replace(url);
  }, [url]);

  return (
    <Box component="main" sx={{ minHeight: "100dvh", display: "flex", justifyContent: "center", bgcolor: "background.default" }}>
      <Box sx={{ width: "100%", maxWidth: 480, px: 2, py: 3, boxSizing: "border-box", display: "grid", gap: 2, alignContent: "start" }}>
        <ProductLockup name="eTMS" nameSize={20} markSize={14} />
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
          <CircularProgress size={22} aria-hidden />
          <Typography component="h1" variant="h6" sx={{ fontWeight: 800 }}>{t("Abriendo tu constancia de entrega...")}</Typography>
        </Box>
        <Typography variant="body2" color="text.secondary">
          {t("Si no se descarga sola,")} <Link href={url} rel="noreferrer">{t("descárgala aquí")}</Link>.
        </Typography>
        <Link component={RouterLink} to={`/t/${encodeURIComponent(token)}`}>{t("Ver el seguimiento del pedido")}</Link>
      </Box>
    </Box>
  );
}
