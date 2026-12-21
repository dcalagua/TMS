import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/**
 * The audit trail, read-only.
 *
 * There is deliberately no `createAuditEvent`, `updateAuditEvent` or `deleteAuditEvent` here, and
 * no endpoint behind them: entries are written by the backend as a side effect of the actions
 * they describe, and `tms.audit_event` refuses UPDATE and DELETE to the runtime role (migration
 * V22). A client that could correct the trail would make it evidence of nothing.
 */

/** The backend's `AuditAggregateType` enum: what kind of thing was changed. Labels: `lib/enums.ts`. */
export type AuditAggregateType = AuditEventView['aggregateType']

/** The backend's `AuditAction` enum: what was done to it. */
export type AuditAction = AuditEventView['action']

/**
 * The backend's `AuditEventView` record, generated from its contract.
 *
 * `metadata` arrives already parsed. The backend serves an entry whose stored annotation could
 * not be read as an empty object rather than failing the page, so this is never null and never a
 * string to parse here.
 *
 * `actorEmail` and `actorMachineLabel` are alternatives, not both: an action was taken either by
 * a person or by a machine credential. Both being null means an actor was never recorded, which
 * older entries can be.
 */
export type AuditEventView = Schemas['AuditEventView']

export interface AuditQuery {
  companyId: string
  page?: number
  size?: number
  sort?: string
  actorAppUserId?: string
  aggregateType?: AuditAggregateType | ''
  aggregateId?: string
  action?: AuditAction | ''
  /** ISO instants. The backend refuses a window that ends before it starts. */
  from?: string
  to?: string
  correlationId?: string
  signal?: AbortSignal
}

export function fetchAuditEvents({
  companyId,
  signal,
  ...query
}: AuditQuery): Promise<PageResponse<AuditEventView>> {
  return apiRequest<PageResponse<AuditEventView>>('/audit-events', {
    companyId,
    signal,
    query,
  })
}
