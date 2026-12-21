import { apiRequest } from './httpClient'
import type { OrderDetailView, RescheduleReasonCode } from './ordersApi'
import type { Schemas } from './schemas'

/**
 * Reprogramar y reeditar pedidos.
 *
 * - **Reprogramar**: otra fecha de servicio con un motivo. Para un pedido `NOT_READY`,
 *   `READY_FOR_PLANNING` o `PLANNED` cuyo viaje aún no salió; si va en uno, el backend lo saca del
 *   viaje en la misma transacción. No hay estado nuevo: «Reprogramado (n)» es un contador derivado.
 * - **Reeditar**: un pedido nuevo `<raíz>-R<n>` con solo lo pendiente de uno que volvió corto
 *   (`DELIVERY_FAILED`, `PARTIALLY_DELIVERED`). Según `redeliveryMode` de la empresa convive con
 *   «Reabrir» (`REOPEN`) o lo sustituye (`REDELIVERY_ORDER`).
 *
 * Los rechazos son 409 con un `detail` escrito para el operador (ya salió a ruta, la fecha es la
 * misma...): se muestran con `describePlanningError`.
 */

/** El enum `RedeliveryMode` del backend: qué hace «Reeditar» en esta empresa. */
export type RedeliveryMode = Schemas['OrderRedeliverySettingsServiceOrderRedeliverySettingsView']['redeliveryMode']

export const REDELIVERY_MODES: RedeliveryMode[] = ['REOPEN', 'REDELIVERY_ORDER']

/** Como mucho, lo que acepta la nota del backend. */
export const RESCHEDULE_NOTE_MAX = 500

/** Como mucho, los pedidos de una reprogramación en bloque. */
export const BULK_RESCHEDULE_MAX = 200

/**
 * El `RescheduleRequest` del backend, generado desde su contrato.
 *
 * - `serviceDate`: `YYYY-MM-DD`, desde hoy (zona de la empresa) y distinta de la actual.
 * - `note`: Obligatoria con `OTHER`.
 */
export type RescheduleRequest = Omit<Schemas['RescheduleRequestsRescheduleRequest'], 'reasonCode'> & {
  /** Texto en el backend, que lo valida contra su catálogo; aquí, el catálogo que publica. */
  reasonCode: RescheduleReasonCode
}

/** `orders.order:manage`. Devuelve el pedido reprogramado. */
export function rescheduleOrder(companyId: string, orderId: string, request: RescheduleRequest): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${orderId}/reschedule`, {
    method: 'POST', companyId, body: compact(request),
  })
}

/** El `BulkRescheduleResult.Item` del backend. `releasedFromShipment`: el envío del que salió el pedido, si iba en uno. */
export type BulkRescheduleItem = Schemas['OrderBulkRescheduleServiceBulkRescheduleResultItem']

/** El `BulkRescheduleResult` del backend. HTTP 200 si todos se reprogramaron, 207 si alguno no. */
export type BulkRescheduleResult = Schemas['OrderBulkRescheduleServiceBulkRescheduleResult']

/**
 * Reprograma varios pedidos (1..200) a la misma fecha y con el mismo motivo. Un 207 no es un error:
 * lo reprogramado se queda reprogramado y cada rechazo trae su frase, como la liberación en bloque.
 */
export function bulkRescheduleOrders(
  companyId: string, orderIds: string[], request: RescheduleRequest,
): Promise<BulkRescheduleResult> {
  return apiRequest<BulkRescheduleResult>('/orders/reschedule', {
    method: 'POST', companyId,
    body: { orderIds, ...compact(request) } satisfies Schemas['RescheduleRequestsBulkRescheduleRequest'],
  })
}

/** El `OrderRescheduleView` del backend: una reprogramación, de la más reciente a la más antigua. */
export type OrderRescheduleEntry = Schemas['OrderRescheduleServiceOrderRescheduleView']

/** `orders.order:read`. */
export function fetchOrderReschedules(companyId: string, orderId: string, signal?: AbortSignal): Promise<OrderRescheduleEntry[]> {
  return apiRequest<OrderRescheduleEntry[]>(`/orders/${orderId}/reschedules`, { companyId, signal })
}

/** De dónde salen las cantidades pendientes de la reedición. */
export type RedeliveryLinesSource = RedeliveryPreview['linesSource']

export type RedeliveryPreviewLine = Schemas['OrderRedeliveryServicePendingLine']

export type RedeliveryCashOnDelivery = Schemas['OrderRedeliveryServiceCashBalance']

/**
 * El `RedeliveryPreview` del backend: lo que crearía «Reeditar», sin escribir nada. `refusal`: por qué no se puede,
 * cuando `allowed` es false.
 */
export type RedeliveryPreview = Schemas['OrderRedeliveryServiceRedeliveryPreview']

/** `orders.order:read`. */
export function fetchRedeliveryPreview(companyId: string, orderId: string, signal?: AbortSignal): Promise<RedeliveryPreview> {
  return apiRequest<RedeliveryPreview>(`/orders/${orderId}/redelivery-preview`, { companyId, signal })
}

/**
 * - `originId`: Otro origen para la reedición; sin él, el del pedido.
 */
export type RedeliveryRequest = Omit<Schemas['RescheduleRequestsRedeliveryRequest'], 'reasonCode'> & {
  reasonCode: RescheduleReasonCode
}

/** `orders.order:manage`. 201 con el pedido NUEVO (la reedición). */
export function createRedeliveryOrder(companyId: string, orderId: string, request: RedeliveryRequest): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${orderId}/redelivery`, {
    method: 'POST', companyId, body: compact(request),
  })
}

/** The backend's `OrderRedeliveryService.RedeliveryModeView` record, generated from its contract. */
export type RedeliveryModeView = Schemas['OrderRedeliveryServiceRedeliveryModeView']

/** The backend's `OrderRedeliverySettingsService.OrderRedeliverySettingsView` record: read, and sent back to save it. */
export type OrderRedeliverySettings = Schemas['OrderRedeliverySettingsServiceOrderRedeliverySettingsView']

/** `orders.order:read`: cómo trata la empresa un pedido que volvió corto. */
export function fetchRedeliveryMode(companyId: string, signal?: AbortSignal): Promise<RedeliveryModeView> {
  return apiRequest<RedeliveryModeView>('/orders/redelivery-mode', { companyId, signal })
}

/** `iam.company:read`. */
export function fetchOrderRedeliverySettings(companyId: string, signal?: AbortSignal): Promise<OrderRedeliverySettings> {
  return apiRequest<OrderRedeliverySettings>('/admin/companies/current/order-redelivery', { companyId, signal })
}

/** `iam.company:manage`. */
export function saveOrderRedeliverySettings(companyId: string, redeliveryMode: RedeliveryMode): Promise<OrderRedeliverySettings> {
  return apiRequest<OrderRedeliverySettings>('/admin/companies/current/order-redelivery', {
    method: 'PUT', companyId,
    body: { redeliveryMode } satisfies OrderRedeliverySettings,
  })
}

/** Una nota en blanco no viaja; un origen vacío tampoco. */
function compact<T extends RescheduleRequest & { originId?: string | null }>(request: T): T {
  const out = { ...request }
  const note = out.note?.trim()
  if (note) out.note = note
  else delete out.note
  if (!out.originId) delete out.originId
  return out
}
