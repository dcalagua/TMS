import { apiDownload, apiRequest, type DownloadedFile } from './httpClient'
import type { TripStatus } from './planningApi'
import type { Query, Schemas } from './schemas'

//
// KPIs and reporting (`docs/domain/KPIS_REPORTING_V1.md`): one company, a span of operating days,
// every figure counted server-side.
//
// Its own client rather than another section of `controlTowerApi`, even though both endpoints sit
// behind `monitoring.transport:read`: the control tower is one day and refreshes on a timer, this is
// a range and refreshes when somebody changes a filter, and the two answer different questions. A
// file that held both would make it easy to reach for the wrong one.
//
// **Nothing here is computed in the browser.** Every percentage arrives as a number the backend
// divided, and every `null` means "nothing was measured" and must render as a dash - never as 0%
// and never as 100%. Deriving any of them here would give the product a second opinion about what
// "on time" means; the rule lives in `KpiRate` on the backend.
//

/**
 * The backend's `KpiShipmentsView`, generated from its contract.
 *
 * - `departuresMeasured` is the denominator of `onTimeDeparturePercent` and is sent so a screen can say what the
 *   percentage is *about*: 92% over five measured departures is a different claim from 92% over four hundred.
 * - `tripsRun` is `trips` minus the cancelled ones: the denominator of `completionPercent`.
 * - `byStatus` carries every `TripStatus`, padded server-side. OpenAPI publishes a map with free keys, so the
 *   keys are closed here with the enum.
 */
export type KpiShipmentsView = Omit<Schemas['KpiShipmentsView'], 'byStatus'> & { byStatus: Record<TripStatus, number> }

/**
 * The backend's `KpiServiceView` - what the vehicle did, and separately what the goods did.
 * `serviceWindowsMeasured`: stops with both a recorded arrival and a promised window. `deliveriesShort`:
 * partial, refused or failed; it deliberately excludes `NOT_ATTEMPTED` (see `DeliveryResult`).
 */
export type KpiServiceView = Schemas['KpiServiceView']

/** The backend's `KpiExceptionsView`. `per100Trips` is not a percentage: it may exceed 100. */
export type KpiExceptionsView = Schemas['KpiExceptionsView']

/**
 * The backend's `KpiUtilizationView`.
 *
 * Each percentage is the range's whole load over its whole capacity - never the average of the
 * per-shipment percentages. `trips` says how many shipments the three figures cover, which is not
 * the same as the range's shipment count: drafts and cancellations are outside it.
 */
export type KpiUtilizationView = Schemas['KpiUtilizationView']

/**
 * The backend's `KpiOrdersView`. `inputOrders === planned + unplanned`, always. `cancelled` is outside those
 * three figures: a withdrawn order was never work the plan failed to cover.
 */
export type KpiOrdersView = Schemas['KpiOrdersView']

/**
 * The backend's `KpiTenderView`. Counted in offers, not in shipments. `answered` is `accepted + rejected`, the
 * denominator of both rates; `expired` is a floor, not an exact figure: an offer that lapsed today may still be
 * awaiting a response.
 */
export type KpiTenderView = Schemas['KpiTenderView']

/**
 * The backend's `KpiCostView`. One per currency; there is no grand total and never will be. `variance` is about
 * the `tripsComparable` shipments carrying both figures: positive means it cost more than the tariff said, null
 * that nothing is comparable.
 */
export type KpiCostView = Schemas['KpiCostView']

/**
 * The backend's `KpiSettlementView.CarrierRow` - one per carrier **and** currency. There is no exchange rate in
 * TMS, so two currencies of the same carrier are two rows and never one sum. `amountObserved` is what was billed
 * over what was expected; `amountSaved`, the part of it refused.
 */
export type KpiSettlementCarrierRow = Schemas['KpiSettlementViewCarrierRow']

/**
 * The backend's `KpiSettlementView`: freight audit over the invoices *dated* in the range (`invoice_date`), not
 * the ones received in it. The cycle is received -> approved, in hours; null when nothing was approved.
 */
export type KpiSettlementView = Schemas['KpiSettlementView']

/**
 * The backend's `KpiFinanceView.CurrencyRow` (V68, ADR-026 §8): una moneda. `varianceAmount`
 * es facturado − provisionado de los viajes servidos en el rango que ya se facturaron.
 */
export type KpiFinanceCurrencyRow = Schemas['KpiFinanceViewCurrencyRow']

/**
 * The backend's `KpiFinanceView`. `averageDaysToPayment`: de aprobada a pagada (último pago), de las facturas
 * pagadas del todo en el rango.
 */
export type KpiFinanceView = Schemas['KpiFinanceView']

/** The backend's `KpiDailyRow` - one operating day, including the days nothing happened on. */
export type KpiDailyRow = Schemas['KpiDailyRow']

/**
 * The backend's `KpiReportView`, generated from its contract.
 *
 * `orders`, `tenders`, `cost`, `settlement` and `finance` are `null` when the caller does not hold the permission
 * that owns them (`orders.order:read`, `planning.tender:read`, `rates.trip_cost:read`,
 * `settlement.invoice:read`, `settlement.accrual:read`). Null is not empty: the
 * screen says "not available to you" rather than showing a zero it was never told.
 */
export type KpiReportView = Omit<Schemas['KpiReportView'], 'shipments'> & { shipments: KpiShipmentsView }

/**
 * - `from`: Inclusive. Omitted means thirty days before `to`, decided by the server.
 * - `to`: Inclusive. Omitted means today *in the company's time zone* - never the browser's.
 */
export type KpiParams = Query<'/reporting/kpis'> & { companyId: string; signal?: AbortSignal }

export function fetchKpiReport(params: KpiParams): Promise<KpiReportView> {
  const { companyId, signal, ...query } = params
  return apiRequest<KpiReportView>('/reporting/kpis', { companyId, signal, query })
}

/**
 * Downloads the daily table as CSV. The server names the file after the range it covers, so a copy
 * on somebody's desktop still says which days it is about.
 */
export function downloadKpiCsv(params: KpiParams): Promise<DownloadedFile> {
  const { companyId, signal, ...query } = params
  return apiDownload('/reporting/kpis/export', { companyId, query, signal })
}
