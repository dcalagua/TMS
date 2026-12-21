import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

//
// Entrega de documentos (ADR-018 §4 y §6): qué pasó con cada factura, guía o GRE que viajó en un
// envío, y si el cargo firmado volvió a la oficina. El monitor de oficina lee aquí; el portal de
// transportistas reporta por `portalApi`. Nada de esto mueve un pedido, una parada o un viaje.
//

/** The backend's `DocumentDeliveryStatus` enum. No partial state: partial is a property of the goods. */
export type DocumentDeliveryStatus = DocumentDeliveryRow['status']

export const DOCUMENT_DELIVERY_STATUSES: DocumentDeliveryStatus[] = ['PENDING', 'DELIVERED', 'REJECTED', 'NOT_DELIVERED']

/** Why a document was `REJECTED` or `NOT_DELIVERED`. `OTHER` requires a remark. */
export type DocumentDeliveryReason = NonNullable<DocumentDeliveryRow['reasonCode']>

export const DOCUMENT_DELIVERY_REASONS: DocumentDeliveryReason[] = [
  'CUSTOMER_ABSENT', 'CUSTOMER_REFUSED', 'CUSTOMER_CLOSED', 'ADDRESS_NOT_FOUND', 'DOCUMENT_ERROR',
  'GOODS_REJECTED', 'OTHER',
]

/** Where the document's state disagrees with the delivery result of its order on the trip (ADR-009). Flagged, never resolved. */
export type DocumentInconsistency = NonNullable<DocumentDeliveryRow['inconsistency']>

export type DocumentEvidenceType = DocumentEvidence['evidenceType']

/**
 * The backend's `DocumentDeliveryRowView` record, generated from its contract. `reportedAt` is the carrier's time: when
 * it happened at the customer, not when it reached TMS (`recordedAt`). `returnedAt` is when the office confirmed the
 * signed copy came back; null = not yet.
 */
export type DocumentDeliveryRow = Schemas['DocumentDeliveryRowView']

export type CarrierDocumentTotals = Schemas['CarrierDocumentTotalsView']

/** The monitor's totals. `awaitingReturn` is reported (not `PENDING`) and not yet returned. */
export type DocumentDeliverySummary = Schemas['DocumentDeliverySummaryView']

export type DocumentDeliveryEvent = Schemas['DocumentDeliveryEventView']

export type DocumentEvidence = Schemas['DocumentEvidenceView']

export type DocumentDeliveryDetail = Schemas['DocumentDeliveryDetailView']

export interface DocumentDeliveryListParams {
  companyId: string
  /** `yyyy-mm-dd`, on the dispatch date. */
  dateFrom?: string
  dateTo?: string
  carrierId?: string
  status?: DocumentDeliveryStatus
  returned?: boolean
  q?: string
  page?: number
  size?: number
  signal?: AbortSignal
}

/** A return can be confirmed once the document was reported and only once. Mirrors the server rule. */
export function canConfirmReturn(row: Pick<DocumentDeliveryRow, 'status' | 'returnedAt'>): boolean {
  return row.status !== 'PENDING' && row.returnedAt === null
}

/** `planning.document_delivery:read`. */
export function fetchDocumentDeliveries(params: DocumentDeliveryListParams): Promise<PageResponse<DocumentDeliveryRow>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<DocumentDeliveryRow>>('/document-deliveries', { companyId, signal, query })
}

/** `planning.document_delivery:read`. Same date and carrier filters as the list, nothing else. */
export function fetchDocumentDeliverySummary(params: {
  companyId: string; dateFrom?: string; dateTo?: string; carrierId?: string; signal?: AbortSignal
}): Promise<DocumentDeliverySummary> {
  const { companyId, signal, ...query } = params
  return apiRequest<DocumentDeliverySummary>('/document-deliveries/summary', { companyId, signal, query })
}

/** `planning.document_delivery:read`. */
export function fetchDocumentDelivery(companyId: string, id: string, signal?: AbortSignal): Promise<DocumentDeliveryDetail> {
  return apiRequest<DocumentDeliveryDetail>(`/document-deliveries/${id}`, { companyId, signal })
}

/** `planning.document_delivery:return`. The office confirms the signed copy is back; never the carrier. */
export function confirmDocumentReturn(companyId: string, id: string, remark?: string | null): Promise<DocumentDeliveryDetail> {
  return apiRequest<DocumentDeliveryDetail>(`/document-deliveries/${id}/return`, {
    method: 'POST',
    companyId,
    body: remark ? { remark } : {},
  })
}

/** The bytes of one photo or signature, through the API: they have no public address. */
export function downloadDocumentDeliveryEvidence(
  companyId: string, id: string, evidenceId: string, signal?: AbortSignal,
): Promise<DownloadedFile> {
  return apiDownload(`/document-deliveries/${id}/evidence/${evidenceId}/content`, { companyId, signal })
}
