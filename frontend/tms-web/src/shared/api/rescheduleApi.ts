import { apiRequest } from './httpClient'
import type { OrderDetailView, OrderStatus, RescheduleReasonCode } from './ordersApi'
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

export interface RescheduleRequest {
  /** `YYYY-MM-DD`, desde hoy (zona de la empresa) y distinta de la actual. */
  serviceDate: string
  reasonCode: RescheduleReasonCode
  /** Obligatoria con `OTHER`. */
  note?: string
}

/** `orders.order:manage`. Devuelve el pedido reprogramado. */
export function rescheduleOrder(companyId: string, orderId: string, request: RescheduleRequest): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${orderId}/reschedule`, {
    method: 'POST', companyId, body: compact(request),
  })
}

/** Mirrors `BulkRescheduleResult.Item`. */
export interface BulkRescheduleItem {
  index: number
  orderId: string
  orderNumber: string | null
  rescheduled: boolean
  fromServiceDate: string | null
  serviceDate: string | null
  /** El envío del que salió el pedido, si iba en uno. */
  releasedFromShipment: string | null
  message: string | null
}

/** Mirrors `BulkRescheduleResult`. HTTP 200 si todos se reprogramaron, 207 si alguno no. */
export interface BulkRescheduleResult {
  submitted: number
  rescheduled: number
  refused: number
  results: BulkRescheduleItem[]
}

/**
 * Reprograma varios pedidos (1..200) a la misma fecha y con el mismo motivo. Un 207 no es un error:
 * lo reprogramado se queda reprogramado y cada rechazo trae su frase, como la liberación en bloque.
 */
export function bulkRescheduleOrders(
  companyId: string, orderIds: string[], request: RescheduleRequest,
): Promise<BulkRescheduleResult> {
  return apiRequest<BulkRescheduleResult>('/orders/reschedule', {
    method: 'POST', companyId, body: { orderIds, ...compact(request) },
  })
}

/** Mirrors `OrderRescheduleView`: una reprogramación, de la más reciente a la más antigua. */
export interface OrderRescheduleEntry {
  id: string
  fromServiceDate: string
  toServiceDate: string
  reasonCode: RescheduleReasonCode
  note: string | null
  releasedTripId: string | null
  releasedShipmentNumber: string | null
  createdAt: string
  createdBy: string | null
}

/** `orders.order:read`. */
export function fetchOrderReschedules(companyId: string, orderId: string, signal?: AbortSignal): Promise<OrderRescheduleEntry[]> {
  return apiRequest<OrderRescheduleEntry[]>(`/orders/${orderId}/reschedules`, { companyId, signal })
}

/** De dónde salen las cantidades pendientes de la reedición. */
export type RedeliveryLinesSource = 'DELIVERY_LINES' | 'FULL_ORDER' | 'NONE'

export interface RedeliveryPreviewLine {
  lineId: string
  lineNumber: number
  materialCode: string
  materialDescription: string
  uom: string
  ordered: number
  delivered: number
  pending: number
}

export interface RedeliveryCashOnDelivery {
  currency: string
  terms: number
  covered: number
  balance: number
}

/** Mirrors `RedeliveryPreview`: lo que crearía «Reeditar», sin escribir nada. */
export interface RedeliveryPreview {
  orderId: string
  orderNumber: string
  status: OrderStatus
  nextOrderNumber: string
  attempt: number
  allowed: boolean
  /** Por qué no se puede, cuando `allowed` es false. */
  refusal: string | null
  linesSource: RedeliveryLinesSource
  lines: RedeliveryPreviewLine[]
  cashOnDelivery: RedeliveryCashOnDelivery | null
  originId: string
  originCode: string | null
  originName: string | null
}

/** `orders.order:read`. */
export function fetchRedeliveryPreview(companyId: string, orderId: string, signal?: AbortSignal): Promise<RedeliveryPreview> {
  return apiRequest<RedeliveryPreview>(`/orders/${orderId}/redelivery-preview`, { companyId, signal })
}

export interface RedeliveryRequest extends RescheduleRequest {
  /** Otro origen para la reedición; sin él, el del pedido. */
  originId?: string
}

/** `orders.order:manage`. 201 con el pedido NUEVO (la reedición). */
export function createRedeliveryOrder(companyId: string, orderId: string, request: RedeliveryRequest): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${orderId}/redelivery`, {
    method: 'POST', companyId, body: compact(request),
  })
}

/** `orders.order:read`: cómo trata la empresa un pedido que volvió corto. */
export function fetchRedeliveryMode(companyId: string, signal?: AbortSignal): Promise<{ redeliveryMode: RedeliveryMode }> {
  return apiRequest<{ redeliveryMode: RedeliveryMode }>('/orders/redelivery-mode', { companyId, signal })
}

/** `iam.company:read`. */
export function fetchOrderRedeliverySettings(companyId: string, signal?: AbortSignal): Promise<{ redeliveryMode: RedeliveryMode }> {
  return apiRequest<{ redeliveryMode: RedeliveryMode }>('/admin/companies/current/order-redelivery', { companyId, signal })
}

/** `iam.company:manage`. */
export function saveOrderRedeliverySettings(companyId: string, redeliveryMode: RedeliveryMode): Promise<{ redeliveryMode: RedeliveryMode }> {
  return apiRequest<{ redeliveryMode: RedeliveryMode }>('/admin/companies/current/order-redelivery', {
    method: 'PUT', companyId, body: { redeliveryMode },
  })
}

/** Una nota en blanco no viaja; un origen vacío tampoco. */
function compact<T extends RescheduleRequest & { originId?: string }>(request: T): T {
  const out = { ...request }
  const note = out.note?.trim()
  if (note) out.note = note
  else delete out.note
  if (!out.originId) delete out.originId
  return out
}
