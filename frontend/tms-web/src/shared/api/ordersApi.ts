import { apiDownload, apiRequest, apiUpload, type DownloadedFile } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/** The backend's `OrderStatus` enum, generated from its contract. See `docs/domain/ORDER_LIFECYCLE_V2.md`
 * for the full lifecycle, planning and execution. */
export type OrderStatus = Schemas['OrderView']['status']

/** In lifecycle order, which is the order a filter should offer them in. */
export const ORDER_STATUSES: OrderStatus[] = [
  'NOT_READY',
  'READY_FOR_PLANNING',
  'PLANNED',
  'IN_EXECUTION',
  'DELIVERED',
  'PARTIALLY_DELIVERED',
  'DELIVERY_FAILED',
  'CANCELLED',
]

/**
 * The statuses an order can be reopened from: it came back short and the customer is still owed
 * something. Mirrors `OrderStatus.isReopenable()` - the rule is the backend's and it refuses
 * anything else with a 409; this only decides whether the button is worth rendering.
 */
export const REOPENABLE_ORDER_STATUSES: OrderStatus[] = ['PARTIALLY_DELIVERED', 'DELIVERY_FAILED']

/**
 * What happened to the goods at the dock, per stop and correctable - the live view that
 * `OrderStatus`'s closed-out states are the lifecycle consequence of. Derived by the backend from
 * the delivery rows (migration V28) rather than stored - see `OrderFulfillmentStatus` there.
 */
export type OrderFulfillmentStatus = Schemas['OrderView']['fulfillmentStatus']

/** In the order a filter should offer them: nothing yet, then best to worst outcome. */
export const ORDER_FULFILLMENT_STATUSES: OrderFulfillmentStatus[] = [
  'PENDING', 'DELIVERED', 'PARTIALLY_DELIVERED', 'REJECTED', 'FAILED', 'NOT_ATTEMPTED',
]

/** The backend's `TotalsSource` enum.
 *
 * `CALCULATED` means the effective totals were summed from the lines; `DECLARED` means the order
 * has no lines and the figures are the ones its sender asserted. See
 * `docs/domain/ORDER_TOTALS_V1.md` - and note that the browser never sends the effective totals
 * under either strategy, only `declared*`. */
export type TotalsSource = Schemas['OrderView']['totalsSource']

/** The backend's `OrderPriority` enum. */
export type OrderPriority = Schemas['OrderView']['priority']

export const ORDER_PRIORITIES: OrderPriority[] = ['LOW', 'NORMAL', 'HIGH', 'URGENT']

/**
 * The backend's `OrderView` record, generated from its contract - the list-row shape (a line count, not the lines).
 *
 * - `allocated*` / `pending*` (SPLIT_ORDER_EXECUTION.md L2): lo comprometido en viajes y lo que falta planificar.
 * - `geometry`: la geometría de carga (V62, ADR-022 §4) para la columna «Ocupa», la misma cifra que el detalle.
 * - `routeResolution`, `route*`, `zone*`: la ruta maestra que resulta del origen y el destino del pedido
 *   (ADR-014 §6), la misma que enseña Programación y Liberación, no la del viaje en que se planificó. La ruta solo
 *   viene con `RESOLVED`; con `AMBIGUOUS` (varias rutas paran en ese destino) no se elige ninguna.
 * - `orderTypeId` (V94, ADR-042): null when the order named no document type.
 */
export type OrderView = Schemas['OrderView']

/** The backend's `RescheduleReason` enum. `OTHER` exige una nota. */
export type RescheduleReasonCode = RescheduleSummary['reasonCode']

export const RESCHEDULE_REASON_CODES: RescheduleReasonCode[] = [
  'CUSTOMER_REQUEST', 'CUSTOMER_ABSENT', 'NO_STOCK', 'ADDRESS_ISSUE', 'NO_CAPACITY', 'CREDIT_HOLD',
  'WEATHER_OR_ROAD', 'OTHER',
]

/** Otro pedido de la cadena de reediciones. */
export type OrderLink = Schemas['OrderAttemptsOrderLink']

/** La última reprogramación del pedido. */
export type RescheduleSummary = Schemas['OrderAttemptsRescheduleSummary']

