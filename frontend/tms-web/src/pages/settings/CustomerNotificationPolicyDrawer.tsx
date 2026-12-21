import { useMemo, useRef, useState } from "react";
import {
  Alert, Box, Button, Chip, FormControlLabel, MenuItem, Paper, Switch, TextField, Typography,
} from "@mui/material";
import { CheckRounded, EmailOutlined, RestartAltRounded, WhatsApp, SmsRounded } from "@mui/icons-material";
import {
  CUSTOMER_NOTIFICATION_CHANNELS, CUSTOMER_NOTIFICATION_RECIPIENT_RULES,
  type CustomerNotificationChannel, type CustomerNotificationPolicy, type CustomerNotificationPolicyRequest,
  type TemplatePlaceholder,
} from "../../shared/api/customerNotificationsApi";
import { FormDrawer } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import {
  TEMPLATE_MAX_LENGTH, channelLabel, eventLabel, eventTrigger, insertPlaceholder, placeholderLabel, policyChannels,
  recipientRuleLabel, renderTemplate, toggleChannel, unknownPlaceholders,
} from "./customerNotifications";

interface Props {
  open: boolean;
  policy: CustomerNotificationPolicy | null;
  placeholders: TemplatePlaceholder[];
  readOnly: boolean;
  saving: boolean;
  error: string | null;
  onClose: () => void;
  onSave: (request: CustomerNotificationPolicyRequest) => void;
}

/** Lo que edita el formulario: la petición con todos sus campos presentes, como el servidor los devolvió. */
type PolicyDraft = Required<CustomerNotificationPolicyRequest> & {
  channel: CustomerNotificationChannel;
  channels: CustomerNotificationChannel[];
  includeTrackingLink: boolean;
};

function toDraft(policy: CustomerNotificationPolicy): PolicyDraft {
  return {
    enabled: policy.enabled,
    channel: policyChannels(policy)[0],
    channels: policyChannels(policy),
    recipientRule: policy.recipientRule,
    templateBody: policy.templateBody,
    templateKey: policy.templateKey,
    includeTrackingLink: policy.includeTrackingLink,
    etaThresholdMinutes: policy.etaThresholdMinutes,
    version: policy.version,
  };
}

/**
 * Editar un aviso (ADR-032): el texto con sus marcadores, una vista previa con valores de ejemplo tal
 * como la leería el cliente en el teléfono, y a quién y por dónde sale. Panel lateral, como todo
 * formulario del producto.
 */
