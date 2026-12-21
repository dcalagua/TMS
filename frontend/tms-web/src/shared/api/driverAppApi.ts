import { apiDownload, apiRequest, apiUpload, type DownloadedFile } from './httpClient'
import { IDEMPOTENCY_KEY_HEADER } from './portalApi'
import type { Schemas } from './schemas'

//
// Driver app parity (V82, ADR-018 addendum): the trip chat, the load check before the first stop
// and position proposals for a stop's customer. Portal (carrier) and office sides of each.
//

// --- trip chat -------------------------------------------------------------------------------

export type MessageAuthorSide = TripMessage['authorSide']

/** One message, the backend's `TripMessageView`. `mine`: written by the caller. */
export type TripMessage = Schemas['TripMessageServiceTripMessageView']

/** A trip's chat. `unreadCount`: the other side's messages the caller has not read. */
export type TripMessageThread = Schemas['TripMessageServiceTripMessageThreadView']

export type UnreadTrip = Schemas['TripMessageServiceUnreadTripView']

export const MAX_MESSAGE_LENGTH = 1000

export interface MessageInput {
  body: string | null
  /** ISO-8601: when «Enviar» was pressed, kept through the offline queue. */
  sentAt: string
  photo: Blob | null
}

/** The multipart body of a message. Exported for tests: the part names are the contract. */
export function buildMessageFormData(input: MessageInput): FormData {
  const formData = new FormData()
  if (input.body && input.body.trim() !== '') formData.append('body', input.body.trim())
  formData.append('sentAt', input.sentAt)
  if (input.photo) formData.append('photo', input.photo, 'foto.jpg')
  return formData
}

/** `portal.trip:read`. */
export function fetchPortalMessages(companyId: string, tripId: string, signal?: AbortSignal): Promise<TripMessageThread> {
  return apiRequest<TripMessageThread>(`/portal/trips/${tripId}/messages`, { companyId, signal })
}

/** `portal.stop:execute`. */
export function sendPortalMessage(companyId: string, tripId: string, input: MessageInput,
  idempotencyKey: string): Promise<TripMessageThread> {
  return apiUpload<TripMessageThread>(`/portal/trips/${tripId}/messages`, {
    companyId, formData: buildMessageFormData(input), headers: { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey },
  })
}

/** `portal.trip:read`. */
export function markPortalMessagesRead(companyId: string, tripId: string): Promise<TripMessageThread> {
  return apiRequest<TripMessageThread>(`/portal/trips/${tripId}/messages/read`, { method: 'POST', companyId })
}

export function downloadPortalMessagePhoto(companyId: string, tripId: string, messageId: string,
  signal?: AbortSignal): Promise<DownloadedFile> {
  return apiDownload(`/portal/trips/${tripId}/messages/${messageId}/photo`, { companyId, signal })
}

/** `planning.trip:read`. */
export function fetchTripMessages(companyId: string, tripId: string, signal?: AbortSignal): Promise<TripMessageThread> {
  return apiRequest<TripMessageThread>(`/planning/trips/${tripId}/messages`, { companyId, signal })
}

/** `planning.trip:execute`. */
export function sendTripMessage(companyId: string, tripId: string, input: MessageInput,
  idempotencyKey: string): Promise<TripMessageThread> {
  return apiUpload<TripMessageThread>(`/planning/trips/${tripId}/messages`, {
    companyId, formData: buildMessageFormData(input), headers: { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey },
  })
}

/** `planning.trip:read`. Answers the TRIP_MESSAGE_RECEIVED alert. */
export function markTripMessagesRead(companyId: string, tripId: string): Promise<TripMessageThread> {
  return apiRequest<TripMessageThread>(`/planning/trips/${tripId}/messages/read`, { method: 'POST', companyId })
}

export function downloadTripMessagePhoto(companyId: string, tripId: string, messageId: string,
  signal?: AbortSignal): Promise<DownloadedFile> {
  return apiDownload(`/planning/trips/${tripId}/messages/${messageId}/photo`, { companyId, signal })
}

/** `planning.trip:read`. */
export function fetchUnreadTrips(companyId: string, signal?: AbortSignal): Promise<UnreadTrip[]> {
  return apiRequest<UnreadTrip[]>('/planning/trip-messages/unread', { companyId, signal })
}

// --- load check ------------------------------------------------------------------------------

/** El enum `LoadCheckMode` del backend, tal como lo publica la configuración de la app del conductor. */
export type LoadCheckMode = Schemas['DriverAppSettingsServiceDriverAppSettingsView']['loadCheckMode']
export type LoadCheckOutcome = LoadCheck['outcome']
export type LoadDiscrepancyKind = LoadDiscrepancy['kind']
export const LOAD_DISCREPANCY_KINDS: LoadDiscrepancyKind[] = ['MISSING', 'EXTRA', 'DAMAGED']

export type LoadDiscrepancy = Schemas['TripLoadCheckServiceDiscrepancyView']

export type LoadCheck = Schemas['TripLoadCheckServiceLoadCheckView']

export type TripLoadCheck = Schemas['TripLoadCheckServiceTripLoadCheckView']

