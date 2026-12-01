import type { ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, Paper, Typography } from "@mui/material";
import { alpha, useTheme } from "@mui/material/styles";
import { CheckCircleRounded, DownloadRounded, LinkRounded, RadioButtonUncheckedRounded, WhatsApp } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchCustomerNotificationSettings, type CustomerNotificationSettings } from "../../shared/api/customerNotificationsApi";
import { ErrorState, LoadingState, StatusChip } from "../../shared/ui/components";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";
import { eventLabel } from "./customerNotifications";
import { WHATSAPP_TEMPLATE_PACK, sampleBody, type WhatsAppPackTemplate } from "./whatsappTemplatePack";

/**
 * «Canal WhatsApp Business (Meta)» en «Avisos al cliente» (ADR-032, addendum V86).
 *
 * Dice la verdad sobre el estado: las credenciales de Meta viven en el servidor (variables de entorno,
 * nunca en la base ni en el navegador), así que aquí solo se informa lo que el backend ya expone
 * (`provider`, `providerReady`, `dispatchEnabled`). Nada en esta pantalla afirma que Meta aprobó una
 * plantilla: TMS no lo consulta, y una plantilla del paquete está «lista para enviar a Meta», no más.
 */
export function WhatsAppChannelPanel({ companyId }: { companyId: string }) {
  const settingsQuery = useQuery({
    queryKey: ["customer-notification-settings", companyId],
    queryFn: ({ signal }) => fetchCustomerNotificationSettings(companyId, signal),
    enabled: companyId !== "",
  });

  if (settingsQuery.isPending) return <LoadingState label={t("Cargando el canal de WhatsApp...")} />;
  if (settingsQuery.isError) {
    return <ErrorState message={describeApiError(settingsQuery.error as ApiError)} onRetry={() => void settingsQuery.refetch()} />;
  }
  const settings = settingsQuery.data;
  const connected = settings.provider === "WHATSAPP_CLOUD" && settings.providerReady;

  return (
    <Box sx={{ display: "grid", gap: 2.5 }}>
      <ConnectionCard settings={settings} connected={connected} />
      <TemplateCatalogue settings={settings} />
    </Box>
  );
}

function connectionState(settings: CustomerNotificationSettings): { label: string; tone: StatusTone } {
  if (settings.provider === "LOG") {
    return { label: t("Modo demostración: los avisos se registran y no salen del sistema"), tone: "inProgress" };
  }
  if (settings.provider === "TWILIO") return { label: t("Los avisos de WhatsApp salen por Twilio"), tone: "neutral" };
  return settings.providerReady
    ? { label: t("WhatsApp Business (Meta) configurado en este servidor"), tone: "done" }
    : { label: t("WhatsApp Business elegido, pero faltan sus credenciales en el servidor"), tone: "overdue" };
}

const REQUIREMENTS: Array<{ label: string; hint: string }> = [
  { label: "WhatsApp Business Account ID (WABA)", hint: "La cuenta de WhatsApp Business de la empresa en Meta." },
  { label: "Phone Number ID", hint: "El identificador del número verificado, no el número." },
  { label: "Token permanente de un usuario del sistema", hint: "Con los permisos whatsapp_business_messaging y whatsapp_business_management." },
  { label: "Número verificado y nombre visible", hint: "Un número que no esté en la app de WhatsApp; Meta revisa el nombre." },
  { label: "URL pública del seguimiento", hint: "El botón «Seguir mi pedido» de cada plantilla apunta aquí." },
];

const STEPS: string[] = [
  "Verificación del negocio en Meta Business Suite (razón social, RUC, sitio web).",
  "Alta del número en WhatsApp Business y su nombre visible.",
  "Token permanente de un usuario del sistema, guardado en el gestor de secretos del servidor.",
  "Envío del paquete de plantillas a Meta para su aprobación (de minutos a 48 horas).",
  "Cambio del proveedor de avisos a WhatsApp Business y prueba con un pedido real.",
];