export function CustomerNotificationPolicyDrawer({
  open, policy, placeholders, readOnly, saving, error, onClose, onSave,
}: Props) {
  const [draft, setDraft] = useState<PolicyDraft | null>(policy ? toDraft(policy) : null);
  const textRef = useRef<HTMLTextAreaElement | null>(null);

  const unknown = useMemo(
    () => (draft ? unknownPlaceholders(draft.templateBody, placeholders) : []),
    [draft, placeholders],
  );
  const preview = useMemo(() => (draft ? renderTemplate(draft.templateBody, placeholders) : ""), [draft, placeholders]);

  if (!policy || !draft) {
    return <FormDrawer open={open} title={t("Aviso al cliente")} onClose={onClose}>{null}</FormDrawer>;
  }

  const dirty = JSON.stringify(draft) !== JSON.stringify(toDraft(policy));
  const length = draft.templateBody.length;
  const tooLong = length > TEMPLATE_MAX_LENGTH;
  const blank = draft.templateBody.trim() === "";
  const usesLink = /\{\{\s*enlace\s*\}\}/.test(draft.templateBody);
  const isEta = policy.eventType === "ETA_UPDATED";
  const threshold = draft.etaThresholdMinutes;
  const badThreshold = isEta && (threshold === null || !Number.isFinite(threshold) || threshold < 5 || threshold > 720);
  const viaWhatsApp = draft.channels.includes("WHATSAPP");
  const viaEmail = draft.channels.includes("EMAIL");
  // Del paquete de plantillas (V86): todas menos «llegó» llevan el botón con el enlace de seguimiento.
  const packKey = policy.suggestedTemplateKey ?? null;
  const packButtonWithoutLink = viaWhatsApp && !draft.includeTrackingLink && draft.templateKey !== null
    && draft.templateKey === packKey && policy.eventType !== "DRIVER_ARRIVED";
  const invalid = unknown.length > 0 || tooLong || blank || badThreshold || packButtonWithoutLink;

  function update(patch: Partial<PolicyDraft>) {
    setDraft((current) => (current ? { ...current, ...patch } : current));
  }

  function insert(key: string) {
    if (!draft || readOnly) return;
    const element = textRef.current;
    const next = insertPlaceholder(draft.templateBody, key, element?.selectionStart, element?.selectionEnd);
    update({ templateBody: next.text });
    requestAnimationFrame(() => {
      if (!element) return;
      element.focus();
      element.setSelectionRange(next.caret, next.caret);
    });
  }

  return (
    <FormDrawer
      open={open}
      title={eventLabel(policy.eventType)}
      subtitle={eventTrigger(policy.eventType)}
      onClose={onClose}
      dirty={dirty && !readOnly}
      size="lg"
      footer={(
        <>
          <Button onClick={onClose}>{readOnly ? t("Cerrar") : t("Cancelar")}</Button>
          {!readOnly && (
            <Button variant="contained" disabled={saving || invalid} onClick={() => onSave(draft)}>
              {saving ? t("Guardando...") : t("Guardar")}
            </Button>
          )}
        </>
      )}
    >
      <Box sx={{ display: "grid", gap: 2.5, gridTemplateColumns: { xs: "1fr", md: "minmax(0, 1.2fr) minmax(0, 1fr)" } }}>
        <Box sx={{ display: "grid", gap: 2, alignContent: "start" }}>
          {error && <Alert severity="error">{error}</Alert>}
          <FormControlLabel
            control={<Switch checked={draft.enabled} disabled={readOnly} onChange={(e) => update({ enabled: e.target.checked })} />}
            label={draft.enabled ? t("Activo: se envía automáticamente") : t("Apagado: no se envía")}
          />
          <Box>
            <Typography variant="caption" color="text.secondary" component="p" sx={{ mb: 0.75 }}>
              {t("Canales: el aviso sale por cada uno que marques.")}
            </Typography>
            <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75 }} role="group" aria-label={t("Canales")}>
              {CUSTOMER_NOTIFICATION_CHANNELS.map((channel) => {
                const selected = draft.channels.includes(channel);
                return (
                  <Chip
                    key={channel}
                    label={channelLabel(channel)}
                    icon={selected ? <CheckRounded /> : channelIcon(channel)}
                    color={selected ? "primary" : "default"}
                    variant={selected ? "filled" : "outlined"}
                    disabled={readOnly}
                    aria-pressed={selected}
                    onClick={() => {
                      const channels = toggleChannel(draft.channels, channel);
                      update({ channels, channel: channels[0] });
                    }}
                  />
                );
              })}
            </Box>
          </Box>
          <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "1fr" } }}>
            <TextField
              select size="small" label={t("Destinatario")} value={draft.recipientRule} disabled={readOnly}
              onChange={(e) => update({ recipientRule: e.target.value as CustomerNotificationPolicyRequest["recipientRule"] })}
            >
              {CUSTOMER_NOTIFICATION_RECIPIENT_RULES.map((rule) => (
                <MenuItem key={rule} value={rule}>{recipientRuleLabel(rule)}</MenuItem>
              ))}
            </TextField>
          </Box>

          <Box>
            <Typography variant="caption" color="text.secondary" component="p" sx={{ mb: 0.75 }}>
              {t("Marcadores: pulsa uno para insertarlo donde está el cursor.")}
            </Typography>
            <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75 }} aria-label={t("Marcadores")} role="group">
              {placeholders.map((placeholder) => (
                <Chip
                  key={placeholder.key} size="small" variant="outlined" disabled={readOnly}
                  label={`{{${placeholder.key}}}`} title={placeholderLabel(placeholder.key)}
                  onClick={() => insert(placeholder.key)}
                />
              ))}
            </Box>
          </Box>

          <TextField
            label={t("Texto del aviso")} multiline minRows={5} maxRows={12} fullWidth
            value={draft.templateBody} disabled={readOnly}
            inputRef={textRef}
            onChange={(e) => update({ templateBody: e.target.value })}
            error={tooLong || blank || unknown.length > 0}
            helperText={`${length} / ${TEMPLATE_MAX_LENGTH}`}
          />
          {unknown.length > 0 && (
            <Alert severity="warning">
              {t("Marcadores que no existen: {{keys}}. Corrígelos o el aviso no se puede guardar.", {
                keys: unknown.map((key) => `{{${key}}}`).join(", "),
              })}
            </Alert>
          )}
          {usesLink && !draft.includeTrackingLink && (
            <Alert severity="info">
              {t("El texto usa {{enlace}} pero el aviso no incluye enlace de seguimiento: quedará vacío.")}
            </Alert>
          )}
          {!readOnly && draft.templateBody !== policy.defaultTemplateBody && (
            <Box>
              <Button size="small" startIcon={<RestartAltRounded />}
                onClick={() => update({ templateBody: policy.defaultTemplateBody })}>
                {t("Restaurar texto sugerido")}
              </Button>
            </Box>
          )}

          <FormControlLabel
            control={(
              <Switch checked={draft.includeTrackingLink} disabled={readOnly}
                onChange={(e) => update({ includeTrackingLink: e.target.checked })} />
            )}
            label={t("Incluir enlace de seguimiento (se crea uno por aviso y caduca solo)")}
          />
          {isEta && (
            <TextField
              size="small" type="number" label={t("Umbral para volver a avisar (minutos)")}
              value={threshold ?? ""} disabled={readOnly}
              onChange={(e) => update({ etaThresholdMinutes: e.target.value === "" ? null : Number(e.target.value) })}
              error={badThreshold}
              helperText={t("Solo se avisa si la hora estimada se mueve al menos esto. Entre 5 y 720.")}
              slotProps={{ htmlInput: { min: 5, max: 720, step: 5 } }}
            />
          )}
          {viaWhatsApp && (
            <>
              <TextField
                size="small" label={t("Plantilla aprobada de WhatsApp (opcional)")}
                value={draft.templateKey ?? ""} disabled={readOnly}
                onChange={(e) => update({ templateKey: e.target.value.trim() === "" ? null : e.target.value })}
                helperText={draft.templateKey !== null && draft.templateKey === packKey
                  ? t("Plantilla del paquete de TMS: sus variables y el botón de seguimiento los pone el sistema.")
                  : t("El nombre de la plantilla en WhatsApp Business. Sus variables {{1}}, {{2}}… son los marcadores del texto, en el orden en que aparecen.")}
                slotProps={{ htmlInput: { maxLength: 100 } }}
              />
              {!readOnly && packKey && draft.templateKey !== packKey && (
                <Box>
                  <Button size="small" onClick={() => update({ templateKey: packKey })}>
                    {t("Usar la plantilla del paquete: {{name}}", { name: packKey })}
                  </Button>
                </Box>
              )}
              {packButtonWithoutLink && (
                <Alert severity="warning">
                  {t("Esta plantilla lleva el botón «Seguir mi pedido»: activa el enlace de seguimiento para poder guardarla.")}
                </Alert>
              )}
            </>
          )}
          {viaEmail && (
            <Alert severity="info" icon={<EmailOutlined fontSize="inherit" />}>
              {t("Por correo sale la plantilla «{{key}}» de MailHub, con este texto como mensaje y el enlace como botón.", {
                key: policy.emailTemplateKey ?? "",
              })}
            </Alert>
          )}
        </Box>

        <Box sx={{ alignSelf: "start", position: { md: "sticky" }, top: { md: 0 } }}>
          <Typography variant="overline" color="text.secondary" component="p">{t("Vista previa")}</Typography>
          <MessagePreview text={preview} channel={draft.channel} />
          <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 1 }}>
            {t("Con datos de ejemplo. El cliente recibe los de su pedido; la placa nunca va completa.")}
          </Typography>
        </Box>
      </Box>
    </FormDrawer>
  );
}

