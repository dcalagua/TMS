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
  createOrderConnector, isPulled, updateOrderConnector, ORDER_CONNECTOR_TYPES,
  type OrderConnectorRequest, type OrderConnectorType, type OrderConnectorView, type SapB1Document,
} from "../../shared/api/orderConnectorsApi";
import { appEnv } from "../../shared/config/env";
import { ActiveBadge, FormDrawer, FormMeta, FormRow, FormSection, OptionCard } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { notifySuccess } from "../../lib/ui";
import {
  DEFAULT_STATUSES, generateSecret, normaliseFingerprint, normaliseStatuses, PLATFORM_LABEL, SETUP_STEPS, STATUS_FIELD,
  webhookUrlOf,
} from "./orderConnectors";

const PRIORITIES = ["LOW", "NORMAL", "HIGH", "URGENT"] as const;
const PRIORITY_LABEL: Record<(typeof PRIORITIES)[number], string> = {
  LOW: "Baja", NORMAL: "Normal", HIGH: "Alta", URGENT: "Urgente",
};

const TYPE_HELP: Record<OrderConnectorType, string> = {
  SHOPIFY: "La tienda envía cada pedido a TMS por webhook firmado.",
  WOOCOMMERCE: "WordPress + WooCommerce envía cada pedido por webhook firmado.",
  JUMPSELLER: "La tienda envía cada pedido por webhook firmado con su Hooks Token.",
  TIENDANUBE: "Tiendanube / Nuvemshop avisa por webhook firmado y TMS lee el pedido con el token de la tienda.",
  ODOO: "TMS lee de Odoo las entregas salientes (stock.picking) con una clave API.",
  SAP_B1: "TMS lee del Service Layer los pedidos de cliente (o entregas) abiertos.",
};

/** Cómo se llama la clave en cada plataforma. */
const SECRET_LABEL: Record<OrderConnectorType, string> = {
  SHOPIFY: "Clave de firma",
  WOOCOMMERCE: "Clave de firma",
  JUMPSELLER: "Hooks Token de Jumpseller",
  TIENDANUBE: "Client secret de la app",
  ODOO: "Clave API de Odoo",
  SAP_B1: "Contraseña de SAP Business One",
};

const CONNECTION_HELP: Record<OrderConnectorType, string> = {
  SHOPIFY: "La clave con la que la tienda firma cada webhook.",
  WOOCOMMERCE: "La clave con la que la tienda firma cada webhook.",
  JUMPSELLER: "La clave con la que la tienda firma cada webhook.",
  TIENDANUBE: "La tienda, el token con que TMS lee sus pedidos y la clave con que la app firma los webhooks.",
  ODOO: "Dónde está Odoo y con qué usuario se lee.",
  SAP_B1: "Dónde está el Service Layer, con qué compañía y usuario se lee.",
};

const SAPB1_DOCUMENT_LABEL: Record<SapB1Document, string> = {
  ORDERS: "Pedidos de cliente abiertos (Orders)",
  DELIVERY_NOTES: "Entregas abiertas (DeliveryNotes)",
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
  storeId: string;
  apiToken: string;
  sapb1BaseUrl: string;
  sapb1CompanyDb: string;
  sapb1Username: string;
  sapb1Document: SapB1Document;
  sapb1WriteBack: boolean;
  sapb1WriteBackField: string;
  sapb1TlsSha256: string;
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
    storeId: connector?.storeId ?? "",
    apiToken: "",
    sapb1BaseUrl: connector?.sapb1BaseUrl ?? "",
    sapb1CompanyDb: connector?.sapb1CompanyDb ?? "",
    sapb1Username: connector?.sapb1Username ?? "",
    sapb1Document: connector?.sapb1Document ?? "ORDERS",
    sapb1WriteBack: connector?.sapb1WriteBack ?? false,
    sapb1WriteBackField: connector?.sapb1WriteBackField ?? "",
    sapb1TlsSha256: connector?.sapb1TlsSha256 ?? "",
    enabled: connector?.enabled ?? false,
  };
}

