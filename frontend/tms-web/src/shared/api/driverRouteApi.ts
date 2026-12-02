import { apiRequest } from './httpClient'
import type { PortalTripPhase } from './portalApi'

/**
 * La ruta del conductor en un mapa y el orden de sus paradas pendientes (ADR-045).
 *
 * Portal: `GET /portal/trips/{id}/route`, `POST .../stop-sequence/preview` (no escribe nada) y
 * `PUT .../stop-sequence` con `Idempotency-Key` y `tripVersion`. Oficina:
 * `GET /planning/trips/{id}/stop-sequence-proposals` y `POST .../{proposalId}/approve|reject`.
 *
 * Reordenar es solo en línea: necesita la vista previa del servidor y la versión del viaje, así que no
 * pasa por la cola sin señal del portal.
 */

export type DriverStopReorderMode = 'FREE' | 'APPROVAL' | 'DISABLED'
export type ReorderBlocker = 'DISABLED' | 'NOT_ON_ROAD' | 'FEWER_THAN_TWO_PENDING'
export type RouteProvenance = 'ROAD' | 'ESTIMATE' | 'NONE'
export type StopSequenceProposalStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'SUPERSEDED'

export interface RoutePoint {
  name: string | null
  latitude: number | null
  longitude: number | null
}

export interface RouteEta {
  arrivalAt: string | null
  departureAt: string | null
  source: 'MEASURED_ROUTE' | 'FALLBACK' | null
  missesWindow: boolean
  /** LIVE: medida ahora desde el vehículo. PLANNED: la que la oficina dejó estampada. */
  basis: 'LIVE' | 'PLANNED'
}

export interface RouteStop {
  stopId: string
  sequence: number
  status: 'PENDING' | 'ARRIVED' | 'IN_SERVICE' | 'COMPLETED' | 'SKIPPED' | 'FAILED'
  /** Pendiente y con el viaje en ruta: se puede mover. */
  movable: boolean
  locationCode: string | null
  locationName: string | null
  address: string | null
  latitude: number | null
  longitude: number | null
  windowStart: string | null
  windowEnd: string | null
  contactName: string | null
  contactPhone: string | null
  plannedArrivalAt: string | null
  eta: RouteEta | null
}

export interface RouteLeg {
  fromStopId: string | null
  toStopId: string
  distanceKm: number | null
  travelMinutes: number | null
  provenance: 'ROAD' | 'ESTIMATE' | null
}

export interface RouteGeometry {
  /** `polyline6`: el algoritmo de Google con 6 decimales. */
  encoding: string
  polyline: string
  provider: string
}

export interface RouteProposal {
  id: string
  status: StopSequenceProposalStatus
  stopIds: string[]
  createdAt: string
  decidedAt: string | null
  decisionReason: string | null
}

export interface PortalRoute {
  tripId: string
  shipmentNumber: string
  status: string
  phase: PortalTripPhase
  tripVersion: number
  origin: RoutePoint | null
  stops: RouteStop[]
  position: { latitude: number; longitude: number; recordedAt: string } | null
  start: { source: string; label: string | null; latitude: number | null; longitude: number | null; at: string } | null
  legs: RouteLeg[]
  distanceKm: number
  provenance: RouteProvenance
  /** Solo cuando un proveedor de rutas por calles la dibujó; si no, líneas rectas. */
  geometry: RouteGeometry | null
  sequenceSource: 'OPTIMIZED' | 'MANUAL' | 'DRIVER' | null
  sequenceChangedAt: string | null
  reorder: {
    mode: DriverStopReorderMode
    allowed: boolean
    blockers: ReorderBlocker[]
    requiresApproval: boolean
    proposal: RouteProposal | null
  }
}

export interface PreviewRunStop {
  stopId: string
  sequence: number
  locationName: string | null
  windowStart: string | null
  windowEnd: string | null
  legKm: number | null
  legMinutes: number | null
  etaArrivalAt: string | null
  etaDepartureAt: string | null
  missesWindow: boolean
}

export interface PreviewRun {
  stopIds: string[]
  distanceKm: number
  drivingMinutes: number
  totalMinutes: number
  windowViolations: number
  unscheduledStops: number
  stops: PreviewRunStop[]
}

export interface StopSequencePreview {
  tripId: string
  tripVersion: number
  mode: DriverStopReorderMode
  requiresApproval: boolean
  changed: boolean
  provenance: RouteProvenance
  before: PreviewRun
  after: PreviewRun
  deltaKm: number
  deltaMinutes: number
  windowsNewlyAtRisk: string[]
}

export interface StopReorderResult {
  outcome: 'APPLIED' | 'PROPOSED' | 'REPLAYED'
  proposalId: string | null
  route: PortalRoute
}

/** `portal.trip:read`. */
export function fetchPortalRoute(companyId: string, tripId: string, signal?: AbortSignal): Promise<PortalRoute> {
  return apiRequest<PortalRoute>(`/portal/trips/${tripId}/route`, { companyId, signal })
}

/** `portal.stop:execute`. No escribe nada. */
export function previewStopSequence(companyId: string, tripId: string, stopIds: string[]): Promise<StopSequencePreview> {
  return apiRequest<StopSequencePreview>(`/portal/trips/${tripId}/stop-sequence/preview`, {
    method: 'POST',
    companyId,
    body: { stopIds },
  })
}

