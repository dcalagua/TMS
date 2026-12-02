import { apiRequest } from './httpClient'

//
// Mapa en vivo (ADR-033): los viajes en ruta, su última posición y cómo van contra la ventana de su
// próxima parada. Solo lectura, permiso `monitoring.transport:read`. La pantalla lo consulta cada
// `refreshSeconds` (sin canal push: Supabase Realtime sigue diferido). Una posición informa y nunca
// mueve un ciclo de vida (ADR-007).
//

/** El color del marcador. `LATE` gana a `NO_SIGNAL`, y `NO_SIGNAL` al horario. */
export type LiveMarkerState = 'ON_TIME' | 'AT_RISK' | 'LATE' | 'NO_SIGNAL' | 'UNKNOWN'
export type LiveSignal = 'LIVE' | 'STALE' | 'NONE'
export type LiveScheduleState = 'ON_TIME' | 'AT_RISK' | 'LATE' | 'UNKNOWN'
/** De dónde sale la hora estimada: la última posición, el plan (ADR-011) o la llegada ya registrada. */
export type LiveEtaBasis = 'LIVE_POSITION' | 'PLAN' | 'AT_STOP'

export const LIVE_MARKER_STATES: LiveMarkerState[] = ['ON_TIME', 'AT_RISK', 'LATE', 'NO_SIGNAL', 'UNKNOWN']

/** Mirrors `LiveFleetView.Position`. */
export interface LivePosition {
  latitude: number
  longitude: number
  recordedAt: string
  /** `carrier-portal`, `demo-simulator` o el de un proveedor de GPS. */
  source: string
  speedKph: number | null
  headingDegrees: number | null
  ageSeconds: number
}

/** Mirrors `LiveFleetView.NextStop`. */
export interface LiveNextStop {
  stopId: string
  sequence: number
  name: string | null
  latitude: number | null
  longitude: number | null
  executionStatus: string
  windowStart: string | null
  windowEnd: string | null
  etaAt: string | null
  etaBasis: LiveEtaBasis | null
  etaSource: string | null
  minutesLate: number
}

/** Mirrors `LiveFleetView.Vehicle`. */
export interface LiveVehicle {
  tripId: string
  shipmentNumber: string
  tripStatus: string
  carrierId: string | null
  carrierName: string | null
  vehiclePlate: string | null
  driverName: string | null
  departedAt: string | null
  state: LiveMarkerState
  signal: LiveSignal
  scheduleState: LiveScheduleState
  position: LivePosition | null
  nextStop: LiveNextStop | null
  stopsDone: number
  stopsTotal: number
  openIncidents: number
  /** El camión tiene GPS propio (un equipo asignado en una conexión activa). Opcional en respuestas antiguas. */
  vehicleHasGps?: boolean
  /**
   * Retroalimentación de viajes: desde cuándo el camión no se mueve, solo cuando lleva 15 min o más
   * detenido lejos de una parada en atención. Opcional en respuestas antiguas.
   */
  stoppedSince?: string | null
  stoppedMinutes?: number | null
}

export interface LiveFleetTotals {
  total: number
  onTime: number
  atRisk: number
  late: number
  noSignal: number
  unknown: number
}

/** Mirrors `LiveFleetView`. */
export interface LiveFleet {
  generatedAt: string
  staleAfterSeconds: number
  refreshSeconds: number
  totals: LiveFleetTotals
  vehicles: LiveVehicle[]
}

export interface LivePlace {
  name: string | null
  latitude: number | null
  longitude: number | null
}

export interface LiveStop {
  stopId: string
  sequence: number
  name: string | null
  address: string | null
  latitude: number | null
  longitude: number | null
  executionStatus: string
  windowStart: string | null
  windowEnd: string | null
  plannedEtaAt: string | null
  actualArrivalAt: string | null
  actualDepartureAt: string | null
}

export interface LiveTrackPoint {
  latitude: number
  longitude: number
  recordedAt: string
  source: string
}

export interface LiveOrderRef {
  orderId: string
  orderNumber: string
  customerName: string | null
}

/** Mirrors `LiveFleetView.TripDetail`. */
export interface LiveTripDetail {
  vehicle: LiveVehicle
  origin: LivePlace | null
  stops: LiveStop[]
  track: LiveTrackPoint[]
  nextStopOrders: LiveOrderRef[]
}

export const liveFleetKey = (companyId: string) => ['live-fleet', companyId] as const
export const liveFleetTripKey = (companyId: string, tripId: string) => ['live-fleet', companyId, tripId] as const

export function fetchLiveFleet(companyId: string, signal?: AbortSignal): Promise<LiveFleet> {
  return apiRequest<LiveFleet>('/monitoring/live-fleet', { companyId, signal })
}

export function fetchLiveFleetTrip(companyId: string, tripId: string, signal?: AbortSignal): Promise<LiveTripDetail> {
  return apiRequest<LiveTripDetail>(`/monitoring/live-fleet/${tripId}`, { companyId, signal })
}
