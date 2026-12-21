import { apiRequest } from './httpClient'
import type { LocationView } from './locationsApi'
import type { Schemas } from './schemas'

/**
 * Geocodificación del maestro de ubicaciones (migración V79, adenda de ADR-010).
 *
 * Todo pasa por el backend: el navegador nunca habla con el geocodificador. Así el límite de una
 * petición por segundo de Nominatim, el User-Agent y el proveedor elegido son una decisión del
 * servidor, y con la geocodificación apagada (`NONE`, el valor por defecto) las respuestas dicen
 * `available: false` en lugar de fallar.
 */

/** The backend's `GeoSource` enum, as `LocationView` publishes it. */
export type GeoSource = NonNullable<Schemas['LocationView']['geoSource']>

/** The backend's `GeoPrecision` enum, de la más fina a la más gruesa. */
export type GeoPrecision = Schemas['GeocodeCandidate']['precision']

/**
 * The backend's `GeocodeCandidate` record, generated from its contract. `confidence` va de 0 a 1 y sólo es
 * comparable entre candidatos de una misma respuesta.
 */
export type GeocodeCandidate = Schemas['GeocodeCandidate']

/** The backend's `GeocodePreviewView` record, generated from its contract. */
export type GeocodePreview = Schemas['GeocodePreviewView']

export interface GeocodePreviewRequest {
  address?: string | null
  district?: string | null
  province?: string | null
  department?: string | null
  country?: string | null
}

export type GeocodeOutcome = Schemas['GeocodeMissingReportItem']['outcome']
export type GeocodeReason = Schemas['GeocodeMissingReportItem']['reason']

/** The backend's `GeocodeMissingReport.Item` record, generated from its contract. */
export type GeocodeMissingItem = Schemas['GeocodeMissingReportItem']

/**
 * The backend's `GeocodeMissingReport` record, generated from its contract. `nextAfterCode` se devuelve como
 * `afterCode` para seguir con el siguiente lote; null si no queda nada.
 */
export type GeocodeMissingReport = Schemas['GeocodeMissingReport']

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
