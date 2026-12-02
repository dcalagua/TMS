import { apiDownload, apiRequest, apiUpload, type DownloadedFile } from './httpClient'
import type {
  DocumentDeliveryReason, DocumentDeliveryStatus, DocumentEvidenceType,
} from './documentDeliveriesApi'
import type { DocumentKind, ReportedWithholding, WithholdingView } from './settlementApi'
import type {
  DeliveryResult, StopExecutionStatus, TransportEventSource, TripExceptionType,
} from './planningApi'
import type { CashPaymentMethod } from './cashOnDeliveryApi'

//
// El portal de transportistas (ADR-018 §6). Lo usa un usuario con membresía de transportista y
// rol `CARRIER_OPERATOR` (todos los viajes de su transportista) o `CARRIER_DRIVER` (solo los de su
// conductor de flota, ADR-044): ve los viajes desde que la oficina los confirma y reporta documento a
// documento. Va por el mismo cliente HTTP que el resto (bearer + `X-Company-Id`).
//

export const IDEMPOTENCY_KEY_HEADER = 'Idempotency-Key'

/** At most this many photos per report; the server enforces the same bound. */
export const MAX_REPORT_PHOTOS = 5

/**
 * ADR-044: en qué sección del portal va el viaje. `UPCOMING` = confirmado o listo, aún sin salir
 * (solo lectura salvo la carga, el chat y «Iniciar viaje»); `ON_ROAD` = en ruta; `FINISHED` = cerrado.
 */
export type PortalTripPhase = 'UPCOMING' | 'ON_ROAD' | 'FINISHED'

export interface PortalTripSummary {
  tripId: string
  shipmentNumber: string
  status: string
  /** ADR-044. Ausente en una copia guardada por una versión anterior: se deduce de `status`. */
  phase?: PortalTripPhase
  planningDate: string
  /** ADR-044: la salida planificada, para ordenar los próximos. */
  plannedDepartureAt?: string | null
  /** El despacho del almacén, si no la salida real del viaje; null mientras no salió. */
  dispatchedAt: string | null
  originName: string | null
  vehicleLicensePlate: string | null
  driverName: string | null
  stopCount: number
  documentCount: number
  pendingCount: number
  deliveredCount: number
  rejectedCount: number
  notDeliveredCount: number
  returnedCount: number
  /**
   * Los pedidos del viaje y cuántos ya tienen su entrega registrada en él, con cualquier resultado.
   * Opcionales: una lista guardada sin señal por una versión anterior del portal no los trae.
   */
  orderCount?: number
  recordedOrderCount?: number
  /**
   * Solo con el viaje en ruta (ADR-033): si la torre ya ve el camión sin ayuda del conductor. `gpsReporting`
   * es «el GPS del camión mandó posición en los últimos 30 min»; el portal no ve las cuentas de GPS del
   * embarcador (V85), así que dice si un GPS está reportando, no si hay uno instalado.
   */
  locationFeed?: PortalLocationFeed | null
}

export interface PortalLocationFeed {
  gpsReporting: boolean
  lastPositionAt: string | null
  /** `DEVICE`: este teléfono o la app del conductor. `GPS`: el equipo del camión. */
  lastPositionSource: 'DEVICE' | 'GPS' | null
}

export interface EvidenceRef {
  id: string
  evidenceType: DocumentEvidenceType
  contentType: string
  uploadedAt: string
}

export interface PortalDocument {
  /** The tracking row (`document_delivery.id`). */
  id: string
  /** The logistics document (ADR-015). The report endpoint addresses the document by this id. */
  documentId: string
  documentType: string
  documentNumber: string
  orderNumbers: string[]
  customerName: string | null
  status: DocumentDeliveryStatus
  reasonCode: DocumentDeliveryReason | null
  remark: string | null
  reportedAt: string | null
  recordedAt: string | null
  returnedAt: string | null
  /** False once the office confirmed the return: the report is then final. */
  editable: boolean
  evidence: EvidenceRef[]
  /**
   * ADR-028: the authority's identity of the document (an Ecuadorian guide's clave de acceso), or
   * null when the ERP sent none. Optional: a trip cached offline before V69 has no such field.
   */
  fiscal?: PortalDocumentFiscal | null
}

