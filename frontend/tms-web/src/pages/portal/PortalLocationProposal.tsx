import { useState } from "react";
import { Box, Button, CircularProgress, Typography } from "@mui/material";
import { EditLocationAltRounded } from "@mui/icons-material";
import {
  fetchPortalLocationProposals, type LocationProposal, type LocationProposalStatus,
} from "../../shared/api/driverAppApi";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtNumber } from "../../lib/locale";
import { notifyError, promptDialog, toast } from "../../lib/ui";
import { usePortalOffline } from "./offline/offlineContext";
import { isDriverEntry } from "./offline/types";
import { usePortalQuery } from "./offline/usePortalQuery";
import { portalProposalsKey, useDriverAction } from "./driverAppOutbox";
import { ExecutionRejectedError } from "./portalExecution";

/** Una lectura del GPS del teléfono con su precisión, o null si el navegador no la dio. */
export interface FieldPosition {
  latitude: number;
  longitude: number;
  accuracyM: number | null;
}

const FIELD_WAIT_MS = 15_000;

/**
 * La posición del teléfono para proponer dónde está el cliente: lectura fresca y precisa (no una de
 * hace un minuto, como en «Llegué»), con la precisión que el GPS dice tener.
 */
export function fieldPosition(): Promise<FieldPosition | null> {
  if (typeof navigator === "undefined" || !navigator.geolocation) return Promise.resolve(null);
  return new Promise((resolve) => {
    let settled = false;
    const finish = (value: FieldPosition | null) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      resolve(value);
    };
    const timer = setTimeout(() => finish(null), FIELD_WAIT_MS);
    try {
      navigator.geolocation.getCurrentPosition(
        (position) => finish({
          latitude: Number(position.coords.latitude.toFixed(6)),
          longitude: Number(position.coords.longitude.toFixed(6)),
          accuracyM: Number.isFinite(position.coords.accuracy) ? Math.round(position.coords.accuracy * 10) / 10 : null,
        }),
        () => finish(null),
        { enableHighAccuracy: true, timeout: FIELD_WAIT_MS - 500, maximumAge: 0 },
      );
    } catch {
      finish(null);
    }
  });
}

const STATUS_LABEL: Record<LocationProposalStatus, string> = {
  PENDING: "Ubicación propuesta · en revisión",
  APPROVED: "Ubicación corregida por la oficina",
  REJECTED: "La oficina mantuvo la ubicación",
};

export function usePortalProposals(companyId: string, tripId: string) {
  return usePortalQuery({
    queryKey: portalProposalsKey(companyId, tripId),
    companyId,
    snapshotKey: `proposals:${tripId}`,
    fetcher: (signal) => fetchPortalLocationProposals(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
  });
}

/**
 * «Corregir ubicación del cliente» en una parada (V82): manda la posición del teléfono como una
 * propuesta. No cambia nada por sí sola: la oficina la revisa en un mapa y decide.
 */
export function StopLocationProposal({ companyId, tripId, shipmentNumber, stopId, stopLabel, proposals, canPropose }: {
  companyId: string;
  tripId: string;
  shipmentNumber: string | null;
  stopId: string;
  stopLabel: string;
  proposals: LocationProposal[];
  canPropose: boolean;
}) {
  const { entries } = usePortalOffline();
  const run = useDriverAction(companyId, tripId, shipmentNumber);
  const [busy, setBusy] = useState(false);
  const latest = (Array.isArray(proposals) ? [...proposals] : []).filter((proposal) => proposal.tripStopId === stopId)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt))[0] ?? null;
  const queued = entries.some((entry) => isDriverEntry(entry) && entry.tripId === tripId
    && entry.action.type === "LOCATION_PROPOSAL" && entry.action.stopId === stopId && entry.state !== "FAILED");

  async function propose() {
    const note = await promptDialog({
      title: t("¿Corregir la ubicación del cliente?"),
      text: t("Se enviará a la oficina la posición actual de tu teléfono. Hazlo en la puerta del cliente; la oficina decide si la cambia."),
      inputLabel: t("Comentario (opcional), p. ej. «la entrada es por la calle lateral»"),
      confirmLabel: t("Enviar ubicación"),
      maxLength: 500,
    });
    // null: canceló. Una cadena vacía es «sin comentario».
    if (note === null) return;
    setBusy(true);
    try {
      const position = await fieldPosition();
      if (!position) {
        notifyError(t("No se pudo leer la ubicación del teléfono."), t("Activa el GPS y da permiso de ubicación al navegador."));
        return;
      }
      const capturedAt = new Date().toISOString();
      const outcome = await run({
        type: "LOCATION_PROPOSAL", stopId,
        input: { latitude: position.latitude, longitude: position.longitude, accuracyM: position.accuracyM,
          note: note && note.trim() !== "" ? note.trim() : null, capturedAt },
      }, `${t("Ubicación propuesta")} · ${stopLabel}`, crypto.randomUUID(), capturedAt);
      toast(outcome === "queued" ? t("Guardado sin conexión. Se enviará al recuperar señal.") : t("Ubicación enviada a la oficina"),
        outcome === "queued" ? "info" : "success",
        position.accuracyM !== null ? t("Precisión del GPS: {{m}} m", { m: fmtNumber(position.accuracyM) }) : undefined);
    } catch (failure) {
      notifyError(failure instanceof ExecutionRejectedError ? failure.message : t("No se pudo guardar."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
      {canPropose && (
        <Button
          variant="text" startIcon={busy ? <CircularProgress size={18} /> : <EditLocationAltRounded />}
          onClick={() => void propose()} disabled={busy}
          sx={{ minHeight: 44, fontWeight: 700, textTransform: "none" }}
        >
          {t("Corregir ubicación del cliente")}
        </Button>
      )}
      {queued ? (
        <StatusChip tone="inProgress" label={t("Ubicación pendiente de sincronizar")} />
      ) : latest && (
        <Typography color="text.secondary" sx={{ fontSize: 14 }}>
          <StatusChip
            tone={latest.status === "APPROVED" ? "done" : latest.status === "REJECTED" ? "neutral" : "inProgress"}
            label={t(STATUS_LABEL[latest.status])}
          />
        </Typography>
      )}
    </Box>
  );
}
