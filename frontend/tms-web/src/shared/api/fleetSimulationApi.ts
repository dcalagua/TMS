import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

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

export type FleetScenarioStatus = FleetScenarioResult['status']

export type FleetRecommendation = FleetSimulationView['recommendation']

export type FleetCostUnavailable = NonNullable<FleetScenarioResult['costUnavailable']>

/**
 * The backend's `FleetSimulationView.ScenarioResult`, generated from its contract.
 *
 * - `virtualVehicles`: copies of a real truck the scenario added; priced and charged CO2 as that truck.
 * - `costIncompleteTrips`: trips whose price leaves out a charge for want of a datum, so the cost may fall short.
 * - `co2Kg`: null when any truck used has no emission factor - never a partial sum.
 */
export type FleetScenarioResult = Schemas['FleetSimulationViewScenarioResult']

/** The backend's `FleetSimulationView`. */
export type FleetSimulationView = Schemas['FleetSimulationView']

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
