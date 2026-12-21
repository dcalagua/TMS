import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { DeliveryResult, TripStatus } from './planningApi'
import type { Schemas } from './schemas'

//
// Cobranza contra entrega (V93, ADR-041). TMS **registra** lo que el pedido pide cobrar, lo que el
// conductor dice que cobró y lo que la oficina contó al recibir la caja; no mueve dinero (D-01).
//
// - Las condiciones del pedido: `/orders/{id}/cash-on-delivery` (`orders.order:read|manage`).
// - «Cobranza en ruta»: `/cash-on-delivery` (`settlement.invoice:read`, registrar con
//   `settlement.payment:record`, confirmar la liquidación con `settlement.payment:confirm`).
//
// Los importes van por moneda y nunca se convierten. `difference` = cubierto − debido: negativo es
// un faltante.
//

/** El enum `CashPaymentMethod` del backend. */
export type CashPaymentMethod = OrderCashOnDelivery['acceptedMethods'][number]

export const CASH_PAYMENT_METHODS: CashPaymentMethod[] = ['CASH', 'TRANSFER', 'YAPE_PLIN', 'CHECK', 'CREDIT']

/** Los métodos que llevan referencia (n.º de operación, de cheque). */
export const METHODS_WITH_REFERENCE: CashPaymentMethod[] = ['TRANSFER', 'YAPE_PLIN', 'CHECK']

/** Lo que el conductor tiene en la mano y debe rendir: efectivo y cheques. */
export const HANDED_IN_METHODS: CashPaymentMethod[] = ['CASH', 'CHECK']

// --- order terms ------------------------------------------------------------------------

/** El `CashOnDeliveryView` del backend, generado desde su contrato: lo que el pedido pide cobrar. */
export type OrderCashOnDelivery = Schemas['CashOnDeliveryServiceCashOnDeliveryView']

export interface OrderCashOnDeliveryRequest {
  currency: string
  amount: number
  acceptedMethods: CashPaymentMethod[]
  notes?: string | null
}

/** `orders.order:read`. `null` cuando el pedido no tiene nada que cobrar (204). */
export async function fetchOrderCashOnDelivery(companyId: string, orderId: string,
  signal?: AbortSignal): Promise<OrderCashOnDelivery | null> {
  const view = await apiRequest<OrderCashOnDelivery | null>(`/orders/${orderId}/cash-on-delivery`, { companyId, signal })
  return view ?? null
}

/** `orders.order:manage`. */
export function saveOrderCashOnDelivery(companyId: string, orderId: string,
  request: OrderCashOnDeliveryRequest): Promise<OrderCashOnDelivery> {
  return apiRequest<OrderCashOnDelivery>(`/orders/${orderId}/cash-on-delivery`, {
    method: 'PUT', companyId, body: request,
  })
}

/** `orders.order:manage`. */
export function removeOrderCashOnDelivery(companyId: string, orderId: string): Promise<void> {
  return apiRequest<void>(`/orders/${orderId}/cash-on-delivery`, { method: 'DELETE', companyId })
}

// --- report -----------------------------------------------------------------------------

export interface CodMethods {
  cash: number
  transfer: number
  yapePlin: number
  check: number
  credit: number
}

export interface CodHandoverSummary {
  id: string
  status: 'PENDING' | 'CONFIRMED'
  handedAmount: number
  difference: number
}

export interface CodTripRow {
  tripId: string
  shipmentNumber: string
  planningDate: string
  tripStatus: TripStatus | string
  driverId: string | null
  driverName: string | null
  carrierId: string | null
  carrierName: string | null
  currency: string
  ordersWithTerms: number
  ordersDue: number
  due: number
  pending: number
  collected: CodMethods
  paid: number
  credit: number
  covered: number
  difference: number
  toHandIn: number
  handover: CodHandoverSummary | null
  /**
   * V98: cobros «observados» del viaje — la entrega dejó de figurar como entregada después de cobrar.
   * Opcional: un servidor anterior no lo trae.
   */
  flaggedCollections?: number
  /** V98: efectivo y cheques aún no contados en ninguna liquidación del viaje. */
  uncounted?: number
}

