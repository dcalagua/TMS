import { apiDownload, apiRequest, apiUpload, type DownloadedFile } from './httpClient'
import type { DocumentDeliveryReason, DocumentDeliveryStatus } from './documentDeliveriesApi'
import type { DeliveryResult, StopExecutionStatus, TripExceptionType } from './planningApi'
import type { CashPaymentMethod } from './cashOnDeliveryApi'
import type { Schemas } from './schemas'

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
 * Un viaje guardado en el teléfono (ADR-019) pudo escribirlo una versión anterior del portal: sin los campos `K`, que
 * el servidor siempre manda. Por eso aquí son opcionales, y el compilador exige leerlos con `?.` o `??`. Solo se
 * nombra el campo; su forma sale del contrato.
 */
type AbsentInOldCopies<T, K extends keyof T> = Omit<T, K> & Partial<Pick<T, K>>

/**
 * ADR-044: en qué sección del portal va el viaje. `UPCOMING` = confirmado o listo, aún sin salir
 * (solo lectura salvo la carga, el chat y «Iniciar viaje»); `ON_ROAD` = en ruta; `FINISHED` = cerrado.
 */
export type PortalTripPhase = Schemas['PortalTripSummaryView']['phase']

/**
 * The backend's `PortalTripSummaryView` record, generated from its contract.
 *
 * - `phase` (ADR-044): en una copia anterior falta y se deduce de `status` (`portalTripPhase`).
 * - `dispatchedAt`: el despacho del almacén, si no la salida real del viaje; null mientras no salió.
 * - `orderCount` y `recordedOrderCount`: los pedidos del viaje y cuántos ya tienen su entrega registrada en él, con
 *   cualquier resultado.
 * - `locationFeed`: solo con el viaje en ruta (ADR-033).
 */
export type PortalTripSummary = AbsentInOldCopies<Schemas['PortalTripSummaryView'],
  'phase' | 'plannedDepartureAt' | 'orderCount' | 'recordedOrderCount' | 'locationFeed'>

/**
 * Si la torre ya ve el camión sin ayuda del conductor (ADR-033). `gpsReporting` es «el GPS del camión mandó posición en
 * los últimos 30 min»; el portal no ve las cuentas de GPS del embarcador (V85), así que dice si un GPS está reportando,
 * no si hay uno instalado. En `lastPositionSource`, `DEVICE` es este teléfono o la app del conductor.
 */
export type PortalLocationFeed = Schemas['PortalTripSummaryViewLocationFeed']

/** The backend's `DocumentEvidenceRefView`: una foto o firma, sin sus bytes. */
export type EvidenceRef = Schemas['DocumentEvidenceRefView']

/**
 * The backend's `PortalDocumentView` record. `id` is the tracking row (`document_delivery.id`); the report endpoint
 * addresses the document by `documentId`, the logistics document (ADR-015). `editable` is false once the office
 * confirmed the return: the report is then final.
 */
export type PortalDocument = AbsentInOldCopies<Schemas['PortalDocumentView'], 'fiscal'>

/**
 * ADR-028: the authority's identity of the document (an Ecuadorian guide's clave de acceso). The document carries null
 * when the ERP sent none.
 */
export type PortalDocumentFiscal = Schemas['LogisticsDocumentPortFiscalIdentity']

/**
 * The backend's `PortalStopView` record.
 *
 * - `stopId` is null for the trailing group of documents whose order matched no stop, and with it the sequence and
 *   everything about the execution.
 * - V70: `executionStatus` is where the vehicle is in this stop, and `allowedExecutionTransitions` the moves the server
 *   allows next (empty unless the trip is on the road); `orders` are the ones delivered here.
 * - V75: the contact, the phone and what the driver must know there, as the office set them on the location.
 * - V98: `collectionTasks` are debts to collect at this stop without a delivery.
 */
export type PortalStop = AbsentInOldCopies<
  Omit<Schemas['PortalStopView'], 'documents' | 'orders'> & { documents: PortalDocument[]; orders: PortalStopOrder[] },
  'contactName' | 'contactPhone' | 'deliveryInstructions' | 'latitude' | 'longitude' | 'executionStatus'
  | 'allowedExecutionTransitions' | 'actualArrivalAt' | 'serviceStartedAt' | 'actualDepartureAt' | 'orders'
  | 'collectionTasks'>