/** Mirrors `LogisticsDocumentPort.FiscalIdentity`. */
export interface PortalDocumentFiscal {
  fiscalCountry: string | null
  fiscalDocumentCode: string | null
  authorizationNumber: string | null
}

export interface PortalStop {
  /** `null` for the trailing group of documents whose order matched no stop. */
  stopId: string | null
  sequence: number | null
  destinationName: string | null
  address: string | null
  /**
   * V75: who receives at the destination, their phone and what the driver must know there, as the
   * office set them on the location. Absent on a trip cached by an older version of the portal.
   */
  contactName?: string | null
  contactPhone?: string | null
  deliveryInstructions?: string | null
  /** WGS84 of the stop's destination (ADR-019 §2, additive): opens navigation. Absent on older servers. */
  latitude?: number | null
  longitude?: number | null
  documents: PortalDocument[]
  /**
   * V70: where the vehicle is in this stop, and the moves the server allows next (empty unless the
   * trip is on the road). Absent on a trip cached by an older version of the portal; null on the
   * trailing group without a stop.
   */
  executionStatus?: StopExecutionStatus | null
  allowedExecutionTransitions?: StopExecutionStatus[] | null
  actualArrivalAt?: string | null
  serviceStartedAt?: string | null
  actualDepartureAt?: string | null
  /** V70: the orders delivered here, each with what was recorded for it. */
  orders?: PortalStopOrder[]
  /** V98: debts to collect at this stop without a delivery. Absent on an older server or cached trip. */
  collectionTasks?: PortalCollectionTask[]
}

/** An order delivered at a portal stop (V70). The assigned amounts bound a partial delivery. */
export interface PortalStopOrder {
  orderId: string
  orderNumber: string
  customerName: string | null
  assignedWeightKg: number | null
  assignedVolumeM3: number | null
  assignedPallets: number | null
  /** Null while nothing was recorded for this order at this stop. */
  delivery: PortalDelivery | null
  /**
   * V75: the order's products, so a partial delivery can say which came back. Empty when only part
   * of the order travels on this trip (its refusal is in kilos); absent on an older cached trip.
   */
  lines?: PortalOrderLine[]
  /**
   * V93 (ADR-041): lo que el pedido pide cobrar en la puerta y lo ya registrado. `null` (o ausente en
   * un viaje guardado antes) cuando no hay nada que cobrar.
   */
  cashOnDelivery?: PortalCashOnDelivery | null
}

/** Cobro contra entrega de un pedido, como lo ve el conductor (V93). */
export interface PortalCashOnDelivery {
  currency: string
  amount: number
  acceptedMethods: CashPaymentMethod[]
  /** Dinero cobrado: todo menos crédito, neto de correcciones, en cualquier viaje. */
  paid: number
  onCredit: number
  /** Lo que falta cobrar, nunca negativo. */
  remaining: number
  collections: PortalCollection[]
  /**
   * V98: la empresa deja cobrar aunque la entrega haya fallado (el cliente paga y rechaza la
   * mercadería). Ausente en un servidor anterior o en una copia guardada antes: no se permite.
   */
  collectOnFailedDelivery?: boolean
}

/**
 * V98 (ADR-046): una deuda que se cobra en esta parada sin entrega —una factura anterior—. Solo llegan
 * las de las paradas del viaje, y ninguna si la empresa tiene apagadas las tareas de cobro.
 */
export interface PortalCollectionTask {
  taskId: string
  customerName: string
  documentType: 'INVOICE' | 'RECEIPT' | 'DEBIT_NOTE' | 'OTHER' | string
  documentNumber: string
  currency: string
  amount: number
  acceptedMethods: CashPaymentMethod[]
  dueDate: string | null
  notes: string | null
  collected: number
  remaining: number
  status: 'OPEN' | 'PARTIAL' | 'COLLECTED' | 'CANCELLED' | string
  collections: PortalCollection[]
}

