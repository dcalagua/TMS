import { apiRequest } from './httpClient'
import type { CodCollection } from './cashOnDeliveryApi'
import type { Schemas } from './schemas'

//
// Tareas de cobro (V98, ADR-046): una deuda que el conductor cobra en una parada **sin entrega** —una
// factura anterior, una boleta, una nota de débito—. La oficina la crea (o la envía el ERP por la API de
// integración) para un destino; se asigna sola al viaje pendiente que tenga una parada en ese destino, o
// la asigna la oficina. TMS registra lo cobrado; no mueve dinero (D-01).
//
// - Leer: `settlement.invoice:read`. Escribir: `settlement.payment:record`.
// - Las escrituras responden 409 `cod-feature-disabled` cuando la empresa tiene apagado
//   «Permitir tareas de cobro sin entrega» (`collectWithoutDelivery`).
// - La configuración de la empresa: `/admin/companies/current/cash-on-delivery-settings`
//   (`iam.company:read|manage`).
//

export const COLLECTION_TASK_STATUSES = ['OPEN', 'PARTIAL', 'COLLECTED', 'CANCELLED'] as const
export type CollectionTaskStatus = (typeof COLLECTION_TASK_STATUSES)[number]

export const COLLECTION_DOCUMENT_TYPES = ['INVOICE', 'RECEIPT', 'DEBIT_NOTE', 'OTHER'] as const
export type CollectionDocumentType = (typeof COLLECTION_DOCUMENT_TYPES)[number]

/** Una tarea de cobro no acepta crédito: es una deuda que se cobra, no una venta que se fía. */
export const TASK_PAYMENT_METHODS = ['CASH', 'TRANSFER', 'YAPE_PLIN', 'CHECK'] as const
export type TaskPaymentMethod = (typeof TASK_PAYMENT_METHODS)[number]

/** Un cobro de la tarea: el `CollectionView` de la cobranza, con el viaje en que se hizo. */
export interface CollectionTaskCollection extends CodCollection {
  tripId: string | null
  shipmentNumber: string | null
}

export interface CollectionTask {
  id: string
  destinationId: string
  destinationCode: string | null
  destinationName: string | null
  customerName: string
  documentType: CollectionDocumentType
  documentNumber: string
  currency: string
  amount: number
  acceptedMethods: TaskPaymentMethod[]
  dueDate: string | null
  /** Desde qué fecha se puede cobrar (la asignación busca viajes de ese día en adelante). */
  collectFrom: string
  notes: string | null
  source: 'OFFICE' | 'INTEGRATION'
  externalSource: string | null
  externalReference: string | null
  status: CollectionTaskStatus
  collected: number
  remaining: number
  tripId: string | null
  tripStopId: string | null
  shipmentNumber: string | null
  tripStatus: string | null
  tripPlanningDate: string | null
  assignmentSource: 'AUTO' | 'OFFICE' | null
  assignedAt: string | null
  cancelReason: string | null
  cancelledAt: string | null
  version: number
  createdAt: string
  updatedAt: string
  /** Solo en `GET /collection-tasks/{id}`; la lista lo trae vacío. */
  collections: CollectionTaskCollection[]
}

export interface CollectionTaskList {
  items: CollectionTask[]
  /** El servidor cortó la lista: hay más tareas que no vinieron. */
  truncated: boolean
}

export interface CollectionTaskRequest {
  destinationId: string
  customerName: string
  documentType: CollectionDocumentType
  documentNumber: string
  currency: string
  amount: number
  acceptedMethods?: TaskPaymentMethod[]
  dueDate?: string | null
  collectFrom?: string | null
  notes?: string | null
}

export interface CollectionTaskTripCandidate {
  tripId: string
  shipmentNumber: string
  tripNumber: string | null
  planningDate: string
  status: string
  stopId: string
  stopSequence: number | null
  driverName: string | null
  carrierName: string | null
}

export interface CollectionTaskListParams {
  companyId: string
  status?: CollectionTaskStatus | null
  q?: string | null
  tripId?: string | null
  /** Filtran `collectFrom`. */
  from?: string | null
  to?: string | null
  signal?: AbortSignal
}