/**
 * An order delivered at a portal stop (V70), the backend's `PortalStopOrderView`. The assigned amounts bound a partial
 * delivery; `delivery` is null while nothing was recorded for this order at this stop. `lines` (V75) are its products,
 * so a partial delivery can say which came back: empty when only part of the order travels on this trip (its refusal is
 * in kilos). `cashOnDelivery` (V93, ADR-041) es lo que el pedido pide cobrar en la puerta: null si nada.
 */
export type PortalStopOrder = AbsentInOldCopies<
  Omit<Schemas['PortalStopOrderView'], 'delivery' | 'cashOnDelivery'> & {
    delivery: PortalDelivery | null
    cashOnDelivery: PortalCashOnDelivery | null
  },
  'lines' | 'cashOnDelivery'>

/**
 * Cobro contra entrega de un pedido, como lo ve el conductor (V93). `paid` es dinero cobrado: todo menos crédito, neto
 * de correcciones, en cualquier viaje; `remaining`, lo que falta cobrar, nunca negativo. `collectOnFailedDelivery`
 * (V98): la empresa deja cobrar aunque la entrega haya fallado; si falta, no se permite.
 */
export type PortalCashOnDelivery = AbsentInOldCopies<Schemas['PortalStopOrderViewPortalCashOnDeliveryView'],
  'collectOnFailedDelivery'>

/**
 * V98 (ADR-046): una deuda que se cobra en esta parada sin entrega —una factura anterior—. Solo llegan
 * las de las paradas del viaje, y ninguna si la empresa tiene apagadas las tareas de cobro.
 */
export type PortalCollectionTask = Schemas['PortalStopOrderViewPortalCollectionTaskView']

/** Un pago registrado, o su corrección con signo. */
export type PortalCollection = Schemas['PortalStopOrderViewPortalCollectionView']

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
export type PortalOrderLine = Schemas['PortalStopOrderViewPortalOrderLineView']

/** One product the customer refused (V75), in the line's own unit. */
export type PortalRefusedLine = Schemas['PortalDeliveryViewRefusedLineView']

/**
 * The delivery the carrier (or the office, correcting it) recorded - `source` says who. `refusedLines` (V75) are the
 * products that came back.
 */
export type PortalDelivery = AbsentInOldCopies<Schemas['PortalDeliveryView'], 'refusedLines'>

/** A problem on the trip (V70), reported by the carrier or by the office. V88: `videoCount`, attached from the portal. */
export type PortalIncident = AbsentInOldCopies<Schemas['PortalIncidentView'], 'videoCount'>

/**
 * The backend's `PortalTripDetailView` record.
 *
 * - `evidenceEnabled` is false when the deployment has no evidence store: `DELIVERED` (photo mandatory) cannot be
 *   reported for a document, and a delivery result is recorded without photo or signature (V70).
 * - `routeChange` (ADR-037): the office changed the stop order after departure (re-optimised on the road, or added an
 *   urgent stop). `stops` already come in the new order; this is what the banner says. Null otherwise.
 * - `start` (ADR-044): si el conductor puede iniciar el viaje desde aquí y, si no, por qué. Solo mientras el viaje es
 *   «Próximo»; null en ruta o finalizado.
 */
export type PortalTripDetail = AbsentInOldCopies<
  Omit<Schemas['PortalTripDetailView'], 'trip' | 'stops' | 'incidents'> & {
    trip: PortalTripSummary
    stops: PortalStop[]
    incidents: PortalIncident[]
  },
  'incidents' | 'routeChange' | 'start'>

/** Por qué «Iniciar viaje» está deshabilitado (ADR-044). */
export type PortalTripStartBlocker = PortalTripStart['blockers'][number]

export type PortalTripStart = Schemas['PortalTripDetailViewTripStart']

/** La sección de un viaje, también para una copia antigua sin `phase`. */
export function portalTripPhase(trip: Pick<PortalTripSummary, 'phase' | 'status'>): PortalTripPhase {
  if (trip.phase) return trip.phase
  if (trip.status === 'IN_TRANSIT') return 'ON_ROAD'
  if (trip.status === 'COMPLETED') return 'FINISHED'
  return 'UPCOMING'
}

