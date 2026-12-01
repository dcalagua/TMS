import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, MenuItem, TextField, Typography } from "@mui/material";
import type { ApiError } from "../../shared/api/httpClient";
import { fetchDriverAppSettings, saveDriverAppSettings, type LoadCheckMode } from "../../shared/api/driverAppApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { AppCard, LoadingState } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { notifyError, notifySuccess } from "../../lib/ui";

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

  async function change(mode: LoadCheckMode) {
    try {
      const saved = await saveDriverAppSettings(companyId, mode);
      queryClient.setQueryData(["driver-app-settings", companyId], saved);
      notifySuccess(t("Configuración guardada"));
    } catch (failure) {
      notifyError(describeApiError(failure as ApiError));
    }
  }

  const current = MODES.find((mode) => mode.value === query.data?.loadCheckMode);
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
            onChange={(event) => void change(event.target.value as LoadCheckMode)}
          >
            {MODES.map((mode) => <MenuItem key={mode.value} value={mode.value}>{t(mode.label)}</MenuItem>)}
          </TextField>
          {current && <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1 }}>{t(current.help)}</Typography>}
        </>
      )}
    </AppCard>
  );
}
