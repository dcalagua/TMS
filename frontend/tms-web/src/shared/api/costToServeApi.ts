import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { Schemas } from './schemas'

//
// Costo para servir (migración V68, ADR-026): el costo de cada viaje repartido entre sus pedidos
// por la base que eligió la empresa, versionado (recalcular crea una versión nueva, no pisa), y el
// reporte por cliente, destino o ruta. **Sin margen**: TMS no tiene tarifa de venta.
//

/** El enum `GroupBy` del reporte en el backend. */
export type CostToServeGroupBy = Schemas['CostToServeView']['groupBy']
export const COST_TO_SERVE_GROUPS: readonly CostToServeGroupBy[] = ['CUSTOMER', 'DESTINATION', 'ROUTE']

/** The backend's `CostAllocationBasis` enum, as `CompanySettingsView` publishes it. */
export type CostAllocationBasis = NonNullable<Schemas['CompanySettingsView']['costAllocationBasis']>
export const COST_ALLOCATION_BASES: readonly CostAllocationBasis[] =
  ['WEIGHT', 'EFFECTIVE_VOLUME', 'FLOOR_AREA', 'PALLETS', 'STOPS', 'EQUAL']

/** El enum `AllocationCostSource` del backend: qué cifra se repartió. */
export type AllocationCostSource = Schemas['CostAllocationViewRunView']['costSource']

/** Un grupo en una moneda. `key`/`label` null = «sin cliente/destino/ruta». */
export type CostToServeGroup = Schemas['CostToServeViewGroup']

/** El rango en una moneda, por viaje. */
export type CostToServeTotals = Schemas['CostToServeViewTotals']

/** El `CostToServeView` del backend. `marginAvailable` es siempre false: no hay tarifa de venta. */
export type CostToServeView = Schemas['CostToServeView']

export interface CostToServeQuery {
  from: string
  to: string
  groupBy: CostToServeGroupBy
}

export function fetchCostToServe(companyId: string, query: CostToServeQuery, signal?: AbortSignal): Promise<CostToServeView> {
  return apiRequest<CostToServeView>('/settlement/cost-to-serve', {
    companyId, signal, query: { from: query.from, to: query.to, groupBy: query.groupBy },
  })
}

export function downloadCostToServe(companyId: string, query: CostToServeQuery, format: 'CSV' | 'JSON'): Promise<DownloadedFile> {
  return apiDownload('/settlement/cost-to-serve/export', {
    companyId, query: { from: query.from, to: query.to, groupBy: query.groupBy, format },
  })
}

/** Lo que recibió un pedido. `allocatedAmount` null con `reason`: no se pudo medir. */
export type CostAllocationLineView = Schemas['CostAllocationViewLineView']

/** Una versión del reparto; recalcular crea la siguiente y no pisa esta. */
export type CostAllocationRunView = Schemas['CostAllocationViewRunView']

/** `current` es null cuando el viaje nunca se repartió. */
export type CostAllocationView = Schemas['CostAllocationView']

export function fetchTripAllocation(companyId: string, tripId: string, signal?: AbortSignal): Promise<CostAllocationView> {
  return apiRequest<CostAllocationView>(`/settlement/cost-allocation/trips/${tripId}`, { companyId, signal })
}

export function recalculateTripAllocation(companyId: string, tripId: string): Promise<CostAllocationView> {
  return apiRequest<CostAllocationView>(`/settlement/cost-allocation/trips/${tripId}/recalculate`, {
    method: 'POST', companyId,
  })
}
