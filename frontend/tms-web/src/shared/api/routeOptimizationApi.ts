import { apiRequest } from './httpClient'
import type { TripDetailView } from './planningApi'

/**
 * Route sequence optimisation (ADR-034). Mirrors `RouteOptimizationController`.
 *
 * Proposing and previewing write nothing; only `applySequence` does, with the trip version the
 * proposal was computed on - a trip that changed in between is refused with 409.
 */

/** Mirrors `SequenceOptimizationView.Place`. Coordinates are null together when the master has none. */
export interface SequencePlace {
  id: string
  code: string | null
  name: string | null
  latitude: number | null
  longitude: number | null
}

/** Mirrors `SequenceOptimizationView.Stop`. The ETA fields are null from the first unmeasured leg on. */
export interface SequenceStop {
  sequence: number
  destinationId: string
  code: string | null
  name: string | null
  latitude: number | null
  longitude: number | null
  windowStart: string | null
  windowEnd: string | null
  legKm: number | null
  legMinutes: number | null
  etaArrivalAt: string | null
  etaDepartureAt: string | null
  waitMinutes: number
  missesWindow: boolean
}

/** Mirrors `SequenceOptimizationView.Plan`: one stop order, driven and scheduled. */
export interface SequencePlan {
  destinationIds: string[]
  distanceKm: number
  drivingMinutes: number
  /** Departure to the end of service at the last scheduled stop: driving, waiting and service. */
  totalMinutes: number
  windowViolations: number
  unscheduledStops: number
  stops: SequenceStop[]
}

/** `ROAD` = every leg from a road router; `ESTIMATE` = some leg from the geodesic estimator (ADR-010). */
export type SequenceProvenance = 'ROAD' | 'ESTIMATE' | 'NONE'

export interface SequenceOptimizationView {
  tripId: string
  shipmentNumber: string
  tripVersion: number
  tripStatus: string
  applicable: boolean
  notApplicableReason: string | null
  /** `JSPRIT_VRPTW` for the optimiser, `MANUAL` for a route-editor preview. */
  algorithm: string
  provenance: SequenceProvenance
  provider: string | null
  departureAt: string
  /** The trip has no planned departure: the default shift start was used and ETAs are indicative. */
  departureAssumed: boolean
  origin: SequencePlace | null
  current: SequencePlan
  proposed: SequencePlan
  savingsKm: number
  savingsPercent: number
  savingsMinutes: number
  /** False when nothing better than the current order exists: `proposed` is then the current order. */
  improved: boolean
  unlocatedStops: number
  lastChange: { source: 'OPTIMIZED' | 'MANUAL'; at: string; baselineKm: number; resultKm: number } | null
}

export type SequenceSource = 'OPTIMIZED' | 'MANUAL'

export function proposeSequence(companyId: string, tripId: string, signal?: AbortSignal): Promise<SequenceOptimizationView> {
  return apiRequest<SequenceOptimizationView>(`/planning/trips/${tripId}/sequence-optimization`, {
    method: 'POST', companyId, signal,
  })
}

export function previewSequence(
  companyId: string, tripId: string, destinationIds: string[], signal?: AbortSignal,
): Promise<SequenceOptimizationView> {
  return apiRequest<SequenceOptimizationView>(`/planning/trips/${tripId}/sequence-optimization/preview`, {
    method: 'POST', companyId, signal, body: { destinationIds },
  })
}

export function applySequence(
  companyId: string, tripId: string, request: { destinationIds: string[]; version: number; source: SequenceSource },
): Promise<TripDetailView> {
  return apiRequest<TripDetailView>(`/planning/trips/${tripId}/sequence-optimization/apply`, {
    method: 'POST', companyId, body: request,
  })
}

/** Mirrors `AutoPlanComparisonView.Row`: one engine's proposal, measured with the shared ruler. */
export interface EngineComparisonRow {
  engine: string
  trips: number
  vehicles: number
  plannedOrders: number
  unplannedOrders: number
  lateOrders: number
  totalDistanceKm: number
  totalDurationMinutes: number
  weightUtilizationPercent: number | null
  volumeUtilizationPercent: number | null
  distanceEstimated: boolean
  /** Km saved against the baseline, in percent; null for the baseline itself. */
  distanceSavingPercent: number | null
}

export interface AutoPlanComparisonView {
  baselineEngine: string | null
  engines: EngineComparisonRow[]
}

export function compareEngines(
  companyId: string, runId: string, engines: string[], signal?: AbortSignal,
): Promise<AutoPlanComparisonView> {
  return apiRequest<AutoPlanComparisonView>(`/planning/runs/${runId}/auto-plan/comparison`, {
    companyId, signal, query: { engines: engines.join(',') },
  })
}
