import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/**
 * The backend's `InvoiceStatus` enum (migración V46), en orden de vida.
 *
 * Fase 65: tras `EXPORTED` vienen los estados de pago - lo que el ERP pagó, registrado en TMS.
 * `EXPORTED` ya no es terminal. `ON_HOLD` es una retención con motivo, no un rechazo.
 */
export type InvoiceStatus = CarrierInvoiceView['status']
export const INVOICE_STATUSES: readonly InvoiceStatus[] = [
  'RECEIVED', 'MATCHING', 'MATCHED', 'DISCREPANCY', 'UNDER_REVIEW',
  'APPROVED', 'REJECTED', 'EXPORTED', 'SCHEDULED', 'PARTIALLY_PAID', 'PAID', 'ON_HOLD',
]

/**
 * The backend's `MatchStatus` enum.
 *
 * `UNMATCHABLE` no es un problema con la factura: es que TMS **no tiene opinión**, porque ningún
 * envío de la factura tiene coste estimado. Decirle a un auditor que una factura correcta está en
 * disputa desperdicia justo la atención que este módulo existe para dirigir.
 */
export type MatchStatus = MatchView['status']

/** `PENALTY` (V66) es la deducción del cargador; el aprobador la acepta en su propia fila. */
export type DiscrepancyType = FreightDiscrepancyView['type']

/**
 * La clase interna del comprobante (ADR-027). El código que le pone cada país (01/07/08 en Perú,
 * 01/04/05 en Ecuador, ninguno en el régimen genérico) llega en `TaxRegimeView.documentKinds`.
 */
export type DocumentKind = FiscalView['documentKind']
export const DOCUMENT_KINDS: readonly DocumentKind[] = ['INVOICE', 'CREDIT_NOTE', 'DEBIT_NOTE']

/** El régimen fiscal con que la empresa calcula sus impuestos (ADR-027). */
export type TaxRegimeCode = TaxRegimeView['regime']

export type WithholdingKind = WithholdingView['kind']
export const WITHHOLDING_KINDS: readonly WithholdingKind[] = [
  'PE_DETRACTION', 'PE_RETENTION', 'EC_INCOME_TAX_WITHHOLDING', 'EC_VAT_WITHHOLDING',
]

/** A qué se aplica la tasa de una retención. */
export type WithholdingBase = WithholdingRuleView['base']

export type TaxIdRule = TaxRegimeView['taxId']['rule']

export type PenaltyReferenceType = NonNullable<InvoiceLineView['penaltyReferenceType']>
export const PENALTY_REFERENCE_TYPES: readonly PenaltyReferenceType[] = [
  'TRIP_EXCEPTION', 'DELIVERY_FAILED', 'LATE_ARRIVAL', 'OTHER', 'FREIGHT_CLAIM',
]

export type DiscrepancyStatus = FreightDiscrepancyView['status']

/**
 * The backend's `ChargeCode` enum: de qué componente del flete habla una línea.
 *
 * `FREIGHT` es el flete todo incluido y el valor por defecto - las líneas anteriores a esta fase lo
 * llevan. Una línea con un código de componente se compara con **ese** componente de la estimación,
 * no con el viaje entero. `PENALTY` queda fuera de la comparación: TMS no estima penalidades.
 */
export type ChargeCode = InvoiceLineView['chargeCode']
export const CHARGE_CODES: readonly ChargeCode[] = [
  'FREIGHT', 'BASE', 'DISTANCE', 'WEIGHT', 'VOLUME', 'PALLETS', 'LOADING_METERS', 'STOP_OFF',
  'FUEL_SURCHARGE', 'WAITING_TIME', 'TOLL', 'OTHER_ACCESSORIAL', 'PENALTY',
]

/**
 * Contra qué cifra se comparó: el costo real cerrado del viaje o su estimación (el costo aún no se
 * cerró). `MIXED` sólo existe en la cabecera: unos viajes contra real y otros contra estimado.
 */
export type ExpectedBasis = NonNullable<MatchView['expectedBasis']>

export type ExportFormat = PayableExportView['format']

