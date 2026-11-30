import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  Alert, Box, Button, FormControlLabel, IconButton, InputAdornment, MenuItem, Paper, Switch, TextField, Tooltip,
  Typography,
} from "@mui/material";
import { CheckRounded, ContentCopyRounded, HubRounded, KeyRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchOrigins } from "../../shared/api/originsApi";
import {
  createOrderConnector, updateOrderConnector, ORDER_CONNECTOR_TYPES,
  type OrderConnectorRequest, type OrderConnectorType, type OrderConnectorView,
} from "../../shared/api/orderConnectorsApi";
import { appEnv } from "../../shared/config/env";
import { ActiveBadge, FormDrawer, FormMeta, FormRow, FormSection, OptionCard } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { notifySuccess } from "../../lib/ui";
import {
  DEFAULT_STATUSES, generateSecret, normaliseStatuses, PLATFORM_LABEL, SETUP_STEPS, STATUS_FIELD, webhookUrlOf,
} from "./orderConnectors";

const PRIORITIES = ["LOW", "NORMAL", "HIGH", "URGENT"] as const;
const PRIORITY_LABEL: Record<(typeof PRIORITIES)[number], string> = {
  LOW: "Baja", NORMAL: "Normal", HIGH: "Alta", URGENT: "Urgente",
};

const TYPE_HELP: Record<OrderConnectorType, string> = {
  SHOPIFY: "La tienda envía cada pedido a TMS por webhook firmado.",
  WOOCOMMERCE: "WordPress + WooCommerce envía cada pedido por webhook firmado.",
  ODOO: "TMS lee de Odoo las entregas salientes (stock.picking) con una clave API.",
};

interface Props {
  companyId: string;
  connector: OrderConnectorView | null;
  onClose: () => void;
  onSaved: (connector: OrderConnectorView) => void;
}

interface FormState {
  type: OrderConnectorType | null;
  name: string;
  originId: string;
  secret: string;
  defaultPriority: string;
  serviceDateOffsetDays: string;
  markReadyForPlanning: boolean;
  defaultCountry: string;
  geocodeDestinations: boolean;
  acceptStatuses: string;
  cancelStatuses: string;
  odooBaseUrl: string;
  odooDatabase: string;
  odooUsername: string;
  odooWriteBack: boolean;
  enabled: boolean;
}

function initial(connector: OrderConnectorView | null): FormState {
  return {
    type: connector?.type ?? null,
    name: connector?.name ?? "",
    originId: connector?.originId ?? "",
    secret: "",
    defaultPriority: connector?.defaultPriority ?? "NORMAL",
    serviceDateOffsetDays: String(connector?.serviceDateOffsetDays ?? 1),
    markReadyForPlanning: connector?.markReadyForPlanning ?? false,
    defaultCountry: connector?.defaultCountry ?? "",
    geocodeDestinations: connector?.geocodeDestinations ?? false,
    acceptStatuses: connector?.acceptStatuses ?? "",
    cancelStatuses: connector?.cancelStatuses ?? "",
    odooBaseUrl: connector?.odooBaseUrl ?? "",
    odooDatabase: connector?.odooDatabase ?? "",
    odooUsername: connector?.odooUsername ?? "",
    odooWriteBack: connector?.odooWriteBack ?? false,
    enabled: connector?.enabled ?? false,
  };
}

/**
 * Crear o editar un conector de pedidos (ADR-038): primero la plataforma, después los pasos para
 * configurarla, la clave y cómo se traducen sus pedidos. La clave nunca vuelve del servidor: en una
 * edición, dejarla vacía conserva la guardada.
 */
