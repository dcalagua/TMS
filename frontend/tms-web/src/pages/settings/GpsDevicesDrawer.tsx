import { useEffect, useMemo, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, MenuItem, Stack, TextField, Typography } from "@mui/material";
import { AutoFixHighRounded, NetworkCheckRounded, RouterRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  fetchGpsDevices, saveGpsDevices, testGpsConnection,
  type GpsConnection, type GpsDevice, type GpsDevices,
} from "../../shared/api/gpsProvidersApi";
import { DataTable, FormDrawer, LoadingState, type DataTableColumn } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { notifyError, notifySuccess } from "../../lib/ui";
import { autoAssign, duplicateVehicles, providerName, vehicleLabel } from "./gpsProviders";

interface Props {
  companyId: string;
  connection: GpsConnection;
  canManage: boolean;
  /** Abre el panel probando la conexión de inmediato («Probar conexión» de la lista). */
  testOnOpen: boolean;
  onClose: () => void;
  onSaved: () => void;
}

const ERROR_KIND: Record<string, string> = {
  AUTH: "El proveedor rechazó las credenciales.",
  RATE_LIMITED: "El proveedor pidió esperar (límite de su API).",
  UNAVAILABLE: "No se pudo hablar con el proveedor.",
};

/**
 * «Dispositivos» de una conexión GPS (V85): qué dispositivo va en qué vehículo. «Probar conexión» pide
 * la lista al proveedor con la credencial guardada; «Auto-asignar» acepta las sugerencias por placa o
 * nombre que no choquen. Sin vehículo, las posiciones de un dispositivo se descartan.
 */