/**
 * The backend's `CarrierInvoiceSummaryView` record, generated from its contract: una fila de la cola de auditoría.
 *
 * - `expectedAmount` **null significa que no había nada con qué comparar**, nunca cero. La pantalla pinta un guion:
 *   pintar 0,00 reportaría cada envío sin tarificar como un sobrecoste total.
 * - `fiscalDocumentCode`: el código del país (01, 04…); null en el régimen genérico.
 * - `dueDate`: null = sin vencimiento calculable.
 * - `invoicedAmount`: lo que la comparación enfrentó a `expectedAmount`, el flete **antes de impuestos**, del último
 *   cotejo; null sin cotejo. `totalAmount` es el total del comprobante CON impuestos y no se compara con lo esperado.
 */
export type CarrierInvoiceSummaryView = Schemas['CarrierInvoiceSummaryView']

/**
 * El «Facturado» que se pone al lado del «Esperado»: el mismo importe que comparó el servidor (antes de
 * impuestos). Sin cotejo, el total del comprobante. `withTaxes` es el total cuando difiere del comparado,
 * para decirlo aparte y que nadie reste un total con IGV de un esperado sin IGV.
 */
export function comparableInvoiced(row: Pick<CarrierInvoiceSummaryView, 'totalAmount' | 'invoicedAmount'>): {
  amount: number
  withTaxes: number | null
} {
  const compared = row.invoicedAmount
  if (compared === null) return { amount: row.totalAmount, withTaxes: null }
  return { amount: compared, withTaxes: compared === row.totalAmount ? null : row.totalAmount }
}

/**
 * The backend's `CarrierInvoiceView.LineView`. `chargeCode` nunca es null: una línea sin código es `FREIGHT`.
 *
 * `expectedAmount` es con qué se comparó **esta** línea. Para un código de componente, ese componente de la estimación
 * (BASE incluye los ajustes de mínimo y máximo); para `FREIGHT`, la cifra del viaje menos lo esperado de las otras
 * líneas de componente del mismo viaje. Null cuando el envío nunca se tarificó, no es de este transportista, o la línea
 * es `PENALTY` (fuera de la comparación). Nunca cero. `expectedBasis` dice contra qué cifra: costo real cerrado o
 * estimado.
 */
export type InvoiceLineView = Schemas['CarrierInvoiceViewLineView']

/** Una nota que corrige la factura, tal como la factura la lista. */
export type NoteView = Schemas['CarrierInvoiceViewNoteView']

/**
 * The backend's `CarrierInvoiceView.WithholdingView`: una retención del documento. `label` es el nombre oficial del
 * país; `computedAmount`, lo que calculó TMS, y `overrideReason`, por qué alguien lo cambió.
 */
export type WithholdingView = Schemas['CarrierInvoiceViewWithholdingView']

/**
 * The backend's `ReportedWithholding`: lo que quien reporta el pago (el ERP o una persona) dice que se retuvo, con su
 * constancia. `amount` es null si no lo dijo.
 */
export type ReportedWithholding = Schemas['ReportedWithholding']

/**
 * La parte fiscal del documento (ADR-027), the backend's `CarrierInvoiceView.FiscalView`. `fiscalCountry` es el país del
 * régimen con que se recibió: congelado, aunque la empresa cambie después. `electronicValidation` es hoy siempre
 * `EXTERNAL_DEPENDENCY`: nadie consultó a la autoridad tributaria, y la pantalla no lo presenta como «válido».
 */
export type FiscalView = Schemas['CarrierInvoiceViewFiscalView']

/** `code` es el código del país; null en el régimen genérico. */
export type DocumentKindOption = Schemas['TaxRegimeViewDocumentKindView']

/**
 * Una retención del régimen, con lo que la empresa haya cambiado ya resuelto. `thresholdAmount`: sólo aplica si el
 * TOTAL supera este importe, null = sin umbral. `scale`: decimales del redondeo HALF_UP (0 = unidades enteras, como la
 * detracción). `requiresNoOther`: no aplica si ya aplicó alguna de éstas (la retención del IGV no va con detracción).
 */
export type WithholdingRuleView = Schemas['TaxRegimeViewWithholdingRuleView']

export type StoredWithholdingSetting = Schemas['TaxRegimeViewStoredWithholdingView']

/** Lo que la empresa guardó; null = hereda el valor por defecto. */
export type StoredFiscalSettings = Schemas['TaxRegimeViewStoredView']

/**
 * El régimen fiscal de la empresa, con los valores por defecto ya resueltos por el servidor (ADR-027). La pantalla no
 * trae ninguna tasa, código ni formato propio: todo sale de aquí. `fiscalCurrency` es null en el régimen genérico:
 * ninguna moneda se impone. `freightVatRate` es la tasa con que se adelanta un flete (Ecuador 0 %, Perú 18 %). Una tasa
 * declarada debe ser una de `allowedVatRates`; vacío = cualquiera entre 0 y 100.
 */
