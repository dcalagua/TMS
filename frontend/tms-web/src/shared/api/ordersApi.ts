import { apiDownload, apiRequest, apiUpload, type DownloadedFile } from './httpClient'
import type { StackMode } from './materialProfilesApi'
import type { PageResponse } from './pageResponse'
import type { RouteResolutionStatus } from './schedulingApi'

/** Mirrors the backend's `OrderStatus` enum (`orders/domain/OrderStatus.java`). See
 * `docs/domain/ORDER_LIFECYCLE_V2.md` for the full lifecycle, planning and execution. */
export type OrderStatus =
  | 'NOT_READY'
  | 'READY_FOR_PLANNING'
  | 'PLANNED'
  | 'IN_EXECUTION'
  | 'DELIVERED'
  | 'PARTIALLY_DELIVERED'
  | 'DELIVERY_FAILED'
  | 'CANCELLED'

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
export type OrderFulfillmentStatus =
  | 'PENDING'
  | 'DELIVERED'
  | 'PARTIALLY_DELIVERED'
  | 'REJECTED'
  | 'FAILED'
  | 'NOT_ATTEMPTED'

/** In the order a filter should offer them: nothing yet, then best to worst outcome. */
export const ORDER_FULFILLMENT_STATUSES: OrderFulfillmentStatus[] = [
  'PENDING', 'DELIVERED', 'PARTIALLY_DELIVERED', 'REJECTED', 'FAILED', 'NOT_ATTEMPTED',
]

/** Mirrors the backend's `TotalsSource` enum (`orders/domain/TotalsSource.java`).
 *
 * `CALCULATED` means the effective totals were summed from the lines; `DECLARED` means the order
 * has no lines and the figures are the ones its sender asserted. See
 * `docs/domain/ORDER_TOTALS_V1.md` - and note that the browser never sends the effective totals
 * under either strategy, only `declared*`. */
export type TotalsSource = 'CALCULATED' | 'DECLARED'

/** Mirrors the backend's `OrderPriority` enum (`orders/domain/OrderPriority.java`). */
export type OrderPriority = 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'

export const ORDER_PRIORITIES: OrderPriority[] = ['LOW', 'NORMAL', 'HIGH', 'URGENT']

/** Mirrors the backend's `OrderView` record - the list-row shape (a line count, not the lines). */
export interface OrderView {
  id: string
  orderNumber: string
  externalSource: string | null
  externalReference: string | null
  originId: string
  originCode: string | null
  originName: string | null
  destinationId: string
  destinationCode: string | null
  destinationName: string | null
  customerName: string | null
  customerReference: string | null
  serviceDate: string
  priority: OrderPriority
  requestedWindowStart: string | null
  requestedWindowEnd: string | null
  status: OrderStatus
  fulfillmentStatus: OrderFulfillmentStatus
  cancelReason: string | null
  totalWeightKg: number
  totalVolumeM3: number
  totalPallets: number
  declaredWeightKg: number | null
  declaredVolumeM3: number | null
  declaredPallets: number | null
  totalsSource: TotalsSource
  lineCount: number
  version: number
  createdAt: string
  updatedAt: string
  /**
   * SPLIT_ORDER_EXECUTION.md L2: lo comprometido en viajes y lo que falta planificar. Opcionales
   * para tolerar un backend anterior.
   */
  allocatedWeightKg?: number | null
  allocatedVolumeM3?: number | null
  allocatedPallets?: number | null
  pendingWeightKg?: number | null
  pendingVolumeM3?: number | null
  pendingPallets?: number | null
  /**
   * Geometría de carga (V62, ADR-022 §4) para la columna «Ocupa» de la lista: la misma cifra que
   * el detalle, leída de la cabecera del pedido. Opcional para tolerar un backend anterior.
   */
  geometry?: OrderGeometrySummary | null
  /**
   * Columnas «Ruta» y «Zona»: la ruta maestra que resulta del origen y el destino del pedido
   * (ADR-014 §6), la misma que enseña Programación y Liberación, no la del viaje en que se planificó.
   * La ruta solo viene con `RESOLVED`; con `AMBIGUOUS` (varias rutas paran en ese destino) no se
   * elige ninguna. La zona es la de la ruta resuelta. Opcionales para tolerar un backend anterior.
   */
  routeResolution?: RouteResolutionStatus | null
  routeId?: string | null
  routeCode?: string | null
  routeName?: string | null
  zoneCode?: string | null
  zoneName?: string | null
  /** V94 (ADR-042): the order document type; null when the order named none. */
  orderTypeId?: string | null
  /**
   * Reprogramaciones y reediciones del pedido (`OrderAttempts`). El backend lo manda siempre; es
   * opcional aquí para tolerar un backend anterior y fixtures viejos - léase con `?.`.
   */
  attempts?: OrderAttempts | null
}

