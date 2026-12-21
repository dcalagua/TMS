import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Query, Schemas } from './schemas'

/** The backend's `VehicleAvailabilityStatus` enum, as `VehicleView` publishes it. */
export type VehicleAvailabilityStatus = Schemas['VehicleView']['availabilityStatus']

export const VEHICLE_AVAILABILITY_STATUSES: VehicleAvailabilityStatus[] = [
  'AVAILABLE', 'IN_MAINTENANCE', 'OUT_OF_SERVICE',
]

/**
 * The backend's `VehicleView` record, generated from its contract. `effective*` fields are already resolved
 * server-side by `EffectiveCapacityResolver` (vehicle override first, otherwise the vehicle type's default) -
 * the frontend never re-implements that rule.
 */
export type VehicleView = Schemas['VehicleView']

/** The backend's `VehicleRequest` record, generated from its contract - shared shape for create and update. */
export type VehicleRequest = Schemas['VehicleRequest']

export type VehicleListParams = Query<'/fleet/vehicles'> & { companyId: string; signal?: AbortSignal }

export function fetchVehicles(params: VehicleListParams): Promise<PageResponse<VehicleView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<VehicleView>>('/fleet/vehicles', { companyId, signal, query })
}

export function fetchVehicle(companyId: string, id: string, signal?: AbortSignal): Promise<VehicleView> {
  return apiRequest<VehicleView>(`/fleet/vehicles/${id}`, { companyId, signal })
}

export function createVehicle(companyId: string, request: VehicleRequest): Promise<VehicleView> {
  return apiRequest<VehicleView>('/fleet/vehicles', { method: 'POST', companyId, body: request })
}

export function updateVehicle(companyId: string, id: string, request: VehicleRequest): Promise<VehicleView> {
  return apiRequest<VehicleView>(`/fleet/vehicles/${id}`, { method: 'PUT', companyId, body: request })
}

export function activateVehicle(companyId: string, id: string): Promise<VehicleView> {
  return apiRequest<VehicleView>(`/fleet/vehicles/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateVehicle(companyId: string, id: string): Promise<VehicleView> {
  return apiRequest<VehicleView>(`/fleet/vehicles/${id}/deactivate`, { method: 'POST', companyId })
}

// --- bulk import -----------------------------------------------------------------------

/** The `VehicleImportController`'s `@RequestMapping` - shared by template/preview/apply. */
export const VEHICLE_IMPORT_BASE_PATH = '/fleet/vehicles/import'

/**
 * The backend's `VehicleImportPreview` record, generated from its contract. A `REJECTED` row carries what could be read of it, so
 * its identifying fields may be null: that is often exactly why it was rejected.
 */
export type VehicleImportPreview = Schemas['VehicleImportPreview']
