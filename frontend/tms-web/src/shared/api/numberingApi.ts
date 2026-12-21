import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

/** The backend's `OrderTypeView` record (V94, ADR-042), generated from its contract. */
export type OrderTypeView = Schemas['OrderTypeView']

/** The backend's `OrderTypeRequest`, generated from its contract: one shape for create and update. */
export type OrderTypeRequest = Schemas['OrderTypeRequest']

export function fetchOrderTypes(companyId: string, signal?: AbortSignal): Promise<OrderTypeView[]> {
  return apiRequest<OrderTypeView[]>('/masterdata/order-types', { companyId, signal })
}

export function createOrderType(companyId: string, request: OrderTypeRequest): Promise<OrderTypeView> {
  return apiRequest<OrderTypeView>('/masterdata/order-types', { method: 'POST', companyId, body: request })
}

export function updateOrderType(companyId: string, id: string, request: OrderTypeRequest): Promise<OrderTypeView> {
  return apiRequest<OrderTypeView>(`/masterdata/order-types/${id}`, { method: 'PUT', companyId, body: request })
}

/** An origin's own shipment prefix and counter (ADR-042), generated from the backend's contract. */
export type OriginShipmentNumberingView = Schemas['OriginShipmentNumberingServiceOriginShipmentNumberingView']

export function fetchOriginShipmentNumbering(companyId: string, signal?: AbortSignal): Promise<OriginShipmentNumberingView[]> {
  return apiRequest<OriginShipmentNumberingView[]>('/planning/origin-shipment-numbering', { companyId, signal })
}

export function setOriginShipmentPrefix(companyId: string, originId: string, prefix: string): Promise<OriginShipmentNumberingView> {
  return apiRequest<OriginShipmentNumberingView>(`/planning/origin-shipment-numbering/${originId}`, {
    method: 'PUT', companyId,
    body: { prefix } satisfies Schemas['OriginShipmentNumberingServiceOriginShipmentNumberingRequest'],
  })
}

/** Same rule as the backend: a letter, up to five letters or digits, and a hyphen. */
export const NUMBER_PREFIX_PATTERN = /^[A-Za-z][A-Za-z0-9]{0,5}-$/
