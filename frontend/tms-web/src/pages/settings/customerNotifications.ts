import { CUSTOMER_NOTIFICATION_CHANNELS } from "../../shared/api/customerNotificationsApi";
import type {
  CustomerEmailProvider, CustomerNotificationChannel, CustomerNotificationEvent, CustomerNotificationProvider,
  CustomerNotificationRecipientRule, CustomerNotificationSkipReason, CustomerNotificationStatus,
  TemplatePlaceholder,
} from "../../shared/api/customerNotificationsApi";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";

/**
 * Lo que no es pantalla de «Avisos al cliente» (ADR-032): el vocabulario de las plantillas y los
 * nombres de cada enum. Funciones puras, para que la vista previa del editor y el backend digan lo
 * mismo sin montar un componente para comprobarlo.
 */

/** Cuántos caracteres admite el texto de un aviso. Lo mismo que valida el backend. */
export const TEMPLATE_MAX_LENGTH = 1000;

/** `{{ clave }}` con espacios opcionales. Las claves son letras, dígitos y guion bajo. */
const PLACEHOLDER = /\{\{\s*([A-Za-z0-9_]+)\s*\}\}/g;

/** Las claves que usa un texto, en orden de aparición y sin repetir. */
export function placeholdersIn(template: string): string[] {
  const seen = new Set<string>();
  for (const match of template.matchAll(PLACEHOLDER)) seen.add(match[1]);
  return [...seen];
}

/** Las claves que el texto usa y el backend no conoce: el guardado las rechazaría. */
export function unknownPlaceholders(template: string, known: readonly TemplatePlaceholder[]): string[] {
  const keys = new Set(known.map((placeholder) => placeholder.key));
  return placeholdersIn(template).filter((key) => !keys.has(key));
}

/**
 * El texto con los valores de ejemplo, como lo leería el cliente. Una clave desconocida se deja tal
 * cual: así la vista previa enseña exactamente qué está mal en lugar de esconderlo.
 */
export function renderTemplate(template: string, placeholders: readonly TemplatePlaceholder[]): string {
  const values = new Map(placeholders.map((placeholder) => [placeholder.key, placeholder.sample]));
  return template.replace(PLACEHOLDER, (whole, key: string) => values.get(key) ?? whole);
}

/** Inserta `{{key}}` en la posición del cursor (o sustituye la selección). Devuelve el texto y dónde queda el cursor. */
export function insertPlaceholder(
  text: string, key: string, selectionStart: number | null | undefined, selectionEnd: number | null | undefined,
): { text: string; caret: number } {
  const token = `{{${key}}}`;
  const start = clamp(selectionStart ?? text.length, 0, text.length);
  const end = clamp(selectionEnd ?? start, start, text.length);
  return { text: text.slice(0, start) + token + text.slice(end), caret: start + token.length };
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(Math.max(value, min), max);
}

// ── Nombres ─────────────────────────────────────────────────────────────────────────────────────

const EVENT_LABEL: Record<CustomerNotificationEvent, string> = {
  TRIP_DISPATCHED: "Tu pedido salió",
  ETA_UPDATED: "Nueva hora estimada",
  DRIVER_NEARBY: "El conductor está cerca",
  DRIVER_ARRIVED: "El conductor llegó",
  DELIVERED: "Pedido entregado",
  PARTIALLY_DELIVERED: "Entrega parcial",
  DELIVERY_FAILED: "Entrega no realizada",
};

const EVENT_TRIGGER: Record<CustomerNotificationEvent, string> = {
  TRIP_DISPATCHED: "Cuando el viaje se despacha. Lleva la hora estimada y el enlace de seguimiento.",
  ETA_UPDATED: "Cuando se recalcula la hora estimada y se mueve más que el umbral.",
  DRIVER_NEARBY: "Cuando el conductor termina la parada anterior: el cliente es la siguiente entrega.",
  DRIVER_ARRIVED: "Cuando el conductor marca «Llegué» en el destino.",
  DELIVERED: "Cuando se registra la entrega completa. Invita a la encuesta.",
  PARTIALLY_DELIVERED: "Cuando se registra una entrega parcial. Invita a la encuesta.",
  DELIVERY_FAILED: "Cuando la entrega se rechaza o no se pudo hacer.",
};

const CHANNEL_LABEL: Record<CustomerNotificationChannel, string> = { WHATSAPP: "WhatsApp", SMS: "SMS", EMAIL: "Correo" };

const RULE_LABEL: Record<CustomerNotificationRecipientRule, string> = {
  ORDER_THEN_DESTINATION: "Contacto del pedido; si falta, el del destino",
  DESTINATION_CONTACT: "Contacto del destino",
  ORDER_CONTACT: "Contacto del pedido",
};

