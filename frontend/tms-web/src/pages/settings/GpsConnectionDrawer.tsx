import { useState } from "react";
import {
  Alert, Box, Button, Collapse, FormControlLabel, MenuItem, Stack, Switch, TextField, Typography,
} from "@mui/material";
import { ArrowBackRounded, ChecklistRounded, GpsFixedRounded, KeyRounded, TuneRounded } from "@mui/icons-material";
import type { GpsConnection, GpsConnectionRequest, GpsProvider } from "../../shared/api/gpsProvidersApi";
import { FormDrawer } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { GPS_PROVIDERS, POLL_INTERVALS, intervalLabel, providerHelp, providerName } from "./gpsProviders";
import { GpsVendorPicker } from "./GpsVendorPicker";
import type { GpsVendor } from "./gpsVendorCatalogue";

interface Props {
  /** `null` = alta de una conexión nueva. */
  connection: GpsConnection | null;
  readOnly: boolean;
  saving: boolean;
  error: string | null;
  webhookUrl: string;
  onClose: () => void;
  onSave: (request: GpsConnectionRequest) => void;
  onRotateSecret: () => void;
}

const MAPPING_FIELDS: { key: string; label: string; placeholder: string }[] = [
  { key: "itemsPath", label: "Lista de posiciones", placeholder: "positions" },
  { key: "deviceId", label: "Id del dispositivo", placeholder: "deviceId" },
  { key: "latitude", label: "Latitud", placeholder: "latitude" },
  { key: "longitude", label: "Longitud", placeholder: "longitude" },
  { key: "recordedAt", label: "Fecha y hora", placeholder: "recordedAt" },
  { key: "speedKph", label: "Velocidad", placeholder: "speedKph" },
  { key: "headingDegrees", label: "Rumbo", placeholder: "headingDegrees" },
];

const TIME_FORMATS = [
  { value: "AUTO", label: "Automático" },
  { value: "ISO8601", label: "ISO 8601 (2026-11-30T10:15:00-05:00)" },
  { value: "EPOCH_SECONDS", label: "Segundos Unix" },
  { value: "EPOCH_MILLIS", label: "Milisegundos Unix" },
];

const SPEED_UNITS = [
  { value: "KPH", label: "km/h" },
  { value: "MPS", label: "m/s" },
  { value: "KNOTS", label: "nudos" },
  { value: "MPH", label: "mph" },
];

/**
 * Alta y edición de una conexión GPS (V85). Las credenciales solo se escriben: al editar, los campos
 * vienen vacíos y dejarlos así conserva lo guardado. El secreto del webhook genérico no se pide: lo
 * genera TMS y se muestra una sola vez, al crear o al rotar.
 */
