import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, FormControlLabel, MenuItem, Switch, TextField, Typography } from "@mui/material";
import type { ApiError } from "../../shared/api/httpClient";
import {
  fetchDriverAppSettings, saveDriverAppSettings, type DriverAppSettings, type LoadCheckMode,
} from "../../shared/api/driverAppApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { AppCard, LoadingState } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { notifyError, notifySuccess } from "../../lib/ui";

type ReorderMode = NonNullable<DriverAppSettings["driverStopReorder"]>;

/** ADR-045: cuánto decide el conductor sobre el orden de sus paradas pendientes en ruta. */
const REORDER_MODES: { value: ReorderMode; label: string; help: string }[] = [
  { value: "FREE", label: "Libre", help: "El conductor reordena sus paradas pendientes y el orden se aplica al momento. La oficina lo ve en el chat y en el viaje." },
  { value: "APPROVAL", label: "Con aprobación", help: "El conductor propone un orden y la oficina lo aprueba o lo rechaza desde el viaje." },
  { value: "DISABLED", label: "No permitido", help: "El conductor sigue el orden de la oficina." },
];

const MODES: { value: LoadCheckMode; label: string; help: string }[] = [
  { value: "OFF", label: "No usar", help: "El portal no ofrece la confirmación de carga." },
  { value: "OPTIONAL", label: "Opcional", help: "El conductor puede confirmar la carga; no es obligatorio." },
  { value: "REQUIRED", label: "Obligatoria", help: "El conductor no puede empezar las paradas sin confirmar la carga." },
];

/**
 * La app del conductor (V82): si el portal pide confirmar la carga antes de la primera parada. Un
 * control, no un despacho: en ningún modo mueve el viaje; con diferencias abre una incidencia.
 */
export function DriverAppSettingsCard({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: ["driver-app-settings", companyId],
    queryFn: ({ signal }) => fetchDriverAppSettings(companyId, signal),
    enabled: companyId !== "",
    retry: false,
  });

  async function change(changes: Partial<DriverAppSettings>) {
    if (!query.data) return;
    try {
      const saved = await saveDriverAppSettings(companyId, {
        loadCheckMode: changes.loadCheckMode ?? query.data.loadCheckMode,
        ...(changes.driverCanStartTrip !== undefined ? { driverCanStartTrip: changes.driverCanStartTrip } : {}),
        ...(changes.driverStopReorder !== undefined ? { driverStopReorder: changes.driverStopReorder } : {}),
      });
      queryClient.setQueryData(["driver-app-settings", companyId], saved);
      notifySuccess(t("Configuración guardada"));
    } catch (failure) {
      notifyError(describeApiError(failure as ApiError));
    }
  }

  const current = MODES.find((mode) => mode.value === query.data?.loadCheckMode);
  const reorder = REORDER_MODES.find((mode) => mode.value === (query.data?.driverStopReorder ?? "FREE"));
  return (
    <AppCard title={t("App del conductor")}>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        {t("Antes de la primera parada, el conductor revisa en el portal los pedidos cargados y anota lo que falte, sobre o venga dañado. Con diferencias, la oficina recibe una incidencia.")}
      </Typography>
      {query.isPending ? <LoadingState minHeight={60} /> : query.isError ? (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      ) : (
        <>
          <TextField
            select size="small" label={t("Confirmación de carga")} value={query.data.loadCheckMode}
            disabled={!canManage} sx={{ minWidth: 240 }}
            onChange={(event) => void change({ loadCheckMode: event.target.value as LoadCheckMode })}
          >
            {MODES.map((mode) => <MenuItem key={mode.value} value={mode.value}>{t(mode.label)}</MenuItem>)}
          </TextField>
          {current && <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1 }}>{t(current.help)}</Typography>}
          {/* ADR-044: sin almacén que confirme el despacho, el conductor pone el viaje en ruta desde el teléfono. */}
          <FormControlLabel
            sx={{ display: "flex", mt: 2 }}
            control={(
              <Switch
                checked={query.data.driverCanStartTrip ?? true} disabled={!canManage}
                onChange={(event) => void change({ driverCanStartTrip: event.target.checked })}
              />
            )}
            label={t("Permitir que el conductor inicie el viaje")}
          />
          <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
            {t("Con el despacho manual o híbrido, el conductor toca «Iniciar viaje» en el portal o la app y el viaje queda en ruta, como si lo despachara la oficina. Si la empresa exige la confirmación del almacén, no aplica.")}
          </Typography>
          {/* ADR-045: el conductor reordena sus paradas pendientes con el viaje en ruta. */}
          <TextField
            select size="small" label={t("Orden de paradas por el conductor")}
            value={query.data.driverStopReorder ?? "FREE"} disabled={!canManage} sx={{ minWidth: 240, mt: 2.5 }}
            onChange={(event) => void change({ driverStopReorder: event.target.value as ReorderMode })}
          >
            {REORDER_MODES.map((mode) => <MenuItem key={mode.value} value={mode.value}>{t(mode.label)}</MenuItem>)}
          </TextField>
          {reorder && <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1 }}>{t(reorder.help)}</Typography>}
        </>
      )}
    </AppCard>
  );
}