/** Mirrors the backend's `RescheduleReasonCode`. `OTHER` exige una nota. */
export type RescheduleReasonCode =
  | 'CUSTOMER_REQUEST'
  | 'CUSTOMER_ABSENT'
  | 'NO_STOCK'
  | 'ADDRESS_ISSUE'
  | 'NO_CAPACITY'
  | 'CREDIT_HOLD'
  | 'WEATHER_OR_ROAD'
  | 'OTHER'

export const RESCHEDULE_REASON_CODES: RescheduleReasonCode[] = [
  'CUSTOMER_REQUEST', 'CUSTOMER_ABSENT', 'NO_STOCK', 'ADDRESS_ISSUE', 'NO_CAPACITY', 'CREDIT_HOLD',
  'WEATHER_OR_ROAD', 'OTHER',
]

/** Otro pedido de la cadena de reediciones. */
export interface OrderLink {
  id: string
  orderNumber: string
  status: OrderStatus
}

/** La última reprogramación del pedido. */
export interface RescheduleSummary {
  fromServiceDate: string
  toServiceDate: string
  reasonCode: RescheduleReasonCode
  createdAt: string
}

/**
 * Mirrors `OrderAttempts`: cuántas veces se movió la fecha del pedido y su lugar en la cadena de
 * reediciones. «Reprogramado» no es un estado del pedido: es este contador, derivado.
 */
export interface OrderAttempts {
  /** 0 si nunca se reprogramó. */
  rescheduleCount: number
  lastReschedule: RescheduleSummary | null
  /** Este pedido ES la reedición de ese otro. */
  redeliveryOf: OrderLink | null
  rootOrderId: string | null
  /** La n de `-R<n>`. */
  redeliveryAttempt: number | null
  /** La reedición no anulada que se creó a partir de este pedido. */
  redeliveredBy: OrderLink | null
}

/** Mirrors `GeometryStatus` (`shared/geometry/GeometryStatus.java`). Null: la línea no trae bloque físico. */
export type GeometryStatus = 'MEASURED' | 'UNMEASURED' | 'DOES_NOT_FIT'

/** Mirrors the backend's `OrderView.OrderGeometrySummary` record (lista de pedidos). */
export interface OrderGeometrySummary {
  /** Lo que cuenta la capacidad: efectivo donde una línea se midió, declarado en el resto. */
  planningVolumeM3: number | null
  floorAreaM2: number | null
  maxStackHeightM: number | null
  maxUnitHeightM: number | null
  /** Suma de las pilas de las líneas medidas; null si ninguna se midió. */
  stacks: number | null
  unmeasuredLines: number
  referenceHeightM: number | null
}

/** Mirrors the backend's `OrderDetailView.OrderGeometryView` record. */
export interface OrderGeometryView {
  planningVolumeM3: number | null
  floorAreaM2: number | null
  maxStackHeightM: number | null
  maxUnitHeightM: number | null
  stacks: number
  unmeasuredLines: number
  referenceHeightM: number | null
  allocatedFloorAreaM2: number | null
  pendingFloorAreaM2: number | null
}