export function GpsConnectionDrawer({ connection, readOnly, saving, error, webhookUrl, onClose, onSave, onRotateSecret }: Props) {
  const editing = connection !== null;
  const [provider, setProvider] = useState<GpsProvider>(connection?.provider ?? "GEOTAB");
  const [displayName, setDisplayName] = useState(connection?.displayName ?? "");
  const [enabled, setEnabled] = useState(connection?.enabled ?? true);
  const [sourceSlug, setSourceSlug] = useState(connection?.sourceSlug ?? "");
  const [endpointUrl, setEndpointUrl] = useState(connection?.endpointUrl ?? "");
  const [pollInterval, setPollInterval] = useState(connection?.pollIntervalSeconds ?? 60);
  const [credentials, setCredentials] = useState<Record<string, string>>({});
  const [mapping, setMapping] = useState<Record<string, string>>(connection?.fieldMapping ?? {});
  const [showMapping, setShowMapping] = useState(false);
  const [dirty, setDirty] = useState(false);
  // Alta: primero se elige el proveedor del catálogo; editar salta este paso.
  const [vendor, setVendor] = useState<GpsVendor | null>(null);
  const choosing = !editing && !readOnly && vendor === null;

  function chooseVendor(chosen: GpsVendor) {
    setVendor(chosen);
    setProvider(chosen.provider);
    if (chosen.id !== "generic") setDisplayName(chosen.name);
    if (chosen.sourceSlug) setSourceSlug(chosen.sourceSlug);
  }

  const polled = provider !== "GENERIC_WEBHOOK";
  const keepCredential = editing && connection.accessConfigured;

  function touch<T>(setter: (value: T) => void) {
    return (value: T) => { setter(value); setDirty(true); };
  }

  function credential(key: string, value: string) {
    setCredentials((current) => ({ ...current, [key]: value }));
    setDirty(true);
  }

  const missingCredential = !keepCredential && (
    provider === "GEOTAB" ? !credentials.database?.trim() || !credentials.userName?.trim() || !credentials.password?.trim()
      : provider === "WIALON" ? !credentials.token?.trim() : false);
  const invalid = displayName.trim() === "" || missingCredential;

  function submit() {
    const request: GpsConnectionRequest = {
      provider,
      displayName: displayName.trim(),
      enabled,
      sourceSlug: sourceSlug.trim() || null,
      endpointUrl: polled ? endpointUrl.trim() || null : null,
      pollIntervalSeconds: pollInterval,
      fieldMapping: polled ? null : Object.fromEntries(Object.entries(mapping).filter(([, value]) => value?.trim())),
      credentials: polled ? Object.fromEntries(Object.entries(credentials).filter(([, value]) => value.trim())) : undefined,
    };
    onSave(request);
  }

  const secretPlaceholder = keepCredential ? t("Guardada — déjalo vacío para conservarla") : "";

  return (
    <FormDrawer
      open
      icon={<GpsFixedRounded />}
      title={editing ? connection.displayName : choosing ? t("Elija su proveedor") : t("Nuevo proveedor GPS")}
      subtitle={choosing ? t("Proveedores GPS del mercado peruano y plataformas globales.") : t(providerHelp(provider))}
      size="md"
      dirty={dirty && !readOnly}
      onClose={onClose}
      footer={(
        <>
          <Button onClick={onClose}>{readOnly ? t("Cerrar") : t("Cancelar")}</Button>
          {!readOnly && !choosing && (
            <Button variant="contained" disabled={saving || invalid} onClick={submit}>
              {editing ? t("Guardar") : t("Conectar")}
            </Button>
          )}
        </>
      )}
    >
      {choosing ? <GpsVendorPicker onChoose={chooseVendor} /> : (
      <Stack spacing={2}>
        {error && <Alert severity="error">{error}</Alert>}
        {vendor && (
          <Alert severity="info" variant="outlined" icon={<ChecklistRounded />} action={(
            <Button color="inherit" size="small" startIcon={<ArrowBackRounded />} onClick={() => setVendor(null)}>
              {t("Cambiar")}
            </Button>
          )}>
            <Typography variant="body2" sx={{ fontWeight: 700 }}>
              {t("Qué pedirle a {{name}}", { name: t(vendor.name) })}
            </Typography>
            <Box component="ul" sx={{ m: 0, pl: 2.25 }}>
              {vendor.askFor.map((item) => <li key={item}><Typography variant="caption">{t(item)}</Typography></li>)}
            </Box>
          </Alert>
        )}
        <TextField
          select label={t("Proveedor")} value={provider} disabled={editing || readOnly} fullWidth size="small"
          onChange={(event) => touch(setProvider)(event.target.value as GpsProvider)}
        >
          {GPS_PROVIDERS.map((option) => <MenuItem key={option} value={option}>{t(providerName(option))}</MenuItem>)}
        </TextField>
        <TextField
          label={t("Nombre")} value={displayName} required fullWidth size="small" disabled={readOnly}
          slotProps={{ htmlInput: { maxLength: 80 } }}
          onChange={(event) => touch(setDisplayName)(event.target.value)}
          helperText={t("Cómo la verá el equipo, p. ej. «Geotab flota Lima».")}
        />
        <FormControlLabel
          control={<Switch checked={enabled} disabled={readOnly} onChange={(event) => touch(setEnabled)(event.target.checked)} />}
          label={t("Activa")}
        />

        {polled && (
          <>
            <TextField
              label={provider === "GEOTAB" ? t("Servidor de Geotab") : t("Servidor de Wialon")}
              value={endpointUrl} fullWidth size="small" disabled={readOnly}
              placeholder={provider === "GEOTAB" ? "https://my.geotab.com" : "https://hst-api.wialon.com"}
              helperText={t("Déjalo vacío para usar el servidor por defecto.")}
              onChange={(event) => touch(setEndpointUrl)(event.target.value)}
            />
            <TextField
              select label={t("Consultar cada")} value={pollInterval} size="small" disabled={readOnly}
              onChange={(event) => touch(setPollInterval)(Number(event.target.value))}
              helperText={t("Cada consulta gasta cupo de la API del proveedor. El mínimo es 30 segundos.")}
            >
              {[...new Set([...POLL_INTERVALS, pollInterval])].sort((a, b) => a - b).map((seconds) => (
                <MenuItem key={seconds} value={seconds}>{intervalLabel(seconds)}</MenuItem>
              ))}
            </TextField>
            <Box>
              <Typography variant="subtitle2" sx={{ display: "flex", alignItems: "center", gap: 0.5, mb: 1 }}>
                <KeyRounded fontSize="small" /> {t("Credenciales")}
              </Typography>
              {keepCredential && (
                <Typography variant="caption" color="text.secondary" component="p" sx={{ mb: 1 }}>
                  {t("Guardadas el {{when}}. TMS no las vuelve a mostrar.", { when: fmtDateTime(connection.accessUpdatedAt) })}
                </Typography>
              )}
              <Stack spacing={1.5}>
                {provider === "GEOTAB" && (
                  <>
                    <TextField label={t("Base de datos")} size="small" fullWidth disabled={readOnly} autoComplete="off"
                      value={credentials.database ?? ""} placeholder={secretPlaceholder}
                      onChange={(event) => credential("database", event.target.value)} />
                    <TextField label={t("Usuario de Geotab")} size="small" fullWidth disabled={readOnly} autoComplete="off"
                      value={credentials.userName ?? ""} placeholder={secretPlaceholder}
                      onChange={(event) => credential("userName", event.target.value)} />
                    <TextField label={t("Contraseña")} type="password" size="small" fullWidth disabled={readOnly}
                      autoComplete="new-password" value={credentials.password ?? ""} placeholder={secretPlaceholder}
                      onChange={(event) => credential("password", event.target.value)} />
                  </>
                )}
                {provider === "WIALON" && (
                  <TextField label={t("Token de API")} type="password" size="small" fullWidth disabled={readOnly}
                    autoComplete="new-password" value={credentials.token ?? ""}
                    placeholder={keepCredential && connection.credentialHint ? `••••${connection.credentialHint}` : secretPlaceholder}
                    onChange={(event) => credential("token", event.target.value)} />
                )}
              </Stack>
            </Box>
          </>
        )}

        {!polled && (
          <>
            <TextField
              label={t("Nombre del GPS en el mapa")} value={sourceSlug} size="small" fullWidth disabled={readOnly}
              placeholder="sitrack"
              helperText={t("Minúsculas, sin espacios: sitrack, wisetrack, tracktec… El mapa en vivo lo muestra como fuente.")}
              onChange={(event) => touch(setSourceSlug)(event.target.value.toLowerCase())}
            />
            {editing && (
              <Alert severity="info" icon={<KeyRounded />} action={!readOnly && (
                <Button color="inherit" size="small" onClick={onRotateSecret}>{t("Rotar secreto")}</Button>
              )}>
                <Typography variant="body2" sx={{ wordBreak: "break-all" }}>{t("URL")}: {webhookUrl}</Typography>
                <Typography variant="caption">
                  {t("Secreto de firma ••••{{hint}}. Solo se mostró al crearlo.", { hint: connection.credentialHint ?? "" })}
                </Typography>
              </Alert>
            )}
            <Button size="small" startIcon={<TuneRounded />} onClick={() => setShowMapping((value) => !value)}
              sx={{ alignSelf: "flex-start" }}>
              {showMapping ? t("Ocultar el mapeo de campos") : t("Mapeo de campos del proveedor")}
            </Button>
            <Collapse in={showMapping}>
              <Stack spacing={1.5}>
                <Typography variant="caption" color="text.secondary">
                  {t("Rutas con puntos dentro del JSON del proveedor (p. ej. gps.lat). Vacío = el formato normalizado de TMS.")}
                </Typography>
                {MAPPING_FIELDS.map((field) => (
                  <TextField key={field.key} label={t(field.label)} size="small" fullWidth disabled={readOnly}
                    value={mapping[field.key] ?? ""} placeholder={field.placeholder}
                    onChange={(event) => { setMapping((current) => ({ ...current, [field.key]: event.target.value })); setDirty(true); }} />
                ))}
                <TextField select label={t("Formato de la hora")} size="small" disabled={readOnly}
                  value={mapping.timeFormat ?? "AUTO"}
                  onChange={(event) => { setMapping((current) => ({ ...current, timeFormat: event.target.value })); setDirty(true); }}>
                  {TIME_FORMATS.map((option) => <MenuItem key={option.value} value={option.value}>{t(option.label)}</MenuItem>)}
                </TextField>
                <TextField select label={t("Unidad de velocidad")} size="small" disabled={readOnly}
                  value={mapping.speedUnit ?? "KPH"}
                  onChange={(event) => { setMapping((current) => ({ ...current, speedUnit: event.target.value })); setDirty(true); }}>
                  {SPEED_UNITS.map((option) => <MenuItem key={option.value} value={option.value}>{t(option.label)}</MenuItem>)}
                </TextField>
              </Stack>
            </Collapse>
          </>
        )}
        <Typography variant="caption" color="text.secondary">
          {t("Solo se guardan posiciones de vehículos con un viaje en ruta. Una posición informa: nunca cierra una parada ni cambia un viaje.")}
        </Typography>
      </Stack>
      )}
    </FormDrawer>
  );
}