export interface CodTotal {
  currency: string
  trips: number
  due: number
  pending: number
  paid: number
  credit: number
  difference: number
  toHandIn: number
  handedConfirmed: number
  handoversPending: number
  tripsWithoutHandover: number
  tripsWithDifference: number
}

export interface CodReport {
  from: string
  to: string
  trips: CodTripRow[]
  totals: CodTotal[]
}

export interface CodCollection {
  id: string
  kind: 'COLLECTION' | 'ADJUSTMENT'
  method: CashPaymentMethod
  currency: string
  amount: number
  reference: string | null
  notes: string | null
  reason: string | null
  collectedAt: string
  source: 'CARRIER_PORTAL' | 'OFFICE'
  hasVoucher: boolean
  /** V98: la entrega ya no figura como entregada; hay que revisar este cobro. */
  flagged?: boolean
  /** V98: el cobro es de una tarea de cobro, no del pedido. */
  collectionTaskId?: string | null
}

export interface CodOrder {
  orderId: string
  orderNumber: string | null
  customerName: string | null
  destinationName: string | null
  stopId: string | null
  stopSequence: number | null
  deliveryResult: DeliveryResult | null
  currency: string
  expected: number | null
  acceptedMethods: CashPaymentMethod[]
  paid: number
  credit: number
  difference: number | null
  collections: CodCollection[]
  /**
   * V98: lo que se debe cobrar en ESTE viaje (una reedición -R lleva el saldo que quedó del intento
   * anterior). `null` cuando no hay nada que cobrar aquí.
   */
  dueOnTrip?: number | null
  /** V98: cuántos de sus cobros están observados. */
  flaggedCollections?: number
}

/** V98: una tarea de cobro sin entrega, vista desde un viaje. */
export interface CodTripTask {
  taskId: string
  customerName: string
  documentType: string
  documentNumber: string
  destinationName: string | null
  stopId: string | null
  stopSequence: number | null
  currency: string
  amount: number
  collectedHere: number
  collectedElsewhere: number
  remaining: number
  status: string
  /** La tarea está asignada a este viaje (si no, se cobró aquí pero ahora va en otro). */
  assignedHere: boolean
  collections: CodCollection[]
}

export interface CodHandover {
  id: string
  currency: string
  expectedAmount: number
  handedAmount: number
  difference: number
  status: 'PENDING' | 'CONFIRMED' | 'REJECTED'
  notes: string | null
  recordedAt: string
  recordedByMe: boolean
  confirmedAt: string | null
  rejectedAt: string | null
  rejectionReason: string | null
  version: number
  /** V98: 0 = el primer conteo; 1, 2… = rendiciones complementarias. Ausente en un servidor anterior. */
  supplementNumber?: number
}

export interface CodHandIn {
  currency: string
  expectedNow: number
  live: CodHandover | null
  history: CodHandover[]
  /** V98: lo ya contado en liquidaciones confirmadas. */
  counted?: number
  /** V98: efectivo y cheques cobrados después del último conteo: lo que queda por rendir. */
  uncounted?: number
  /** V98: cada liquidación confirmada, de la más antigua a la más nueva. */
  confirmed?: CodHandover[]
}

export interface CodTripDetail {
  tripId: string
  shipmentNumber: string
  planningDate: string
  tripStatus: TripStatus | string
  driverId: string | null
  driverName: string | null
  carrierId: string | null
  carrierName: string | null
  orders: CodOrder[]
  handIn: CodHandIn[]
  /** V98: las tareas de cobro sin entrega del viaje. Ausente en un servidor anterior. */
  tasks?: CodTripTask[]
}

export interface CodReportParams {
  companyId: string
  from?: string
  to?: string
  carrierId?: string | null
  driverId?: string | null
  signal?: AbortSignal
}

/** `settlement.invoice:read`. */
export function fetchCodReport(params: CodReportParams): Promise<CodReport> {
  const { companyId, signal, ...query } = params
  return apiRequest<CodReport>('/cash-on-delivery', { companyId, signal, query })
}

/** El CSV para el ERP; la pantalla lo entrega como Excel. */
export function downloadCodExport(params: CodReportParams): Promise<DownloadedFile> {
  const { companyId, signal, ...query } = params
  return apiDownload('/cash-on-delivery/export', { companyId, query, signal })
}