/** `portal.stop:execute`. Una sola vez por `idempotencyKey`: un reintento con la misma clave no repite nada. */
export function saveStopSequence(
  companyId: string,
  tripId: string,
  stopIds: string[],
  tripVersion: number,
  idempotencyKey: string,
): Promise<StopReorderResult> {
  return apiRequest<StopReorderResult>(`/portal/trips/${tripId}/stop-sequence`, {
    method: 'PUT',
    companyId,
    headers: { 'Idempotency-Key': idempotencyKey },
    body: { stopIds, tripVersion },
  })
}

// --- oficina --------------------------------------------------------------------------------

export interface ProposedStop {
  stopId: string
  sequence: number
  locationName: string | null
}

export interface StopSequenceProposal {
  id: string
  status: StopSequenceProposalStatus
  proposedByName: string | null
  createdAt: string
  tripVersion: number
  stops: ProposedStop[]
  distanceKmBefore: number | null
  distanceKmAfter: number | null
  windowViolationsBefore: number | null
  windowViolationsAfter: number | null
  decidedByName: string | null
  decidedAt: string | null
  decisionReason: string | null
  /** Pendiente, viaje en ruta y las paradas pendientes siguen siendo exactamente estas. */
  applicable: boolean
}

export interface StopSequenceProposals {
  tripId: string
  shipmentNumber: string
  tripStatus: string
  tripVersion: number
  sequenceSource: 'OPTIMIZED' | 'MANUAL' | 'DRIVER' | null
  sequenceChangedAt: string | null
  sequenceBaselineKm: number | null
  sequenceResultKm: number | null
  proposals: StopSequenceProposal[]
}

export const stopSequenceProposalsKey = (companyId: string, tripId: string) =>
  ['stop-sequence-proposals', companyId, tripId] as const

/** `planning.trip:read`. */
export function fetchStopSequenceProposals(
  companyId: string,
  tripId: string,
  signal?: AbortSignal,
): Promise<StopSequenceProposals> {
  return apiRequest<StopSequenceProposals>(`/planning/trips/${tripId}/stop-sequence-proposals`, { companyId, signal })
}

/** `planning.trip:manage`. Se vuelve a validar contra el viaje de ahora y se aplica, origen DRIVER. */
export function approveStopSequenceProposal(
  companyId: string,
  tripId: string,
  proposalId: string,
  version?: number,
): Promise<StopSequenceProposals> {
  return apiRequest<StopSequenceProposals>(`/planning/trips/${tripId}/stop-sequence-proposals/${proposalId}/approve`, {
    method: 'POST',
    companyId,
    body: version == null ? {} : { version },
  })
}

/** `planning.trip:manage`. El motivo lo lee el conductor en el chat. */
export function rejectStopSequenceProposal(
  companyId: string,
  tripId: string,
  proposalId: string,
  reason: string,
): Promise<StopSequenceProposals> {
  return apiRequest<StopSequenceProposals>(`/planning/trips/${tripId}/stop-sequence-proposals/${proposalId}/reject`, {
    method: 'POST',
    companyId,
    body: { reason },
  })
}

/**
 * Decodifica una polilínea codificada (algoritmo de Google) con `precision` decimales: OSRM la manda en
 * `polyline6`. Devuelve pares [lat, lng].
 */
export function decodePolyline(encoded: string, precision = 6): [number, number][] {
  const factor = 10 ** precision
  const points: [number, number][] = []
  let index = 0
  let lat = 0
  let lng = 0
  while (index < encoded.length) {
    for (const axis of [0, 1]) {
      let result = 0
      let shift = 0
      let byte: number
      do {
        if (index >= encoded.length) return points
        byte = encoded.charCodeAt(index++) - 63
        result |= (byte & 0x1f) << shift
        shift += 5
      } while (byte >= 0x20)
      const delta = result & 1 ? ~(result >> 1) : result >> 1
      if (axis === 0) lat += delta
      else lng += delta
    }
    points.push([lat / factor, lng / factor])
  }
  return points
}

/** «Google Maps»: navegación hasta la parada. */
export function googleMapsUrl(latitude: number, longitude: number): string {
  return `https://www.google.com/maps/dir/?api=1&destination=${latitude},${longitude}`
}

/** «Waze»: navegación hasta la parada. */
export function wazeUrl(latitude: number, longitude: number): string {
  return `https://waze.com/ul?ll=${latitude},${longitude}&navigate=yes`
}

/**
 * «WhatsApp» al contacto de la parada: solo dígitos, como pide wa.me. Un número local de 9 dígitos
 * peruano (empieza en 9) se completa con el 51; cualquier otro se usa como venga. Null sin teléfono.
 */
export function whatsAppUrl(phone: string | null | undefined): string | null {
  if (!phone) return null
  let digits = phone.replace(/\D/g, '')
  if (digits.startsWith('00')) digits = digits.slice(2)
  if (digits.length === 9 && digits.startsWith('9')) digits = `51${digits}`
  return digits.length >= 8 ? `https://wa.me/${digits}` : null
}