export interface PortalCollection {
  id: string
  kind: 'COLLECTION' | 'ADJUSTMENT'
  method: CashPaymentMethod
  amount: number
  reference: string | null
  collectedAt: string
  hasVoucher: boolean
  source: string
}

/** Un cobro en la puerta (V93): con la entrega, o solo (`COLLECT`). */
export interface PortalCollectionInput {
  method: CashPaymentMethod
  amount: number
  currency?: string | null
  reference?: string | null
  notes?: string | null
  /** ISO-8601; cuando se cobró. */
  collectedAt?: string | null
  /** Foto del voucher, opcional. */
  voucher?: Blob | null
}

/** One product of an order (V75): how many were ordered, in what unit, and what one weighs. */
export interface PortalOrderLine {
  orderLineId: string
  lineNumber: number
  materialCode: string
  materialDescription: string | null
  quantity: number
  uom: string
  unitWeightKg: number | null
}

/** One product the customer refused (V75), in the line's own unit. */
export interface PortalRefusedLine {
  orderLineId: string
  lineNumber: number | null
  materialCode: string | null
  quantity: number
  uom: string
  notes: string | null
}

/** The delivery the carrier (or the office, correcting it) recorded - `source` says who. */
export interface PortalDelivery {
  id: string
  result: DeliveryResult
  deliveredAt: string | null
  receiverName: string | null
  receiverDocument: string | null
  notes: string | null
  source: TransportEventSource
  recordedAt: string | null
  evidenceCount: number
  refusedWeightKg: number | null
  refusedVolumeM3: number | null
  refusedPallets: number | null
  /** V75: the products that came back. Absent on an older cached trip. */
  refusedLines?: PortalRefusedLine[]
}

/** A problem on the trip (V70), reported by the carrier or by the office. */
export interface PortalIncident {
  id: string
  tripStopId: string | null
  stopSequence: number | null
  exceptionType: TripExceptionType
  status: 'OPEN' | 'RESOLVED'
  reportedAt: string
  notes: string | null
  resolvedAt: string | null
  /** V88: videos attached from the portal. Absent on an older cached trip. */
  videoCount?: number
}

export interface PortalTripDetail {
  trip: PortalTripSummary
  /**
   * False when the deployment has no evidence store: `DELIVERED` (photo mandatory) cannot be
   * reported for a document, and a delivery result is recorded without photo or signature (V70).
   */
  evidenceEnabled: boolean
  stops: PortalStop[]
  /** V70. Absent on a trip cached by an older version of the portal. */
  incidents?: PortalIncident[]
  /**
   * ADR-037: the office changed the stop order after departure (re-optimised on the road, or added an
   * urgent stop). `stops` already come in the new order; this is what the banner says. Null otherwise.
   */
  routeChange?: PortalRouteChange | null
  /**
   * ADR-044: si el conductor puede iniciar el viaje desde aquí y, si no, por qué. Solo mientras el
   * viaje es «Próximo»; null (o ausente) en ruta o finalizado.
   */
  start?: PortalTripStart | null
}

/** Por qué «Iniciar viaje» está deshabilitado (ADR-044). */
export type PortalTripStartBlocker =
  | 'EXTERNAL_CONFIRMATION_REQUIRED'
  | 'DRIVER_START_DISABLED'
  | 'LOAD_CHECK_REQUIRED'
  | 'NO_VEHICLE'
  | 'NO_DRIVER'

export interface PortalTripStart {
  allowed: boolean
  blockers: PortalTripStartBlocker[]
  dispatchMode: 'MANUAL' | 'HYBRID' | 'EXTERNAL_REQUIRED'
  loadCheckMode: 'OFF' | 'OPTIONAL' | 'REQUIRED'
}

/** La sección de un viaje, también para una copia antigua sin `phase`. */
export function portalTripPhase(trip: Pick<PortalTripSummary, 'phase' | 'status'>): PortalTripPhase {
  if (trip.phase) return trip.phase
  if (trip.status === 'IN_TRANSIT') return 'ON_ROAD'
  if (trip.status === 'COMPLETED') return 'FINISHED'
  return 'UPCOMING'
}

