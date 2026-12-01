import { apiRequest } from './httpClient'

/** Mirrors `FleetSimulationRequest.Kind` (ADR-040). */
export type FleetScenarioKind = 'CURRENT_FLEET' | 'FLEET_SIZE' | 'VEHICLE_MIX' | 'WIDER_WINDOWS' | 'SECOND_DEPOT'

/** Mirrors `FleetSimulationRequest.Scenario`: one change against the run's day. */
export interface FleetScenarioRequest {
  kind: FleetScenarioKind
  vehicles?: number
  vehicleTypeId?: string
  mix?: { vehicleTypeId: string, count: number }[]
  windowMinutes?: number
  depotId?: string
  vehiclesAtDepot?: number
}

export interface FleetSimulationRequest {
  scenarios: FleetScenarioRequest[]
}

export type FleetScenarioStatus = 'SOLVED' | 'TIMED_OUT' | 'INVALID'

export type FleetRecommendation = 'ALL_ON_TIME_FEWEST_VEHICLES' | 'FEWEST_LATE_OR_UNPLANNED' | 'NONE'

export type FleetCostUnavailable =
  | 'NO_TRIPS' | 'NO_AGREEMENT_FOR_SOME_TRIP' | 'MIXED_CURRENCIES' | 'OWN_FLEET_NOT_COSTABLE' | 'NOT_SOLVED'

/** Mirrors `FleetSimulationView.ScenarioResult`. */
export interface FleetScenarioResult {
  id: string
  kind: FleetScenarioKind
  status: FleetScenarioStatus
  invalidReason: string | null
  requestedVehicles: number | null
  vehicleTypeId: string | null
  vehicleTypeCode: string | null
  mix: { vehicleTypeId: string, vehicleTypeCode: string | null, count: number }[]
  windowMinutes: number | null
  depotId: string | null
  depotCode: string | null
  vehiclesAtDepot: number | null
  fleetSize: number
  /** Copies of a real truck the scenario added; priced and charged CO2 as that truck. */
  virtualVehicles: number
  vehiclesUsed: number
  trips: number
  plannedOrders: number
  unplannedOrders: number
  lateOrders: number
  totalDistanceKm: number | null
  totalDurationMinutes: number
  weightUtilizationPercent: number | null
  volumeUtilizationPercent: number | null
  estimatedCost: number | null
  currency: string | null
  costUnavailable: FleetCostUnavailable | null
  mixesPriceAndCost: boolean
  /** Null when any truck used has no emission factor: never a partial sum. */
  co2Kg: number | null
  co2CoveredTrips: number
  costDeltaVsBaseline: number | null
  distanceDeltaKmVsBaseline: number | null
  vehiclesUsedDeltaVsBaseline: number
  recommended: boolean
  solveMillis: number
}

/** Mirrors `FleetSimulationView`. */
export interface FleetSimulationView {
  runId: string
  planningDate: string
  orders: number
  excludedByCalendar: number
  availableVehicles: number
  distanceEstimated: boolean
  baselineId: string | null
  recommendedId: string | null
  recommendation: FleetRecommendation
  elapsedMillis: number
  scenarioTimeLimitSeconds: number
  budgetExhausted: boolean
  scenarios: FleetScenarioResult[]
}

/**
 * `POST /planning/runs/{id}/fleet-simulation` (ADR-040). Writes nothing; may take up to the
 * server's budget (60 s by default), so the caller shows progress and lets the person cancel.
 */
export function simulateFleet(
  companyId: string, runId: string, request: FleetSimulationRequest, signal?: AbortSignal,
): Promise<FleetSimulationView> {
  return apiRequest<FleetSimulationView>(`/planning/runs/${runId}/fleet-simulation`, {
    method: 'POST', companyId, body: request, signal,
  })
}