function channelIcon(channel: CustomerNotificationPolicyRequest["channel"]) {
  if (channel === "WHATSAPP") return <WhatsApp fontSize="small" aria-hidden />;
  if (channel === "EMAIL") return <EmailOutlined fontSize="small" aria-hidden />;
  return <SmsRounded fontSize="small" aria-hidden />;
}

/** Una burbuja de chat: lo que el cliente leería en el teléfono. */
export function MessagePreview({ text, channel }: { text: string; channel: CustomerNotificationPolicyRequest["channel"] }) {
  return (
    <Paper
      variant="outlined"
      aria-label={t("Vista previa del mensaje")}
      sx={(theme) => ({
        p: 1.5, borderRadius: 3,
        bgcolor: theme.palette.mode === "dark" ? "#0b141a" : "#efeae2",
      })}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, mb: 1, color: "text.secondary" }}>
        {channelIcon(channel)}
        <Typography variant="caption">{channelLabel(channel)}</Typography>
      </Box>
      <Box
        data-testid="message-preview"
        sx={(theme) => ({
          ml: "auto", maxWidth: "92%", px: 1.5, py: 1, borderRadius: 2, borderTopRightRadius: 4,
          bgcolor: theme.palette.mode === "dark" ? "#005c4b" : "#d9fdd3",
          color: theme.palette.mode === "dark" ? "#e9edef" : "#111b21",
          whiteSpace: "pre-wrap", overflowWrap: "anywhere", fontSize: 14, lineHeight: 1.45,
        })}
      >
        {text.trim() === "" ? t("(sin texto)") : text}
      </Box>
    </Paper>
  );
}
