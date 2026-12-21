import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// Scorecard de conductores (ADR-041 §2): por conductor —y su transportista— cómo atendió sus paradas
// en un rango de días operativos. Como el de transportistas, **nada se divide en el navegador**: un
// porcentaje `null` es "no hubo denominador" y se pinta «—», nunca 0%. `cod` llega `null` para quien no
// puede ver la cobranza (`settlement.invoice:read`).
//

/** Cuántas veces una parada fallida tuvo un incidente de este tipo (`TripExceptionType`). */
export type DriverFailureReason = Schemas['DriverScorecardViewFailureReasonCount']

export type DriverCodFigures = Schemas['DriverScorecardViewCodFigure']

/** Una fila. `carrierId` null = flota propia. */
export type DriverScoreRow = Schemas['DriverScorecardViewDriverRow']

export type CarrierDriverRollup = Schemas['DriverScorecardViewCarrierRollup']

export type DriverScorecardView = Schemas['DriverScorecardView']

export type DriverScorecardTrip = Schemas['DriverScorecardViewTripRow']

export type DriverScorecardTripsView = Schemas['DriverScorecardViewTripsView']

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