export interface LoadCheckDiscrepancyInput {
  orderId: string
  orderLineId: string | null
  kind: LoadDiscrepancyKind
  quantity: number | null
  reason: string
}

export interface LoadCheckInput {
  checkedAt: string
  notes: string | null
  discrepancies: LoadCheckDiscrepancyInput[]
  photo: Blob | null
}

/** The multipart body of a load check. Exported for tests: the part names are the contract. */
export function buildLoadCheckFormData(input: LoadCheckInput): FormData {
  const formData = new FormData()
  formData.append('checkedAt', input.checkedAt)
  if (input.notes && input.notes.trim() !== '') formData.append('notes', input.notes.trim())
  formData.append('discrepancies', JSON.stringify(input.discrepancies))
  if (input.photo) formData.append('photo', input.photo, 'carga.jpg')
  return formData
}

/** `portal.trip:read`. */
export function fetchPortalLoadCheck(companyId: string, tripId: string, signal?: AbortSignal): Promise<TripLoadCheck> {
  return apiRequest<TripLoadCheck>(`/portal/trips/${tripId}/load-check`, { companyId, signal })
}

/** `portal.stop:execute`. */
export function submitPortalLoadCheck(companyId: string, tripId: string, input: LoadCheckInput,
  idempotencyKey: string): Promise<TripLoadCheck> {
  return apiUpload<TripLoadCheck>(`/portal/trips/${tripId}/load-check`, {
    companyId, formData: buildLoadCheckFormData(input), headers: { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey },
  })
}

/** `planning.trip:read`. */
export function fetchTripLoadCheck(companyId: string, tripId: string, signal?: AbortSignal): Promise<TripLoadCheck> {
  return apiRequest<TripLoadCheck>(`/planning/trips/${tripId}/load-check`, { companyId, signal })
}

export function downloadTripLoadCheckPhoto(companyId: string, tripId: string,
  signal?: AbortSignal): Promise<DownloadedFile> {
  return apiDownload(`/planning/trips/${tripId}/load-check/photo`, { companyId, signal })
}

/**
 * La configuración de la app del conductor (V82), generada desde el contrato. `driverCanStartTrip` (ADR-044): si
 * el conductor puede iniciar el viaje desde el portal o la app (empresas en MANUAL o HYBRID); por defecto, sí.
 * `driverStopReorder` (ADR-045): si puede reordenar sus paradas pendientes en ruta - FREE (por defecto: se
 * aplica), APPROVAL (propone y la oficina aprueba) o DISABLED.
 */
export type DriverAppSettings = Schemas['DriverAppSettingsServiceDriverAppSettingsView']

/** Lo que se guarda: `loadCheckMode` siempre; lo demás, si falta, queda como estaba. */
export type DriverAppSettingsChanges = Pick<DriverAppSettings, 'loadCheckMode'> & Partial<DriverAppSettings>

/** `iam.company:read`. */
export function fetchDriverAppSettings(companyId: string, signal?: AbortSignal): Promise<DriverAppSettings> {
  return apiRequest('/admin/companies/current/driver-app', { companyId, signal })
}

/** `iam.company:manage`. */
export function saveDriverAppSettings(
  companyId: string, changes: DriverAppSettingsChanges,
): Promise<DriverAppSettings> {
  return apiRequest('/admin/companies/current/driver-app', { method: 'PUT', companyId, body: changes })
}

// --- location proposals ----------------------------------------------------------------------

export type LocationProposalStatus = LocationProposal['status']

/** `distanceFromCurrentM`: straight-line metres between the location as it is now and the proposal. */
export type LocationProposal = Schemas['LocationProposalServiceLocationProposalView']

export interface LocationProposalInput {
  latitude: number
  longitude: number
  accuracyM: number | null
  note: string | null
  capturedAt: string
}

/** `portal.trip:read`. */
export function fetchPortalLocationProposals(companyId: string, tripId: string,
  signal?: AbortSignal): Promise<LocationProposal[]> {
  return apiRequest<LocationProposal[]>(`/portal/trips/${tripId}/location-proposals`, { companyId, signal })
}

/** `portal.stop:execute`. */
export function proposePortalLocation(companyId: string, tripId: string, stopId: string,
  input: LocationProposalInput, idempotencyKey: string): Promise<LocationProposal> {
  return apiRequest<LocationProposal>(`/portal/trips/${tripId}/stops/${stopId}/location-proposal`, {
    method: 'POST', companyId, body: input, headers: { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey },
  })
}

/** `masterdata.location:read`. */
export function fetchLocationProposals(companyId: string, status: LocationProposalStatus | null,
  signal?: AbortSignal): Promise<LocationProposal[]> {
  return apiRequest<LocationProposal[]>('/masterdata/location-proposals', { companyId, signal, query: { status } })
}

/** `masterdata.location:manage`. */
export function reviewLocationProposal(companyId: string, id: string, decision: 'approve' | 'reject',
  note: string | null): Promise<LocationProposal> {
  return apiRequest<LocationProposal>(`/masterdata/location-proposals/${id}/${decision}`, {
    method: 'POST', companyId, body: { note },
  })
}