export function OrderConnectorDrawer({ companyId, connector, onClose, onSaved }: Props) {
  const isEdit = connector !== null;
  const [form, setForm] = useState<FormState>(() => initial(connector));
  const [dirty, setDirty] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const originsQuery = useQuery({
    queryKey: ["origins", companyId, "connector"],
    queryFn: ({ signal }) => fetchOrigins({ companyId, size: 200, active: true, sort: "code,asc", signal }),
  });

  function set<K extends keyof FormState>(key: K, value: FormState[K]) {
    setForm((current) => ({ ...current, [key]: value }));
    setDirty(true);
  }

  function chooseType(type: OrderConnectorType) {
    setForm((current) => ({
      ...current,
      type,
      acceptStatuses: DEFAULT_STATUSES[type].accept,
      cancelStatuses: DEFAULT_STATUSES[type].cancel,
    }));
    setDirty(true);
  }

  const type = form.type;
  const webhookUrl = isEdit ? webhookUrlOf(connector, appEnv.apiBaseUrl) : null;

  async function save() {
    setError(null);
    if (!type) {
      setError(t("Elige la plataforma."));
      return;
    }
    if (form.name.trim() === "" || form.originId === "") {
      setError(t("El nombre y el origen son obligatorios."));
      return;
    }
    if (!isEdit && form.secret.trim().length < 8) {
      setError(t("La clave debe tener al menos 8 caracteres."));
      return;
    }
    const request: OrderConnectorRequest = {
      type,
      name: form.name.trim(),
      originId: form.originId,
      defaultPriority: form.defaultPriority,
      serviceDateOffsetDays: Number(form.serviceDateOffsetDays) || 0,
      markReadyForPlanning: form.markReadyForPlanning,
      defaultCountry: form.defaultCountry.trim().toUpperCase() || null,
      geocodeDestinations: form.geocodeDestinations,
      acceptStatuses: normaliseStatuses(form.acceptStatuses),
      cancelStatuses: normaliseStatuses(form.cancelStatuses),
      secret: form.secret.trim() || null,
      enabled: form.enabled,
      version: connector?.version ?? null,
      ...(type === "ODOO"
        ? {
          odooBaseUrl: form.odooBaseUrl.trim(),
          odooDatabase: form.odooDatabase.trim(),
          odooUsername: form.odooUsername.trim(),
          odooWriteBack: form.odooWriteBack,
        }
        : {}),
    };
    setSaving(true);
    try {
      const saved = isEdit
        ? await updateOrderConnector(companyId, connector.id, request)
        : await createOrderConnector(companyId, request);
      notifySuccess(isEdit ? t("Conector guardado") : t("Conector creado"), saved.name);
      onSaved(saved);
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setSaving(false);
    }
  }

  return (
    <FormDrawer
      open
      icon={<HubRounded />}
      title={isEdit ? t("Editar conector") : t("Nuevo conector de pedidos")}
      subtitle={isEdit ? `${PLATFORM_LABEL[connector.type]} · ${connector.name}` : t("Pedidos de una tienda o de Odoo, creados solos en TMS.")}
      titleAdornment={isEdit ? <ActiveBadge active={connector.enabled} /> : undefined}
      footerStart={isEdit ? <FormMeta>{t("Actualizado el {{date}}", { date: fmtDateTime(connector.updatedAt) })}</FormMeta> : undefined}
      size="md"
      onClose={onClose}
      dirty={dirty}
      closeOnBackdrop={!saving}
      footer={
        <>
          <Button onClick={onClose} disabled={saving} color="inherit" sx={{ color: "text.secondary" }}>{t("Cancelar")}</Button>
          <Button variant="contained" startIcon={<CheckRounded />} disabled={saving || !type} onClick={() => void save()}>
            {saving ? t("Guardando...") : isEdit ? t("Guardar cambios") : t("Crear conector")}
          </Button>
        </>
      }
    >
      {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}

      {!isEdit && (
        <FormSection title={t("1. Plataforma")} help={t("De dónde llegan los pedidos.")}>
          <Box role="radiogroup" aria-label={t("Plataforma de venta")} sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr 1fr" } }}>
            {ORDER_CONNECTOR_TYPES.map((option) => (
              <OptionCard
                key={option}
                selected={type === option}
                onSelect={() => chooseType(option)}
                title={PLATFORM_LABEL[option]}
                description={t(TYPE_HELP[option])}
              />
            ))}
          </Box>
        </FormSection>
      )}

      {type && (
        <>
          <FormSection title={isEdit ? t("Cómo se configura") : t("2. Cómo se configura")}
            help={t("Pasos para quien administra {{platform}}.", { platform: PLATFORM_LABEL[type] })}>
            <Paper variant="outlined" sx={{ p: 1.5 }}>
              <Box component="ol" sx={{ m: 0, pl: 2.5, display: "grid", gap: 0.75 }}>
                {SETUP_STEPS[type].map((step) => (
                  <Typography key={step} component="li" variant="body2">{t(step)}</Typography>
                ))}
              </Box>
            </Paper>
            {type !== "ODOO" && (
              webhookUrl ? (
                <TextField
                  label={t("URL del webhook")} size="small" fullWidth value={webhookUrl}
                  slotProps={{
                    input: {
                      readOnly: true,
                      sx: { fontFamily: "monospace", fontSize: 12.5 },
                      endAdornment: (
                        <InputAdornment position="end">
                          <Tooltip title={t("Copiar")}>
                            <IconButton size="small" aria-label={t("Copiar URL del webhook")}
                              onClick={() => void navigator.clipboard?.writeText(webhookUrl)}>
                              <ContentCopyRounded fontSize="small" />
                            </IconButton>
                          </Tooltip>
                        </InputAdornment>
                      ),
                    },
                  }}
                />
              ) : (
                <Alert severity="info">{t("La URL del webhook aparece al crear el conector.")}</Alert>
              )
            )}
          </FormSection>

          <FormSection title={isEdit ? t("Conexión") : t("3. Conexión")}
            help={type === "ODOO" ? t("Dónde está Odoo y con qué usuario se lee.") : t("La clave con la que la tienda firma cada webhook.")}>
            <FormRow cols={1}>
              <TextField label={t("Nombre del conector")} required size="small" fullWidth value={form.name}
                onChange={(e) => set("name", e.target.value)} slotProps={{ htmlInput: { maxLength: 120 } }} />
              {type === "ODOO" && (
                <>
                  <TextField label={t("URL de Odoo")} required size="small" fullWidth placeholder="https://miempresa.odoo.com"
                    value={form.odooBaseUrl} onChange={(e) => set("odooBaseUrl", e.target.value)} />
                  <FormRow cols={2}>
                    <TextField label={t("Base de datos")} required size="small" value={form.odooDatabase}
                      onChange={(e) => set("odooDatabase", e.target.value)} />
                    <TextField label={t("Usuario de Odoo")} required size="small" value={form.odooUsername}
                      onChange={(e) => set("odooUsername", e.target.value)} />
                  </FormRow>
                </>
              )}
              <TextField
                label={type === "ODOO" ? t("Clave API de Odoo") : t("Clave de firma")}
                required={!isEdit}
                size="small"
                fullWidth
                type="password"
                autoComplete="new-password"
                value={form.secret}
                onChange={(e) => set("secret", e.target.value)}
                helperText={isEdit && connector.keyConfigured
                  ? t("Guardada (termina en {{hint}}). Déjala vacía para conservarla.", { hint: connector.secretHint ?? "····" })
                  : t("Se guarda cifrada y nunca se vuelve a mostrar.")}
                slotProps={{
                  input: {
                    endAdornment: type === "WOOCOMMERCE" ? (
                      <InputAdornment position="end">
                        <Button size="small" startIcon={<KeyRounded />} onClick={() => {
                          const generated = generateSecret();
                          set("secret", generated);
                          void navigator.clipboard?.writeText(generated);
                          notifySuccess(t("Clave generada y copiada"), t("Pégala en el campo «Secreto» del webhook."));
                        }}>
                          {t("Generar")}
                        </Button>
                      </InputAdornment>
                    ) : undefined,
                  },
                }}
              />
            </FormRow>
          </FormSection>

          <FormSection title={isEdit ? t("Cómo se traducen los pedidos") : t("4. Cómo se traducen los pedidos")}
            help={t("Lo que TMS completa porque la plataforma no lo sabe.")}>
            <FormRow cols={2}>
              <TextField select label={t("Origen (desde dónde se despacha)")} required size="small" value={form.originId}
                onChange={(e) => set("originId", e.target.value)}>
                {(originsQuery.data?.content ?? []).map((origin) => (
                  <MenuItem key={origin.id} value={origin.id}>{origin.code} · {origin.name}</MenuItem>
                ))}
              </TextField>
              <TextField select label={t("Prioridad")} size="small" value={form.defaultPriority}
                onChange={(e) => set("defaultPriority", e.target.value)}>
                {PRIORITIES.map((priority) => (
                  <MenuItem key={priority} value={priority}>{t(PRIORITY_LABEL[priority])}</MenuItem>
                ))}
              </TextField>
              <TextField label={t("Días hasta la fecha de servicio")} size="small" type="number" value={form.serviceDateOffsetDays}
                onChange={(e) => set("serviceDateOffsetDays", e.target.value)}
                slotProps={{ htmlInput: { min: 0, max: 30 } }}
                helperText={t("Se suman a la fecha del pedido si no trae fecha de entrega.")} />
              <TextField label={t("País por defecto")} size="small" placeholder="PE" value={form.defaultCountry}
                onChange={(e) => set("defaultCountry", e.target.value)} slotProps={{ htmlInput: { maxLength: 2 } }}
                helperText={t("Para direcciones sin país (ISO, dos letras).")} />
            </FormRow>
            <FormRow cols={2}>
              <TextField label={t("Estados que crean pedidos")} size="small" value={form.acceptStatuses}
                onChange={(e) => set("acceptStatuses", e.target.value)}
                helperText={t("Valores de {{field}} separados por comas.", { field: STATUS_FIELD[type] })} />
              <TextField label={t("Estados que retienen el pedido")} size="small" value={form.cancelStatuses}
                onChange={(e) => set("cancelStatuses", e.target.value)}
                helperText={t("Una cancelación nunca anula: retiene el pedido para que un planificador decida.")} />
            </FormRow>
            <Box sx={{ display: "grid", gap: 0.25 }}>
              <FormControlLabel control={<Switch checked={form.markReadyForPlanning}
                onChange={(e) => set("markReadyForPlanning", e.target.checked)} />}
                label={t("Liberar para planificar al llegar (si cumple las reglas)")} />
              <FormControlLabel control={<Switch checked={form.geocodeDestinations}
                onChange={(e) => set("geocodeDestinations", e.target.checked)} />}
                label={t("Geocodificar destinos nuevos sin coordenadas")} />
              {type === "ODOO" && (
                <FormControlLabel control={<Switch checked={form.odooWriteBack}
                  onChange={(e) => set("odooWriteBack", e.target.checked)} />}
                  label={t("Dejar una nota en Odoo con el número de TMS, el enlace de seguimiento y la entrega")} />
              )}
              <FormControlLabel control={<Switch checked={form.enabled}
                onChange={(e) => set("enabled", e.target.checked)} />}
                label={t("Conector activo")} />
            </Box>
          </FormSection>
        </>
      )}
    </FormDrawer>
  );
}
