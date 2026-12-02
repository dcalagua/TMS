import { Box, Button, Paper, Typography } from "@mui/material";
import { CloudUploadRounded, InfoOutlined, PlayArrowRounded } from "@mui/icons-material";
import type { PortalTripStart, PortalTripStartBlocker } from "../../shared/api/portalApi";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { R } from "../../theme";
import { TOUCH_TARGET } from "./portalUi";

/**
 * «Iniciar viaje» (ADR-044): el conductor de un viaje «Próximo» lo pone en ruta él mismo, cuando la
 * empresa despacha sin almacén (MANUAL) o en modo HYBRID y deja hacerlo. El servidor decide y lo
 * repite al recibirlo; aquí solo se enseña por qué el botón está apagado, en palabras del conductor.
 */

/** La frase de cada motivo, en el orden en que se enseñan. */
export const START_BLOCKER_COPY: Record<PortalTripStartBlocker, string> = {
  LOAD_CHECK_REQUIRED: "Confirma la carga antes de iniciar",
  EXTERNAL_CONFIRMATION_REQUIRED: "La empresa exige la confirmación del almacén/ERP para despachar",
  DRIVER_START_DISABLED: "El inicio de viaje por el conductor está deshabilitado",
  NO_VEHICLE: "El viaje no tiene vehículo asignado",
  NO_DRIVER: "El viaje no tiene conductor asignado",
};

const BLOCKER_ORDER: PortalTripStartBlocker[] = [
  "EXTERNAL_CONFIRMATION_REQUIRED", "DRIVER_START_DISABLED", "NO_VEHICLE", "NO_DRIVER", "LOAD_CHECK_REQUIRED",
];

/**
 * Lo que impide iniciar, contando lo que espera en la cola del teléfono: una confirmación de carga
 * guardada sin señal ya cuenta como hecha (sale antes que el inicio, en la misma fila).
 */
export function startBlockers(start: PortalTripStart | null | undefined, loadCheckDone: boolean): PortalTripStartBlocker[] {
  if (!start) return [];
  return BLOCKER_ORDER.filter((blocker) => start.blockers.includes(blocker)
    && !(blocker === "LOAD_CHECK_REQUIRED" && loadCheckDone));
}

/** Si el botón se puede tocar: el servidor lo permite (o solo faltaba la carga, ya en cola) y hay permiso. */
export function canStartTrip(start: PortalTripStart | null | undefined, loadCheckDone: boolean, permitted: boolean): boolean {
  if (!start || !permitted) return false;
  if (start.allowed) return true;
  return startBlockers(start, loadCheckDone).length === 0 && start.blockers.length > 0;
}

/** Un kilometraje escrito con coma o punto; vacío es «no lo dijo». `undefined` si no es válido. */
export function parseOdometer(raw: string): number | null | undefined {
  const trimmed = raw.trim().replace(/\s/g, "").replace(",", ".");
  if (trimmed === "") return null;
  const value = Number(trimmed);
  if (!Number.isFinite(value) || value < 0 || value > 9_999_999) return undefined;
  return Math.round(value * 10) / 10;
}

export function PortalTripStartCard({ start, plannedDepartureAt, loadCheckDone, permitted, busy, onStart }: {
  start: PortalTripStart | null | undefined;
  plannedDepartureAt: string | null | undefined;
  loadCheckDone: boolean;
  permitted: boolean;
  busy: boolean;
  onStart: () => void;
}) {
  const blockers = startBlockers(start, loadCheckDone);
  const enabled = canStartTrip(start, loadCheckDone, permitted) && !busy;
  return (
    <Paper variant="outlined" aria-label={t("Iniciar viaje")} sx={{
      p: 1.5, borderRadius: `${R.lg}px`, display: "grid", gap: 1,
      borderLeft: "5px solid", borderLeftColor: enabled ? "primary.main" : "divider",
    }}>
      <Typography sx={{ fontWeight: 800, fontSize: 16 }}>{t("Próximo viaje")}</Typography>
      <Typography color="text.secondary" sx={{ fontSize: 15 }}>
        {plannedDepartureAt
          ? t("Salida planificada {{when}}. Aún no despacha.", { when: fmtDateTime(plannedDepartureAt) })
          : t("Este viaje aún no despacha. Puedes revisar las paradas, los documentos y la carga.")}
      </Typography>
      {start && permitted && (
        <Button
          variant="contained" size="large" startIcon={<PlayArrowRounded />} disabled={!enabled} onClick={onStart}
          sx={{ minHeight: TOUCH_TARGET, fontSize: 17, fontWeight: 800, textTransform: "none" }}
        >
          {t("Iniciar viaje")}
        </Button>
      )}
      {blockers.length > 0 && (
        <Box component="ul" aria-label={t("Por qué no se puede iniciar")} sx={{ m: 0, pl: 0, listStyle: "none", display: "grid", gap: 0.5 }}>
          {blockers.map((blocker) => (
            <Typography component="li" key={blocker} color="text.secondary"
              sx={{ fontSize: 14, display: "flex", gap: 0.75, alignItems: "center" }}>
              <InfoOutlined sx={{ fontSize: 18 }} /> {t(START_BLOCKER_COPY[blocker])}
            </Typography>
          ))}
        </Box>
      )}
    </Paper>
  );
}

/** El viaje ya se ve en ruta, pero su inicio aún no llegó al servidor. */
export function StartPendingChip() {
  return <StatusChip tone="inProgress" icon={<CloudUploadRounded />} label={t("En ruta (pendiente de sincronizar)")} />;
}
