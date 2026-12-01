import { useQueryClient } from "@tanstack/react-query";
import { Alert, Button } from "@mui/material";
import { CloudOffRounded, WifiOffRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { useConnectivity } from "../api/connectivity";

/**
 * El aviso de conexión de las pantallas de oficina.
 *
 * Dos casos: el navegador dice que no hay red, o la hay y el servidor no responde. En los dos lo
 * que hay en pantalla sigue ahí (TanStack conserva los datos), así que el aviso lo dice: lo que ves
 * es de antes, y se actualizará solo. «Reintentar ahora» refresca las consultas activas sin esperar
 * al siguiente reintento automático.
 *
 * El portal de transportistas no lo usa: tiene su propio modo sin señal (ADR-019).
 */
export function ConnectivityBanner() {
  const { online, serverUnreachable } = useConnectivity();
  const queryClient = useQueryClient();
  if (online && !serverUnreachable) return null;

  const retry = () => { void queryClient.refetchQueries({ type: "active" }); };

  return (
    <Alert
      severity="warning"
      icon={online ? <CloudOffRounded /> : <WifiOffRounded />}
      role="status"
      sx={{ mb: 2 }}
      action={online ? <Button color="inherit" size="small" onClick={retry}>{t("Reintentar ahora")}</Button> : undefined}
    >
      {online
        ? t("No se puede contactar con el servidor de eTMS. Lo que ves son los últimos datos cargados; seguimos reintentando.")
        : t("Sin conexión a internet. Lo que ves son los últimos datos cargados; se actualizará solo al volver la conexión.")}
    </Alert>
  );
}