/** Mirrors `PortalTripDetailView.RouteChange`. */
export interface PortalRouteChange {
  changedAt: string
  /** ADR-045: DRIVER cuando el orden lo eligió el conductor (libre o aprobado por la oficina). */
  source: 'OPTIMIZED' | 'MANUAL' | 'DRIVER'
  baselineKm: number | null
  resultKm: number | null
}

/** The stop moves a carrier makes from the portal (V70). Skipping a stop is the office's decision. */
export type PortalStopTransition = 'arrive' | 'service' | 'complete' | 'fail'

/** What a stop move produces, so the screen can show it before the server answers. */
export const STOP_TRANSITION_TARGET: Record<PortalStopTransition, StopExecutionStatus> = {
  arrive: 'ARRIVED',
  service: 'IN_SERVICE',
  complete: 'COMPLETED',
  fail: 'FAILED',
}

/** The fields of the delivery form (V70). Refused amounts only for `PARTIAL`. */
export interface PortalDeliveryInput {
  result: DeliveryResult
  /** ISO-8601. When it happened at the door; omitted for `NOT_ATTEMPTED`. */
  deliveredAt?: string | null
  receiverName?: string | null
  receiverDocument?: string | null
  notes?: string | null
  refusedWeightKg?: number | null
  refusedVolumeM3?: number | null
  refusedPallets?: number | null
  /**
   * V75: which products the customer refused, for a `PARTIAL` delivery of an order that travels
   * whole. With no refused kilos, the server derives them from the products' unit weights.
   */
  refusedLines?: { orderLineId: string; quantity: number; notes?: string | null }[] | null
  photos: Blob[]
  signature?: Blob | null
  /** V88: one short clip (MP4, WebM or MOV - the server sniffs the bytes). */
  video?: Blob | null
  /** V93: the payment taken at the door, in the same request (one offline entry). */
  collection?: PortalCollectionInput | null
}

/**
 * One execution action of the portal (V70), as the offline queue keeps it and sends it. Each has
 * its `Idempotency-Key` on the queue entry, so a resend records nothing twice.
 */
export type PortalExecutionAction =
  | { type: 'STOP'; stopId: string; transition: PortalStopTransition; occurredAt: string;
      notes?: string | null; exceptionType?: TripExceptionType | null;
      /** V75, «Llegué» only: where the phone was, when the browser allowed it. Both or neither. */
      latitude?: number | null; longitude?: number | null;
      /** V88, «No se pudo atender» only: a video of what the driver found. */
      video?: Blob | null }
  | { type: 'DELIVERY'; stopId: string; orderId: string; input: PortalDeliveryInput }
  | { type: 'INCIDENT'; tripStopId: string | null; exceptionType: TripExceptionType; occurredAt: string;
      notes?: string | null;
      /** V88: a video of the problem, sent in the same request (multipart). */
      video?: Blob | null }
  /** V93: a payment for an order already delivered at this stop. */
  | { type: 'COLLECT'; stopId: string; orderId: string; input: PortalCollectionInput }
  /** V98: a payment for a collection task at this stop (no delivery). Only once the stop was reached. */
  | { type: 'COLLECT_TASK'; stopId: string; taskId: string; input: PortalCollectionInput }
  /**
   * ADR-044: «Iniciar viaje». Sale antes que las llegadas del mismo viaje (la cola respeta el orden).
   * Posición opcional (ambas o ninguna) y kilometraje opcional.
   */
  | { type: 'START'; startedAt: string; latitude?: number | null; longitude?: number | null;
      odometerKm?: number | null }

/** The video an action carries, if any (V88): the offline queue caps its size. */
export function actionVideo(action: PortalExecutionAction): Blob | null {
  switch (action.type) {
    case 'DELIVERY': return action.input.video ?? null
    case 'STOP': return action.transition === 'fail' ? action.video ?? null : null
    case 'INCIDENT': return action.video ?? null
    case 'COLLECT': return null
    case 'COLLECT_TASK': return null
    case 'START': return null
  }
}