export function GpsDevicesDrawer({ companyId, connection, canManage, testOnOpen, onClose, onSaved }: Props) {
  const [view, setView] = useState<GpsDevices | null>(null);
  const [mapping, setMapping] = useState<Record<string, string | null>>({});
  const [dirty, setDirty] = useState(false);

  const stored = useQuery({
    queryKey: ["gps-devices", companyId, connection.id],
    queryFn: ({ signal }) => fetchGpsDevices(companyId, connection.id, signal),
    enabled: !testOnOpen,
  });

  const test = useMutation({
    mutationFn: () => testGpsConnection(companyId, connection.id),
    onSuccess: (result) => adopt(result),
    onError: (error) => notifyError(t("No se pudo probar la conexión"), describeApiError(error as ApiError)),
  });

  const save = useMutation({
    mutationFn: () => saveGpsDevices(companyId, connection.id, (view?.devices ?? []).map((device) => ({
      externalDeviceId: device.externalDeviceId,
      externalDeviceName: device.name,
      vehicleId: mapping[device.externalDeviceId] ?? null,
    }))),
    onSuccess: (result) => {
      notifySuccess(t("Dispositivos guardados"), connection.displayName);
      adopt(result);
      setDirty(false);
      onSaved();
    },
    onError: (error) => notifyError(t("No se pudieron guardar los dispositivos"), describeApiError(error as ApiError)),
  });

  function adopt(result: GpsDevices) {
    setView(result);
    setMapping((current) => {
      const next: Record<string, string | null> = {};
      for (const device of result.devices) {
        next[device.externalDeviceId] = dirty && device.externalDeviceId in current
          ? current[device.externalDeviceId] : device.vehicleId;
      }
      return next;
    });
  }

  useEffect(() => {
    if (stored.data && !view) adopt(stored.data);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [stored.data]);

  useEffect(() => {
    if (testOnOpen) test.mutate();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const duplicates = useMemo(() => duplicateVehicles(mapping), [mapping]);
  const vehicles = view?.vehicles ?? [];
  const vehicleById = useMemo(() => new Map(vehicles.map((vehicle) => [vehicle.id, vehicle])), [vehicles]);

  function assign(deviceId: string, vehicleId: string | null) {
    setMapping((current) => ({ ...current, [deviceId]: vehicleId }));
    setDirty(true);
  }

  function runAutoAssign() {
    const { next, assigned } = autoAssign(view?.devices ?? [], mapping);
    setMapping(next);
    if (assigned > 0) setDirty(true);
    notifySuccess(assigned > 0 ? t("{{count}} dispositivos asignados", { count: assigned })
      : t("No hay sugerencias nuevas"));
  }

  const columns: DataTableColumn<GpsDevice>[] = [
    {
      key: "device", header: t("Dispositivo"), minWidth: 180,
      render: (device) => (
        <Box>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{device.name ?? device.externalDeviceId}</Typography>
          <Typography variant="caption" color="text.secondary">
            {device.externalDeviceId}{device.licensePlate ? ` · ${device.licensePlate}` : ""}
          </Typography>
        </Box>
      ),
    },
    {
      key: "vehicle", header: t("Vehículo"), minWidth: 220,
      render: (device) => {
        const value = mapping[device.externalDeviceId] ?? "";
        const suggestion = device.suggestedVehicleId ? vehicleById.get(device.suggestedVehicleId) : undefined;
        return (
          <Stack spacing={0.5}>
            <TextField
              select size="small" fullWidth value={value} disabled={!canManage}
              error={!!value && duplicates.includes(value)}
              slotProps={{ htmlInput: { "aria-label": t("Vehículo de {{device}}", { device: device.name ?? device.externalDeviceId }) } }}
              onChange={(event) => assign(device.externalDeviceId, event.target.value || null)}
            >
              <MenuItem value="">{t("Sin vehículo")}</MenuItem>
              {vehicles.map((vehicle) => <MenuItem key={vehicle.id} value={vehicle.id}>{vehicleLabel(vehicle)}</MenuItem>)}
            </TextField>
            {!value && suggestion && (
              <Chip size="small" variant="outlined" icon={<AutoFixHighRounded />}
                label={t("Sugerido: {{vehicle}}", { vehicle: vehicleLabel(suggestion) })}
                onClick={canManage ? () => assign(device.externalDeviceId, suggestion.id) : undefined} />
            )}
          </Stack>
        );
      },
    },
  ];

  const loading = !view && (stored.isPending || test.isPending) && !stored.isError;
  const mappedCount = Object.values(mapping).filter(Boolean).length;

  return (
    <FormDrawer
      open
      icon={<RouterRounded />}
      title={t("Dispositivos · {{name}}", { name: connection.displayName })}
      subtitle={t(providerName(connection.provider))}
      size="lg"
      dirty={dirty}
      onClose={onClose}
      footerStart={view && (
        <Typography variant="caption" color="text.secondary">
          {t("{{mapped}} de {{total}} con vehículo", { mapped: mappedCount, total: view.devices.length })}
        </Typography>
      )}
      footer={(
        <>
          <Button onClick={onClose}>{canManage ? t("Cancelar") : t("Cerrar")}</Button>
          {canManage && (
            <Button variant="contained" disabled={!dirty || save.isPending || duplicates.length > 0}
              onClick={() => save.mutate()}>
              {t("Guardar")}
            </Button>
          )}
        </>
      )}
    >
      <Stack spacing={2}>
        <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
          {connection.polled && canManage && (
            <Button variant="outlined" startIcon={<NetworkCheckRounded />} disabled={test.isPending}
              onClick={() => test.mutate()}>
              {test.isPending ? t("Probando...") : t("Probar conexión")}
            </Button>
          )}
          {canManage && (
            <Button startIcon={<AutoFixHighRounded />} disabled={!view || view.devices.length === 0} onClick={runAutoAssign}>
              {t("Auto-asignar por placa o nombre")}
            </Button>
          )}
        </Box>
        {test.isSuccess && view && (view.ok
          ? <Alert severity="success">{t("Conexión correcta: el proveedor informó {{count}} dispositivos.", {
            count: view.devices.filter((device) => device.seenByProvider).length })}</Alert>
          : <Alert severity="error">{t(ERROR_KIND[view.errorKind ?? "UNAVAILABLE"])} {view.error}</Alert>)}
        {stored.isError && <Alert severity="error">{describeApiError(stored.error as ApiError)}</Alert>}
        {duplicates.length > 0 && (
          <Alert severity="warning">{t("Un vehículo solo puede ir en un dispositivo de esta conexión.")}</Alert>
        )}
        {loading ? <LoadingState label={t("Cargando los dispositivos...")} /> : view && (
          view.devices.length === 0
            ? (
              <Alert severity="info">
                {connection.polled
                  ? t("Todavía no hay dispositivos. Usa «Probar conexión» para traerlos del proveedor.")
                  : t("Todavía no llegó ningún envío. Los dispositivos aparecen aquí con el primero.")}
              </Alert>
            )
            : <DataTable columns={columns} rows={view.devices} rowKey={(device) => device.externalDeviceId}
              caption={t("Dispositivos y vehículos")} />
        )}
      </Stack>
    </FormDrawer>
  );
}
