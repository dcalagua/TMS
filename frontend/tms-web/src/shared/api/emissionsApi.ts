import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { Schemas } from './schemas'

/**
 * Huella de carbono (migración V73): kg CO₂e de un viaje (su distancia × el factor del tipo de
 * vehículo), repartidos entre sus pedidos con la misma base del costo para servir, y el informe por
 * cliente, destino o ruta. Se calcula al leer y no se guarda.
 *
 * **Sin factor no hay cifra**: `status` distinto de `CALCULATED` es «sin datos», nunca cero.
 */

/** El enum `EmissionCalculator.Status` del backend: por qué hay o no hay cifra. */
export type EmissionStatus = Schemas['TripEmissionView']['status']

/** El enum `FuelType` del backend (V73). */
export type FuelType = NonNullable<Schemas['TripEmissionView']['fuelType']>

export const FUEL_TYPES: FuelType[] = ['DIESEL', 'GASOLINE', 'LPG', 'CNG', 'ELECTRIC', 'HYBRID', 'OTHER']

/** `kgCo2e` es null cuando el pedido no se pudo medir en la base (o el viaje no tiene cifra). */
export type OrderEmission = Schemas['TripEmissionViewOrderEmission']

/** `estimated`: algún tramo salió del estimador local, así que la huella también es estimada. */
export type TripEmissionView = Schemas['TripEmissionView']

export type EmissionGroupBy = Schemas['EmissionReportView']['groupBy']

/** `truncated`: el período tenía más viajes de los que lee un informe; hay que acortar el rango. */
export type EmissionReportView = Schemas['EmissionReportView']

export interface EmissionQuery {
  from: string
  to: string
  groupBy: EmissionGroupBy
}

export function fetchTripEmissions(companyId: string, tripId: string, signal?: AbortSignal): Promise<TripEmissionView> {
  return apiRequest<TripEmissionView>(`/settlement/emissions/trips/${tripId}`, { companyId, signal })
}

export function fetchEmissionReport(companyId: string, query: EmissionQuery, signal?: AbortSignal): Promise<EmissionReportView> {
  return apiRequest<EmissionReportView>('/settlement/emissions', {
    companyId, signal, query: { from: query.from, to: query.to, groupBy: query.groupBy },
  })
}

export function downloadEmissionReport(companyId: string, query: EmissionQuery, format: 'CSV' | 'JSON'): Promise<DownloadedFile> {
  return apiDownload('/settlement/emissions/export', {
    companyId, query: { from: query.from, to: query.to, groupBy: query.groupBy, format },
  })
}
