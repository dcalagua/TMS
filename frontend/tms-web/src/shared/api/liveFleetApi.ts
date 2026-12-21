import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// Mapa en vivo (ADR-033): los viajes en ruta, su última posición y cómo van contra la ventana de su
// próxima parada. Solo lectura, permiso `monitoring.transport:read`. La pantalla lo consulta cada
// `refreshSeconds` (sin canal push: Supabase Realtime sigue diferido). Una posición informa y nunca
// mueve un ciclo de vida (ADR-007).
//

/** El color del marcador. `LATE` gana a `NO_SIGNAL`, y `NO_SIGNAL` al horario. */
export type LiveMarkerState = Schemas['LiveFleetViewVehicle']['state']
export type LiveSignal = Schemas['LiveFleetViewVehicle']['signal']
export type LiveScheduleState = Schemas['LiveFleetViewVehicle']['scheduleState']
/** De dónde sale la hora estimada: la última posición, el plan (ADR-011) o la llegada ya registrada. */
export type LiveEtaBasis = NonNullable<Schemas['LiveFleetViewNextStop']['etaBasis']>

export const LIVE_MARKER_STATES: LiveMarkerState[] = ['ON_TIME', 'AT_RISK', 'LATE', 'NO_SIGNAL', 'UNKNOWN']

/** La última posición. `source`: `carrier-portal`, `demo-simulator` o el de un proveedor de GPS. */
export type LivePosition = Schemas['LiveFleetViewPosition']

/** La primera parada sin resolver. */
export type LiveNextStop = Schemas['LiveFleetViewNextStop']

/**
 * Un viaje en ruta. `vehicleHasGps`: el camión tiene GPS propio (un equipo asignado en una conexión activa).
 * `stoppedSince` (retroalimentación de viajes): desde cuándo no se mueve, solo cuando lleva 15 min o más detenido
 * lejos de una parada en atención.
 */
export type LiveVehicle = Schemas['LiveFleetViewVehicle']

export type LiveFleetTotals = Schemas['LiveFleetViewTotals']

/** El `LiveFleetView` del backend, generado desde su contrato. */
export type LiveFleet = Schemas['LiveFleetView']

export type LivePlace = Schemas['LiveFleetViewPlace']

export type LiveStop = Schemas['LiveFleetViewStop']

export type LiveTrackPoint = Schemas['LiveFleetViewTrackPoint']

export type LiveOrderRef = Schemas['LiveFleetViewOrderRef']

/** Un viaje abierto: el vehículo, sus paradas, el rastro y los pedidos de la próxima parada. */
export type LiveTripDetail = Schemas['LiveFleetViewTripDetail']

export const liveFleetKey = (companyId: string) => ['live-fleet', companyId] as const
export const liveFleetTripKey = (companyId: string, tripId: string) => ['live-fleet', companyId, tripId] as const

export function fetchLiveFleet(companyId: string, signal?: AbortSignal): Promise<LiveFleet> {
  return apiRequest<LiveFleet>('/monitoring/live-fleet', { companyId, signal })
}

export function fetchLiveFleetTrip(companyId: string, tripId: string, signal?: AbortSignal): Promise<LiveTripDetail> {
  return apiRequest<LiveTripDetail>(`/monitoring/live-fleet/${tripId}`, { companyId, signal })
}
