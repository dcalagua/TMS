import { apiRequest } from './httpClient'
import type { LocationView } from './locationsApi'

/**
 * Geocodificación del maestro de ubicaciones (migración V79, adenda de ADR-010).
 *
 * Todo pasa por el backend: el navegador nunca habla con el geocodificador. Así el límite de una
 * petición por segundo de Nominatim, el User-Agent y el proveedor elegido son una decisión del
 * servidor, y con la geocodificación apagada (`NONE`, el valor por defecto) las respuestas dicen
 * `available: false` en lugar de fallar.
 */

/** Mirrors `com.ebim.tms.shared.geocoding.GeoSource`. */
export type GeoSource = 'MANUAL' | 'GEOCODED' | 'FIELD_CAPTURED'

/** Mirrors `com.ebim.tms.shared.geocoding.GeoPrecision`, de la más fina a la más gruesa. */
export type GeoPrecision = 'ADDRESS' | 'STREET' | 'LOCALITY' | 'REGION'

/** Mirrors `GeocodeCandidate`. */
export interface GeocodeCandidate {
  latitude: number
  longitude: number
  label: string
  precision: GeoPrecision
  /** De 0 a 1; comparable entre candidatos de una misma respuesta. */
  confidence: number
  provider: string
}

/** Mirrors `GeocodePreviewView`. */
export interface GeocodePreview {
  provider: string
  available: boolean
  status: 'FOUND' | 'NOT_FOUND' | 'UNAVAILABLE'
  query: string
  candidates: GeocodeCandidate[]
}

export interface GeocodePreviewRequest {
  address?: string | null
  district?: string | null
  province?: string | null
  department?: string | null
  country?: string | null
}

export type GeocodeOutcome = 'GEOCODED' | 'AMBIGUOUS' | 'FAILED'
export type GeocodeReason =
  | 'MATCHED' | 'PROVIDER_UNAVAILABLE' | 'NOT_FOUND' | 'NO_ADDRESS' | 'LOW_PRECISION' | 'MULTIPLE_MATCHES'

/** Mirrors `GeocodeMissingReport.Item`. */
export interface GeocodeMissingItem {
  locationId: string
  code: string
  name: string
  outcome: GeocodeOutcome
  reason: GeocodeReason
  candidate: GeocodeCandidate | null
  candidateCount: number
}

/** Mirrors `GeocodeMissingReport`. */
export interface GeocodeMissingReport {
  provider: string
  available: boolean
  examined: number
  geocoded: number
  ambiguous: number
  failed: number
  items: GeocodeMissingItem[]
  /** Se devuelve como `afterCode` para seguir con el siguiente lote; null si no queda nada. */
  nextAfterCode: string | null
  remaining: number
}

export function geocodePreview(companyId: string, request: GeocodePreviewRequest): Promise<GeocodePreview> {
  return apiRequest<GeocodePreview>('/masterdata/locations/geocode-preview', {
    method: 'POST', companyId, body: request,
  })
}

export function applyGeocode(
  companyId: string, id: string, candidate: Pick<GeocodeCandidate, 'latitude' | 'longitude' | 'precision'>,
): Promise<LocationView> {
  return apiRequest<LocationView>(`/masterdata/locations/${id}/geocode`, {
    method: 'POST', companyId,
    body: { latitude: candidate.latitude, longitude: candidate.longitude, precision: candidate.precision },
  })
}

export function geocodeMissing(
  companyId: string, request: { limit?: number; afterCode?: string | null } = {},
): Promise<GeocodeMissingReport> {
  return apiRequest<GeocodeMissingReport>('/masterdata/locations/geocode-missing', {
    method: 'POST', companyId, body: request,
  })
}