export interface PortalReportInput {
  status: DocumentDeliveryStatus
  reasonCode?: DocumentDeliveryReason | null
  remark?: string | null
  /** ISO-8601. When it happened at the customer; the server uses its own clock when absent. */
  reportedAt?: string | null
  photos: Blob[]
  signature?: Blob | null
}

/** `portal.trip:read`. */
export function fetchPortalTrips(
  companyId: string,
  params: { days: number; pendingOnly: boolean },
  signal?: AbortSignal,
): Promise<PortalTripSummary[]> {
  return apiRequest<PortalTripSummary[]>('/portal/trips', { companyId, signal, query: params })
}

/** `portal.trip:read`. */
export function fetchPortalTrip(companyId: string, tripId: string, signal?: AbortSignal): Promise<PortalTripDetail> {
  return apiRequest<PortalTripDetail>(`/portal/trips/${tripId}`, { companyId, signal })
}

/** Builds the multipart body of a report. Exported for tests: the part names are the contract. */
export function buildReportFormData(input: PortalReportInput): FormData {
  const formData = new FormData()
  formData.append('status', input.status)
  if (input.reasonCode) formData.append('reasonCode', input.reasonCode)
  if (input.remark) formData.append('remark', input.remark)
  if (input.reportedAt) formData.append('reportedAt', input.reportedAt)
  input.photos.forEach((photo, index) => {
    formData.append('photos', photo, fileNameOf(photo, `foto-${index + 1}.jpg`))
  })
  if (input.signature) formData.append('signature', input.signature, 'firma.png')
  return formData
}

function fileNameOf(blob: Blob, fallback: string): string {
  return blob instanceof File && blob.name ? blob.name : fallback
}

/**
 * `portal.document:report`. The `Idempotency-Key` is the caller's: one per report attempt the
 * person started, reused on every retry of it, so a report that reached the server before the
 * network dropped is not recorded twice (ADR-018 §5).
 */
export function reportPortalDocument(
  companyId: string,
  tripId: string,
  documentId: string,
  input: PortalReportInput,
  idempotencyKey: string,
): Promise<PortalDocument> {
  return apiUpload<PortalDocument>(`/portal/trips/${tripId}/documents/${documentId}/report`, {
    companyId,
    formData: buildReportFormData(input),
    headers: { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey },
  })
}

/** Builds the multipart body of a delivery (V70). Exported for tests: the part names are the contract. */
export function buildDeliveryFormData(input: PortalDeliveryInput): FormData {
  const formData = new FormData()
  formData.append('result', input.result)
  const fields: [string, string | number | null | undefined][] = [
    ['deliveredAt', input.deliveredAt], ['receiverName', input.receiverName],
    ['receiverDocument', input.receiverDocument], ['notes', input.notes],
    ['refusedWeightKg', input.refusedWeightKg], ['refusedVolumeM3', input.refusedVolumeM3],
    ['refusedPallets', input.refusedPallets],
  ]
  for (const [name, value] of fields) {
    if (value !== null && value !== undefined && value !== '') formData.append(name, String(value))
  }
  // V75: one JSON field, so a product's optional note cannot slide onto its neighbour.
  if (input.refusedLines && input.refusedLines.length > 0) {
    formData.append('refusedLines', JSON.stringify(input.refusedLines))
  }
  input.photos.forEach((photo, index) => {
    formData.append('photos', photo, fileNameOf(photo, `foto-${index + 1}.jpg`))
  })
  if (input.signature) formData.append('signature', input.signature, 'firma.png')
  if (input.video) formData.append('video', input.video, fileNameOf(input.video, videoFileName(input.video)))
  // V93: the payment taken at the door travels with the delivery.
  if (input.collection) {
    const collection = input.collection
    formData.append('collectionMethod', collection.method)
    formData.append('collectionAmount', String(collection.amount))
    if (collection.currency) formData.append('collectionCurrency', collection.currency)
    if (collection.reference) formData.append('collectionReference', collection.reference)
    if (collection.voucher) formData.append('voucher', collection.voucher, fileNameOf(collection.voucher, 'voucher.jpg'))
  }
  return formData
}

