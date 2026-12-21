import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/**
 * The Integration Hub's two halves.
 *
 * Inbound: the machine credentials partners authenticate with, and the inbox of what they sent.
 * Outbound: the endpoints this company's events are pushed to, and the log of what was delivered.
 *
 * They are one screen because they are one question - "what is connected to us, and is it working" -
 * and two backend resources, with two permissions, because they fail in opposite directions: a
 * credential is a way in, a subscription is a way out.
 */

// ---------------------------------------------------------------------------
// Inbound: integration credentials
// ---------------------------------------------------------------------------

/**
 * The backend's `IntegrationClientView` record (migrations V18, V31), generated from its contract. `clientId` is
 * the public half of the credential: not a secret, safe to show and to copy. `scopes` are `IntegrationScope`
 * codes; `carrierId` is set only on a credential holding `integration.tender:respond`. `lastUsedAt` is best
 * effort, written outside the request transaction. `rotationGraceEndsAt` is non-null while a superseded secret is
 * still accepted after a rotation.
 */
export type IntegrationClientView = Schemas['IntegrationClientView']

/**
 * The backend's `IntegrationClientSecretView` record: the only response that carries a secret. `bearerToken` is
 * ready to paste: `clientId.secret`, which is what the partner configures.
 */
export type IntegrationClientSecretView = Schemas['IntegrationClientSecretView']

/**
 * The backend's `IntegrationScopeView` record: one entry of `GET /integration-clients/scopes`, the
 * catalogue the credentials form is drawn from. Served by the backend so a scope added by a
 * migration reaches the form without a frontend release (D4: the hand-written list offered 5 of 12).
 * `group` is `ERP` | `WAREHOUSE` | `CARRIER` | `FINANCE` and stays a string on purpose: an unknown group is shown
 * under its own name. `requiresCarrier`: a credential holding it must name a carrier.
 */
export type IntegrationScopeView = Schemas['IntegrationScopeView']

export function fetchIntegrationScopes(companyId: string, signal?: AbortSignal): Promise<IntegrationScopeView[]> {
  return apiRequest<IntegrationScopeView[]>('/integration-clients/scopes', { companyId, signal })
}

export interface IntegrationClientRequest {
  name: string
  description?: string | null
  scopes: string[]
  carrierId?: string | null
}

/** The backend's `IntegrationRequestView` record, generated from its contract: one row of the inbound inbox. */
export type IntegrationRequestView = Schemas['IntegrationRequestView']

/**
 * A type alias and not an `interface`, deliberately. `apiRequest` takes its query as a
 * `Record<string, …>`, and TypeScript gives an object type alias an implicit index signature but
 * never gives one to an interface - so declaring this as an interface makes every call that
 * passes it as a query a compile error, which is what it was doing.
 */
export type PageParams = {
  page?: number
  size?: number
  sort?: string
}

export function fetchIntegrationClients(
  companyId: string,
  params: PageParams = {},
  signal?: AbortSignal,
): Promise<PageResponse<IntegrationClientView>> {
  return apiRequest<PageResponse<IntegrationClientView>>('/integration-clients', {
    companyId,
    signal,
    query: params,
  })
}

export function createIntegrationClient(
  companyId: string,
  request: IntegrationClientRequest,
): Promise<IntegrationClientSecretView> {
  return apiRequest<IntegrationClientSecretView>('/integration-clients', {
    method: 'POST',
    companyId,
    body: request,
  })
}

export function updateIntegrationClient(
  companyId: string,
  id: string,
  request: IntegrationClientRequest,
): Promise<IntegrationClientView> {
  return apiRequest<IntegrationClientView>(`/integration-clients/${id}`, {
    method: 'PUT',
    companyId,
    body: request,
  })
}

/**
 * `graceHours` of 0 revokes the superseded secret at once, which is the right choice when it may
 * have leaked. Omitting it uses the deployment's configured window.
 */
export function rotateIntegrationClient(
  companyId: string,
  id: string,
  graceHours?: number,
): Promise<IntegrationClientSecretView> {
  return apiRequest<IntegrationClientSecretView>(`/integration-clients/${id}/rotate`, {
    method: 'POST',
    companyId,
    query: graceHours === undefined ? undefined : { graceHours },
  })
}

export function revokeIntegrationClient(companyId: string, id: string): Promise<IntegrationClientView> {
  return apiRequest<IntegrationClientView>(`/integration-clients/${id}/revoke`, { method: 'POST', companyId })
}

export function fetchIntegrationRequests(
  companyId: string,
  params: PageParams & { clientId?: string } = {},
  signal?: AbortSignal,
): Promise<PageResponse<IntegrationRequestView>> {
  return apiRequest<PageResponse<IntegrationRequestView>>('/integration-clients/requests', {
    companyId,
    signal,
    query: params,
  })
}

// ---------------------------------------------------------------------------
// Outbound: webhook subscriptions
// ---------------------------------------------------------------------------

/**
 * The backend's `WebhookSubscriptionView` record (migration V35), generated from its contract. `eventTypes` are
 * `WebhookEventType` names, the same vocabulary as the polling change feed. `suspendedReason` is non-null only
 * when TMS itself switched the endpoint off after repeated failures. `secretHint`: the last four characters of the
 * signing secret - enough to recognise, not enough to sign. `consecutiveFailures` is the current streak, zero the
 * moment anything is delivered.
 */
