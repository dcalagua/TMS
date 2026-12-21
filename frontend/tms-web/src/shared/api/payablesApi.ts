import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// Cuentas por pagar (fase 65): el estado de pago de cada factura aprobada y exportada. TMS no
// mueve dinero: registra lo que el ERP pagó (por integración) o lo que una persona transcribe, y
// en ese caso el pago manual es una solicitud que **otra** persona confirma (cuatro ojos).
//

/** Las acciones que el servidor deja hacer sobre la factura. La pantalla las pinta, no las deduce. */
export type PayableAction = PayableView['allowedActions'][number]

export type PaymentSource = PaymentView['source']

export type PaymentRequestStatus = PaymentRequestView['status']

/** The backend's `AgingBucket` enum, en el orden en que el servidor los devuelve. */
export type AgingBucket = PayableAgingView['buckets'][number]
export const AGING_BUCKETS: readonly AgingBucket[] = [
  'NOT_DUE', 'DAYS_1_30', 'DAYS_31_60', 'DAYS_61_90', 'DAYS_OVER_90', 'NO_DUE_DATE',
]

/**
 * Un pago aplicado. `recordedBy`/`confirmedBy` son ids de usuario; null cuando lo trajo la integración. `withholdings`
 * es lo depositado o retenido aparte, con su comprobante, tal como lo informó el pago.
 */
export type PaymentView = Schemas['PayableViewPaymentView']

/** Un pago manual a la espera del segundo par de ojos, o ya decidido. */
export type PaymentRequestView = Schemas['PayableViewPaymentRequestView']

/**
 * The backend's `PayableView` record, generated from its contract. `openBalance` es lo que queda por pagar de
 * `payableAmount` (neto menos todas las retenciones, ADR-027). `daysOverdue` null = no vencida o sin vencimiento.
 */
export type PayableView = Schemas['PayableView']

/**
 * El cuerpo de una solicitud de pago manual. La moneda es la de la factura.
 *
 * - `withholdings`: Sólo retenciones que la factura lleva; su comprobante queda en la factura al confirmar.
 */
export type PaymentRequestInput = Schemas['PayableRequestsManualPaymentRequest']

/** Una solicitud pendiente en la bandeja de quien confirma. */
export type PendingPaymentRequestRow = Schemas['PayableReportViewsPendingPaymentRequestView']

/** Una fila de vencimientos. `daysToDue` negativo = vencida hace tantos días. */
export type DuePayableRow = Schemas['PayableReportViewsDuePayableView']

/** The server fills every bucket. A `Map` is published with free keys: the enum closes them. */
export type AgingAmounts = Record<AgingBucket, number>

export type PayableAgingTotal = Omit<Schemas['PayableReportViewsAgingTotal'], 'amounts'> & { amounts: AgingAmounts }

export type PayableAgingCarrierRow = Omit<Schemas['PayableReportViewsAgingCarrier'], 'amounts'> & {
  amounts: AgingAmounts
}

/** Saldo abierto por tramo de vencimiento. Cada moneda va aparte: TMS no convierte. */
export type PayableAgingView = Omit<Schemas['PayableReportViewsAgingView'], 'totals' | 'carriers'> & {
  totals: PayableAgingTotal[]
  carriers: PayableAgingCarrierRow[]
}

export type PayableSummaryCurrency = Schemas['PayableReportViewsCurrencySummary']

/** Lo que la torre de control pinta: vencido, por vencer en `dueSoonDays` y pagos por confirmar. */
export type PayableSummaryView = Schemas['PayableReportViewsSummaryView']

const BASE = '/settlement/payables'

/** `settlement.invoice:read`. */
export function fetchPayable(companyId: string, invoiceId: string, signal?: AbortSignal): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}`, { companyId, signal })
}

/** `settlement.payment:record`. */
export function schedulePayable(companyId: string, invoiceId: string, scheduledPaymentDate: string): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}/schedule`, {
    method: 'POST', companyId, body: { scheduledPaymentDate } satisfies Schemas['PayableRequestsScheduleRequest'],
  })
}

/** `settlement.payment:record`. Retener exige motivo. */
export function holdPayable(companyId: string, invoiceId: string, reason: string): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}/hold`, {
    method: 'POST', companyId, body: { reason } satisfies Schemas['PayableRequestsReasonRequest'],
  })
}

/** `settlement.payment:record`. Liberar también exige motivo. */
export function releasePayable(companyId: string, invoiceId: string, reason: string): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}/release`, {
    method: 'POST', companyId, body: { reason } satisfies Schemas['PayableRequestsReasonRequest'],
  })
}

/**
 * `settlement.payment:record`. Sólo propone el pago: no cuenta hasta que otra persona lo confirme.
 * 422 `payment-exceeds-balance` / `payment-currency-mismatch` traen su `detail`.
 */
export function requestPayment(companyId: string, invoiceId: string, input: PaymentRequestInput): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}/payment-requests`, { method: 'POST', companyId, body: input })
}

/** `settlement.payment:confirm`. 409 si quien confirma es quien lo pidió. */
export function confirmPaymentRequest(companyId: string, invoiceId: string, requestId: string): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}/payment-requests/${requestId}/confirm`, { method: 'POST', companyId })
}

/** `settlement.payment:confirm`. */
export function rejectPaymentRequest(
  companyId: string, invoiceId: string, requestId: string, comment: string,
): Promise<PayableView> {
  return apiRequest<PayableView>(`${BASE}/${invoiceId}/payment-requests/${requestId}/reject`, {
    method: 'POST', companyId, body: { comment } satisfies Schemas['PayableRequestsDecisionRequest'],
  })
}

export function fetchPendingPaymentRequests(companyId: string, signal?: AbortSignal): Promise<PendingPaymentRequestRow[]> {
  return apiRequest<PendingPaymentRequestRow[]>(`${BASE}/payment-requests`, { companyId, signal })
}

/** Lo que vence en los próximos `within` días, más lo ya vencido, por fecha de vencimiento. */
export function fetchDuePayables(
  companyId: string, params: { within: number; carrierId?: string }, signal?: AbortSignal,
): Promise<DuePayableRow[]> {
  return apiRequest<DuePayableRow[]>(`${BASE}/due`, {
    companyId,
    signal,
    query: { within: params.within, ...(params.carrierId ? { carrierId: params.carrierId } : {}) },
  })
}

export function fetchPayableAging(companyId: string, asOf?: string, signal?: AbortSignal): Promise<PayableAgingView> {
  return apiRequest<PayableAgingView>(`${BASE}/aging`, { companyId, signal, query: asOf ? { asOf } : {} })
}

export function fetchPayableSummary(companyId: string, signal?: AbortSignal): Promise<PayableSummaryView> {
  return apiRequest<PayableSummaryView>(`${BASE}/summary`, { companyId, signal })
}