/** The multipart body of a standalone collection (V93). Exported for tests: the part names are the contract. */
export function buildCollectionFormData(input: PortalCollectionInput): FormData {
  const formData = new FormData()
  formData.append('method', input.method)
  formData.append('amount', String(input.amount))
  if (input.currency) formData.append('currency', input.currency)
  if (input.reference) formData.append('reference', input.reference)
  if (input.notes) formData.append('notes', input.notes)
  if (input.collectedAt) formData.append('collectedAt', input.collectedAt)
  if (input.voucher) formData.append('voucher', input.voucher, fileNameOf(input.voucher, 'voucher.jpg'))
  return formData
}

/** A name with the extension of the recorded type; the server sniffs the bytes anyway. */
function videoFileName(video: Blob): string {
  const type = video.type.toLowerCase()
  return type.includes('webm') ? 'video.webm' : type.includes('quicktime') ? 'video.mov' : 'video.mp4'
}

/**
 * The multipart body of an incident or a failed stop with a video (V88). Exported for tests: the part
 * names are the contract (`CARRIER_APP_API_V1.md` §7c).
 */
export function buildProblemFormData(fields: {
  exceptionType: TripExceptionType | null | undefined; occurredAt: string; notes?: string | null;
  tripStopId?: string | null; video: Blob
}): FormData {
  const formData = new FormData()
  if (fields.exceptionType) formData.append('exceptionType', fields.exceptionType)
  formData.append('occurredAt', fields.occurredAt)
  if (fields.notes) formData.append('notes', fields.notes)
  if (fields.tripStopId) formData.append('tripStopId', fields.tripStopId)
  formData.append('video', fields.video, fileNameOf(fields.video, videoFileName(fields.video)))
  return formData
}

/**
 * Sends one execution action (V70): `portal.stop:execute` for a stop move or an incident,
 * `portal.delivery:report` for a delivery. Answers with the whole trip, as the screen shows it.
 */
export function sendPortalExecution(
  companyId: string,
  tripId: string,
  action: PortalExecutionAction,
  idempotencyKey: string,
  /** V88: the upload's progress, 0..1, for an action that carries a video. */
  onUploadProgress?: (fraction: number) => void,
): Promise<PortalTripDetail> {
  const headers = { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey }
  switch (action.type) {
    case 'STOP':
      if (action.transition === 'fail' && action.video) {
        return apiUpload<PortalTripDetail>(`/portal/trips/${tripId}/stops/${action.stopId}/fail`, {
          companyId, headers, onUploadProgress,
          formData: buildProblemFormData({
            exceptionType: action.exceptionType, occurredAt: action.occurredAt, notes: action.notes,
            video: action.video,
          }),
        })
      }
      return apiRequest<PortalTripDetail>(`/portal/trips/${tripId}/stops/${action.stopId}/${action.transition}`, {
        method: 'POST',
        companyId,
        headers,
        body: {
          occurredAt: action.occurredAt,
          notes: action.notes ?? null,
          ...(action.transition === 'fail' ? { exceptionType: action.exceptionType ?? null } : {}),
          ...(action.transition === 'arrive' && action.latitude != null && action.longitude != null
            ? { latitude: action.latitude, longitude: action.longitude }
            : {}),
        },
      })
    case 'DELIVERY':
      return apiUpload<PortalTripDetail>(
        `/portal/trips/${tripId}/stops/${action.stopId}/orders/${action.orderId}/delivery`,
        { companyId, headers, formData: buildDeliveryFormData(action.input), onUploadProgress },
      )
    case 'COLLECT':
      return apiUpload<PortalTripDetail>(
        `/portal/trips/${tripId}/stops/${action.stopId}/orders/${action.orderId}/collections`,
        { companyId, headers, formData: buildCollectionFormData(action.input) },
      )
    case 'COLLECT_TASK':
      return apiUpload<PortalTripDetail>(
        `/portal/trips/${tripId}/stops/${action.stopId}/collection-tasks/${action.taskId}/collections`,
        { companyId, headers, formData: buildCollectionFormData(action.input) },
      )
    case 'START':
      return apiRequest<PortalTripDetail>(`/portal/trips/${tripId}/start`, {
        method: 'POST',
        companyId,
        headers,
        body: {
          startedAt: action.startedAt,
          ...(action.latitude != null && action.longitude != null
            ? { latitude: action.latitude, longitude: action.longitude }
            : {}),
          ...(action.odometerKm != null ? { odometerKm: action.odometerKm } : {}),
        },
      })
    case 'INCIDENT':
      if (action.video) {
        return apiUpload<PortalTripDetail>(`/portal/trips/${tripId}/incidents`, {
          companyId, headers, onUploadProgress,
          formData: buildProblemFormData({
            exceptionType: action.exceptionType, occurredAt: action.occurredAt, notes: action.notes,
            tripStopId: action.tripStopId, video: action.video,
          }),
        })
      }
      return apiRequest<PortalTripDetail>(`/portal/trips/${tripId}/incidents`, {
        method: 'POST',
        companyId,
        headers,
        body: {
          tripStopId: action.tripStopId,
          exceptionType: action.exceptionType,
          occurredAt: action.occurredAt,
          notes: action.notes ?? null,
        },
      })
  }
}