export type WebhookSubscriptionView = Schemas['WebhookSubscriptionView']

/** The backend's `WebhookSubscriptionSecretView` record. Shown once and never recoverable. */
export type WebhookSubscriptionSecretView = Schemas['WebhookSubscriptionSecretView']

export interface WebhookSubscriptionRequest {
  name: string
  description?: string | null
  targetUrl: string
  eventTypes: string[]
}

export type WebhookDeliveryStatus = Schemas['WebhookDeliveryView']['status']

/**
 * The backend's `WebhookDeliveryView` record, generated from its contract. `eventId` is the value the receiver
 * deduplicates on, stable across every attempt and redelivery. `nextAttemptAt` is meaningful only while the status
 * is PENDING.
 */
export type WebhookDeliveryView = Schemas['WebhookDeliveryView']

/** `statusCode` is null when the call never produced a response: a timeout, a refused connection, bad DNS. */
export type WebhookDeliveryAttemptView = Schemas['WebhookDeliveryDetailViewAttempt']

/**
 * The backend's `WebhookDeliveryDetailView` record: the screen a dispute is settled from. `payload` is the body as
 * every attempt sent it, byte for byte.
 */
export type WebhookDeliveryDetailView = Schemas['WebhookDeliveryDetailView']

export function fetchWebhookEventTypes(companyId: string, signal?: AbortSignal): Promise<string[]> {
  return apiRequest<string[]>('/webhooks/event-types', { companyId, signal })
}

export function fetchWebhookSubscriptions(
  companyId: string,
  params: PageParams = {},
  signal?: AbortSignal,
): Promise<PageResponse<WebhookSubscriptionView>> {
  return apiRequest<PageResponse<WebhookSubscriptionView>>('/webhooks', { companyId, signal, query: params })
}

export function createWebhookSubscription(
  companyId: string,
  request: WebhookSubscriptionRequest,
): Promise<WebhookSubscriptionSecretView> {
  return apiRequest<WebhookSubscriptionSecretView>('/webhooks', { method: 'POST', companyId, body: request })
}

export function updateWebhookSubscription(
  companyId: string,
  id: string,
  request: WebhookSubscriptionRequest,
): Promise<WebhookSubscriptionView> {
  return apiRequest<WebhookSubscriptionView>(`/webhooks/${id}`, { method: 'PUT', companyId, body: request })
}

export function rotateWebhookSecret(companyId: string, id: string): Promise<WebhookSubscriptionSecretView> {
  return apiRequest<WebhookSubscriptionSecretView>(`/webhooks/${id}/rotate-secret`, {
    method: 'POST',
    companyId,
  })
}

export function setWebhookSubscriptionActive(
  companyId: string,
  id: string,
  active: boolean,
): Promise<WebhookSubscriptionView> {
  return apiRequest<WebhookSubscriptionView>(`/webhooks/${id}/${active ? 'activate' : 'deactivate'}`, {
    method: 'POST',
    companyId,
  })
}

/**
 * El `IntegrationHealthView` del backend (JOB 13), generado desde su contrato: si las integraciones funcionan
 * **ahora mismo**. Todo esto ya se podía averiguar paginando dos listas, que es justo el problema: quien abre la
 * pantalla después de una mala noche debería obtener una respuesta, no una búsqueda.
 *
 * - `oldestPendingAt`: cuándo se creó la más vieja que sigue esperando. **La edad es la señal**: mil entregas
 *   pendientes que se están enviando es sano; tres que esperan desde el martes no lo es.
 * - `deliveriesFailed`: agotaron sus reintentos; no se enviarán salvo que alguien las reintente.
 * - `inactiveSubscriptionsWithBacklog`: suscripciones apagadas que **siguen acumulando** entregas detrás. El modo
 *   de fallo que parece silencio: desactivar no descarta nada ni produce ningún error.
 * - `requestsRejected`: rechazadas por su contenido, el problema es del socio. `requestsFailed`: TMS no pudo
 *   procesarlas, **el problema es nuestro**. Las dos cubren desde `requestsSince`.
 */
export type IntegrationHealthView = Schemas['IntegrationHealthView']

export function fetchIntegrationHealth(
  companyId: string, signal?: AbortSignal,
): Promise<IntegrationHealthView> {
  return apiRequest<IntegrationHealthView>('/webhooks/health', { companyId, signal })
}

export function fetchWebhookDeliveries(
  companyId: string,
  params: PageParams & { subscriptionId?: string; status?: WebhookDeliveryStatus } = {},
  signal?: AbortSignal,
): Promise<PageResponse<WebhookDeliveryView>> {
  return apiRequest<PageResponse<WebhookDeliveryView>>('/webhooks/deliveries', {
    companyId,
    signal,
    query: params,
  })
}

export function fetchWebhookDelivery(
  companyId: string,
  id: string,
  signal?: AbortSignal,
): Promise<WebhookDeliveryDetailView> {
  return apiRequest<WebhookDeliveryDetailView>(`/webhooks/deliveries/${id}`, { companyId, signal })
}

export function retryWebhookDelivery(companyId: string, id: string): Promise<WebhookDeliveryView> {
  return apiRequest<WebhookDeliveryView>(`/webhooks/deliveries/${id}/retry`, { method: 'POST', companyId })
}
