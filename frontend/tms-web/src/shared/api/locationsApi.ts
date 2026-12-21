import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { GeoPrecision, GeoSource } from './geocodingApi'
import type { Schemas } from './schemas'

/** The backend's `LocationType` enum, as `LocationView` publishes it. */
export type LocationType = Schemas['LocationView']['type']

export const LOCATION_TYPES: LocationType[] = [
  'WAREHOUSE', 'DISTRIBUTION_CENTER', 'PLANT', 'HUB', 'STORE', 'CUSTOMER', 'BRANCH', 'DELIVERY_POINT', 'OTHER',
]

/**
 * How a location may be used in a movement - the backend's `LocationRole` enum, as `LocationView`
 * publishes it. Not what the place is: that is `LocationType`.
 *
 * A location may hold both. The same store is the destination of a delivery and the origin of
 * the return, as one record with one address and one pair of coordinates.
 */
export type LocationRole = Schemas['LocationView']['roles'][number]

export const LOCATION_ROLES: LocationRole[] = ['ORIGIN', 'DESTINATION']

/**
 * The backend's `LocationView` record, generated from its contract.
 *
 * - `geofenceRadiusM` (V43): el radio del geocerco en metros, o null cuando no tiene. Sólo lectura aquí: se
 *   configura por su propio endpoint, porque se define una vez al dar de alta el sitio y no se edita cada vez
 *   que alguien corrige una dirección. **ADR-007 sigue en pie**: una posición dentro de este círculo informa a
 *   una persona y no mueve ningún ciclo de vida. La llegada que vale sigue siendo la que registra alguien.
 * - `contactName`, `contactPhone`, `deliveryInstructions` (V75): quién recibe aquí, su teléfono y lo que el
 *   conductor debe saber al llegar. Los ve el transportista en la parada del portal. Los mantiene la oficina:
 *   la API de integración no los manda ni los borra.
 * - `contactEmail` (V86): donde el destinatario recibe los avisos por correo.
 * - `geoSource` (V79): cómo se obtuvieron las coordenadas, o null cuando no consta (ubicaciones anteriores a
 *   V79). `geoPrecision` sólo existe para un punto geocodificado o capturado en campo.
 */
export type LocationView = Schemas['LocationView']

/** Mirrors the backend's `LocationRequest` record - shared shape for create and update. */
export interface LocationRequest {
  code: string
  name: string
  type: LocationType
  roles: LocationRole[]
  address?: string | null
  addressReference?: string | null
  district?: string | null
  province?: string | null
  department?: string | null
  country: string
  timeZone: string
  latitude?: number | null
  longitude?: number | null
  zoneId?: string | null
  serviceTimeMinutes: number
  externalSystem?: string | null
  externalReference?: string | null
  contactName?: string | null
  contactPhone?: string | null
  deliveryInstructions?: string | null
  contactEmail?: string | null
  /** V79: cómo se obtuvieron las coordenadas de esta petición. Omitido, un punto que cambió queda MANUAL. */
  geoSource?: GeoSource | null
  geoPrecision?: GeoPrecision | null
}

export interface LocationListParams {
  companyId: string
  page?: number
  size?: number
  sort?: string
  /** One box over code, name and external reference - the backend searches all three. */
  search?: string
  type?: LocationType
  role?: LocationRole
  zoneId?: string
  active?: boolean
  signal?: AbortSignal
}

export function fetchLocations(params: LocationListParams): Promise<PageResponse<LocationView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<LocationView>>('/masterdata/locations', { companyId, signal, query })
}

export function fetchLocation(companyId: string, id: string, signal?: AbortSignal): Promise<LocationView> {
  return apiRequest<LocationView>(`/masterdata/locations/${id}`, { companyId, signal })
}

export function createLocation(companyId: string, request: LocationRequest): Promise<LocationView> {
  return apiRequest<LocationView>('/masterdata/locations', { method: 'POST', companyId, body: request })
}

export function updateLocation(companyId: string, id: string, request: LocationRequest): Promise<LocationView> {
  return apiRequest<LocationView>(`/masterdata/locations/${id}`, { method: 'PUT', companyId, body: request })
}

export function activateLocation(companyId: string, id: string): Promise<LocationView> {
  return apiRequest<LocationView>(`/masterdata/locations/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateLocation(companyId: string, id: string): Promise<LocationView> {
  return apiRequest<LocationView>(`/masterdata/locations/${id}/deactivate`, { method: 'POST', companyId })
}

// --- bulk import -----------------------------------------------------------------------

/** The `LocationImportController`'s `@RequestMapping` - shared by template/preview/apply. */
export const LOCATION_IMPORT_BASE_PATH = '/masterdata/locations/import'

/**
 * The backend's `LocationImportPreview` record, generated from its contract. A `REJECTED` row carries what could
 * be read of it, so `code`, `name` and `type` may be null: that is often exactly why it was rejected.
 */
export type LocationImportPreview = Schemas['LocationImportPreview']

/**
 * Fija o quita el círculo alrededor de un sitio (migración V43, ADR-011).
 *
 * `radiusMetres` null **borra** el geocerco - por eso viaja en un cuerpo y no como parámetro de
 * consulta, que no podría distinguir "quítalo" de "no lo mandé".
 */
export function setLocationGeofence(
  companyId: string, id: string, radiusMetres: number | null,
): Promise<LocationView> {
  return apiRequest<LocationView>(`/masterdata/locations/${id}/geofence`, {
    method: 'PUT', companyId, body: { radiusMetres },
  })
}
