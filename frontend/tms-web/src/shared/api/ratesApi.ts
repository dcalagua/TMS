import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/** The backend's `RateCardScope` enum, as `RateCardView` publishes it. */
export type RateCardScope = RateCardView['scope']
export const RATE_CARD_SCOPES: readonly RateCardScope[] = ['CARRIER', 'ORIGIN', 'LANE', 'ROUTE']

/**
 * The backend's `RateComponent` enum. An estimate lists them **in the order it is calculated and shown** - which is
 * part of the meaning, not a display preference. See `docs/domain/RATE_ENGINE_V2.md`: the fuel surcharge is a
 * percentage of the linehaul above it and of nothing below it.
 */
export type RateComponent = TripCostComponentView['component']

export type CostComponentStatus = TripCostComponentView['status']
export type CostUnit = NonNullable<TripCostComponentView['unit']>

/** Where a line's quantity came from. */
export type CostQuantitySource = NonNullable<TripCostComponentView['quantitySource']>

/** Why a line could not be calculated. */
export type CostComponentReason = NonNullable<TripCostComponentView['reason']>

/**
 * The backend's `RateCardView` record, generated from its contract.
 *
 * - `destinationId` y su código y nombre: el extremo lejano del carril. Solo para scope LANE (V39).
 * - `fuelSurchargePercent`: porcentaje del flete base, nunca de los accesorios.
 * - `accessorialLabel`: el nombre bajo el que aparece el accesorio. Viaja con el importe o no viaja.
 * - `amountPerLoadingMeter`: por metro lineal de plataforma (V63), piso de las pilas / (ancho de carga x factor de piso).
 */
export type RateCardView = Schemas['RateCardView']

/** Mirrors the backend's `RateCardRequest` record - shared shape for create and update. */
export interface RateCardRequest {
  code: string
  name: string
  carrierId: string
  scope: RateCardScope
  originId?: string | null
  routeId?: string | null
  vehicleTypeId?: string | null
  currency: string
  validFrom: string
  validTo?: string | null
  baseAmount?: number | null
  amountPerKm?: number | null
  amountPerKg?: number | null
  amountPerM3?: number | null
  amountPerPallet?: number | null
  minimumAmount?: number | null
  destinationId?: string | null
  amountPerStop?: number | null
  fuelSurchargePercent?: number | null
  amountPerWaitingHour?: number | null
  tollAmount?: number | null
  accessorialAmount?: number | null
  accessorialLabel?: string | null
  maximumAmount?: number | null
  amountPerLoadingMeter?: number | null
}

export interface RateCardListParams {
  companyId: string
  page?: number
  size?: number
  sort?: string
  code?: string
  name?: string
  carrierId?: string
  scope?: RateCardScope
  vehicleTypeId?: string
  currency?: string
  /** ISO date; keeps only the cards in force that day. */
  onDate?: string
  active?: boolean
  signal?: AbortSignal
}

export function fetchRateCards(params: RateCardListParams): Promise<PageResponse<RateCardView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<RateCardView>>('/rates/rate-cards', { companyId, signal, query })
}

export function createRateCard(companyId: string, request: RateCardRequest): Promise<RateCardView> {
  return apiRequest<RateCardView>('/rates/rate-cards', { method: 'POST', companyId, body: request })
}

export function updateRateCard(companyId: string, id: string, request: RateCardRequest): Promise<RateCardView> {
  return apiRequest<RateCardView>(`/rates/rate-cards/${id}`, { method: 'PUT', companyId, body: request })
}

export function activateRateCard(companyId: string, id: string): Promise<RateCardView> {
  return apiRequest<RateCardView>(`/rates/rate-cards/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateRateCard(companyId: string, id: string): Promise<RateCardView> {
  return apiRequest<RateCardView>(`/rates/rate-cards/${id}/deactivate`, { method: 'POST', companyId })
}

// --- trip cost -------------------------------------------------------------------------

/** The backend's `TripCostComponentView` record - one line of an estimate. */
export type TripCostComponentView = Schemas['TripCostComponentView']

/**
 * The backend's `TripCostView` record.
 *
 * `priced` is false for a trip nobody has costed - the endpoint answers 200 with this shape
 * rather than 404, so the screen renders "not priced yet" instead of an error.
 */
export type TripCostView = Schemas['TripCostView']

/** Mirrors the backend's `ActualCostRequest` record. */
export interface ActualCostRequest {
  amount: number
  /** Required only when the trip has no estimate to inherit a currency from. */
  currency?: string | null
  reference?: string | null
  notes?: string | null
}

export function fetchTripCost(companyId: string, tripId: string, signal?: AbortSignal): Promise<TripCostView> {
  return apiRequest<TripCostView>(`/rates/trips/${tripId}/cost`, { companyId, signal })
}

export function estimateTripCost(companyId: string, tripId: string): Promise<TripCostView> {
  return apiRequest<TripCostView>(`/rates/trips/${tripId}/cost/estimate`, { method: 'POST', companyId })
}

export function recordActualTripCost(
  companyId: string,
  tripId: string,
  request: ActualCostRequest,
): Promise<TripCostView> {
  return apiRequest<TripCostView>(`/rates/trips/${tripId}/cost/actual`, { method: 'PUT', companyId, body: request })
}

export function closeTripCost(companyId: string, tripId: string): Promise<TripCostView> {
  return apiRequest<TripCostView>(`/rates/trips/${tripId}/cost/close`, { method: 'POST', companyId })
}

export function reopenTripCost(companyId: string, tripId: string): Promise<TripCostView> {
  return apiRequest<TripCostView>(`/rates/trips/${tripId}/cost/reopen`, { method: 'POST', companyId })
}
