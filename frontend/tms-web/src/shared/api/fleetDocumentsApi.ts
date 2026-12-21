import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/**
 * Documentos de cumplimiento de flota (migración V72): los papeles de vehículos y conductores más
 * allá de la licencia, con su vencimiento, la política de la empresa y lo que falta.
 *
 * El ESTADO lo calcula el backend al leer, contra el «hoy» de la empresa y su ventana de alerta;
 * esta capa sólo lo muestra. No saber un vencimiento no es estar vencido: `UNRECORDED` avisa y
 * nunca bloquea.
 */

/** The backend's `FleetDocumentSubject` enum, as `FleetDocumentView` publishes it. */
export type FleetDocumentSubject = Schemas['FleetDocumentView']['subjectType']

/** The backend's `FleetDocumentType` enum. Cada tipo es de UN sujeto. */
export type FleetDocumentType = Schemas['FleetDocumentView']['documentType']

export const FLEET_DOCUMENT_TYPES: Record<FleetDocumentSubject, FleetDocumentType[]> = {
  VEHICLE: ['REGISTRATION', 'TECHNICAL_INSPECTION', 'MANDATORY_INSURANCE', 'OPERATING_PERMIT', 'CARGO_INSURANCE', 'VEHICLE_OTHER'],
  DRIVER: ['MEDICAL_CERTIFICATE', 'DEFENSIVE_DRIVING_COURSE', 'DRIVER_OTHER'],
}

/** The backend's `FleetDocumentStatus` enum. */
export type FleetDocumentStatus = Schemas['FleetDocumentView']['status']

export const FLEET_DOCUMENT_STATUSES: FleetDocumentStatus[] = ['EXPIRED', 'EXPIRING_SOON', 'VALID', 'UNRECORDED']

/** The backend's `ComplianceEnforcement` enum: lo que hace un papel VENCIDO a una planificación. */
export type ComplianceEnforcement = Schemas['FleetDocumentView']['enforcement']

/**
 * The backend's `FleetDocumentView` record, generated from its contract. `subjectCode` es la placa del vehículo o
 * el código del conductor; `subjectName`, el código del vehículo o el nombre del conductor. `daysToExpiry`: días
 * desde hoy al último día válido; negativo si ya venció, null si no tiene fecha.
 */
export type FleetDocumentView = Schemas['FleetDocumentView']

export interface FleetDocumentRequest {
  subjectType: FleetDocumentSubject
  subjectId: string
  documentType: FleetDocumentType
  documentNumber?: string | null
  issuer?: string | null
  issuedOn?: string | null
  expiresOn?: string | null
  notes?: string | null
}

/**
 * The backend's `ComplianceFinding` record, generated from its contract: algo que está mal con los papeles en un
 * día. `blocking`: sólo un papel VENCIDO cuya política dice BLOCK bloquea.
 */
export type ComplianceFinding = Schemas['ComplianceFinding']

export type AgeingBucket = Schemas['FleetComplianceViewsAgeingBucket']

export type FleetComplianceSummary = Schemas['FleetComplianceViewsSummary']

export type MissingDocument = Schemas['FleetComplianceViewsMissingDocument']

export type SubjectCompliance = Schemas['FleetComplianceViewsSubjectCompliance']

export type TypePolicy = Schemas['FleetComplianceViewsTypePolicy']

export type FleetDocumentPolicy = Schemas['FleetComplianceViewsPolicy']

export interface FleetDocumentPolicyRequest {
  alertDays: number
  types: { documentType: FleetDocumentType; mandatory: boolean; enforcement: ComplianceEnforcement }[]
}

export interface FleetDocumentListParams {
  companyId: string
  page?: number
  size?: number
  sort?: string
  subjectType?: FleetDocumentSubject
  vehicleId?: string
  driverId?: string
  documentType?: FleetDocumentType
  status?: FleetDocumentStatus
  active?: boolean
  signal?: AbortSignal
}

export function fetchFleetDocuments(params: FleetDocumentListParams): Promise<PageResponse<FleetDocumentView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<FleetDocumentView>>('/fleet/documents', { companyId, signal, query })
}

export function fetchFleetComplianceSummary(companyId: string, signal?: AbortSignal): Promise<FleetComplianceSummary> {
  return apiRequest<FleetComplianceSummary>('/fleet/documents/summary', { companyId, signal })
}

export function fetchMissingFleetDocuments(companyId: string, signal?: AbortSignal): Promise<MissingDocument[]> {
  return apiRequest<MissingDocument[]>('/fleet/documents/missing', { companyId, signal })
}

export function fetchSubjectCompliance(companyId: string, subjectType: FleetDocumentSubject, subjectId: string,
  signal?: AbortSignal): Promise<SubjectCompliance> {
  return apiRequest<SubjectCompliance>(`/fleet/documents/subjects/${subjectType}/${subjectId}`, { companyId, signal })
}

export function createFleetDocument(companyId: string, request: FleetDocumentRequest): Promise<FleetDocumentView> {
  return apiRequest<FleetDocumentView>('/fleet/documents', { method: 'POST', companyId, body: request })
}

export function updateFleetDocument(companyId: string, id: string, request: FleetDocumentRequest): Promise<FleetDocumentView> {
  return apiRequest<FleetDocumentView>(`/fleet/documents/${id}`, { method: 'PUT', companyId, body: request })
}

export function activateFleetDocument(companyId: string, id: string): Promise<FleetDocumentView> {
  return apiRequest<FleetDocumentView>(`/fleet/documents/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateFleetDocument(companyId: string, id: string): Promise<FleetDocumentView> {
  return apiRequest<FleetDocumentView>(`/fleet/documents/${id}/deactivate`, { method: 'POST', companyId })
}

export function fetchFleetDocumentPolicy(companyId: string, signal?: AbortSignal): Promise<FleetDocumentPolicy> {
  return apiRequest<FleetDocumentPolicy>('/fleet/document-policy', { companyId, signal })
}

export function updateFleetDocumentPolicy(companyId: string, request: FleetDocumentPolicyRequest): Promise<FleetDocumentPolicy> {
  return apiRequest<FleetDocumentPolicy>('/fleet/document-policy', { method: 'PUT', companyId, body: request })
}
