import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, IconButton, Tooltip, Typography } from "@mui/material";
import {
  AddRounded, DeleteOutlineRounded, EditRounded, NetworkCheckRounded, RouterRounded, GpsFixedRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  createGpsConnection, deleteGpsConnection, fetchGpsConnections, rotateGpsWebhookSecret, updateGpsConnection,
  type GpsConnection, type GpsConnectionRequest, type GpsConnectionSecret,
} from "../../shared/api/gpsProvidersApi";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  DataTable, EmptyState, ErrorState, LoadingState, PageHeader, StatusChip, type DataTableColumn,
} from "../../shared/ui/components";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { integrationBaseUrl } from "./integrationDocs";
import { GpsConnectionDrawer } from "./GpsConnectionDrawer";
import { GpsDevicesDrawer } from "./GpsDevicesDrawer";
import { SecretRevealDrawer } from "./SecretRevealDrawer";
import { connectionState, intervalLabel, providerName, webhookUrl } from "./gpsProviders";
import { vendorOfConnection } from "./gpsVendorCatalogue";

type Editing = { connection: GpsConnection | null } | null;
type Devices = { connection: GpsConnection; test: boolean } | null;

/**
 * «Configuración › Proveedores GPS» (V85, adenda de ADR-007). Las cuentas de telemetría de la empresa
 * —Geotab, Wialon o el webhook genérico para cualquier otro GPS— y qué dispositivo va en qué vehículo.
 * Permisos de integraciones: `integration.client:read` para ver, `integration.client:manage` para cambiar.
 */