/**
 * The backend's `OrderAttempts`: cuántas veces se movió la fecha del pedido y su lugar en la cadena de
 * reediciones. «Reprogramado» no es un estado del pedido: es este contador, derivado.
 *
 * `redeliveryOf`: este pedido ES la reedición de ese otro, y `redeliveryAttempt` es la n de `-R<n>`.
 * `redeliveredBy`: la reedición no anulada que se creó a partir de este pedido.
 */
export type OrderAttempts = Schemas['OrderAttempts']

/** The backend's `GeometryStatus` enum. Null en una línea: no trae bloque físico. */
export type GeometryStatus = NonNullable<OrderLineView['geometryStatus']>

/**
 * The backend's `OrderView.OrderGeometrySummary` record (lista de pedidos). `planningVolumeM3` es lo que cuenta la
 * capacidad: efectivo donde una línea se midió, declarado en el resto. `stacks` suma las pilas de las líneas
 * medidas; null si ninguna se midió.
 */
export type OrderGeometrySummary = Schemas['OrderViewOrderGeometrySummary']

/** The backend's `OrderDetailView.OrderGeometryView` record. */
export type OrderGeometryView = Schemas['OrderDetailViewOrderGeometryView']

/**
 * The backend's `OrderDetailView.OrderLineView` record: la línea, su bloque físico (V59) y la geometría calculada
 * (V62). `physicalSource`: `PROFILE` (copiado del perfil de material) u `ORDER_LINE` (lo mandó el ERP en la línea).
 * `geometryReason`: el motivo, como código del backend (`MISSING_LENGTH`, `ITEM_TALLER_THAN_VEHICLE`...).
 */
export type OrderLineView = Schemas['OrderDetailViewOrderLineView']

/** The backend's `OrderDetailView` record - returned by get/create/update/mark-ready/cancel. */
export type OrderDetailView = Schemas['OrderDetailView']

/** Mirrors the backend's `OrderRequest.OrderLineRequest` record. */
export interface OrderLineRequest {
  materialCode: string
  materialDescription: string
  quantity: number
  uom: string
  unitWeightKg?: number | null
  unitVolumeM3?: number | null
  palletQuantity?: number | null
}

/** Mirrors the backend's `OrderRequest` record - shared shape for create and update.
 * `version` is ignored by create and required by update (`OrderService.requireCurrentVersion`). */
export interface OrderRequest {
  /** V94 (ADR-042): the order type code; its prefix formats the order number. */
  orderType?: string | null
  externalSource?: string | null
  externalReference?: string | null
  originId: string
  destinationId: string
  customerName?: string | null
  customerReference?: string | null
  serviceDate: string
  priority: OrderPriority
  requestedWindowStart?: string | null
  requestedWindowEnd?: string | null
  /** What the operator asserts the order weighs/occupies, independent of the lines. Where the
   * lines also state a measure the two must agree within 1% or the backend answers 400. */
  declaredWeightKg?: number | null
  declaredVolumeM3?: number | null
  declaredPallets?: number | null
  version?: number | null
  lines: OrderLineRequest[]
}

export interface OrderListParams {
  companyId: string
  page?: number
  size?: number
  sort?: string
  orderNumber?: string
  originId?: string
  destinationId?: string
  serviceDateFrom?: string
  serviceDateTo?: string
  status?: OrderStatus
  priority?: OrderPriority
  signal?: AbortSignal
}

export function fetchOrders(params: OrderListParams): Promise<PageResponse<OrderView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<OrderView>>('/orders', { companyId, signal, query })
}

/**
 * Pedidos por estado bajo los filtros de la lista, con el estado ignorado (E2, `GET /orders/status-counts`). El
 * servidor manda los ocho estados; OpenAPI publica un mapa con claves libres, así que se cierran aquí con el enum.
 */
export type OrderStatusCounts = Omit<Schemas['OrderStatusCountsView'], 'counts'> & { counts: Record<OrderStatus, number> }

/**
 * Los ocho contadores de las pestañas de estado en una sola petición y una sola lectura agrupada:
 * antes eran ocho `?size=1&status=X`, cada uno un COUNT sobre todo el historial de pedidos.
 */
export function fetchOrderStatusCounts(params: Omit<OrderListParams, 'page' | 'size' | 'sort' | 'status'>): Promise<OrderStatusCounts> {
  const { companyId, signal, ...query } = params
  return apiRequest<OrderStatusCounts>('/orders/status-counts', { companyId, signal, query })
}

