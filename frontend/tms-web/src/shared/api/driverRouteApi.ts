import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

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

export type DriverStopReorderMode = PortalRoute['reorder']['mode']
export type ReorderBlocker = PortalRoute['reorder']['blockers'][number]
export type RouteProvenance = PortalRoute['provenance']
export type StopSequenceProposalStatus = RouteProposal['status']

export type RoutePoint = Schemas['PortalRouteViewPoint']

/** `basis`: LIVE, medida ahora desde el vehículo; PLANNED, la que la oficina dejó estampada. */
export type RouteEta = Schemas['PortalRouteViewEta']

/** `movable`: pendiente y con el viaje en ruta, se puede mover. */
export type RouteStop = Schemas['PortalRouteViewRouteStop']

export type RouteLeg = Schemas['PortalRouteViewLeg']

/** `encoding` es `polyline6`: el algoritmo de Google con 6 decimales. */
export type RouteGeometry = Schemas['PortalRouteViewGeometry']

export type RouteProposal = Schemas['PortalRouteViewProposal']

/**
 * The backend's `PortalRouteView` record, generated from its contract. `geometry` solo viene cuando un proveedor de
 * rutas por calles la dibujó; si no, líneas rectas.
 */
export type PortalRoute = Schemas['PortalRouteView']

export type PreviewRunStop = Schemas['StopSequencePreviewViewRunStop']

export type PreviewRun = Schemas['StopSequencePreviewViewRun']

export type StopSequencePreview = Schemas['StopSequencePreviewView']

export type StopReorderResult = Schemas['StopReorderResultView']

/** `portal.trip:read`. */
export function fetchPortalRoute(companyId: string, tripId: string, signal?: AbortSignal): Promise<PortalRoute> {
  return apiRequest<PortalRoute>(`/portal/trips/${tripId}/route`, { companyId, signal })
}

/** `portal.stop:execute`. No escribe nada. */
export function previewStopSequence(companyId: string, tripId: string, stopIds: string[]): Promise<StopSequencePreview> {
  return apiRequest<StopSequencePreview>(`/portal/trips/${tripId}/stop-sequence/preview`, {
    method: 'POST',
    companyId,
    body: { stopIds } satisfies Schemas['StopSequenceRequest'],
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
    body: { stopIds, tripVersion } satisfies Schemas['StopSequenceRequest'],
  })
}

// --- oficina --------------------------------------------------------------------------------

export type ProposedStop = Schemas['StopSequenceProposalsViewProposedStop']

/** `applicable`: pendiente, viaje en ruta y las paradas pendientes siguen siendo exactamente estas. */
export type StopSequenceProposal = Schemas['StopSequenceProposalsViewProposalView']

export type StopSequenceProposals = Schemas['StopSequenceProposalsView']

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
    body: (version == null ? {} : { version }) satisfies Schemas['StopSequenceDecisionRequest'],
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
    body: { reason } satisfies Schemas['StopSequenceDecisionRequest'],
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