/** Los campos propios de cada plataforma, como los espera el backend. */
function platformFields(type: OrderConnectorType, form: FormState): Partial<OrderConnectorRequest> {
  switch (type) {
    case "ODOO":
      return {
        odooBaseUrl: form.odooBaseUrl.trim(),
        odooDatabase: form.odooDatabase.trim(),
        odooUsername: form.odooUsername.trim(),
        odooWriteBack: form.odooWriteBack,
      };
    case "TIENDANUBE":
      return { storeId: form.storeId.trim(), apiToken: form.apiToken.trim() || null };
    case "SAP_B1":
      return {
        sapb1BaseUrl: form.sapb1BaseUrl.trim(),
        sapb1CompanyDb: form.sapb1CompanyDb.trim(),
        sapb1Username: form.sapb1Username.trim(),
        sapb1Document: form.sapb1Document,
        sapb1WriteBack: form.sapb1WriteBack,
        sapb1WriteBackField: form.sapb1WriteBackField.trim() || null,
        sapb1TlsSha256: normaliseFingerprint(form.sapb1TlsSha256) || null,
      };
    default:
      return {};
  }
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
    if (type === "TIENDANUBE" && !/^[0-9]{1,20}$/.test(form.storeId.trim())) {
      setError(t("El número de tienda de Tiendanube son solo dígitos."));
      return;
    }
    if (type === "TIENDANUBE" && !isEdit && form.apiToken.trim().length < 8) {
      setError(t("Pega el token de acceso de Tiendanube."));
      return;
    }
    if (type === "SAP_B1" && normaliseFingerprint(form.sapb1TlsSha256) === null) {
      setError(t("La huella del certificado son 64 caracteres hexadecimales (SHA-256)."));
      return;
    }
    if (type === "SAP_B1" && form.sapb1WriteBackField.trim() !== ""
      && !/^U_[A-Za-z0-9_]{1,50}$/.test(form.sapb1WriteBackField.trim())) {
      setError(t("El campo de usuario de SAP B1 empieza con U_ (vacío = Comentarios)."));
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
      ...platformFields(type, form),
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
            {!isPulled(type) && (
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
            help={t(CONNECTION_HELP[type])}>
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
              {type === "SAP_B1" && (
                <>
                  <TextField label={t("URL del Service Layer")} required size="small" fullWidth
                    placeholder="https://sapb1.miempresa.com:50000"
                    value={form.sapb1BaseUrl} onChange={(e) => set("sapb1BaseUrl", e.target.value)}
                    helperText={t("Sin /b1s/v1: TMS lo agrega. Debe ser https y alcanzable desde TMS.")} />
                  <FormRow cols={2}>
                    <TextField label={t("Base de datos de la compañía (CompanyDB)")} required size="small"
                      value={form.sapb1CompanyDb} onChange={(e) => set("sapb1CompanyDb", e.target.value)} />
                    <TextField label={t("Usuario de SAP B1")} required size="small" value={form.sapb1Username}
                      onChange={(e) => set("sapb1Username", e.target.value)} />
                  </FormRow>
                  <TextField select label={t("Documentos que se leen")} size="small" fullWidth value={form.sapb1Document}
                    onChange={(e) => set("sapb1Document", e.target.value as SapB1Document)}>
                    {(Object.keys(SAPB1_DOCUMENT_LABEL) as SapB1Document[]).map((document) => (
                      <MenuItem key={document} value={document}>{t(SAPB1_DOCUMENT_LABEL[document])}</MenuItem>
                    ))}
                  </TextField>
                  <TextField label={t("Huella SHA-256 del certificado (opcional)")} size="small" fullWidth
                    placeholder="AB:CD:…" value={form.sapb1TlsSha256}
                    onChange={(e) => set("sapb1TlsSha256", e.target.value)}
                    slotProps={{ input: { sx: { fontFamily: "monospace", fontSize: 12.5 } } }}
                    helperText={t("Solo si el Service Layer usa un certificado autofirmado: TMS confiará únicamente en ese certificado.")} />
                </>
              )}
              {type === "TIENDANUBE" && (
                <>
                  <TextField label={t("Número de tienda")} required size="small" fullWidth placeholder="4567890"
                    value={form.storeId} onChange={(e) => set("storeId", e.target.value)}
                    slotProps={{ htmlInput: { inputMode: "numeric", maxLength: 20 } }}
                    helperText={t("El user_id que Tiendanube entrega al instalar la app.")} />
                  <TextField
                    label={t("Token de acceso de Tiendanube")}
                    required={!isEdit}
                    size="small"
                    fullWidth
                    type="password"
                    autoComplete="new-password"
                    value={form.apiToken}
                    onChange={(e) => set("apiToken", e.target.value)}
                    helperText={isEdit && connector.apiTokenConfigured
                      ? t("Guardado (termina en {{hint}}). Déjalo vacío para conservarlo.", { hint: connector.apiTokenHint ?? "····" })
                      : t("Se guarda cifrado y nunca se vuelve a mostrar.")}
                  />
                </>
              )}
              <TextField
                label={t(SECRET_LABEL[type])}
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
              {type === "SAP_B1" && (
                <>
                  <FormControlLabel control={<Switch checked={form.sapb1WriteBack}
                    onChange={(e) => set("sapb1WriteBack", e.target.checked)} />}
                    label={t("Escribir en SAP B1 el enlace de seguimiento del cliente")} />
                  {form.sapb1WriteBack && (
                    <TextField label={t("Campo de usuario (opcional)")} size="small" placeholder="U_TMS_TRACKING"
                      value={form.sapb1WriteBackField} onChange={(e) => set("sapb1WriteBackField", e.target.value)}
                      helperText={t("Vacío: se agrega a Comentarios sin borrar lo escrito (máx. 254 caracteres). Un campo U_ es solo de TMS.")} />
                  )}
                </>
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