export function fetchCodTrip(companyId: string, tripId: string, signal?: AbortSignal): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/trips/${tripId}`, { companyId, signal })
}

export function downloadCodVoucher(companyId: string, tripId: string, collectionId: string): Promise<DownloadedFile> {
  return apiDownload(`/cash-on-delivery/trips/${tripId}/collections/${collectionId}/voucher`, { companyId })
}

/** `settlement.payment:record`: un cobro que el conductor no pudo registrar. */
export function recordOfficeCollection(companyId: string, tripId: string, stopId: string, orderId: string,
  body: { method: CashPaymentMethod; amount: number; currency?: string | null; reference?: string | null;
    notes?: string | null; collectedAt?: string | null }): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/trips/${tripId}/stops/${stopId}/orders/${orderId}/collections`, {
    method: 'POST', companyId, body,
  })
}

/** `settlement.payment:record`: una corrección con signo y motivo. */
export function recordCodAdjustment(companyId: string, tripId: string, orderId: string,
  body: { method: CashPaymentMethod; amount: number; reason: string; notes?: string | null }): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/trips/${tripId}/orders/${orderId}/adjustments`, {
    method: 'POST', companyId, body,
  })
}

/** V98, `settlement.payment:record`: un cobro de una tarea de cobro que el conductor no pudo registrar. */
export function recordOfficeTaskCollection(companyId: string, tripId: string, taskId: string,
  body: { method: CashPaymentMethod; amount: number; currency?: string | null; reference?: string | null;
    notes?: string | null; collectedAt?: string | null }): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/trips/${tripId}/collection-tasks/${taskId}/collections`, {
    method: 'POST', companyId, body,
  })
}

/** V98, `settlement.payment:record`: una corrección con signo y motivo sobre una tarea de cobro. */
export function recordTaskAdjustment(companyId: string, tripId: string, taskId: string,
  body: { method: CashPaymentMethod; amount: number; reason: string; notes?: string | null }): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/trips/${tripId}/collection-tasks/${taskId}/adjustments`, {
    method: 'POST', companyId, body,
  })
}

/**
 * V98: si se puede registrar una rendición complementaria — ya hay una confirmada, ninguna espera
 * confirmación y quedan cobros en efectivo o cheque sin contar. El servidor decide igual: con una
 * confirmada y `uncounted > 0`, `POST /handovers` registra la complementaria.
 */
export function canRecordSupplementary(handIn: CodHandIn): boolean {
  if (handIn.live?.status === 'PENDING') return false
  const confirmed = handIn.confirmed ?? (handIn.live?.status === 'CONFIRMED' ? [handIn.live] : [])
  return confirmed.length > 0 && (handIn.uncounted ?? 0) > 0
}

/** `settlement.payment:record`: la liquidación de caja, primer par de ojos. */
export function recordCodHandover(companyId: string, tripId: string,
  body: { currency: string; handedAmount: number; notes?: string | null }): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/trips/${tripId}/handovers`, { method: 'POST', companyId, body })
}

/** `settlement.payment:confirm`: segundo par de ojos; nunca quien contó. */
export function confirmCodHandover(companyId: string, handoverId: string, version: number): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/handovers/${handoverId}/confirm`, {
    method: 'POST', companyId, body: { version },
  })
}

export function rejectCodHandover(companyId: string, handoverId: string, version: number,
  reason: string): Promise<CodTripDetail> {
  return apiRequest<CodTripDetail>(`/cash-on-delivery/handovers/${handoverId}/reject`, {
    method: 'POST', companyId, body: { version, reason },
  })
}

// --- client-side rules ------------------------------------------------------------------

/** Un importe escrito con coma o punto: > 0 y con dos decimales como mucho; `null` si no vale. */
export function parseMoney(value: string): number | null {
  const trimmed = value.trim().replace(',', '.')
  if (!/^\d+(\.\d{1,2})?$/.test(trimmed)) return null
  const parsed = Number(trimmed)
  return parsed > 0 ? parsed : null
}

/** Redondeo a céntimos, para comparar sin que 0.1 + 0.2 diga que se cobró de más. */
export function cents(value: number): number {
  return Math.round(value * 100)
}