/** `settlement.invoice:read`. */
export function fetchCollectionTasks(params: CollectionTaskListParams): Promise<CollectionTaskList> {
  const { companyId, signal, ...query } = params
  return apiRequest<CollectionTaskList>('/collection-tasks', { companyId, signal, query })
}

/** `settlement.invoice:read`. Con sus cobros. */
export function fetchCollectionTask(companyId: string, taskId: string, signal?: AbortSignal): Promise<CollectionTask> {
  return apiRequest<CollectionTask>(`/collection-tasks/${taskId}`, { companyId, signal })
}

/** `settlement.payment:record`. Se asigna sola a un viaje pendiente con parada en el destino, si lo hay. */
export function createCollectionTask(companyId: string, body: CollectionTaskRequest): Promise<CollectionTask> {
  return apiRequest<CollectionTask>('/collection-tasks', { method: 'POST', companyId, body })
}

/** `settlement.payment:record`. */
export function updateCollectionTask(companyId: string, taskId: string,
  body: CollectionTaskRequest & { version: number }): Promise<CollectionTask> {
  return apiRequest<CollectionTask>(`/collection-tasks/${taskId}`, { method: 'PUT', companyId, body })
}

/** `settlement.payment:record`. */
export function cancelCollectionTask(companyId: string, taskId: string, reason: string,
  version: number): Promise<CollectionTask> {
  return apiRequest<CollectionTask>(`/collection-tasks/${taskId}/cancel`, {
    method: 'POST', companyId, body: { reason, version },
  })
}

/** `settlement.invoice:read`: los viajes pendientes con una parada en el destino de la tarea. */
export function fetchCollectionTaskCandidates(companyId: string, taskId: string,
  signal?: AbortSignal): Promise<CollectionTaskTripCandidate[]> {
  return apiRequest<CollectionTaskTripCandidate[]>(`/collection-tasks/${taskId}/trip-candidates`, { companyId, signal })
}

/** `settlement.payment:record`. */
export function assignCollectionTask(companyId: string, taskId: string, tripId: string,
  version: number): Promise<CollectionTask> {
  return apiRequest<CollectionTask>(`/collection-tasks/${taskId}/assignment`, {
    method: 'PUT', companyId, body: { tripId, version },
  })
}

/** `settlement.payment:record`. */
export function unassignCollectionTask(companyId: string, taskId: string, version: number): Promise<CollectionTask> {
  return apiRequest<CollectionTask>(`/collection-tasks/${taskId}/assignment`, {
    method: 'DELETE', companyId, query: { version },
  })
}

// --- company settings ---------------------------------------------------------------------

/**
 * El `CashOnDeliverySettingsView` del backend, generado desde su contrato. `collectOnFailedDelivery`: el conductor
 * puede cobrar aunque la entrega haya fallado (el cliente paga y rechaza la mercadería). `collectWithoutDelivery`:
 * hay tareas de cobro sin entrega (deudas anteriores que se cobran en una parada). Se guardan los dos siempre.
 */
export type CashOnDeliverySettings = Schemas['CashOnDeliverySettingsServiceCashOnDeliverySettingsView']

/** `iam.company:read`. */
export function fetchCashOnDeliverySettings(companyId: string, signal?: AbortSignal): Promise<CashOnDeliverySettings> {
  return apiRequest<CashOnDeliverySettings>('/admin/companies/current/cash-on-delivery-settings', { companyId, signal })
}

/** `iam.company:manage`. */
export function saveCashOnDeliverySettings(companyId: string,
  body: CashOnDeliverySettings): Promise<CashOnDeliverySettings> {
  return apiRequest<CashOnDeliverySettings>('/admin/companies/current/cash-on-delivery-settings', {
    method: 'PUT', companyId, body,
  })
}

// --- client-side rules --------------------------------------------------------------------

/** Una tarea anulada o ya cobrada no se edita, no se reasigna y no se anula (el servidor manda igual). */
export function isTaskOpen(task: Pick<CollectionTask, 'status'>): boolean {
  return task.status === 'OPEN' || task.status === 'PARTIAL'
}