export type TaxRegimeView = Schemas['TaxRegimeView']

export function fetchFiscalSettings(companyId: string, signal?: AbortSignal): Promise<TaxRegimeView> {
  return apiRequest<TaxRegimeView>('/settlement/fiscal-settings', { companyId, signal })
}

/** Reemplaza lo guardado por la empresa (`settlement.tax:manage`); los null heredan. */
export interface FiscalSettingsUpdateRequest {
  fiscalCountry: string | null
  vatRate: number | null
  freightVatRate: number | null
  withholdings: StoredWithholdingSetting[]
}

export function updateFiscalSettings(companyId: string, request: FiscalSettingsUpdateRequest): Promise<TaxRegimeView> {
  return apiRequest<TaxRegimeView>('/settlement/fiscal-settings', { method: 'PUT', companyId, body: request })
}

/**
 * The backend's `CarrierInvoiceView.MatchView`: el veredicto y con qué se comparó. `expectedBasis` es null cuando no
 * hubo nada con qué comparar. La tolerancia va congelada: ampliarla el mes que viene no reescribe por qué esta factura
 * cuadró.
 */
export type MatchView = Schemas['CarrierInvoiceViewMatchView']

/**
 * The backend's `FreightDiscrepancyView` record. `invoiceLineId` es la línea de la que habla; null = de la cabecera o
 * del viaje entero. `detail` es la frase que explica la diferencia, compuesta en el servidor a partir de las cifras.
 */
export type FreightDiscrepancyView = Schemas['FreightDiscrepancyView']

export type SettlementApprovalView = Schemas['CarrierInvoiceViewApprovalView']

/** `alreadyExported` es `true` cuando ya existía: dos clics no crean dos obligaciones. */
export type PayableExportView = Schemas['PayableExportView']

/**
 * The backend's `CarrierInvoiceView` record, generated from its contract. `allowedTransitions` son los estados a los que
 * el servidor deja moverse: la pantalla los pinta, no los deduce. `dueDate`, `paidAmount`, `onHoldReason` y
 * `scheduledPaymentDate` (fase 65) son el estado de pago, tal como el ERP lo informó.
 */
export type CarrierInvoiceView = Schemas['CarrierInvoiceView']

export interface CarrierInvoiceRequest {
  carrierId: string
  /** Opcional con el número fiscal (ADR-027): el servidor lo compone. */
  invoiceNumber?: string | null
  invoiceDate: string
  currency: string
  totalAmount: number
  externalReference?: string | null
  notes?: string | null
  lines: {
    tripId?: string | null
    /** Null o ausente = `FREIGHT`. */
    chargeCode?: ChargeCode | null
    description: string
    quantity?: number | null
    unitAmount?: number | null
    /** Negativo sólo en una línea `PENALTY`, que dice por qué. */
    lineAmount: number
    penaltyReason?: string | null
    penaltyReferenceType?: PenaltyReferenceType | null
    penaltyReferenceId?: string | null
  }[]
  documentKind?: DocumentKind | null
  /** El número fiscal en el formato del régimen; con `issuerTaxId`, o ninguno. */
  documentNumber?: string | null
  issuerTaxId?: string | null
  subtotalAmount?: number | null
  taxRate?: number | null
  taxAmount?: number | null
  referencedInvoiceId?: string | null
  withholdingCertificates?: { kind: WithholdingKind; certificateNumber: string; certificateDate?: string | null }[]
  withholdingOverrides?: { kind: WithholdingKind; amount: number; reason: string }[]
}

export function fetchInvoices(
  companyId: string,
  params: { page?: number; size?: number; carrierId?: string; status?: InvoiceStatus[] } = {},
  signal?: AbortSignal,
): Promise<PageResponse<CarrierInvoiceSummaryView>> {
  return apiRequest<PageResponse<CarrierInvoiceSummaryView>>('/settlement/invoices', {
    companyId,
    signal,
    query: {
      page: params.page ?? 0,
      size: params.size ?? 25,
      ...(params.carrierId ? { carrierId: params.carrierId } : {}),
      ...(params.status?.length ? { status: params.status.join(',') } : {}),
    },
  })
}

export function fetchInvoice(companyId: string, id: string, signal?: AbortSignal): Promise<CarrierInvoiceView> {
  return apiRequest<CarrierInvoiceView>(`/settlement/invoices/${id}`, { companyId, signal })
}

