import { useState } from "react";
import { Alert, AlertTitle, Box, Button } from "@mui/material";
import { AltRouteRounded } from "@mui/icons-material";
import type { PortalRouteChange } from "../../shared/api/portalApi";
import { fmtTime } from "../../lib/locale";
import { t } from "../../lib/i18n";

const KEY = "tms.portal.routeChangeSeen.";

function seen(tripId: string): string | null {
  try {
    return localStorage.getItem(KEY + tripId);
  } catch {
    return null;
  }
}

function markSeen(tripId: string, changedAt: string) {
  try {
    localStorage.setItem(KEY + tripId, changedAt);
  } catch {
    // Sin almacenamiento el aviso vuelve a salir al recargar: molesto, nunca peligroso.
  }
}

/**
 * «La oficina reordenó tus paradas» (ADR-037). Sale cuando la oficina cambió el orden después de la
 * salida - reoptimizó en ruta o agregó una parada urgente - y se queda hasta que el conductor lo da
 * por visto. Las paradas de abajo ya vienen en el orden nuevo; el detalle está en el chat.
 *
 * «Visto» se recuerda por viaje y por cambio en este teléfono: un cambio nuevo vuelve a avisar.
 */
export function RouteChangeBanner({ tripId, change, onOpenChat }: {
  tripId: string;
  change: PortalRouteChange | null | undefined;
  onOpenChat: () => void;
}) {
  const [dismissed, setDismissed] = useState<string | null>(() => seen(tripId));
  // ADR-045: un orden que eligió el propio conductor (o que la oficina le aprobó) no es una sorpresa que avisar.
  if (!change || change.source === "DRIVER" || dismissed === change.changedAt) return null;

  function acknowledge() {
    if (!change) return;
    markSeen(tripId, change.changedAt);
    setDismissed(change.changedAt);
  }

  return (
    <Alert severity="info" icon={<AltRouteRounded />} sx={{ fontSize: 15 }} role="status">
      <AlertTitle sx={{ fontWeight: 800 }}>{t("La oficina reordenó tus paradas")}</AlertTitle>
      {t("A las {{time}}. Sigue el orden de abajo: ya es el nuevo.", { time: fmtTime(change.changedAt) })}
      <Box sx={{ display: "flex", gap: 1, mt: 1, flexWrap: "wrap" }}>
        <Button size="small" variant="contained" onClick={acknowledge} sx={{ minHeight: 40, textTransform: "none" }}>
          {t("Entendido")}
        </Button>
        <Button size="small" variant="outlined" onClick={onOpenChat} sx={{ minHeight: 40, textTransform: "none" }}>
          {t("Ver mensaje")}
        </Button>
      </Box>
    </Alert>
  );
}
