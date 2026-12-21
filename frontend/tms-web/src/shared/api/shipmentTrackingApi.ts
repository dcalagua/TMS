import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

//
// Seguimiento de despachos (ADR-019 §2): los envíos que el almacén despachó de verdad - el
// despacho de ADR-013 - con su avance de paradas y el estado de sus documentos (ADR-018). Solo
// lectura, permiso `monitoring.transport:read`, como el resto del monitoreo. Las posiciones de un
// envío siguen saliendo de `trackingApi` (ADR-007) y no mueven nada.
//

/** Cómo compara lo que salió con el plan (ADR-013 §5). Lo decide el servidor. */
export type DispatchVerification = Schemas['ShipmentTrackingRowView']['dispatchVerification']

/** `PENDING` = con documentos pendientes; `COMPLETE` = ninguno pendiente. Omitido = todos. */
export type ShipmentDocumentsFilter = 'PENDING' | 'COMPLETE'

/**
 * The backend's `ShipmentTrackingStopView`, generated from its contract. `latitude` and `longitude` are null
 * together when the destination was never geocoded: no marker, never an invented point.
 */
export type ShipmentTrackingStop = Schemas['ShipmentTrackingStopView']

/**
 * The backend's `ShipmentTrackingRowView`: one trip with a current warehouse dispatch. La placa y el conductor van
 * como los reportó el almacén, no como se planificaron.
 */
export type ShipmentTrackingRow = Schemas['ShipmentTrackingRowView']

/** The backend's `ShipmentTrackingSummaryView`. */
export type ShipmentTrackingSummary = Schemas['ShipmentTrackingSummaryView']

export interface ShipmentTrackingQuery {
  /** `yyyy-mm-dd`, fecha de despacho en la zona de la empresa, ambos extremos incluidos. */
  dateFrom?: string
  dateTo?: string
  carrierId?: string
  /** Un `TripStatus`. */
  status?: string
  documents?: ShipmentDocumentsFilter
  q?: string
}

export interface ShipmentTrackingListParams extends ShipmentTrackingQuery {
  companyId: string
  page?: number
  size?: number
  signal?: AbortSignal
}

/** `monitoring.transport:read`. */
export function fetchShipmentTracking(params: ShipmentTrackingListParams): Promise<PageResponse<ShipmentTrackingRow>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<ShipmentTrackingRow>>('/monitoring/shipment-tracking', { companyId, signal, query: { ...query } })
}

/** `monitoring.transport:read`. Responde a las fechas y al transportista, no al estado ni a los documentos. */
export function fetchShipmentTrackingSummary(params: {
  companyId: string; dateFrom?: string; dateTo?: string; carrierId?: string; signal?: AbortSignal
}): Promise<ShipmentTrackingSummary> {
  const { companyId, signal, ...query } = params
  return apiRequest<ShipmentTrackingSummary>('/monitoring/shipment-tracking/summary', { companyId, signal, query: { ...query } })
}
