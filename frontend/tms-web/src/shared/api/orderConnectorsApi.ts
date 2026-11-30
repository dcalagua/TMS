import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'

/**
 * Conectores de pedidos (ADR-038, V88): Shopify y WooCommerce empujan webhooks firmados, Odoo se lee
 * desde TMS. Todo pasa por el backend - la pantalla nunca llama a la tienda ni a Odoo - y el secreto
 * (clave de la app, del webhook o la clave API de Odoo) sólo viaja en la petición que lo guarda:
 * de vuelta llega una pista de cuatro caracteres.
 */

const BASE = '/order-connectors'

export type OrderConnectorType = 'SHOPIFY' | 'WOOCOMMERCE' | 'ODOO'
export const ORDER_CONNECTOR_TYPES: readonly OrderConnectorType[] = ['SHOPIFY', 'WOOCOMMERCE', 'ODOO']

export type ConnectorEventStatus = 'RECEIVED' | 'CREATED' | 'UPDATED' | 'UNCHANGED' | 'HELD' | 'SKIPPED' | 'FAILED'
export const CONNECTOR_EVENT_STATUSES: readonly ConnectorEventStatus[] = [
  'CREATED', 'UPDATED', 'UNCHANGED', 'HELD', 'SKIPPED', 'FAILED', 'RECEIVED',
]

/** Espejo de `OrderConnectorView`. */
export interface OrderConnectorView {
  id: string
  type: OrderConnectorType
  name: string
  /** El `externalSource` de cada pedido que escribe, p. ej. `SHOPIFY-1A2B3C4D`. */
  externalSource: string
  enabled: boolean
  integrationClientId: string
  originId: string
  originCode: string | null
  defaultPriority: string
  serviceDateOffsetDays: number
  markReadyForPlanning: boolean
  defaultCountry: string | null
  geocodeDestinations: boolean
  /** Estados de la plataforma separados por comas. */
  acceptStatuses: string
  cancelStatuses: string
  odooBaseUrl: string | null
  odooDatabase: string | null
  odooUsername: string | null
  odooWriteBack: boolean
  keyConfigured: boolean
  secretHint: string | null
  /** Null para Odoo, que no recibe webhooks. */
  webhookPath: string | null
  /** Sólo si el despliegue configuró su URL pública; si no, la arma la pantalla. */
  webhookUrl: string | null
  pollCursor: string | null
  lastPolledAt: string | null
  lastPollError: string | null
  lastEventAt: string | null
  createdAt: string
  updatedAt: string
  version: number
}

export interface OrderConnectorRequest {
  type?: OrderConnectorType
  name: string
  originId: string
  defaultPriority?: string
  serviceDateOffsetDays?: number
  markReadyForPlanning?: boolean
  defaultCountry?: string | null
  geocodeDestinations?: boolean
  acceptStatuses?: string
  cancelStatuses?: string
  odooBaseUrl?: string | null
  odooDatabase?: string | null
  odooUsername?: string | null
  odooWriteBack?: boolean
  /** Sólo de escritura: vacío en una edición conserva el guardado. */
  secret?: string | null
  enabled?: boolean
  version?: number | null
}

export interface OrderConnectorEventView {
  id: string
  connectorId: string
  topic: string
  externalId: string
  externalNumber: string | null
  status: ConnectorEventStatus
  detail: string | null
  orderId: string | null
  orderNumber: string | null
  attempts: number
  sourceUpdatedAt: string | null
  receivedAt: string
  processedAt: string | null
  writtenBackAt: string | null
  /** FALLIDO y con su contenido guardado. */
  retryable: boolean
}

export interface ConnectionTestView {
  ok: boolean
  message: string
  pendingDeliveries: number | null
}

export interface PollResult {
  read: number
  created: number
  updated: number
  held: number
  skipped: number
  failed: number
  duplicates: number
  writtenBack: number
  cursor: string | null
  error: string | null
}

export interface OrderSourceView {
  connectorId: string
  connectorName: string
  connectorType: OrderConnectorType
  externalId: string
  externalNumber: string | null
  lastStatus: ConnectorEventStatus
  lastReceivedAt: string
}

export function fetchOrderConnectors(companyId: string, signal?: AbortSignal): Promise<OrderConnectorView[]> {
  return apiRequest<OrderConnectorView[]>(BASE, { companyId, signal })
}

export function createOrderConnector(companyId: string, request: OrderConnectorRequest): Promise<OrderConnectorView> {
  return apiRequest<OrderConnectorView>(BASE, { method: 'POST', companyId, body: request })
}

export function updateOrderConnector(
  companyId: string,
  id: string,
  request: OrderConnectorRequest,
): Promise<OrderConnectorView> {
  return apiRequest<OrderConnectorView>(`${BASE}/${id}`, { method: 'PUT', companyId, body: request })
}

export function setOrderConnectorEnabled(
  companyId: string,
  connector: OrderConnectorView,
  enabled: boolean,
): Promise<OrderConnectorView> {
  return apiRequest<OrderConnectorView>(`${BASE}/${connector.id}/${enabled ? 'enable' : 'disable'}`, {
    method: 'POST',
    companyId,
    query: { version: connector.version },
  })
}

export function testOrderConnector(companyId: string, id: string): Promise<ConnectionTestView> {
  return apiRequest<ConnectionTestView>(`${BASE}/${id}/test`, { method: 'POST', companyId })
}

export function syncOrderConnector(companyId: string, id: string): Promise<PollResult> {
  return apiRequest<PollResult>(`${BASE}/${id}/sync`, { method: 'POST', companyId })
}

export function fetchOrderConnectorEvents(
  companyId: string,
  id: string,
  params: { page?: number; size?: number; status?: ConnectorEventStatus | '' },
  signal?: AbortSignal,
): Promise<PageResponse<OrderConnectorEventView>> {
  return apiRequest<PageResponse<OrderConnectorEventView>>(`${BASE}/${id}/events`, {
    companyId,
    signal,
    query: { page: params.page, size: params.size, status: params.status || undefined },
  })
}

export function retryOrderConnectorEvent(
  companyId: string,
  connectorId: string,
  eventId: string,
): Promise<OrderConnectorEventView> {
  return apiRequest<OrderConnectorEventView>(`${BASE}/${connectorId}/events/${eventId}/retry`, {
    method: 'POST',
    companyId,
  })
}

export function fetchOrderSource(companyId: string, orderId: string, signal?: AbortSignal): Promise<OrderSourceView[]> {
  return apiRequest<OrderSourceView[]>(`${BASE}/order-sources/${orderId}`, { companyId, signal })
}
