import { apiRequest } from "./httpClient";
import type { PageResponse } from "./pageResponse";
import type { Schemas } from "./schemas";

/**
 * Avisos al cliente (ADR-032, V80): las políticas por evento, el historial de lo que se envió y el
 * contacto de cada pedido. Más la encuesta de entrega que el cliente responde desde el enlace de
 * seguimiento (ADR-029, addendum), cuyo resumen vive en Reportes.
 *
 * Todo pasa por el backend: la oficina nunca habla con WhatsApp ni con Twilio. El proveedor lo elige
 * el despliegue; en modo `LOG` el mensaje se registra como enviado sin salir del sistema.
 */

const BASE = "/customer-notifications";

/** El enum `CustomerNoticeType` del backend. */
export type CustomerNotificationEvent = Schemas["CustomerNotificationViewsPolicyView"]["eventType"];

export const CUSTOMER_NOTIFICATION_EVENTS: readonly CustomerNotificationEvent[] = [
  "TRIP_DISPATCHED", "ETA_UPDATED", "DRIVER_NEARBY", "DRIVER_ARRIVED",
  "DELIVERED", "PARTIALLY_DELIVERED", "DELIVERY_FAILED",
];

/** `EMAIL` desde V86: sale por EBIM MailHub con la plantilla `tms-aviso-*` del evento (addendum de ADR-032). */
export type CustomerNotificationChannel = Schemas["CustomerNotificationViewsPolicyView"]["channel"];
export const CUSTOMER_NOTIFICATION_CHANNELS: readonly CustomerNotificationChannel[] = ["WHATSAPP", "SMS", "EMAIL"];

export type CustomerNotificationRecipientRule = Schemas["CustomerNotificationViewsPolicyView"]["recipientRule"];
export const CUSTOMER_NOTIFICATION_RECIPIENT_RULES: readonly CustomerNotificationRecipientRule[] = [
  "ORDER_THEN_DESTINATION", "DESTINATION_CONTACT", "ORDER_CONTACT",
];


export type CustomerNotificationStatus = Schemas["CustomerNotificationViewsNotificationView"]["status"];
export const CUSTOMER_NOTIFICATION_STATUSES: readonly CustomerNotificationStatus[] = ["QUEUED", "SENT", "FAILED", "SKIPPED"];

export type CustomerNotificationSkipReason =
  NonNullable<Schemas["CustomerNotificationViewsNotificationView"]["skipReason"]>;

export type TemplatePlaceholder = Schemas["CustomerNotificationViewsPlaceholder"];

/**
 * El `CustomerNotificationViews.PolicyView` del backend, generado desde su contrato.
 *
 * - `configured` false: la empresa aún no lo guardó y lo que se ve son los valores sugeridos.
 * - `templateKey`: la plantilla aprobada en WhatsApp Business, si el proveedor la exige; `suggestedTemplateKey`, la
 *   del paquete de WhatsApp para este evento (docs/integrations/whatsapp-templates); `emailTemplateKey`, la de
 *   MailHub que usa el canal de correo.
 * - `etaThresholdMinutes`: solo `ETA_UPDATED`, cuántos minutos tiene que moverse la hora para volver a avisar.
 * - `channels` (V86): todos los canales del aviso; `channel` es el primero.
 */
export type CustomerNotificationPolicy = Schemas["CustomerNotificationViewsPolicyView"];

/**
 * El `CustomerNotificationViews.SettingsView` del backend. `provider` (`LOG`, `WHATSAPP_CLOUD`, `TWILIO`) y
 * `emailProvider` (`LOG`, `MAILHUB`) son el nombre del adaptador que eligió el despliegue: texto, no un enum.
 */
export type CustomerNotificationSettings = Schemas["CustomerNotificationViewsSettingsView"];

export interface CustomerNotificationPolicyRequest {
  enabled: boolean;
  /** El primero de `channels`, para un backend que aún lea un solo canal. */
  channel: CustomerNotificationChannel;
  channels: CustomerNotificationChannel[];
  recipientRule: CustomerNotificationRecipientRule;
  templateBody: string;
  templateKey: string | null;
  includeTrackingLink: boolean;
  etaThresholdMinutes: number | null;
  version: number | null;
}

