import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { Query, Schemas } from './schemas'

//
// Scorecard de transportistas (`docs/domain/CARRIER_SCORECARD_V1.md`): por transportista —y la
// flota propia— cómo corrieron sus viajes en un rango de días operativos.
//
// Igual que los KPIs: **nada se calcula en el navegador**. Cada porcentaje llega dividido por el
// backend y un `null` significa "no hubo denominador": se pinta "sin datos", nunca 0%.
//
// Cuatro bloques llegan `null` cuando la cuenta no tiene el permiso que los gobierna: ofertas
// (`planning.tender:read`), documentos (`planning.document_delivery:read`), facturas
// (`settlement.invoice:read`) y costo (`rates.trip_cost:read`). Los cuatro `*Visible` lo dicen una vez
// para todo el informe, para que la pantalla quite la columna en vez de llenarla de rayas.
//

/** `acceptancePercent`: aceptadas / (aceptadas + rechazadas + vencidas). */
export type CarrierTenderFigures = Schemas['CarrierScorecardViewTenderFigures']

/** `cargoReturnPercent`: cargos devueltos a la oficina / documentos entregados. */
export type CarrierDocumentFigures = Schemas['CarrierScorecardViewDocumentFigures']

/** Una moneda de las facturas del transportista con fecha en el rango. */
export type CarrierInvoiceFigures = Schemas['CarrierScorecardViewInvoiceFigures']

/** Una moneda del costo de sus viajes: el real si se registró, si no el estimado. */
export type CarrierCostFigures = Schemas['CarrierScorecardViewCostFigures']

/** Una fila. `carrierKey`: el id del transportista, o `OWN_FLEET`. Es lo que pide el detalle. */
export type CarrierScorecardRow = Schemas['CarrierScorecardViewCarrierRow']

/** `unattributedTrips`: viajes sin transportista ni vehículo, de nadie todavía. */
export type CarrierScorecardView = Schemas['CarrierScorecardView']

/** `departureLate` es null cuando la salida no se midió. */
export type CarrierScorecardTripRow = Schemas['CarrierScorecardQueriesPortTripRow']

/** `truncated`: la lista se cortó antes de `total`; el backend lo dice en vez de callarlo. */
export type CarrierScorecardTripsView = Schemas['CarrierScorecardTripsView']

export type CarrierScorecardParams = Query<'/reporting/carrier-scorecard'> & { companyId: string; signal?: AbortSignal }

export function fetchCarrierScorecard(params: CarrierScorecardParams): Promise<CarrierScorecardView> {
  const { companyId, signal, ...query } = params
  return apiRequest<CarrierScorecardView>('/reporting/carrier-scorecard', { companyId, signal, query })
}

export function fetchCarrierScorecardTrips(
  params: CarrierScorecardParams & { carrier: string },
): Promise<CarrierScorecardTripsView> {
  const { companyId, signal, ...query } = params
  return apiRequest<CarrierScorecardTripsView>('/reporting/carrier-scorecard/trips', { companyId, signal, query })
}

/** El scorecard en CSV. El servidor nombra el archivo con el rango que cubre. */
export function downloadCarrierScorecardCsv(params: CarrierScorecardParams): Promise<DownloadedFile> {
  const { companyId, signal, ...query } = params
  return apiDownload('/reporting/carrier-scorecard/export', { companyId, query, signal })
}
