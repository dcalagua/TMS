import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/**
 * Conectores de pedidos (ADR-038, V87/V92): Shopify, WooCommerce, Jumpseller y Tiendanube empujan
 * webhooks firmados; Odoo y SAP Business One se leen desde TMS. Todo pasa por el backend - la pantalla
 * nunca llama a la tienda ni al ERP - y los secretos (clave de firma, clave API, contraseña de SAP B1,
 * token de Tiendanube) sólo viajan en la petición que los guarda: de vuelta llega una pista de cuatro
 * caracteres.
 */

const BASE = '/order-connectors'

/** The backend's `OrderConnectorType` enum. */
export type OrderConnectorType = Schemas['OrderConnectorView']['type']
export const ORDER_CONNECTOR_TYPES: readonly OrderConnectorType[] = [
  'SHOPIFY', 'WOOCOMMERCE', 'JUMPSELLER', 'TIENDANUBE', 'ODOO', 'SAP_B1',
]

/** Los que TMS lee (sin webhook): tienen «Sincronizar ahora». */
export function isPulled(type: OrderConnectorType): boolean {
  return type === 'ODOO' || type === 'SAP_B1'
}

/** Qué documentos de SAP Business One se leen: el enum `SapB1Document` del backend. */
export type SapB1Document = NonNullable<Schemas['OrderConnectorView']['sapb1Document']>

/** The backend's `ConnectorEventStatus` enum. */
export type ConnectorEventStatus = Schemas['OrderConnectorEventView']['status']
export const CONNECTOR_EVENT_STATUSES: readonly ConnectorEventStatus[] = [
  'CREATED', 'UPDATED', 'UNCHANGED', 'HELD', 'SKIPPED', 'FAILED', 'RECEIVED',
]

/**
 * The backend's `OrderConnectorView` record, generated from its contract.
 *
 * - `externalSource`: el de cada pedido que escribe, p. ej. `SHOPIFY-1A2B3C4D`.
 * - `acceptStatuses` / `cancelStatuses`: estados de la plataforma separados por comas.
 * - `webhookPath`: null para Odoo y SAP B1, que no reciben webhooks. `webhookUrl`: sólo si el despliegue configuró
 *   su URL pública; si no, la arma la pantalla.
 * - Tiendanube: `storeId`, el número de la tienda, que sus webhooks deben nombrar; `apiTokenConfigured`, hay un
 *   token de acceso guardado (nunca vuelve).
 * - SAP B1: `sapb1WriteBackField`, campo de usuario U_... para el enlace (null = Comentarios); `sapb1TlsSha256`,
 *   huella SHA-256 del certificado fijado (null = almacén de confianza del servidor).
 */
export type OrderConnectorView = Schemas['OrderConnectorView']

/**
 * The backend's `OrderConnectorRequest` record, generated from its contract. `type` and `sapb1Document` reach it
 * as text, which it validates; here they are narrowed to the enums it publishes.
 *
 * - `secret`: Sólo de escritura: vacío en una edición conserva el guardado.
 * - `apiToken`: Tiendanube, sólo de escritura como `secret`.
 */
export type OrderConnectorRequest = Omit<Schemas['OrderConnectorRequest'], 'type' | 'sapb1Document'> & {
  type?: OrderConnectorType | null
  sapb1Document?: SapB1Document | null
}

/** The backend's `OrderConnectorEventView` record. `retryable`: FALLIDO y con su contenido guardado. */
export type OrderConnectorEventView = Schemas['OrderConnectorEventView']

export type ConnectionTestView = Schemas['ConnectionTestView']

/** The backend's `ConnectorPollResult` record: qué hizo «Sincronizar ahora». */
export type PollResult = Schemas['ConnectorPollResult']

/** The backend's `OrderSourceView` record: de qué conector vino un pedido. */
export type OrderSourceView = Schemas['OrderSourceView']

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
