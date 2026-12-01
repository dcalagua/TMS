import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'

/**
 * Conectores de pedidos (ADR-038, V87/V92): Shopify, WooCommerce, Jumpseller y Tiendanube empujan
 * webhooks firmados; Odoo y SAP Business One se leen desde TMS. Todo pasa por el backend - la pantalla
 * nunca llama a la tienda ni al ERP - y los secretos (clave de firma, clave API, contraseña de SAP B1,
 * token de Tiendanube) sólo viajan en la petición que los guarda: de vuelta llega una pista de cuatro
 * caracteres.
 */

const BASE = '/order-connectors'

export type OrderConnectorType = 'SHOPIFY' | 'WOOCOMMERCE' | 'JUMPSELLER' | 'TIENDANUBE' | 'ODOO' | 'SAP_B1'
export const ORDER_CONNECTOR_TYPES: readonly OrderConnectorType[] = [
  'SHOPIFY', 'WOOCOMMERCE', 'JUMPSELLER', 'TIENDANUBE', 'ODOO', 'SAP_B1',
]

/** Los que TMS lee (sin webhook): tienen «Sincronizar ahora». */
export function isPulled(type: OrderConnectorType): boolean {
  return type === 'ODOO' || type === 'SAP_B1'
}

export type SapB1Document = 'ORDERS' | 'DELIVERY_NOTES'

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
  /** Tiendanube: el número de la tienda; sus webhooks deben nombrarla. */
  storeId: string | null
  /** Tiendanube: hay un token de acceso guardado (nunca vuelve). */
  apiTokenConfigured: boolean
  apiTokenHint: string | null
  sapb1BaseUrl: string | null
  sapb1CompanyDb: string | null
  sapb1Username: string | null
  sapb1Document: SapB1Document | null
  sapb1WriteBack: boolean
  /** Campo de usuario U_... para el enlace; null = Comentarios. */
  sapb1WriteBackField: string | null
  /** Huella SHA-256 del certificado fijado; null = almacén de confianza del servidor. */
  sapb1TlsSha256: string | null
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
  storeId?: string | null
  /** Tiendanube, sólo de escritura como `secret`. */
  apiToken?: string | null
  sapb1BaseUrl?: string | null
  sapb1CompanyDb?: string | null
  sapb1Username?: string | null
  sapb1Document?: SapB1Document | null
  sapb1WriteBack?: boolean
  sapb1WriteBackField?: string | null
  sapb1TlsSha256?: string | null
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