/**
 * The backend's `PortalTripDetailView.RouteChange`. ADR-045: `source` es DRIVER cuando el orden lo eligió el conductor
 * (libre o aprobado por la oficina).
 */
export type PortalRouteChange = Schemas['PortalTripDetailViewRouteChange']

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
        } satisfies Schemas['PortalArrivalRequest']
          | Schemas['TripStopExecutionRequest'] | Schemas['TripStopFailureRequest'],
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
        } satisfies Schemas['PortalTripStartRequest'],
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
        } satisfies Schemas['TripExceptionRequest'],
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
export type PortalInvoiceStatus = PortalInvoiceSummary['status']

/**
 * The backend's `PortalInvoiceViews.Summary`. `fiscalDocumentCode` es el código del país (01, 04…), null en el régimen
 * genérico; `openBalance` es null mientras la factura no está aprobada: aún no hay un saldo que pagar;
 * `withholdingTotalAmount`, lo que el cargador retiene o deposita aparte, null si no hay ninguna retención.
 */
export type PortalInvoiceSummary = Schemas['PortalInvoiceViewsSummary']

export type PortalInvoiceLine = Schemas['PortalInvoiceViewsLine']

export type PortalInvoicePayment = Schemas['PortalInvoiceViewsPayment']

/**
 * The backend's `PortalInvoiceViews.Detail`. `vatLabel` es el nombre del impuesto del régimen con que se recibió (IGV,
 * IVA…); aquí `withholdingTotalAmount` es cero, no null, si no hay ninguna retención.
 */
export type PortalInvoiceDetail = Schemas['PortalInvoiceViewsDetail']

/** `portal.invoice:read`. */
export function fetchPortalInvoices(companyId: string, signal?: AbortSignal): Promise<PortalInvoiceSummary[]> {
  return apiRequest<PortalInvoiceSummary[]>('/portal/invoices', { companyId, signal })
}

/** `portal.invoice:read`. */
export function fetchPortalInvoice(companyId: string, invoiceId: string, signal?: AbortSignal): Promise<PortalInvoiceDetail> {
  return apiRequest<PortalInvoiceDetail>(`/portal/invoices/${invoiceId}`, { companyId, signal })
}

// --- ubicación compartida (ADR-033) ----------------------------------------------------------

/**
 * Una ubicación del teléfono, tal como la midió `watchPosition`: el `PortalPositionRequest.Point` del backend,
 * generado desde su contrato. `recordedAt` (ISO-8601) es cuándo la midió el teléfono, no cuándo se envía.
 */
export type PortalPositionInput = Schemas['PortalPositionRequestPoint']

/** The backend's `PortalPositionResult`: guardadas, omitidas (repetidas, muy seguidas o imprecisas) y rechazadas. */
export type PortalPositionResult = Schemas['PortalPositionResult']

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
    body: { source: 'PORTAL_WEB', positions } satisfies Schemas['PortalPositionRequest'],
  })
}

// --- «Mi caja» (V98) ---------------------------------------------------------------------------
//
// Lo que el conductor (o el transportista, para todos sus conductores) cobró en un día, lo que tiene
// que rendir y si ya lo contó la oficina. Solo lectura: TMS registra, no mueve dinero (D-01).

export type PortalCashMethods = Schemas['PortalCashSummaryViewByMethod']

export type PortalCashTotal = Schemas['PortalCashSummaryViewCurrencyTotal']

export type PortalCashHandoverStatus = Schemas['PortalCashSummaryViewHandover']['status']

export type PortalCashTripCurrency = Schemas['PortalCashSummaryViewTripCurrency']

/** Un pedido con cobro (`ORDER`) o una tarea de cobro (`TASK`). */
export type PortalCashItem = Schemas['PortalCashSummaryViewItem']

export type PortalCashStop = Schemas['PortalCashSummaryViewStopCash']

export type PortalCashTrip = Schemas['PortalCashSummaryViewTripCash']

export type PortalCashSummary = Schemas['PortalCashSummaryView']

/** «Mi caja» de un día (por defecto, hoy en el servidor). */
export function fetchPortalCashSummary(companyId: string, date: string | null,
  signal?: AbortSignal): Promise<PortalCashSummary> {
  return apiRequest<PortalCashSummary>('/portal/cash-summary', { companyId, signal, query: { date } })
}