export function GpsProvidersPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const canManage = hasPermission("integration.client:manage");
  const canView = canManage || hasPermission("integration.client:read");
  const queryClient = useQueryClient();
  const queryKey = ["gps-connections", companyId];

  const [editing, setEditing] = useState<Editing>(null);
  const [devices, setDevices] = useState<Devices>(null);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [secret, setSecret] = useState<GpsConnectionSecret | null>(null);

  const list = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchGpsConnections(companyId, signal),
    enabled: companyId !== "" && canView,
  });

  function refresh() {
    void queryClient.invalidateQueries({ queryKey });
  }

  const save = useMutation({
    mutationFn: ({ id, request }: { id: string | null; request: GpsConnectionRequest }) =>
      id ? updateGpsConnection(companyId, id, request).then((connection) => ({ connection, webhookSecret: null, notice: null }))
        : createGpsConnection(companyId, request),
    onSuccess: (result, { id }) => {
      refresh();
      setEditing(null);
      setSaveError(null);
      notifySuccess(id ? t("Proveedor GPS guardado") : t("Proveedor GPS conectado"), result.connection.displayName);
      if (result.webhookSecret) {
        setSecret(result);
      } else if (!id && result.connection.polled) {
        // Recién conectado: lo siguiente es ver qué dispositivos tiene la cuenta.
        setDevices({ connection: result.connection, test: true });
      }
    },
    onError: (error) => setSaveError(describeApiError(error as ApiError)),
  });

  const rotate = useMutation({
    mutationFn: (id: string) => rotateGpsWebhookSecret(companyId, id),
    onSuccess: (result) => { refresh(); setEditing(null); setSecret(result); },
    onError: (error) => notifyError(t("No se pudo rotar el secreto"), describeApiError(error as ApiError)),
  });

  const remove = useMutation({
    mutationFn: (id: string) => deleteGpsConnection(companyId, id),
    onSuccess: () => { refresh(); notifySuccess(t("Proveedor GPS eliminado")); },
    onError: (error) => notifyError(t("No se pudo eliminar"), describeApiError(error as ApiError)),
  });

  async function confirmRotate(connection: GpsConnection) {
    const ok = await confirmDialog({
      title: t("¿Rotar el secreto de «{{name}}»?", { name: connection.displayName }),
      text: t("El secreto actual deja de valer al instante: el proveedor debe configurar el nuevo o sus envíos serán rechazados."),
      confirmLabel: t("Rotar secreto"),
      dangerous: true,
    });
    if (ok) rotate.mutate(connection.id);
  }

  async function confirmDelete(connection: GpsConnection) {
    const ok = await confirmDialog({
      title: t("¿Eliminar «{{name}}»?", { name: connection.displayName }),
      text: t("Se borran la conexión, su credencial y el mapeo de dispositivos. Las posiciones ya recibidas se conservan."),
      confirmLabel: t("Eliminar"),
      dangerous: true,
    });
    if (ok) remove.mutate(connection.id);
  }

  if (!canView) {
    return <EmptyState title={t("Sin acceso a los proveedores GPS")}
      message={t("Pide a un administrador el permiso de integraciones.")} />;
  }

  const columns: DataTableColumn<GpsConnection>[] = [
    {
      key: "name", header: t("Proveedor"), minWidth: 200,
      render: (connection) => (
        <Box>
          <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, flexWrap: "wrap" }}>
            <Typography variant="body2" sx={{ fontWeight: 600 }}>{connection.displayName}</Typography>
            {(() => {
              const vendor = vendorOfConnection(connection.displayName);
              return vendor && vendor.region === "PE"
                ? <Chip size="small" variant="outlined" color="primary" label={t("Perú · {{name}}", { name: t(vendor.name) })} />
                : null;
            })()}
          </Box>
          <Typography variant="caption" color="text.secondary">
            {t(providerName(connection.provider))}{connection.accountLabel ? ` · ${connection.accountLabel}` : ""}
          </Typography>
        </Box>
      ),
    },
    {
      key: "state", header: t("Estado"), minWidth: 170,
      render: (connection) => {
        const state = connectionState(connection);
        return (
          <Tooltip title={connection.lastPollError ?? ""}>
            <span><StatusChip label={t(state.label)} tone={state.tone} /></span>
          </Tooltip>
        );
      },
    },
    { key: "source", header: t("Fuente en el mapa"), render: (connection) => connection.sourceSlug },
    {
      key: "activity", header: t("Última actividad"), minWidth: 170,
      render: (connection) => {
        const when = connection.polled ? connection.lastPollAt : connection.lastReceivedAt;
        return (
          <Box>
            <Typography variant="body2">{when ? fmtDateTime(when) : "—"}</Typography>
            <Typography variant="caption" color="text.secondary">
              {connection.polled
                ? t("Cada {{interval}}", { interval: intervalLabel(connection.pollIntervalSeconds) })
                : t("Envío del proveedor (webhook)")}
              {connection.polled && connection.lastPollPositions != null
                ? ` · ${t("{{count}} posiciones", { count: connection.lastPollPositions })}` : ""}
            </Typography>
          </Box>
        );
      },
    },
    { key: "devices", header: t("Vehículos"), numeric: true, render: (connection) => connection.mappedDevices },
    {
      key: "actions", header: "", actions: true,
      render: (connection) => (
        <Box sx={{ display: "flex", gap: 0.5, justifyContent: "flex-end" }} onClick={(event) => event.stopPropagation()}>
          {/* Íconos con su nombre en el tooltip: con botones de texto la columna tapaba la de
              vehículos. */}
          {connection.polled && canManage && (
            <Tooltip title={t("Probar conexión")}>
              <IconButton size="small" color="primary" aria-label={t("Probar conexión")}
                onClick={() => setDevices({ connection, test: true })}>
                <NetworkCheckRounded fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
          <Tooltip title={t("Dispositivos")}>
            <IconButton size="small" color="primary" aria-label={t("Dispositivos")}
              onClick={() => setDevices({ connection, test: false })}>
              <RouterRounded fontSize="small" />
            </IconButton>
          </Tooltip>
          <Tooltip title={canManage ? t("Editar") : t("Ver")}>
            <IconButton size="small" color="primary" aria-label={canManage ? t("Editar") : t("Ver")}
              onClick={() => { setSaveError(null); setEditing({ connection }); }}>
              <EditRounded fontSize="small" />
            </IconButton>
          </Tooltip>
          {canManage && (
            <Tooltip title={t("Eliminar")}>
              <IconButton size="small" color="error"
                aria-label={t("Eliminar «{{name}}»", { name: connection.displayName })}
                onClick={() => void confirmDelete(connection)}>
                <DeleteOutlineRounded fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
        </Box>
      ),
    },
  ];

  const editingConnection = editing?.connection ?? null;
  const integrationBase = integrationBaseUrl();

  return (
    <>
      <PageHeader
        icon={<GpsFixedRounded />}
        tint={ICON_TINTS["/settings/gps-providers"]}
        title={t("Proveedores GPS")}
        subtitle={t("Conecta el GPS de tu flota (Geotab, Wialon u otro por webhook) para ver los vehículos en el mapa en vivo.")}
        actions={canManage ? (
          <Button variant="contained" startIcon={<AddRounded />} onClick={() => { setSaveError(null); setEditing({ connection: null }); }}>
            {t("Agregar proveedor")}
          </Button>
        ) : undefined}
      />
      {!canManage && <Alert severity="info" sx={{ mb: 2 }}>{t("Puedes ver los proveedores GPS, pero no cambiarlos.")}</Alert>}
      {list.isPending ? <LoadingState label={t("Cargando los proveedores GPS...")} />
        : list.isError ? <ErrorState message={describeApiError(list.error as ApiError)} onRetry={() => void list.refetch()} />
          : list.data.length === 0 ? (
            <EmptyState title={t("Ningún proveedor GPS conectado")}
              message={t("Conecta Geotab o Wialon con sus credenciales, o crea un webhook para que cualquier otro GPS envíe las posiciones.")} />
          ) : (
            <DataTable columns={columns} rows={list.data} rowKey={(connection) => connection.id}
              onRowClick={(connection) => { setSaveError(null); setEditing({ connection }); }}
              caption={t("Proveedores GPS de la empresa")} />
          )}

      {editing && (
        <GpsConnectionDrawer
          key={editingConnection?.id ?? "new"}
          connection={editingConnection}
          readOnly={!canManage}
          saving={save.isPending}
          error={saveError}
          webhookUrl={webhookUrl(editingConnection?.webhookPath ?? null, integrationBase)}
          onClose={() => setEditing(null)}
          onSave={(request) => save.mutate({ id: editingConnection?.id ?? null, request })}
          onRotateSecret={() => editingConnection && void confirmRotate(editingConnection)}
        />
      )}
      {devices && (
        <GpsDevicesDrawer
          key={devices.connection.id}
          companyId={companyId}
          connection={devices.connection}
          canManage={canManage}
          testOnOpen={devices.test}
          onClose={() => setDevices(null)}
          onSaved={refresh}
        />
      )}
      {secret?.webhookSecret && (
        <SecretRevealDrawer
          title={t("Webhook de «{{name}}»", { name: secret.connection.displayName })}
          notice={t("Entrega al proveedor GPS la URL y el secreto de firma. TMS guarda el secreto cifrado y no puede volver a mostrarlo.")}
          fields={[
            { label: t("URL"), value: webhookUrl(secret.connection.webhookPath, integrationBase) },
            { label: t("Secreto de firma"), value: secret.webhookSecret, primary: true },
          ]}
          onClose={() => setSecret(null)}
        />
      )}
    </>
  );
}
