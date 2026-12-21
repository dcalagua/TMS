import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

/**
 * The backend's `UnavailabilityReason` (migración V42), split by resource: each list is checked against the enum.
 *
 * Cada motivo describe **un** tipo de recurso, y el backend rechaza la combinación equivocada:
 * un camión de vacaciones y un conductor en reparación son ambos absurdos. `OTHER` describe los
 * dos, porque una operación siempre tiene un motivo que nadie anticipó.
 */
export const VEHICLE_UNAVAILABILITY_REASONS = [
  'MAINTENANCE', 'REPAIR', 'INSPECTION', 'OTHER',
] as const satisfies readonly UnavailabilityReason[]
export const DRIVER_UNAVAILABILITY_REASONS = [
  'ABSENCE', 'HOLIDAY', 'TRAINING', 'MEDICAL', 'OTHER',
] as const satisfies readonly UnavailabilityReason[]

export type VehicleUnavailabilityReason = (typeof VEHICLE_UNAVAILABILITY_REASONS)[number]
export type DriverUnavailabilityReason = (typeof DRIVER_UNAVAILABILITY_REASONS)[number]

/** The backend's `UnavailabilityReason` enum: el motivo de un bloqueo, sea de vehículo o de conductor. */
export type UnavailabilityReason = Schemas['UnavailabilityView']['reason']

/**
 * The backend's `UnavailabilityView` record, generated from its contract. Exactamente uno de `vehicleId` y
 * `driverId` viene informado. Las horas son instantes absolutos (ISO-8601 con offset): "libre el martes que
 * viene", no "libre los martes". `endsAt` es exclusivo, igual que el rango del constraint: un camión que sale
 * del taller a las 12:00 está libre a las 12:00.
 */
export type UnavailabilityView = Schemas['UnavailabilityView']

export type UnavailabilityRequest = Schemas['UnavailabilityRequest']

/**
 * The backend's `DriverShiftView` record, generated from its contract. Horas **locales del depósito**: el backend
 * las guarda como minutos desde la medianoche local, no como un `time`, para que ninguna zona horaria las desplace.
 */
export type DriverShiftView = Schemas['DriverShiftView']

export type DriverShiftRequest = Schemas['DriverShiftRequest']

export function listVehicleUnavailability(companyId: string, vehicleId: string): Promise<UnavailabilityView[]> {
  return apiRequest<UnavailabilityView[]>(`/fleet/vehicles/${vehicleId}/unavailability`, { companyId })
}

export function blockVehicle(
  companyId: string, vehicleId: string, request: UnavailabilityRequest,
): Promise<UnavailabilityView> {
  return apiRequest<UnavailabilityView>(`/fleet/vehicles/${vehicleId}/unavailability`, {
    method: 'POST', companyId, body: request,
  })
}

export function releaseVehicle(companyId: string, vehicleId: string, blockId: string): Promise<void> {
  return apiRequest<void>(`/fleet/vehicles/${vehicleId}/unavailability/${blockId}`, {
    method: 'DELETE', companyId,
  })
}

export function listDriverUnavailability(companyId: string, driverId: string): Promise<UnavailabilityView[]> {
  return apiRequest<UnavailabilityView[]>(`/fleet/drivers/${driverId}/unavailability`, { companyId })
}

export function blockDriver(
  companyId: string, driverId: string, request: UnavailabilityRequest,
): Promise<UnavailabilityView> {
  return apiRequest<UnavailabilityView>(`/fleet/drivers/${driverId}/unavailability`, {
    method: 'POST', companyId, body: request,
  })
}

export function releaseDriver(companyId: string, driverId: string, blockId: string): Promise<void> {
  return apiRequest<void>(`/fleet/drivers/${driverId}/unavailability/${blockId}`, {
    method: 'DELETE', companyId,
  })
}

export function listDriverShifts(companyId: string, driverId: string): Promise<DriverShiftView[]> {
  return apiRequest<DriverShiftView[]>(`/fleet/drivers/${driverId}/shifts`, { companyId })
}

export function setDriverShift(
  companyId: string, driverId: string, request: DriverShiftRequest,
): Promise<DriverShiftView> {
  return apiRequest<DriverShiftView>(`/fleet/drivers/${driverId}/shifts`, {
    method: 'PUT', companyId, body: request,
  })
}

export function clearDriverShift(companyId: string, driverId: string, shiftId: string): Promise<void> {
  return apiRequest<void>(`/fleet/drivers/${driverId}/shifts/${shiftId}`, { method: 'DELETE', companyId })
}