function ConnectionCard({ settings, connected }: { settings: CustomerNotificationSettings; connected: boolean }) {
  const state = connectionState(settings);
  return (
    <Paper variant="outlined" component="section" aria-labelledby="wa-connection-title" sx={{ p: { xs: 2, md: 2.5 }, display: "grid", gap: 2 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.5, flexWrap: "wrap" }}>
        <Box aria-hidden sx={{
          width: 40, height: 40, borderRadius: 2, display: "grid", placeItems: "center",
          bgcolor: "primary.main", color: "primary.contrastText",
        }}>
          <WhatsApp />
        </Box>
        <Box sx={{ flex: 1, minWidth: 220 }}>
          <Typography id="wa-connection-title" component="h2" sx={{ fontWeight: 800, fontSize: 16 }}>
            {t("Canal WhatsApp Business (Meta)")}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {t("Los avisos salen desde el número de la empresa, con plantillas aprobadas por Meta.")}
          </Typography>
        </Box>
        <StatusChip label={state.label} tone={state.tone} />
        {!settings.dispatchEnabled && <StatusChip label={t("Envío en pausa en este servidor")} tone="neutral" />}
      </Box>

      {!connected && (
        <Alert severity="info" variant="outlined">
          {t("Las credenciales de Meta se guardan en el servidor, nunca en esta pantalla. Lo configura EBIM en la puesta en marcha, con los datos que entrega la empresa.")}
        </Alert>
      )}

      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", md: "1fr 1fr" } }}>
        <Box>
          <SectionLabel>{t("Lo que pide Meta")}</SectionLabel>
          <Box component="ul" aria-label={t("Datos de la conexión con Meta")} sx={{ listStyle: "none", p: 0, m: 0, display: "grid", gap: 1 }}>
            {REQUIREMENTS.map((item) => (
              <Box component="li" key={item.label} sx={{ display: "flex", gap: 1.25, alignItems: "flex-start" }}>
                {connected
                  ? <CheckCircleRounded fontSize="small" color="success" sx={{ mt: 0.25 }} />
                  : <RadioButtonUncheckedRounded fontSize="small" sx={{ mt: 0.25, color: "text.disabled" }} />}
                <Box sx={{ minWidth: 0 }}>
                  <Typography variant="body2" sx={{ fontWeight: 600 }}>{t(item.label)}</Typography>
                  <Typography variant="caption" color="text.secondary" component="p">{t(item.hint)}</Typography>
                  <Typography variant="caption" sx={{ fontWeight: 600, color: connected ? "success.main" : "text.secondary" }}>
                    {connected ? t("Configurado en el servidor") : t("Pendiente: se configura en la puesta en marcha")}
                  </Typography>
                </Box>
              </Box>
            ))}
          </Box>
        </Box>
        <Box>
          <SectionLabel>{t("Puesta en marcha")}</SectionLabel>
          <Box component="ol" sx={{ m: 0, pl: 2.5, display: "grid", gap: 1 }}>
            {STEPS.map((step) => (
              <Typography component="li" variant="body2" key={step}>{t(step)}</Typography>
            ))}
          </Box>
          <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 1.5 }}>
            {t("Meta cobra cada conversación a la cuenta de la empresa; TMS no cobra por mensaje. El SMS y el correo funcionan sin Meta.")}
          </Typography>
        </Box>
      </Box>
    </Paper>
  );
}

