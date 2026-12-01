import { apiRequest } from './httpClient'

/** Mirrors the backend's `OrderTypeView` (V94, ADR-042). */
export interface OrderTypeView {
  id: string
  code: string
  name: string
  numberPrefix: string
  active: boolean
  version: number
  createdAt: string
  updatedAt: string
}

/** Mirrors `OrderTypeRequest`: one shape for create and update. */
export interface OrderTypeRequest {
  code: string
  name: string
  numberPrefix: string
  active?: boolean
}

export function fetchOrderTypes(companyId: string, signal?: AbortSignal): Promise<OrderTypeView[]> {
  return apiRequest<OrderTypeView[]>('/masterdata/order-types', { companyId, signal })
}

export function createOrderType(companyId: string, request: OrderTypeRequest): Promise<OrderTypeView> {
  return apiRequest<OrderTypeView>('/masterdata/order-types', { method: 'POST', companyId, body: request })
}

export function updateOrderType(companyId: string, id: string, request: OrderTypeRequest): Promise<OrderTypeView> {
  return apiRequest<OrderTypeView>(`/masterdata/order-types/${id}`, { method: 'PUT', companyId, body: request })
}

/** Mirrors `OriginShipmentNumberingView`: an origin's own shipment prefix and counter. */
export interface OriginShipmentNumberingView {
  originId: string
  prefix: string
  lastValue: number
  nextNumber: string
}

export function fetchOriginShipmentNumbering(companyId: string, signal?: AbortSignal): Promise<OriginShipmentNumberingView[]> {
  return apiRequest<OriginShipmentNumberingView[]>('/planning/origin-shipment-numbering', { companyId, signal })
}

export function setOriginShipmentPrefix(companyId: string, originId: string, prefix: string): Promise<OriginShipmentNumberingView> {
  return apiRequest<OriginShipmentNumberingView>(`/planning/origin-shipment-numbering/${originId}`, {
    method: 'PUT', companyId, body: { prefix },
  })
}

/** Same rule as the backend: a letter, up to five letters or digits, and a hyphen. */
export const NUMBER_PREFIX_PATTERN = /^[A-Za-z][A-Za-z0-9]{0,5}-$/