/**
 * El `CustomerNotificationViews.NotificationView` del backend. `body` es el texto tal como salió, con el enlace de
 * seguimiento sustituido por «[enlace de seguimiento]»; `null` mientras el aviso espera en la cola o si se omitió.
 */
export type CustomerNotificationView = Schemas["CustomerNotificationViewsNotificationView"];

export interface CustomerNotificationQuery {
  status?: CustomerNotificationStatus | "";
  eventType?: CustomerNotificationEvent | "";
  orderId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export type CustomerNotificationSummary = Schemas["CustomerNotificationViewsSummaryView"];

/** El contacto de avisos de un pedido y, como respaldo, el del destino. `contactEmail` es de V86. */
export type OrderNotificationContact = Schemas["CustomerNotificationViewsContactView"];

export function fetchCustomerNotificationSettings(
  companyId: string, signal?: AbortSignal,
): Promise<CustomerNotificationSettings> {
  return apiRequest<CustomerNotificationSettings>(`${BASE}/settings`, { companyId, signal });
}

export function saveCustomerNotificationPolicy(
  companyId: string, eventType: CustomerNotificationEvent, request: CustomerNotificationPolicyRequest,
): Promise<CustomerNotificationPolicy> {
  return apiRequest<CustomerNotificationPolicy>(`${BASE}/policies/${encodeURIComponent(eventType)}`, {
    method: "PUT", companyId, body: request,
  });
}

export function fetchCustomerNotifications(
  companyId: string, query: CustomerNotificationQuery, signal?: AbortSignal,
): Promise<PageResponse<CustomerNotificationView>> {
  return apiRequest<PageResponse<CustomerNotificationView>>(BASE, {
    companyId,
    signal,
    query: {
      status: query.status || undefined,
      eventType: query.eventType || undefined,
      orderId: query.orderId || undefined,
      from: query.from || undefined,
      to: query.to || undefined,
      page: query.page,
      size: query.size,
    },
  });
}

export function fetchCustomerNotificationSummary(
  companyId: string, days = 7, signal?: AbortSignal,
): Promise<CustomerNotificationSummary> {
  return apiRequest<CustomerNotificationSummary>(`${BASE}/summary`, { companyId, signal, query: { days } });
}

export function retryCustomerNotification(companyId: string, id: string): Promise<CustomerNotificationView> {
  return apiRequest<CustomerNotificationView>(`${BASE}/${encodeURIComponent(id)}/retry`, { method: "POST", companyId });
}

export function fetchOrderNotificationContact(
  companyId: string, orderId: string, signal?: AbortSignal,
): Promise<OrderNotificationContact> {
  return apiRequest<OrderNotificationContact>(`${BASE}/orders/${encodeURIComponent(orderId)}/contact`, {
    companyId, signal,
  });
}

export function saveOrderNotificationContact(
  companyId: string, orderId: string,
  body: { phone: string | null; contactEmail: string | null; optedOut: boolean; version: number | null },
): Promise<OrderNotificationContact> {
  return apiRequest<OrderNotificationContact>(`${BASE}/orders/${encodeURIComponent(orderId)}/contact`, {
    method: "PUT", companyId, body,
  });
}

// ── Encuesta de entrega: el resumen de la oficina ─────────────────────────────────────────────────

export type DeliverySurveyComment = Schemas["DeliverySurveySummaryViewRecent"];

/**
 * El `DeliverySurveySummaryView` del backend. `distribution` trae siempre las claves "1" a "5"; `score`, % de 5
 * estrellas menos % de 1 a 3, `null` sin respuestas.
 */
export type DeliverySurveySummary = Schemas["DeliverySurveySummaryView"];

export function fetchDeliverySurveySummary(
  companyId: string, range: { from: string; to: string }, signal?: AbortSignal,
): Promise<DeliverySurveySummary> {
  return apiRequest<DeliverySurveySummary>("/delivery-surveys/summary", {
    companyId, signal, query: { from: range.from, to: range.to },
  });
}