export function fetchOrder(companyId: string, id: string, signal?: AbortSignal): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${id}`, { companyId, signal })
}

export function createOrder(companyId: string, request: OrderRequest): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>('/orders', { method: 'POST', companyId, body: request })
}

export function updateOrder(companyId: string, id: string, request: OrderRequest): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${id}`, { method: 'PUT', companyId, body: request })
}

export function markOrderReadyForPlanning(companyId: string, id: string): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${id}/mark-ready`, { method: 'POST', companyId })
}

export function cancelOrder(companyId: string, id: string, reason?: string): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${id}/cancel`, {
    method: 'POST', companyId, query: reason ? { reason } : undefined,
  })
}

/**
 * Puts an order that came back short into the plannable pool for another delivery attempt
 * (migration V36). Only `PARTIALLY_DELIVERED` and `DELIVERY_FAILED` are accepted; anything else
 * comes back 409 with a sentence explaining why.
 *
 * The reason is optional to the API and asked for in the UI: a redelivery costs a truck, and the
 * audit row is where "why did we go twice" gets answered.
 */
export function reopenOrderForPlanning(
  companyId: string, id: string, reason?: string,
): Promise<OrderDetailView> {
  return apiRequest<OrderDetailView>(`/orders/${id}/reopen`, {
    method: 'POST', companyId, query: reason ? { reason } : undefined,
  })
}

// --- bulk import -----------------------------------------------------------------------

/** The backend's `OrderImportFormat` enum. */
export type OrderImportFormat = Schemas['OrderImportReport']['format']

/** The backend's `OrderImportReport.Outcome` - what the import decided about one order. */
export type OrderImportOutcome = OrderImportPreview['outcome']

/** The backend's `OrderImportReport.OrderPreview`. `orderNumber` is present only on an applied import. */
export type OrderImportPreview = Schemas['OrderImportReportOrderPreview']

/** The backend's `OrderImportReport.Issue` - one reason a row cannot be accepted. */
export type OrderImportIssue = Schemas['OrderImportReportIssue']

/**
 * The backend's `OrderImportReport`. One shape for the preview and for the applied
 * result, so the table an operator approves and the confirmation they get are the same
 * rendering - `applied` is the only thing that differs.
 *
 * A file with issues comes back as HTTP 200 with `applied: false` and nothing written, so a
 * caller must branch on `applied` rather than on the request having succeeded.
 */
export type OrderImportReport = Schemas['OrderImportReport']

export function downloadOrderImportTemplate(
  companyId: string,
  format: OrderImportFormat,
  signal?: AbortSignal,
): Promise<DownloadedFile> {
  return apiDownload('/orders/import/template', { companyId, query: { format }, signal })
}

function importForm(externalSource: string, file: File): FormData {
  const form = new FormData()
  form.append('externalSource', externalSource)
  form.append('file', file)
  return form
}

/** Validates the file and reports what applying it would do. Writes nothing. */
export function previewOrderImport(
  companyId: string,
  externalSource: string,
  file: File,
  signal?: AbortSignal,
): Promise<OrderImportReport> {
  return apiUpload<OrderImportReport>('/orders/import/preview', {
    companyId, formData: importForm(externalSource, file), signal,
  })
}

/** Applies the file in one transaction, or writes nothing at all if any row has an issue. */
export function applyOrderImport(
  companyId: string,
  externalSource: string,
  file: File,
): Promise<OrderImportReport> {
  return apiUpload<OrderImportReport>('/orders/import', {
    companyId, formData: importForm(externalSource, file),
  })
}

/**
 * Un pedido "Listo para planificar" con parte ya en un viaje (quizá ya en ruta): el remanente sigue
 * planificable, pero el pedido no está "sin planificar" (docs/domain/SPLIT_ORDER_EXECUTION.md, R1).
 */
export function isPartlyPlanned(order: Pick<OrderView, 'status' | 'allocatedWeightKg' | 'allocatedVolumeM3' | 'allocatedPallets'>): boolean {
  if (order.status !== 'READY_FOR_PLANNING') return false
  return [order.allocatedWeightKg, order.allocatedVolumeM3, order.allocatedPallets].some((value) => Number(value ?? 0) > 0)
}
