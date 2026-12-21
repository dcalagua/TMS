import { apiRequest } from './httpClient'
import type { TripDetailView } from './planningApi'
import type { Schemas } from './schemas'

/**
 * Route sequence optimisation (ADR-034). Mirrors `RouteOptimizationController`.
 *
 * Proposing and previewing write nothing; only `applySequence` does, with the trip version the
 * proposal was computed on - a trip that changed in between is refused with 409.
 */

/** The backend's `SequenceOptimizationView.Place`, generated from its contract. Coordinates are null together when
 * the master has none; `id` is null when the place is no master (the truck's own position, on the road). */
export type SequencePlace = Schemas['SequenceOptimizationViewPlace']

/** The backend's `SequenceOptimizationView.Stop`. The ETA fields are null from the first unmeasured leg on. */
export type SequenceStop = Schemas['SequenceOptimizationViewStop']

/** The backend's `SequenceOptimizationView.Plan`: one stop order, driven and scheduled. `totalMinutes`: departure to
 * the end of service at the last scheduled stop - driving, waiting and service. */
export type SequencePlan = Schemas['SequenceOptimizationViewPlan']

/** `ROAD` = every leg from a road router; `ESTIMATE` = some leg from the geodesic estimator (ADR-010). */
export type SequenceProvenance = SequenceOptimizationView['provenance']

/**
 * The backend's `SequenceOptimizationView`.
 *
 * - `algorithm`: `JSPRIT_VRPTW` for the optimiser, `MANUAL` for a route-editor preview.
 * - `departureAssumed`: the trip has no planned departure; the default shift start was used and ETAs are indicative.
 * - `improved`: false when nothing better than the current order exists - `proposed` is then the current order.
 * - `lastChange.source`: `DRIVER` when the driver reordered the stops from the app (ADR-045).
 */
export type SequenceOptimizationView = Schemas['SequenceOptimizationView']

/** What the office declares when it applies an order. Never `DRIVER`: that one is written by the driver's app. */
export type SequenceSource = Exclude<NonNullable<SequenceOptimizationView['lastChange']>['source'], 'DRIVER'>

export function proposeSequence(companyId: string, tripId: string, signal?: AbortSignal): Promise<SequenceOptimizationView> {
  return apiRequest<SequenceOptimizationView>(`/planning/trips/${tripId}/sequence-optimization`, {
    method: 'POST', companyId, signal,
  })
}

export function previewSequence(
  companyId: string, tripId: string, destinationIds: string[], signal?: AbortSignal,
): Promise<SequenceOptimizationView> {
  return apiRequest<SequenceOptimizationView>(`/planning/trips/${tripId}/sequence-optimization/preview`, {
    method: 'POST', companyId, signal, body: { destinationIds } satisfies Schemas['SequencePreviewRequest'],
  })
}

export function applySequence(
  companyId: string, tripId: string,
  request: Omit<Schemas['SequenceApplyRequest'], 'source'> & { source: SequenceSource },
): Promise<TripDetailView> {
  return apiRequest<TripDetailView>(`/planning/trips/${tripId}/sequence-optimization/apply`, {
    method: 'POST', companyId, body: request,
  })
}

/** The backend's `AutoPlanComparisonView.Row`: one engine's proposal, measured with the shared ruler.
 * `distanceSavingPercent`: km saved against the baseline, in percent; null for the baseline itself. */
export type EngineComparisonRow = Schemas['AutoPlanComparisonViewRow']

export type AutoPlanComparisonView = Schemas['AutoPlanComparisonView']

export function compareEngines(
  companyId: string, runId: string, engines: string[], signal?: AbortSignal,
): Promise<AutoPlanComparisonView> {
  return apiRequest<AutoPlanComparisonView>(`/planning/runs/${runId}/auto-plan/comparison`, {
    companyId, signal, query: { engines: engines.join(',') },
  })
}
