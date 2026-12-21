import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// Where a shipment is (`docs/domain/TRACKING_V1.md`).
//
// Its own client rather than another section of `planningApi`, because it is another module behind
// another permission: a role holding `planning.trip:read` does not necessarily hold
// `monitoring.transport:read`, and a screen that imported both from one file would make that easy
// to forget.

/** The backend's `TrackingPositionView` record, generated from its contract.
 *
 * `occurredAt` is when the device was at this point - the business time, as everywhere else in execution;
 * `receivedAt`, when TMS stored it: the gap between them is feed latency.
 *
 * `id` and `receivedAt` are null for a position pulled live from a provider rather than stored -
 * see `TrackingQueryService`. Nothing in the UI branches on that today; it is here so that a
 * position which has no row cannot be mistaken for one that has. */
export type TrackingPositionView = Schemas['TrackingPositionView']

/** The backend's `TripTrackingView` record, generated from its contract.
 *
 * The three "no position" cases are deliberately distinguishable from this one document:
 *
 *   * `trackable` false          - the shipment has not left, or it was cancelled;
 *   * `providerConfigured` false - this deployment has no feed at all;
 *   * both true, `lastPosition` null - there is a feed and it has said nothing about this
 *     shipment, which is the only one of the three worth a phone call.
 *
 * A single empty field would tell a dispatcher which of the three it is: nothing.
 *
 * `track` is the recent trail, oldest first so a map can draw it directly, bounded server-side. */
export type TripTrackingView = Schemas['TripTrackingView']

export function fetchTripTracking(
  companyId: string, tripId: string, signal?: AbortSignal,
): Promise<TripTrackingView> {
  return apiRequest<TripTrackingView>(`/tracking/trips/${tripId}`, { companyId, signal })
}
