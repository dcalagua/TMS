import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Query, Schemas } from './schemas'

/** The backend's `VehicleBodyType` enum, as `VehicleTypeView` publishes it. */
export type VehicleBodyType = NonNullable<Schemas['VehicleTypeView']['bodyType']>

export const VEHICLE_BODY_TYPES: VehicleBodyType[] = [
  'DRY_VAN', 'REFRIGERATED', 'FLATBED', 'TANKER', 'CONTAINER', 'CURTAIN_SIDER', 'OTHER',
]

/**
 * The backend's `VehicleTypeView` record, generated from its contract. Units are explicit in every field name -
 * never mixed. `loadFloorFillFactor` (V62): parte de largo × ancho que una carga puede cubrir; null = el de la
 * empresa, o el del despliegue. `fuelType` (V73): con qué combustible se midió el factor.
 * `emissionFactorKgCo2ePerKm` (V73): kg CO₂e por km; null = sus viajes no tienen huella («sin datos»), nunca cero.
 */
export type VehicleTypeView = Schemas['VehicleTypeView']

/**
 * The backend's `VehicleTypeRequest` record, generated from its contract - shared shape for create and update.
 *
 * - `loadFloorFillFactor`: 0 < x ≤ 1. Null: el de la empresa. Enviarlo siempre: un PUT que lo omite lo borra.
 * - `fuelType`: V73. Enviarlos siempre: un PUT que los omite los borra.
 */
export type VehicleTypeRequest = Schemas['VehicleTypeRequest']

export type VehicleTypeListParams = Query<'/fleet/vehicle-types'> & { companyId: string; signal?: AbortSignal }

export function fetchVehicleTypes(params: VehicleTypeListParams): Promise<PageResponse<VehicleTypeView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<VehicleTypeView>>('/fleet/vehicle-types', { companyId, signal, query })
}

export function fetchVehicleType(companyId: string, id: string, signal?: AbortSignal): Promise<VehicleTypeView> {
  return apiRequest<VehicleTypeView>(`/fleet/vehicle-types/${id}`, { companyId, signal })
}

export function createVehicleType(companyId: string, request: VehicleTypeRequest): Promise<VehicleTypeView> {
  return apiRequest<VehicleTypeView>('/fleet/vehicle-types', { method: 'POST', companyId, body: request })
}

export function updateVehicleType(
  companyId: string, id: string, request: VehicleTypeRequest,
): Promise<VehicleTypeView> {
  return apiRequest<VehicleTypeView>(`/fleet/vehicle-types/${id}`, { method: 'PUT', companyId, body: request })
}

export function activateVehicleType(companyId: string, id: string): Promise<VehicleTypeView> {
  return apiRequest<VehicleTypeView>(`/fleet/vehicle-types/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateVehicleType(companyId: string, id: string): Promise<VehicleTypeView> {
  return apiRequest<VehicleTypeView>(`/fleet/vehicle-types/${id}/deactivate`, { method: 'POST', companyId })
}

// --- bulk import -----------------------------------------------------------------------

/** The `VehicleTypeImportController`'s `@RequestMapping` - shared by template/preview/apply. */
export const VEHICLE_TYPE_IMPORT_BASE_PATH = '/fleet/vehicle-types/import'

/**
 * The backend's `VehicleTypeImportPreview` record, generated from its contract. A `REJECTED` row carries what could be read of it, so
 * its identifying fields may be null: that is often exactly why it was rejected.
 */
export type VehicleTypeImportPreview = Schemas['VehicleTypeImportPreview']