const STATUS_LABEL: Record<CustomerNotificationStatus, string> = {
  QUEUED: "En cola",
  SENT: "Enviado",
  FAILED: "Fallido",
  SKIPPED: "Omitido",
};

const STATUS_TONE: Record<CustomerNotificationStatus, StatusTone> = {
  QUEUED: "inProgress",
  SENT: "done",
  FAILED: "overdue",
  SKIPPED: "neutral",
};

const SKIP_LABEL: Record<CustomerNotificationSkipReason, string> = {
  NO_RECIPIENT: "Sin teléfono ni correo de destinatario",
  INVALID_PHONE: "Teléfono no válido",
  INVALID_EMAIL: "Correo no válido",
  OPTED_OUT: "El cliente no quiere avisos",
  CHANNEL_NOT_SUPPORTED: "El proveedor no admite este canal",
  POLICY_DISABLED: "El aviso se apagó antes de enviarse",
};

const PROVIDER_LABEL: Record<CustomerNotificationProvider, string> = {
  LOG: "Modo demostración: los mensajes se registran sin enviarse",
  WHATSAPP_CLOUD: "WhatsApp Business (Meta)",
  TWILIO: "Twilio (SMS y WhatsApp)",
};

const EMAIL_PROVIDER_LABEL: Record<CustomerEmailProvider, string> = {
  LOG: "Correo en modo demostración: se registra sin enviarse",
  MAILHUB: "Correo por EBIM MailHub",
};

const PLACEHOLDER_LABEL: Record<string, string> = {
  cliente: "Nombre de quien recibe",
  pedido: "Número de pedido",
  referencia: "Referencia del cliente",
  empresa: "Tu empresa",
  destino: "Destino",
  eta: "Hora estimada",
  transportista: "Transportista",
  placa: "Placa (parcial)",
  enlace: "Enlace de seguimiento",
};

/** Busca en una tabla de nombres y cae al valor crudo: un valor nuevo del backend se lee igual. */
function lookup<K extends string>(table: Record<K, string>, value: K | null | undefined): string {
  if (!value) return "-";
  const label = table[value];
  return label === undefined ? value : t(label);
}

export const eventLabel = (value: CustomerNotificationEvent | null | undefined) => lookup(EVENT_LABEL, value);
export const eventTrigger = (value: CustomerNotificationEvent) => lookup(EVENT_TRIGGER, value);
export const channelLabel = (value: CustomerNotificationChannel | null | undefined) => lookup(CHANNEL_LABEL, value);
export const recipientRuleLabel = (value: CustomerNotificationRecipientRule | null | undefined) => lookup(RULE_LABEL, value);
export const statusLabel = (value: CustomerNotificationStatus | null | undefined) => lookup(STATUS_LABEL, value);
export const statusTone = (value: CustomerNotificationStatus): StatusTone => STATUS_TONE[value] ?? "neutral";
export const skipReasonLabel = (value: CustomerNotificationSkipReason | null | undefined) => lookup(SKIP_LABEL, value);
export const providerLabel = (value: CustomerNotificationProvider) => lookup(PROVIDER_LABEL, value);
export const emailProviderLabel = (value: CustomerEmailProvider) => lookup(EMAIL_PROVIDER_LABEL, value);

/** Los canales de un aviso; un backend anterior a V86 solo manda `channel`. */
export function policyChannels(policy: { channel: CustomerNotificationChannel; channels?: CustomerNotificationChannel[] | null }):
  CustomerNotificationChannel[] {
  return policy.channels && policy.channels.length > 0 ? policy.channels : [policy.channel];
}

/**
 * Los canales elegidos tras pulsar uno: se añade o se quita, sin dejar la lista vacía, y en el orden
 * del catálogo (WhatsApp, SMS, correo) para que el primero - el que el backend V80 lee - sea estable.
 */
export function toggleChannel(
  current: readonly CustomerNotificationChannel[], channel: CustomerNotificationChannel,
): CustomerNotificationChannel[] {
  const next = current.includes(channel) ? current.filter((value) => value !== channel) : [...current, channel];
  if (next.length === 0) return [...current];
  return CUSTOMER_NOTIFICATION_CHANNELS.filter((value) => next.includes(value));
}
export const placeholderLabel = (key: string) => (PLACEHOLDER_LABEL[key] ? t(PLACEHOLDER_LABEL[key]) : key);

/** «+42» / «−10» / «0»: el signo es parte de la cifra de un puntaje tipo NPS. */
export function formatScore(score: number | null): string {
  if (score === null) return "—";
  const rounded = Math.round(score);
  return rounded > 0 ? `+${rounded}` : rounded < 0 ? `−${Math.abs(rounded)}` : "0";
}
