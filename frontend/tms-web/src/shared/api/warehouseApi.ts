import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// The trip workspace's warehouse card (ADR-013, `docs/integrations/WAREHOUSE_EXECUTION_V1.md`):
// how a shipment departed, what the warehouse system (WMS) reported, and how the two compare.
//
// Plan and reality side by side, never merged: nothing here rewrites the plan, and nothing a
// warehouse sends moves `TripStatus` except a dispatch the company's mode allows.
//

/** The backend's `DispatchSource` enum, generated from its contract: who moved the trip to `IN_TRANSIT`. Null while it
 * has not departed. */
export type DispatchSource = NonNullable<TripWarehouseView['dispatchSource']>

/**
 * How the warehouse's dispatch compares with the plan. `UNVERIFIED` means no current document;
 * `OVERRIDDEN` means a person dispatched past a required confirmation.
 */
export type DispatchVerificationStatus = TripWarehouseView['verificationStatus']

/** What TMS did with one dispatch document (WAREHOUSE_EXECUTION_V1 §4.1). */
export type DispatchDocumentOutcome = DispatchDocumentView['outcome']

export type DiscrepancySeverity = 'ERROR' | 'WARNING' | 'INFO'

/** How one order of the document compares with the trip's assignments. */
export type DispatchOrderMatch = DispatchDocumentOrderView['matchResult']

export type WarehouseMilestoneType = WarehouseMilestoneView['type']

/**
 * One difference between the plan and what left. `code` is a string in the contract too: the catalogue
 * (ADR-013 §5/§13) grows, and an unknown code must still render with its raw value.
 */
export type DispatchDiscrepancyView = Omit<Schemas['DispatchConfirmationResultDiscrepancy'], 'severity'> & {
  severity: DiscrepancySeverity | string
}

/**
 * The backend's `TripWarehouseView.Order`.
 *
 * `stacks`, `effectiveVolumeM3` and `loadingMeters` (contract v1.1, V60) are the footprint the warehouse computed.
 * Compared with the plan since phase 45 as GEOMETRY_VARIANCE discrepancies (INFO, never a mismatch). Null when the
 * warehouse did not say; then `geometryReason` says why.
 */
export type DispatchDocumentOrderView = Schemas['TripWarehouseViewOrder']

/**
 * The backend's `TripWarehouseView.Document` - one dispatch document (SLS) as the warehouse sent it.
 *
 * - `current`: only the current revision of each reference counts toward the trip's verification.
 * - `vehicleLicensePlate`: the tractor / truck plate. The only plate `VEHICLE_MISMATCH` compares.
 * - `vehicleTrailerPlate` (contract v1.1, V60): the trailer, when there is one. Shown, never compared (no trailer
 *   master).
 */
export type DispatchDocumentView = Omit<Schemas['TripWarehouseViewDocument'], 'discrepancies'> & {
  discrepancies: DispatchDiscrepancyView[]
}

export type WarehouseMilestoneView = Schemas['TripWarehouseViewMilestone']

/** The backend's `TripWarehouseView`. Requires `planning.trip:read`. Newest first is not promised for `documents`: the
 * screen sorts by current revision, then by `receivedAt`. */
export type TripWarehouseView = Schemas['TripWarehouseView']

export function fetchTripWarehouse(
  companyId: string, tripId: string, signal?: AbortSignal,
): Promise<TripWarehouseView> {
  return apiRequest<TripWarehouseView>(`/planning/trips/${tripId}/warehouse`, { companyId, signal })
}

/**
 * The dispatch document exactly as the warehouse sent it, as text. The endpoint produces
 * `text/plain`, so the request must accept it or the server answers 406; problem+json stays
 * acceptable so that a failure still arrives as Problem Details.
 */
export function fetchTripWarehouseRawDocument(
  companyId: string, tripId: string, documentId: string, signal?: AbortSignal,
): Promise<string> {
  return apiRequest<string>(`/planning/trips/${tripId}/warehouse/documents/${documentId}/raw`, {
    companyId,
    signal,
    accept: 'text/plain, application/problem+json;q=0.9, application/json;q=0.8',
  })
}