/** `portal.trip:read`. */
export function downloadPortalEvidence(
  companyId: string, tripId: string, documentId: string, evidenceId: string, signal?: AbortSignal,
): Promise<DownloadedFile> {
  return apiDownload(`/portal/trips/${tripId}/documents/${documentId}/evidence/${evidenceId}/content`,
    { companyId, signal })
}

// --- Mis facturas (fase 65, ADR-027) -------------------------------------------------------
//
// Lo que el transportista ve de sus facturas: un estado simplificado (no ve la auditoría por
// dentro), el vencimiento, lo pagado y las retenciones con su comprobante. Sin copia en el
// teléfono: una factura no se reporta desde la calle, así que sin señal la pantalla sólo lo dice.

/** El estado que ve el transportista, no el `InvoiceStatus` de la oficina. */
export const PORTAL_INVOICE_STATUSES = [
  'IN_REVIEW', 'APPROVED', 'SCHEDULED', 'PARTIALLY_PAID', 'PAID', 'ON_HOLD', 'REJECTED',
] as const
export type PortalInvoiceStatus = (typeof PORTAL_INVOICE_STATUSES)[number]

export interface PortalInvoiceSummary {
  id: string
  invoiceNumber: string
  documentKind: DocumentKind
  /** El código del país (01, 04…); null en el régimen genérico. */
  fiscalDocumentCode: string | null
  invoiceDate: string
  currency: string
  totalAmount: number
  status: PortalInvoiceStatus
  dueDate: string | null
  paidAmount: number
  /** Null mientras la factura no está aprobada: aún no hay un saldo que pagar. */
  openBalance: number | null
  /** Lo que el cargador retiene o deposita aparte; null = ninguna retención. */
  withholdingTotalAmount: number | null
}

export interface PortalInvoiceLine {
  lineNumber: number
  description: string | null
  lineAmount: number
  chargeCode: string
}

export interface PortalInvoicePayment {
  paymentReference: string
  paidOn: string
  amount: number
  withholdings: ReportedWithholding[]
}

export interface PortalInvoiceDetail extends PortalInvoiceSummary {
  /** El nombre del impuesto del régimen con que se recibió (IGV, IVA…). */
  vatLabel: string | null
  withholdings: WithholdingView[]
  netAmount: number | null
  payableAmount: number | null
  rejectionReason: string | null
  lines: PortalInvoiceLine[]
  payments: PortalInvoicePayment[]
}

/** `portal.invoice:read`. */
export function fetchPortalInvoices(companyId: string, signal?: AbortSignal): Promise<PortalInvoiceSummary[]> {
  return apiRequest<PortalInvoiceSummary[]>('/portal/invoices', { companyId, signal })
}

