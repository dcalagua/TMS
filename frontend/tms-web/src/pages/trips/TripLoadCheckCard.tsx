import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Typography } from "@mui/material";
import { FactCheckOutlined, ImageRounded } from "@mui/icons-material";
import {
  downloadTripLoadCheckPhoto, fetchTripLoadCheck, type LoadDiscrepancyKind,
} from "../../shared/api/driverAppApi";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtQuantity } from "../../lib/locale";
import { notifyError } from "../../lib/ui";
import { R } from "../../theme";
import { WorkspaceCard } from "./WorkspaceCard";

const KIND_LABEL: Record<LoadDiscrepancyKind, string> = { MISSING: "Falta", EXTRA: "Sobra", DAMAGED: "Dañado" };
const MODE_LABEL = { OFF: "No se usa", OPTIONAL: "Opcional", REQUIRED: "Obligatoria" } as const;

/**
 * La confirmación de carga que hizo el conductor desde el portal (V82): cuándo, quién, qué no
 * cuadró y la foto del camión cargado. Un control, no un despacho: el estado del viaje no depende
 * de ella. Con diferencias, la incidencia LOAD_DISCREPANCY aparece además en «Incidencias».
 */
export function TripLoadCheckCard({ companyId, tripId }: { companyId: string; tripId: string }) {
  const query = useQuery({
    queryKey: ["trip-load-check", companyId, tripId],
    queryFn: ({ signal }) => fetchTripLoadCheck(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
    refetchInterval: 60_000,
  });
  const [photoUrl, setPhotoUrl] = useState<string | null>(null);
  const view = query.data;
  if (!view || (view.mode === "OFF" && !view.check)) return null;
  const check = view.check;

  async function showPhoto() {
    try {
      const file = await downloadTripLoadCheckPhoto(companyId, tripId);
      setPhotoUrl(URL.createObjectURL(file.blob));
    } catch {
      notifyError(t("No se pudo abrir la foto."));
    }
  }

  return (
    <WorkspaceCard icon={<FactCheckOutlined />} title={t("Confirmación de carga")}
      actions={<Typography variant="caption" color="text.secondary">{t(MODE_LABEL[view.mode])}</Typography>}>
      {!check ? (
        <Alert severity={view.mode === "REQUIRED" ? "warning" : "info"}>
          {view.mode === "REQUIRED"
            ? t("El conductor aún no confirmó la carga: el portal no le deja empezar las paradas hasta hacerlo.")
            : t("El conductor aún no confirmó la carga.")}
        </Alert>
      ) : (
        <Box sx={{ display: "grid", gap: 1 }}>
          <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
            <StatusChip
              tone={check.outcome === "CONFIRMED" ? "done" : "overdue"}
              label={check.outcome === "CONFIRMED" ? t("Carga completa") : t("{{n}} diferencias", { n: check.discrepancies.length })}
            />
            <Typography variant="body2" color="text.secondary">
              {[fmtDateTime(check.checkedAt), check.checkedByName].filter(Boolean).join(" · ")}
            </Typography>
          </Box>
          {check.discrepancies.map((line, index) => (
            <Box key={index} sx={{ p: 1, borderRadius: `${R.sm}px`, bgcolor: "action.hover" }}>
              <Typography variant="body2" sx={{ fontWeight: 700 }}>
                {t(KIND_LABEL[line.kind])} · {line.orderNumber}
                {line.materialCode ? ` · ${line.materialCode}` : ""}
                {line.quantity !== null ? ` · ${fmtQuantity(line.quantity)} ${line.uom ?? ""}` : ""}
              </Typography>
              <Typography variant="body2" color="text.secondary">{line.reason}</Typography>
            </Box>
          ))}
          {check.notes && <Typography variant="body2">{check.notes}</Typography>}
          {check.hasPhoto && (photoUrl
            ? <Box component="img" src={photoUrl} alt={t("Foto del camión cargado")} sx={{ maxWidth: "100%", borderRadius: `${R.sm}px` }} />
            : <Button size="small" startIcon={<ImageRounded />} onClick={() => void showPhoto()} sx={{ justifySelf: "start" }}>
              {t("Ver foto del camión cargado")}
            </Button>)}
        </Box>
      )}
    </WorkspaceCard>
  );
}
