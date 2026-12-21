import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// The documents that travel with orders (ADR-015): invoices, delivery notes and remission guides
// recorded from the ERP. Read-only in TMS - nothing here moves an order, a trip or a delivery.
// ADR-028: any country's catalogue. TMS receives them; it never issues, signs or validates one with
// the SRI or SUNAT.
//

/** The backend's `LogisticsDocumentType` enum. */
export type LogisticsDocumentType = LogisticsDocumentView['documentType']

/**
 * The backend's `LogisticsDocumentPort.Fiscal` (ADR-028, V69), generated from its contract. Every field is null on a
 * document received without it - including every document received before V69.
 *
 * - `fiscalCountry`: ISO 3166-1 alpha-2 of the issuing authority (EC, PE, ...).
 * - `fiscalDocumentCode`: the authority's code, as sent: '06' SRI guía de remisión, '09' / '31' SUNAT GRE.
 * - `authorizationNumber`: SRI clave de acceso (49 digits) or SUNAT reference. Shown and copied, never verified.
 */
export type LogisticsDocumentFiscal = Schemas['LogisticsDocumentPortFiscal']

/** The backend's `LogisticsDocumentPort.Item`: a line of the guide, as issued. Never reconciled with the order. */
export type LogisticsDocumentItem = Schemas['LogisticsDocumentPortItem']

/** The backend's `LogisticsDocumentPort.Recipient`: a destinatario of the guide. */
export type LogisticsDocumentRecipient = Schemas['LogisticsDocumentPortRecipient']

/**
 * The backend's `LogisticsDocumentPort.Document`. `documentNumber` is exactly as issued, never parsed. `amount` is
 * informational only; null when the ERP did not send it - never a zero standing in for "unknown".
 */
export type LogisticsDocumentView = Schemas['LogisticsDocumentPortDocument']

/** The backend's `TripDocumentQueryService.OrderDocuments`: one entry per order the trip carries. */
export type TripOrderDocumentsView = Schemas['TripDocumentQueryServiceOrderDocuments']

/** `orders.order:read`. */
export function fetchOrderDocuments(
  companyId: string, orderId: string, signal?: AbortSignal,
): Promise<LogisticsDocumentView[]> {
  return apiRequest<LogisticsDocumentView[]>(`/orders/${orderId}/documents`, { companyId, signal })
}

/** `planning.trip:read` **and** `orders.order:read`: a trip's documents are its orders' documents. */
export function fetchTripDocuments(
  companyId: string, tripId: string, signal?: AbortSignal,
): Promise<TripOrderDocumentsView[]> {
  return apiRequest<TripOrderDocumentsView[]>(`/planning/trips/${tripId}/documents`, { companyId, signal })
}