/** `portal.invoice:read`. */
export function fetchPortalInvoice(companyId: string, invoiceId: string, signal?: AbortSignal): Promise<PortalInvoiceDetail> {
  return apiRequest<PortalInvoiceDetail>(`/portal/invoices/${invoiceId}`, { companyId, signal })
}

// --- ubicación compartida (ADR-033) ----------------------------------------------------------

/** Una ubicación del teléfono, tal como la midió `watchPosition`. */
export interface PortalPositionInput {
  /** ISO-8601: cuándo la midió el teléfono, no cuándo se envía. */
  recordedAt: string
  latitude: number
  longitude: number
  accuracyM?: number | null
  speedKph?: number | null
  headingDegrees?: number | null
}

/** Mirrors `PortalPositionResult`: guardadas, omitidas (repetidas, muy seguidas o imprecisas) y rechazadas. */
export interface PortalPositionResult {
  recorded: number
  skipped: number
  refused: number
}

/**
 * `portal.stop:execute`. Solo con el viaje en ruta (409 si no). El mismo endpoint que usa la app
 * Android del conductor (`docs/integrations/CARRIER_APP_API_V1.md`), con `source: PORTAL_WEB`.
 */
export function reportPortalPositions(
  companyId: string,
  tripId: string,
  positions: PortalPositionInput[],
  idempotencyKey: string,
): Promise<PortalPositionResult> {
  return apiRequest<PortalPositionResult>(`/portal/trips/${tripId}/positions`, {
    method: 'POST',
    companyId,
    headers: { [IDEMPOTENCY_KEY_HEADER]: idempotencyKey },
    body: { source: 'PORTAL_WEB', positions },
  })
}

// --- «Mi caja» (V98) ---------------------------------------------------------------------------
//
// Lo que el conductor (o el transportista, para todos sus conductores) cobró en un día, lo que tiene
// que rendir y si ya lo contó la oficina. Solo lectura: TMS registra, no mueve dinero (D-01).

export interface PortalCashMethods {
  cash: number
  transfer: number
  yapePlin: number
  check: number
  credit: number
}

export interface PortalCashTotal {
  currency: string
  byMethod: PortalCashMethods
  paid: number
  credit: number
  toHandIn: number
  handedIn: number
  pendingHandIn: number
  stillToCollect: number
}

export type PortalCashHandoverStatus = 'NOT_COUNTED' | 'PENDING' | 'CONFIRMED'

export interface PortalCashTripCurrency {
  currency: string
  byMethod: PortalCashMethods
  paid: number
  credit: number
  toHandIn: number
  stillToCollect: number
  handover: {
    status: PortalCashHandoverStatus | string
    expectedAmount: number
    handedAmount: number
    outstanding: number
  } | null
}

export interface PortalCashItem {
  kind: 'ORDER' | 'TASK'
  id: string
  label: string
  customerName: string | null
  currency: string
  amount: number
  collectedHere: number
  remaining: number
  deliveryResult: DeliveryResult | null
  collections: { method: CashPaymentMethod; amount: number; reference: string | null; collectedAt: string }[]
}

export interface PortalCashStop {
  stopId: string
  sequence: number | null
  destinationName: string | null
  items: PortalCashItem[]
}

export interface PortalCashTrip {
  tripId: string
  shipmentNumber: string
  tripStatus: string
  driverName: string | null
  currencies: PortalCashTripCurrency[]
  stops: PortalCashStop[]
}

export interface PortalCashSummary {
  date: string
  scope: 'DRIVER' | 'CARRIER'
  totals: PortalCashTotal[]
  trips: PortalCashTrip[]
}

/** «Mi caja» de un día (por defecto, hoy en el servidor). */
export function fetchPortalCashSummary(companyId: string, date: string | null,
  signal?: AbortSignal): Promise<PortalCashSummary> {
  return apiRequest<PortalCashSummary>('/portal/cash-summary', { companyId, signal, query: { date } })
}