function TemplateCatalogue({ settings }: { settings: CustomerNotificationSettings }) {
  const assigned = new Map(settings.policies.map((policy) => [policy.eventType, policy.templateKey]));

  function download() {
    const blob = new Blob([JSON.stringify(WHATSAPP_TEMPLATE_PACK, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "tms-plantillas-whatsapp.json";
    link.click();
    URL.revokeObjectURL(url);
  }

  return (
    <Paper variant="outlined" component="section" aria-labelledby="wa-templates-title" sx={{ p: { xs: 2, md: 2.5 }, display: "grid", gap: 2 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.5, flexWrap: "wrap" }}>
        <Box sx={{ flex: 1, minWidth: 220 }}>
          <Typography id="wa-templates-title" component="h2" sx={{ fontWeight: 800, fontSize: 16 }}>
            {t("Plantillas predeterminadas")}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {t("Una por aviso, en español y de categoría «Utilidad». Ninguna lleva precios, direcciones ni datos del conductor.")}
          </Typography>
        </Box>
        <Button variant="outlined" startIcon={<DownloadRounded />} onClick={download}>
          {t("Descargar el catálogo (JSON)")}
        </Button>
      </Box>
      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", md: "repeat(2, minmax(0, 1fr))", xl: "repeat(3, minmax(0, 1fr))" } }}>
        {WHATSAPP_TEMPLATE_PACK.map((template) => (
          <TemplateCard key={template.name} template={template} inUse={assigned.get(template.event) === template.name} />
        ))}
      </Box>
      <Typography variant="caption" color="text.secondary">
        {t("«Lista para enviar a Meta»: la plantilla está escrita y probada en TMS; Meta la aprueba al darse de alta la cuenta.")}
      </Typography>
    </Paper>
  );
}

function TemplateCard({ template, inUse }: { template: WhatsAppPackTemplate; inUse: boolean }) {
  return (
    <Paper variant="outlined" component="article" aria-label={t("Plantilla {{name}}", { name: template.name })}
      sx={{ p: 2, display: "grid", gap: 1.25, alignContent: "start" }}>
      <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1, flexWrap: "wrap" }}>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography variant="body2" sx={{ fontWeight: 700 }}>{eventLabel(template.event)}</Typography>
          <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "ui-monospace, SFMono-Regular, Menlo, monospace", wordBreak: "break-all" }}>
            {template.name}
          </Typography>
        </Box>
        <StatusChip label={t("Lista para enviar a Meta")} tone="inProgress" />
      </Box>
      <Box sx={{ display: "flex", gap: 0.5, flexWrap: "wrap" }}>
        <Chip size="small" variant="outlined" label={t("Utilidad")} />
        <Chip size="small" variant="outlined" label={t("Español")} />
        {inUse && <Chip size="small" color="primary" label={t("Asignada al aviso")} />}
      </Box>
      <WhatsAppBubble template={template} />
      <Typography variant="caption" color="text.secondary" component="p">
        {highlightVariables(template.body)}
      </Typography>
    </Paper>
  );
}

/** La burbuja como la vería el cliente en su teléfono, con los valores de ejemplo. */
function WhatsAppBubble({ template }: { template: WhatsAppPackTemplate }) {
  const theme = useTheme();
  const dark = theme.palette.mode === "dark";
  return (
    <Box aria-label={t("Vista previa del mensaje")} role="figure" sx={{
      p: 1.5, borderRadius: 2,
      bgcolor: dark ? alpha(theme.palette.primary.main, 0.08) : alpha(theme.palette.primary.main, 0.05),
    }}>
      <Box sx={{
        maxWidth: 340, bgcolor: "background.paper", borderRadius: "4px 12px 12px 12px",
        boxShadow: dark ? "none" : "0 1px 2px rgba(0,0,0,.12)", border: dark ? 1 : 0, borderColor: "divider",
        overflow: "hidden",
      }}>
        <Box sx={{ px: 1.5, pt: 1.25, pb: 1 }}>
          <Typography variant="body2" sx={{ whiteSpace: "pre-wrap" }}>{sampleBody(template)}</Typography>
          {template.footer && (
            <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 0.75 }}>{template.footer}</Typography>
          )}
        </Box>
        {template.button && (
          <Box sx={{
            borderTop: 1, borderColor: "divider", py: 0.9, display: "flex", alignItems: "center", justifyContent: "center",
            gap: 0.75, color: "primary.main", fontWeight: 700, fontSize: 13.5,
          }}>
            <LinkRounded fontSize="small" />
            {template.button}
          </Box>
        )}
      </Box>
    </Box>
  );
}

/** El cuerpo con `{{n}}` resaltado, para que se vea qué pone TMS en cada mensaje. */
function highlightVariables(body: string): ReactNode[] {
  return body.split(/(\{\{\d+\}\})/g).filter((part) => part !== "").map((part, index) => (
    /^\{\{\d+\}\}$/.test(part)
      ? <Box component="mark" key={index} sx={{ bgcolor: "action.selected", color: "text.primary", borderRadius: 0.5, px: 0.4, fontWeight: 700 }}>{part}</Box>
      : <span key={index}>{part}</span>
  ));
}

function SectionLabel({ children }: { children: ReactNode }) {
  return (
    <Typography component="h3" sx={{ fontSize: 11, fontWeight: 800, letterSpacing: ".1em", textTransform: "uppercase", color: "text.secondary", mb: 1 }}>
      {children}
    </Typography>
  );
}