/** Mirrors the backend's `OrderDetailView.OrderLineView` record. */
export interface OrderLineView {
  id: string
  lineNumber: number
  materialCode: string
  materialDescription: string
  quantity: number
  uom: string
  unitWeightKg: number | null
  unitVolumeM3: number | null
  lineWeightKg: number | null
  lineVolumeM3: number | null
  palletQuantity: number | null
  // Bloque físico (V59) y geometría calculada (V62). Opcionales: un backend anterior no los manda.
  lengthM?: number | null
  widthM?: number | null
  heightM?: number | null
  stackMode?: StackMode | null
  stackMaxQuantity?: number | null
  nestIncrementM?: number | null
  maxTopLoadKg?: number | null
  orientationLocked?: boolean | null
  /** `PROFILE` (copiado del perfil de material) u `ORDER_LINE` (lo mandó el ERP en la línea). */
  physicalSource?: 'PROFILE' | 'ORDER_LINE' | null
  materialProfileVersion?: number | null
  geometryStatus?: GeometryStatus | null
  /** El motivo, como código del backend (`MISSING_LENGTH`, `ITEM_TALLER_THAN_VEHICLE`...). */
  geometryReason?: string | null
  stacks?: number | null
  stackHeightM?: number | null
  effectiveVolumeM3?: number | null
  floorAreaM2?: number | null
}

/** Mirrors the backend's `OrderDetailView` record - returned by get/create/update/mark-ready/cancel. */
export interface OrderDetailView extends Omit<OrderView, 'lineCount' | 'geometry'> {
  lines: OrderLineView[]
  geometry?: OrderGeometryView | null
}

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

/** Pedidos por estado bajo los filtros de la lista, con el estado ignorado (E2, `GET /orders/status-counts`). */
export interface OrderStatusCounts {
  counts: Record<OrderStatus, number>
  total: number
}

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

/** Mirrors the backend's `OrderImportFormat` enum. */
export type OrderImportFormat = 'XLSX' | 'CSV'

/** Mirrors `OrderImportReport.Outcome` - what the import decided about one order. */
export type OrderImportOutcome = 'CREATE' | 'SKIPPED_DUPLICATE' | 'REJECTED'

/** Mirrors `OrderImportReport.OrderPreview`. */
export interface OrderImportPreview {
  externalReference: string
  outcome: OrderImportOutcome
  firstRowNumber: number
  originCode: string | null
  originName: string | null
  destinationCode: string | null
  destinationName: string | null
  customerName: string | null
  serviceDate: string | null
  priority: OrderPriority
  lineCount: number
  totalWeightKg: number | null
  totalVolumeM3: number | null
  totalPallets: number | null
  totalsSource: TotalsSource
  /** Present only on an applied import. */
  orderNumber: string | null
}

/** Mirrors `OrderImportReport.Issue` - one reason a row cannot be accepted. */
export interface OrderImportIssue {
  rowNumber: number
  column: string | null
  externalReference: string | null
  message: string
}

/**
 * Mirrors the backend's `OrderImportReport`. One shape for the preview and for the applied
 * result, so the table an operator approves and the confirmation they get are the same
 * rendering - `applied` is the only thing that differs.
 *
 * A file with issues comes back as HTTP 200 with `applied: false` and nothing written, so a
 * caller must branch on `applied` rather than on the request having succeeded.
 */
export interface OrderImportReport {
  dryRun: boolean
  applied: boolean
  batchId: string | null
  fileName: string | null
  format: OrderImportFormat
  externalSource: string
  rowCount: number
  orderCount: number
  createdCount: number
  skippedCount: number
  rejectedCount: number
  issueCount: number
  issuesTruncated: boolean
  orders: OrderImportPreview[]
  issues: OrderImportIssue[]
}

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
