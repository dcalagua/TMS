import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

/** The backend's `TransportCostNature` enum (migración V48). */
export type TransportCostNature = OwnFleetQuoteView['nature']

export type OwnFleetComponent = OwnFleetQuoteLine['component']

/** De dónde salió la cantidad de cada línea. `RESOURCE_DUTY_WINDOW` es ejecución **más** el reposicionamiento (V47). */
export type OwnFleetQuantitySource = NonNullable<OwnFleetQuoteLine['quantitySource']>

/** Por qué falta el total de una estimación que sí existe. */
export type OwnFleetCostReason = OwnFleetQuoteView['blockingReasons'][number]

/**
 * Por qué no hay estimación en absoluto. `NO_PROFILE_IN_FORCE`: nadie configuró tarifas para ese camión. **No es costo
 * cero.**
 */
export type OwnFleetQuoteUnavailable = NonNullable<OwnFleetQuoteView['unavailableReason']>

export type OwnFleetProfileState = OwnFleetCostProfileView['state']

/**
 * The backend's `OwnFleetCostProfileView` record, generated from its contract.
 *
 * Cada tarifa es `null` cuando **el perfil no cobra ese componente**, y `0` cuando lo cobra a cero. No son lo mismo y la
 * pantalla no puede colapsarlos: un `0` escrito donde iba un vacío convierte "no lo modelamos" en "lo modelamos en nada".
 * `needsDistance` dice si este perfil necesita una distancia antes de poder dar un total comparable.
 */
export type OwnFleetCostProfileView = Schemas['OwnFleetCostProfileView']

export type OwnFleetQuoteLine = Schemas['OwnFleetQuoteViewLine']

/**
 * The backend's `OwnFleetQuoteView` record. `nature` es siempre `OWN_FLEET_INTERNAL_COST`: viaja explícito para que nadie
 * lo confunda con un precio.
 *
 * `comparableTotal` es **null cuando falta el insumo de algún componente que el perfil sí cobra.** Nunca un cero en su
 * lugar, y nunca una suma parcial ascendida a total: un plan no debe parecer barato por no poder costear sus propios
 * costos. `partialSubtotal` es lo que suman las líneas calculables: para diagnosticar, jamás para decidir.
 */
export type OwnFleetQuoteView = Schemas['OwnFleetQuoteView']

export interface OwnFleetCostProfileRequest {
  vehicleId?: string | null
  vehicleTypeId?: string | null
  currency: string
  effectiveFrom: string
  effectiveTo?: string | null
  fixedTripAmount?: number | null
  fuelPerKm?: number | null
  driverPerHour?: number | null
  vehiclePerHour?: number | null
  maintenancePerKm?: number | null
  depreciationPerKm?: number | null
  tollAmount?: number | null
  notes?: string | null
}

const BASE = '/costing/own-fleet'

export function listOwnFleetProfiles(companyId: string): Promise<OwnFleetCostProfileView[]> {
  return apiRequest<OwnFleetCostProfileView[]>(`${BASE}/profiles`, { companyId })
}

export function createOwnFleetProfile(
  companyId: string, request: OwnFleetCostProfileRequest,
): Promise<OwnFleetCostProfileView> {
  return apiRequest<OwnFleetCostProfileView>(`${BASE}/profiles`, {
    method: 'POST', companyId, body: request,
  })
}

export function updateOwnFleetProfile(
  companyId: string, id: string, request: OwnFleetCostProfileRequest,
): Promise<OwnFleetCostProfileView> {
  return apiRequest<OwnFleetCostProfileView>(`${BASE}/profiles/${id}`, {
    method: 'PUT', companyId, body: request,
  })
}

export function setOwnFleetProfileActive(
  companyId: string, id: string, active: boolean,
): Promise<OwnFleetCostProfileView> {
  return apiRequest<OwnFleetCostProfileView>(`${BASE}/profiles/${id}/active`, {
    method: 'PUT', companyId, body: { active },
  })
}

/** Responde 200 con un motivo cuando no hay costo. Un 404 dejaría a la pantalla sin qué decir. */
export function quoteOwnFleetTrip(companyId: string, tripId: string): Promise<OwnFleetQuoteView> {
  return apiRequest<OwnFleetQuoteView>(`${BASE}/trips/${tripId}/quote`, { companyId })
}
