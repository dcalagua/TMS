import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { WithholdingKind } from './settlementApi'
import type { Schemas } from './schemas'

//
// Provisiones de flete (migración V65, ADR-023 §1): la obligación con el transportista entre el
// servicio y la factura. Nace al despachar (o al entregar, según la empresa), se ajusta al costo
// real cerrado, se consume al aprobar la factura y la revierte una persona. TMS no mueve dinero:
// el asiento es un archivo para el ERP.
//

export type AccrualStatus = AccrualSummaryView['status']
export const ACCRUAL_STATUSES: readonly AccrualStatus[] = ['OPEN', 'PARTIALLY_SETTLED', 'SETTLED', 'REVERSED']

export type AccrualBasis = AccrualSummaryView['basis']
export type AccrualEntryType = AccrualEntryView['entryType']
export type UnaccruedReason = UnaccruedTripRow['reason']

/**
 * The backend's `GlConcept` enum (ADR-027: sin conceptos de un país). `WITHHOLDING_PAYABLE` lleva además la
 * clase de retención: una cuenta para la detracción y otra para la retención, o una para todas.
 */
export type GlConcept = GlAccountMappingView['concept']
export const GL_CONCEPTS: readonly GlConcept[] = [
  'FREIGHT_EXPENSE', 'FREIGHT_ACCRUAL', 'CARRIER_PAYABLE', 'VAT_CREDIT', 'WITHHOLDING_PAYABLE',
]
export type GlScopeType = GlAccountMappingView['scopeType']

/**
 * The backend's `AccrualSummaryView` record, generated from its contract. `balance` es negativo cuando se facturó por
 * encima de lo provisionado.
 */
export type AccrualSummaryView = Schemas['AccrualSummaryView']

/** The backend's `AccrualEntryView`: `amount` con signo, lo que el movimiento hizo al saldo. */
export type AccrualEntryView = Schemas['AccrualEntryView']

export type AccrualView = Schemas['AccrualView']

export type AccrualAgingRow = Schemas['AccrualAgingViewRow']

export type AccrualAgingView = Schemas['AccrualAgingView']

export type UnaccruedTripRow = Schemas['UnaccruedTripsViewRow']

export type UnaccruedTripsView = Schemas['UnaccruedTripsView']

export type AccrualJournalRow = Schemas['AccrualJournalViewRow']

/** The backend's `AccrualJournalView`. `warnings` nombra cada concepto sin cuenta: la cuenta queda vacía, nunca inventada. */
export type AccrualJournalView = Schemas['AccrualJournalView']

/** `failed`: trips whose accrual failed in this pass (logged server-side; the next pass retries them). */
export type AccrualSweepResult = Schemas['AccrualSweepResult']

/** `withholdingKind` sólo en `WITHHOLDING_PAYABLE`; null = toda retención sin cuenta propia. */
export type GlAccountMappingView = Schemas['GlAccountMappingView']

export interface GlAccountMappingRequest {
  concept: GlConcept
  withholdingKind?: WithholdingKind | null
  scopeType?: GlScopeType
  scopeId?: string | null
  accountCode: string
  costCenterCode?: string | null
}

export interface AccrualListParams {
  page?: number
  size?: number
  /** Mes del servicio, `YYYY-MM`. */
  period?: string
  carrierId?: string
  currency?: string
  status?: AccrualStatus
}

export function fetchAccruals(
  companyId: string, params: AccrualListParams = {}, signal?: AbortSignal,
): Promise<PageResponse<AccrualSummaryView>> {
  return apiRequest<PageResponse<AccrualSummaryView>>('/settlement/accruals', {
    companyId,
    signal,
    query: {
      page: params.page ?? 0,
      size: params.size ?? 25,
      ...(params.period ? { period: params.period } : {}),
      ...(params.carrierId ? { carrierId: params.carrierId } : {}),
      ...(params.currency ? { currency: params.currency } : {}),
      ...(params.status ? { status: params.status } : {}),
    },
  })
}

export function fetchAccrual(companyId: string, id: string, signal?: AbortSignal): Promise<AccrualView> {
  return apiRequest<AccrualView>(`/settlement/accruals/${id}`, { companyId, signal })
}

export function reverseAccrual(companyId: string, id: string, reason: string): Promise<AccrualView> {
  return apiRequest<AccrualView>(`/settlement/accruals/${id}/reverse`, {
    method: 'POST', companyId, body: { reason },
  })
}

export function fetchAccrualAging(companyId: string, asOf?: string, signal?: AbortSignal): Promise<AccrualAgingView> {
  return apiRequest<AccrualAgingView>('/settlement/accruals/aging', {
    companyId, signal, query: asOf ? { asOf } : {},
  })
}

export function fetchUnaccruedTrips(
  companyId: string, from: string, to: string, signal?: AbortSignal,
): Promise<UnaccruedTripsView> {
  return apiRequest<UnaccruedTripsView>('/settlement/accruals/unaccrued', { companyId, signal, query: { from, to } })
}

export function sweepAccruals(companyId: string, from: string, to: string): Promise<AccrualSweepResult> {
  return apiRequest<AccrualSweepResult>('/settlement/accruals/sweep', { method: 'POST', companyId, query: { from, to } })
}

export function fetchAccrualJournal(companyId: string, period: string, signal?: AbortSignal): Promise<AccrualJournalView> {
  return apiRequest<AccrualJournalView>('/settlement/accruals/journal', {
    companyId, signal, query: { period, format: 'JSON' },
  })
}

export function downloadAccrualJournalCsv(companyId: string, period: string): Promise<DownloadedFile> {
  return apiDownload('/settlement/accruals/journal', { companyId, query: { period, format: 'CSV' } })
}

export function fetchGlMappings(
  companyId: string, includeInactive = false, signal?: AbortSignal,
): Promise<GlAccountMappingView[]> {
  return apiRequest<GlAccountMappingView[]>('/settlement/gl-mappings', { companyId, signal, query: { includeInactive } })
}

export function createGlMapping(companyId: string, request: GlAccountMappingRequest): Promise<GlAccountMappingView> {
  return apiRequest<GlAccountMappingView>('/settlement/gl-mappings', { method: 'POST', companyId, body: request })
}

export function updateGlMapping(
  companyId: string, id: string, request: GlAccountMappingRequest,
): Promise<GlAccountMappingView> {
  return apiRequest<GlAccountMappingView>(`/settlement/gl-mappings/${id}`, { method: 'PUT', companyId, body: request })
}

export function deactivateGlMapping(companyId: string, id: string): Promise<GlAccountMappingView> {
  return apiRequest<GlAccountMappingView>(`/settlement/gl-mappings/${id}/deactivate`, { method: 'POST', companyId })
}