export function receiveInvoice(companyId: string, request: CarrierInvoiceRequest): Promise<CarrierInvoiceView> {
  return apiRequest<CarrierInvoiceView>('/settlement/invoices', { method: 'POST', companyId, body: request })
}

export function matchInvoice(companyId: string, id: string): Promise<CarrierInvoiceView> {
  return apiRequest<CarrierInvoiceView>(`/settlement/invoices/${id}/match`, { method: 'POST', companyId })
}

export function beginInvoiceReview(companyId: string, id: string): Promise<CarrierInvoiceView> {
  return apiRequest<CarrierInvoiceView>(`/settlement/invoices/${id}/review`, { method: 'POST', companyId })
}

export function resolveDiscrepancy(
  companyId: string, id: string, discrepancyId: string,
  decision: Exclude<DiscrepancyStatus, 'OPEN'>, notes?: string | null,
): Promise<FreightDiscrepancyView> {
  return apiRequest<FreightDiscrepancyView>(
    `/settlement/invoices/${id}/discrepancies/${discrepancyId}/resolve`,
    { method: 'POST', companyId, body: { decision, notes } },
  )
}

export function approveInvoice(companyId: string, id: string, comment?: string | null): Promise<CarrierInvoiceView> {
  return apiRequest<CarrierInvoiceView>(`/settlement/invoices/${id}/approve`, {
    method: 'POST', companyId, body: { comment },
  })
}

export function rejectInvoice(companyId: string, id: string, comment: string): Promise<CarrierInvoiceView> {
  return apiRequest<CarrierInvoiceView>(`/settlement/invoices/${id}/reject`, {
    method: 'POST', companyId, body: { comment },
  })
}

/**
 * Repetirlo devuelve la misma exportación: dos clics no crean dos obligaciones. Si ya estaba
 * exportada, el servidor la devuelve **con su formato original**, pida el que se pida ahora.
 */
export function exportInvoice(
  companyId: string, id: string, format: ExportFormat = 'JSON',
): Promise<PayableExportView> {
  return apiRequest<PayableExportView>(`/settlement/invoices/${id}/export`, {
    method: 'POST', companyId, query: { format },
  })
}

// --- políticas de tolerancia -------------------------------------------------------------

/**
 * The backend's `TolerancePolicyView` record.
 *
 * `carrierId` null es la política de **toda la empresa**; la de un transportista la desplaza para sus facturas. Una
 * diferencia se acepta si cabe en el importe absoluto **o** en el porcentaje. `currency` es obligatoria cuando hay
 * importe absoluto: 5 USD y 5 EUR no son la misma tolerancia.
 */
export type TolerancePolicyView = Schemas['TolerancePolicyView']

/** Crear: el ámbito (empresa o transportista) se elige aquí y no cambia después. */
export interface TolerancePolicyCreateRequest {
  carrierId?: string | null
  absoluteAmount?: number | null
  percentage?: number | null
  currency?: string | null
}

/** Editar: sólo los límites. */
export interface TolerancePolicyUpdateRequest {
  absoluteAmount: number | null
  percentage: number | null
  currency: string | null
}

export function fetchTolerancePolicies(
  companyId: string, includeInactive = false, signal?: AbortSignal,
): Promise<TolerancePolicyView[]> {
  return apiRequest<TolerancePolicyView[]>('/settlement/tolerance-policies', {
    companyId, signal, query: { includeInactive },
  })
}

/** 409 cuando ya hay una política activa para el mismo ámbito. */
export function createTolerancePolicy(
  companyId: string, request: TolerancePolicyCreateRequest,
): Promise<TolerancePolicyView> {
  return apiRequest<TolerancePolicyView>('/settlement/tolerance-policies', {
    method: 'POST', companyId, body: request,
  })
}

export function updateTolerancePolicy(
  companyId: string, id: string, request: TolerancePolicyUpdateRequest,
): Promise<TolerancePolicyView> {
  return apiRequest<TolerancePolicyView>(`/settlement/tolerance-policies/${id}`, {
    method: 'PUT', companyId, body: request,
  })
}

export function deactivateTolerancePolicy(companyId: string, id: string): Promise<TolerancePolicyView> {
  return apiRequest<TolerancePolicyView>(`/settlement/tolerance-policies/${id}/deactivate`, {
    method: 'POST', companyId,
  })
}
