import { apiRequest } from './httpClient'
import type { TripStatus } from './planningApi'

//
// Scorecard de conductores (ADR-041 §2): por conductor —y su transportista— cómo atendió sus paradas
// en un rango de días operativos. Como el de transportistas, **nada se divide en el navegador**: un
// porcentaje `null` es "no hubo denominador" y se pinta «—», nunca 0%. `cod` llega `null` para quien no
// puede ver la cobranza (`settlement.invoice:read`).
//

export interface DriverFailureReason {
  reason: string
  count: number
}

export interface DriverCodFigures {
  currency: string
  orders: number
  due: number
  covered: number
  difference: number
}

export interface DriverScoreRow {
  driverId: string
  driverCode: string | null
  driverName: string | null
  /** `null` = flota propia. */
  carrierId: string | null
  carrierName: string | null
  trips: number
  stops: number
  arrivalsMeasured: number
  arrivalsOnTime: number
  onTimePercent: number | null
  windowsMeasured: number
  windowsHit: number
  inWindowPercent: number | null
  deliveries: number
  delivered: number
  partial: number
  failed: number
  notAttempted: number
  deliverySuccessPercent: number | null
  failureReasons: DriverFailureReason[]
  loadChecks: number
  loadChecksWithDiscrepancy: number
  loadDiscrepancyLines: number
  podHandovers: number
  podWithPhoto: number
  podWithSignature: number
  podComplete: number
  podCompletePercent: number | null
  surveys: number
  surveyAverage: number | null
  kmTripsMeasured: number
  plannedKm: number | null
  drivenKm: number | null
  kmDeviationPercent: number | null
  cod: DriverCodFigures[] | null
  score: number | null
  rank: number | null
}

export interface CarrierDriverRollup {
  carrierId: string | null
  carrierName: string | null
  drivers: number
  trips: number
  stops: number
  onTimePercent: number | null
  inWindowPercent: number | null
  deliverySuccessPercent: number | null
  podCompletePercent: number | null
  surveyAverage: number | null
  score: number | null
}

export interface DriverScorecardView {
  from: string
  to: string
  days: number
  generatedAt: string
  codVisible: boolean
  drivers: DriverScoreRow[]
  carriers: CarrierDriverRollup[]
}

export interface DriverScorecardTrip {
  tripId: string
  shipmentNumber: string
  planningDate: string
  status: TripStatus
  stops: number
  arrivalsMeasured: number
  arrivalsOnTime: number
  delivered: number
  partial: number
  failed: number
  podHandovers: number
  podComplete: number
  plannedKm: number | null
  drivenKm: number | null
  surveyAverage: number | null
  loadDiscrepancy: boolean
}

export interface DriverScorecardTripsView {
  driverId: string
  driverName: string | null
  from: string
  to: string
  truncated: boolean
  trips: DriverScorecardTrip[]
}

export interface DriverScorecardParams {
  companyId: string
  from?: string
  to?: string
  carrierId?: string | null
  signal?: AbortSignal
}

/** `monitoring.transport:read`. */
export function fetchDriverScorecard(params: DriverScorecardParams): Promise<DriverScorecardView> {
  const { companyId, signal, ...query } = params
  return apiRequest<DriverScorecardView>('/reporting/driver-scorecard', { companyId, signal, query })
}

export function fetchDriverScorecardTrips(
  params: Omit<DriverScorecardParams, 'carrierId'> & { driverId: string },
): Promise<DriverScorecardTripsView> {
  const { companyId, signal, ...query } = params
  return apiRequest<DriverScorecardTripsView>('/reporting/driver-scorecard/trips', { companyId, signal, query })
}
