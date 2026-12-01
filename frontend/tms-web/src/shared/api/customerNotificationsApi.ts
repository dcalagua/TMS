import { apiRequest } from "./httpClient";
import type { PageResponse } from "./pageResponse";

/**
 * Avisos al cliente (ADR-032, V80): las políticas por evento, el historial de lo que se envió y el
 * contacto de cada pedido. Más la encuesta de entrega que el cliente responde desde el enlace de
 * seguimiento (ADR-029, addendum), cuyo resumen vive en Reportes.
 *
 * Todo pasa por el backend: la oficina nunca habla con WhatsApp ni con Twilio. El proveedor lo elige
 * el despliegue; en modo `LOG` el mensaje se registra como enviado sin salir del sistema.
 */

const BASE = "/customer-notifications";

export type CustomerNotificationEvent =
  | "TRIP_DISPATCHED" | "ETA_UPDATED" | "DRIVER_NEARBY" | "DRIVER_ARRIVED"
  | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED";

export const CUSTOMER_NOTIFICATION_EVENTS: readonly CustomerNotificationEvent[] = [
  "TRIP_DISPATCHED", "ETA_UPDATED", "DRIVER_NEARBY", "DRIVER_ARRIVED",
  "DELIVERED", "PARTIALLY_DELIVERED", "DELIVERY_FAILED",
];

/** `EMAIL` desde V86: sale por EBIM MailHub con la plantilla `tms-aviso-*` del evento (addendum de ADR-032). */
export type CustomerNotificationChannel = "WHATSAPP" | "SMS" | "EMAIL";
export const CUSTOMER_NOTIFICATION_CHANNELS: readonly CustomerNotificationChannel[] = ["WHATSAPP", "SMS", "EMAIL"];

export type CustomerNotificationRecipientRule = "DESTINATION_CONTACT" | "ORDER_CONTACT" | "ORDER_THEN_DESTINATION";
export const CUSTOMER_NOTIFICATION_RECIPIENT_RULES: readonly CustomerNotificationRecipientRule[] = [
  "ORDER_THEN_DESTINATION", "DESTINATION_CONTACT", "ORDER_CONTACT",
];

export type CustomerNotificationProvider = "LOG" | "WHATSAPP_CLOUD" | "TWILIO";
export type CustomerEmailProvider = "LOG" | "MAILHUB";

export type CustomerNotificationStatus = "QUEUED" | "SENT" | "FAILED" | "SKIPPED";
export const CUSTOMER_NOTIFICATION_STATUSES: readonly CustomerNotificationStatus[] = ["QUEUED", "SENT", "FAILED", "SKIPPED"];

export type CustomerNotificationSkipReason =
  | "NO_RECIPIENT" | "INVALID_PHONE" | "INVALID_EMAIL" | "OPTED_OUT" | "CHANNEL_NOT_SUPPORTED" | "POLICY_DISABLED";

export interface TemplatePlaceholder {
  key: string;
  sample: string;
}

export interface CustomerNotificationPolicy {
  eventType: CustomerNotificationEvent;
  /** `false`: la empresa aún no lo guardó y lo que se ve son los valores sugeridos. */
  configured: boolean;
  enabled: boolean;
  channel: CustomerNotificationChannel;
  recipientRule: CustomerNotificationRecipientRule;
  templateBody: string;
  defaultTemplateBody: string;
  /** El nombre de la plantilla aprobada en WhatsApp Business, si el proveedor la exige. */
  templateKey: string | null;
  includeTrackingLink: boolean;
  /** Solo `ETA_UPDATED`: cuántos minutos tiene que moverse la hora estimada para volver a avisar. */
  etaThresholdMinutes: number | null;
  version: number | null;
  updatedAt: string | null;
  /** Todos los canales del aviso (V86); `channel` es el primero. */
  channels: CustomerNotificationChannel[];
  /** La plantilla del paquete de WhatsApp para este evento (docs/integrations/whatsapp-templates). */
  suggestedTemplateKey: string;
  /** La plantilla de MailHub que usa el canal de correo para este evento. */
  emailTemplateKey: string;
}

export interface CustomerNotificationSettings {
  provider: CustomerNotificationProvider;
  providerReady: boolean;
  dispatchEnabled: boolean;
  placeholders: TemplatePlaceholder[];
  policies: CustomerNotificationPolicy[];
  emailProvider: CustomerEmailProvider;
  emailProviderReady: boolean;
}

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

export interface CustomerNotificationView {
  id: string;
  orderId: string;
  orderNumber: string | null;
  tripId: string | null;
  shipmentNumber: string | null;
  stopId: string | null;
  eventType: CustomerNotificationEvent;
  channel: CustomerNotificationChannel;
  recipientMasked: string | null;
  status: CustomerNotificationStatus;
  skipReason: CustomerNotificationSkipReason | null;
  /** El texto tal como salió, con el enlace de seguimiento sustituido por «[enlace de seguimiento]». */
  body: string;
  provider: string | null;
  providerMessageId: string | null;
  attempts: number;
  lastError: string | null;
  occurredAt: string;
  createdAt: string;
  sentAt: string | null;
  nextAttemptAt: string | null;
  hasTrackingLink: boolean;
}

export interface CustomerNotificationQuery {
  status?: CustomerNotificationStatus | "";
  eventType?: CustomerNotificationEvent | "";
  orderId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface CustomerNotificationSummary {
  queued: number;
  sent: number;
  failed: number;
  skipped: number;
}

export interface OrderNotificationContact {
  orderId: string;
  phone: string | null;
  optedOut: boolean;
  version: number | null;
  destinationContactName: string | null;
  destinationContactPhone: string | null;
  /** El correo del destinatario para este pedido (V86). */
  contactEmail: string | null;
  destinationContactEmail: string | null;
}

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

export interface DeliverySurveyComment {
  orderId: string;
  orderNumber: string;
  rating: number;
  comment: string | null;
  createdAt: string;
}

export interface DeliverySurveySummary {
  count: number;
  averageRating: number | null;
  distribution: Record<"1" | "2" | "3" | "4" | "5", number>;
  promoters: number;
  passives: number;
  detractors: number;
  /** % de 5 estrellas menos % de 1 a 3; `null` sin respuestas. */
  score: number | null;
  recent: DeliverySurveyComment[];
}

export function fetchDeliverySurveySummary(
  companyId: string, range: { from: string; to: string }, signal?: AbortSignal,
): Promise<DeliverySurveySummary> {
  return apiRequest<DeliverySurveySummary>("/delivery-surveys/summary", {
    companyId, signal, query: { from: range.from, to: range.to },
  });
}
