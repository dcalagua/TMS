import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'

//
// Retroalimentación de viajes (fase 1): lo que el GPS y los horarios dicen de cómo se ejecutó un viaje
// — detenciones, tránsito lento, esperas, salidas tardías, paradas fuera de orden, llegadas sin marcar y
// ubicaciones de clientes a verificar. Todo es **informativo**: ningún hallazgo mueve el estado de un
// viaje ni de una parada (ADR-007). Lectura: `monitoring.transport:read`; recalcular: `planning.trip:execute`.
//

export const EXECUTION_FINDING_TYPES = [
  'LONG_STOP',
  'SLOW_MOVEMENT',
  'CUSTOMER_WAIT',
  'DEPOT_DELAY',
  'OUT_OF_SEQUENCE',
  'ARRIVAL_NOT_MARKED',
  'LOCATION_MISMATCH',
] as const

export type ExecutionFindingType = (typeof EXECUTION_FINDING_TYPES)[number]

export type ExecutionFindingSeverity = 'INFO' | 'WARNING'

export type GpsQuality = 'COMPLETE' | 'PARTIAL' | 'NONE'

export interface ExecutionFinding {
  /** `null` mientras la revisión es provisional (calculada en el momento, no guardada). */
  id: string | null
  type: ExecutionFindingType
  severity: ExecutionFindingSeverity
  stopId: string | null
  stopSequence: number | null
  locationId: string | null
  locationName: string | null
  startedAt: string
  endedAt: string | null
  durationMinutes: number | null
  latitude: number | null
  longitude: number | null
  distanceM: number | null
  expectedMinutes: number | null
  actualMinutes: number | null
  detail: Record<string, unknown>
}

export interface ExecutionReviewGps {
  quality: GpsQuality
  positionCount: number
  coveragePct: number | null
  largestGapMinutes: number | null
}

export interface TripExecutionReview {
  tripId: string
  shipmentNumber: string
  tripStatus: string
  /** Calculada ahora (viaje en ruta, o cerrado y aún no guardado por el proceso nocturno). */
  provisional: boolean
  analyzedAt: string | null
  gps: ExecutionReviewGps
  plannedKm: number | null
  drivenKm: number | null
  findings: ExecutionFinding[]
}

export interface ExecutionFindingRow extends ExecutionFinding {
  tripId: string
  shipmentNumber: string
  carrierId: string | null
  carrierName: string | null
  driverId: string | null
  driverName: string | null
}

export interface ExecutionFindingPage {
  content: ExecutionFindingRow[]
  page: number
  size: number
  totalElements: number
}

export interface ExecutionSummaryRow {
  id: string | null
  name: string | null
  trips: number
  reviewedTrips: number
  tripsWithFindings: number
  countsByType: Partial<Record<ExecutionFindingType, number>>
  minutesLost: number
}

export interface ExecutionSummaryView {
  rows: ExecutionSummaryRow[]
  totals: ExecutionSummaryRow
}

export type ExecutionSummaryGroupBy = 'CARRIER' | 'DRIVER'

export interface ExecutionLocationRow {
  locationId: string
  code: string | null
  name: string | null
  latitude: number | null
  longitude: number | null
  visits: number
  measuredVisits: number
  medianDistanceM: number | null
  mismatchVisits: number
  /** Con valor, la ubicación registrada parece estar mal: es la posición típica real de las llegadas. */
  suggestedLatitude: number | null
  suggestedLongitude: number | null
  plannedServiceMinutes: number | null
  averageServiceMinutes: number | null
}

export interface ExecutionFindingFilters {
  dateFrom?: string
  dateTo?: string
  type?: ExecutionFindingType | ''
  carrierId?: string
  driverId?: string
  locationId?: string
}

/** Quita los filtros vacíos: el servidor lee «sin valor» como «sin filtro». */
function query(filters: Record<string, string | number | boolean | undefined | null>): Record<string, string | number | boolean> {
  const out: Record<string, string | number | boolean> = {}
  for (const [key, value] of Object.entries(filters)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value
  }
  return out
}

export function fetchTripExecutionReview(
  companyId: string, tripId: string, signal?: AbortSignal,
): Promise<TripExecutionReview> {
  return apiRequest<TripExecutionReview>(`/planning/trips/${tripId}/execution-review`, { companyId, signal })
}

/** Recalcula y guarda la revisión del viaje (`planning.trip:execute`). */
export function recomputeTripExecutionReview(companyId: string, tripId: string): Promise<TripExecutionReview> {
  return apiRequest<TripExecutionReview>(`/planning/trips/${tripId}/execution-review/recompute`, {
    companyId, method: 'POST',
  })
}

export function fetchExecutionFindings(
  companyId: string, filters: ExecutionFindingFilters, page: number, size: number, signal?: AbortSignal,
): Promise<ExecutionFindingPage> {
  return apiRequest<ExecutionFindingPage>('/planning/execution-review/findings', {
    companyId, signal, query: query({ ...filters, page, size }),
  })
}

/** Los hallazgos filtrados en CSV; el servidor nombra el archivo. */
export function downloadExecutionFindings(companyId: string, filters: ExecutionFindingFilters): Promise<DownloadedFile> {
  return apiDownload('/planning/execution-review/findings/export', { companyId, query: query({ ...filters }) })
}

export function fetchExecutionSummary(
  companyId: string, range: { dateFrom: string; dateTo: string }, groupBy: ExecutionSummaryGroupBy,
  signal?: AbortSignal,
): Promise<ExecutionSummaryView> {
  return apiRequest<ExecutionSummaryView>('/planning/execution-review/summary', {
    companyId, signal, query: query({ ...range, groupBy }),
  })
}

export function fetchExecutionLocations(
  companyId: string, range: { dateFrom: string; dateTo: string }, onlyIssues: boolean, signal?: AbortSignal,
): Promise<ExecutionLocationRow[]> {
  return apiRequest<ExecutionLocationRow[]>('/planning/execution-review/locations', {
    companyId, signal, query: query({ ...range, onlyIssues }),
  })
}
