import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Query, Schemas } from './schemas'

//
// Retroalimentación de viajes (fase 1): lo que el GPS y los horarios dicen de cómo se ejecutó un viaje
// — detenciones, tránsito lento, esperas, salidas tardías, paradas fuera de orden, llegadas sin marcar y
// ubicaciones de clientes a verificar. Todo es **informativo**: ningún hallazgo mueve el estado de un
// viaje ni de una parada (ADR-007). Lectura: `monitoring.transport:read`; recalcular: `planning.trip:execute`.
//

/** El enum `ExecutionFindingType` del backend. */
export type ExecutionFindingType = Schemas['ExecutionReviewViewsFinding']['type']

export const EXECUTION_FINDING_TYPES: readonly ExecutionFindingType[] = [
  'LONG_STOP', 'SLOW_MOVEMENT', 'CUSTOMER_WAIT', 'DEPOT_DELAY', 'OUT_OF_SEQUENCE', 'ARRIVAL_NOT_MARKED',
  'LOCATION_MISMATCH',
]

export type ExecutionFindingSeverity = Schemas['ExecutionReviewViewsFinding']['severity']

export type GpsQuality = Schemas['ExecutionReviewViewsGps']['quality']

/** `id` es null mientras la revisión es provisional (calculada en el momento, no guardada). */
export type ExecutionFinding = Schemas['ExecutionReviewViewsFinding']

export type ExecutionReviewGps = Schemas['ExecutionReviewViewsGps']

/** `provisional`: calculada ahora (viaje en ruta, o cerrado y aún no guardado por el proceso nocturno). */
export type TripExecutionReview = Schemas['ExecutionReviewViewsTripReview']

export type ExecutionFindingRow = Schemas['ExecutionReviewViewsFindingRow']

export type ExecutionFindingPage = PageResponse<ExecutionFindingRow>

/**
 * Un transportista o un conductor, o el total. `countsByType` trae todos los tipos, con cero los que no hubo: el
 * contrato publica un mapa de claves libres, así que aquí se cierran con el enum.
 */
export type ExecutionSummaryRow = Omit<Schemas['ExecutionReviewViewsSummaryRow'], 'countsByType'> & {
  countsByType: Record<ExecutionFindingType, number>
}

export type ExecutionSummaryView = Omit<Schemas['ExecutionReviewViewsSummary'], 'rows' | 'totals'> & {
  rows: ExecutionSummaryRow[]
  totals: ExecutionSummaryRow
}

export type ExecutionSummaryGroupBy = 'CARRIER' | 'DRIVER'

/** Con `suggestedLatitude`, la ubicación registrada parece estar mal: es la posición típica real de las llegadas. */
export type ExecutionLocationRow = Schemas['ExecutionReviewViewsLocationRow']

export type ExecutionFindingFilters = Omit<
  Query<'/planning/execution-review/findings'>, 'page' | 'size' | 'sort' | 'type'
> & {
  /** `''`: todos. */
  type?: ExecutionFindingType | ''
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
