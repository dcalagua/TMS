import { apiRequest, apiUpload } from './httpClient'
import type { GeocodePreviewRequest } from './geocodingApi'
import type { Query, Schemas } from './schemas'

//
// Asistencia IA (ADR-035). Toda respuesta trae primero lo determinista (hallazgos, cifras, una
// recomendación base) y, aparte, lo que redactó el modelo con su `aiStatus`. La pantalla nunca
// deduce de la prosa del modelo algo que no esté en los campos deterministas.
//

const BASE = '/intelligence'

/** Por qué la IA está o no disponible para la empresa, en el orden en que se comprueba. */
/** `FEATURE_DISABLED`: el operador apagó esa función para toda la instalación (`tms.ai.features.<código>.enabled`). */
export type AiAvailability = AiSettingsView['availability']

/** Si el texto vino del modelo y, si no, por qué. Solo `GENERATED` trae prosa. */
export type AiNarrationStatus = BriefingView['aiStatus']

export type AiSettingsView = Schemas['AiSettingsView']

export function fetchAiSettings(companyId: string, signal?: AbortSignal): Promise<AiSettingsView> {
  return apiRequest<AiSettingsView>(`${BASE}/settings`, { companyId, signal })
}

export function updateAiSettings(companyId: string, aiEnabled: boolean): Promise<AiSettingsView> {
  return apiRequest<AiSettingsView>(`${BASE}/settings`, {
    method: 'PUT', companyId, body: { aiEnabled } satisfies Schemas['AiSettingsRequest'],
  })
}

// --- IA-1: copiloto de la torre de control ---------------------------------------------------

export type FindingSeverity = BriefingFindingView['severity']

export type FindingCode = BriefingFindingView['code']

/**
 * The backend's `FindingItem` record. `reference` es el número de envío, código de destino o del
 * documento, nunca un nombre de persona; `metric`, minutos fuera de ventana o días para el vencimiento
 * (negativo = vencido); `factors` (ADR-036), en un riesgo de retraso predicho, los motivos (sin nombres).
 */
export type FindingItem = Schemas['FindingItem']

/** `whyItMatters` y `whatToDo` son prosa del modelo; `null` sin IA. */
export type BriefingFindingView = Schemas['BriefingViewFindingView']

export type BriefingView = Schemas['BriefingView']

export function fetchControlTowerBriefing(
  companyId: string, date?: string, signal?: AbortSignal,
): Promise<BriefingView> {
  return apiRequest<BriefingView>(`${BASE}/control-tower/briefing`, { companyId, signal, query: { date } })
}

// --- IA-3: explicar una diferencia de factura --------------------------------------------------

export type DiscrepancyRecommendation = DiscrepancyExplanationView['baselineRecommendation']

export type DiscrepancyExplanationView = Schemas['DiscrepancyExplanationView']

// --- «Pregúntale al TMS»: preguntas con herramientas de solo lectura (ADR-035, adenda) ----------

/**
 * Un turno anterior de la conversación. La conversación vive solo en el cliente. `role` es un patrón en el contrato.
 */
export type AskTurn = Omit<Schemas['AskRequestTurn'], 'role'> & { role: 'user' | 'assistant' }

/**
 * `name` es el nombre técnico de la herramienta (`trips_status`, `carrier_scorecard`...); `params`, los
 * argumentos que pasó el modelo, ya acotados por el servidor (nunca la empresa); `error`, por qué se
 * rechazó o falló la lectura, `null` si fue bien.
 */
export type AskToolUse = Schemas['AskViewToolUse']

/** Una pantalla que muestra los datos de la respuesta. La decide el servidor, no el modelo. */
export type AskLink = Schemas['AskViewLink']

/** `answer`: Markdown en español redactado por el modelo; `null` salvo con `aiStatus` GENERATED. */
export type AskView = Schemas['AskView']

/** Máximo de mensajes de historial que acepta el servidor (seis intercambios). */
export const ASK_MAX_HISTORY = 12

/** POST porque gasta tokens. Solo lee; 429 si se agotó el cupo diario de IA de la empresa. */
export function askTms(companyId: string, question: string, history: AskTurn[]): Promise<AskView> {
  return apiRequest<AskView>(`${BASE}/ask`, {
    method: 'POST', companyId,
    body: { question, history: history.slice(-ASK_MAX_HISTORY) } satisfies Schemas['AskRequest'],
  })
}

/** POST porque puede gastar tokens. Recomienda y no cambia nada; 429 si se agotó el cupo del día. */
export function explainDiscrepancy(companyId: string, discrepancyId: string): Promise<DiscrepancyExplanationView> {
  return apiRequest<DiscrepancyExplanationView>(
    `${BASE}/settlement/discrepancies/${encodeURIComponent(discrepancyId)}/explanation`,
    { method: 'POST', companyId },
  )
}

// --- IA-2: lector de documentos con visión -----------------------------------------------------

export type ReadableDocumentType = DocumentExtractionView['documentType']

export type CrossCheckStatus = CrossCheck['status']

/**
 * The backend's `CrossCheck` record: decidido por reglas en Java, nunca por el modelo. `field` es el
 * campo leído al que se refiere (`vehiclePlate`, `lines[2]`...); `referenceId`, el registro de TMS que
 * encontró (transportista, viaje, documento), si alguno.
 */
export type CrossCheck = Schemas['CrossCheck']

/** `confidence`: 0..1, la seguridad del modelo. */
export type ExtractedFieldView = Schemas['DocumentExtractionViewFieldView']

export type ExtractedLineView = Schemas['DocumentExtractionViewLineView']

export type ExtractionWarning = Schemas['DocumentExtractionViewWarning']

/**
 * The backend's `DocumentExtractionView` record. Una propuesta: el endpoint no guarda nada. `notes` son
 * observaciones del modelo para quien revisa (texto de IA).
 */
export type DocumentExtractionView = Schemas['DocumentExtractionView']

/**
 * The ids that tie a read document to its trip, order, delivery or carrier, each sent as a part of the same name: the
 * text parts of `POST /intelligence/documents/extract` but `documentType`, as the contract publishes them (springdoc
 * lists a multipart operation's text parts as its query parameters).
 */
export type DocumentExtractionContext = Omit<Query<'/intelligence/documents/extract', 'post'>, 'documentType'>

/** POST multipart; 429 si se agotó el cupo, 413 sobre 10 MB, 404 si el contexto no es de la empresa. */
export function extractDocument(
  companyId: string, documentType: ReadableDocumentType, file: File, context: DocumentExtractionContext = {},
  signal?: AbortSignal,
): Promise<DocumentExtractionView> {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('documentType', documentType)
  for (const [key, value] of Object.entries(context)) {
    if (value) formData.append(key, value)
  }
  return apiUpload<DocumentExtractionView>(`${BASE}/documents/extract`, { companyId, formData, signal })
}

// --- IA-5: normalización de direcciones --------------------------------------------------------

/** The backend's `AddressNormalizationView` record. Las partes son `null` salvo con `aiStatus` GENERATED. */
export type AddressNormalizationView = Schemas['AddressNormalizationView']

export type GeocodeVerdictOutcome = AiGeocodePreview['outcome']

/**
 * The backend's `AiGeocodePreviewView` record. `usedNormalized`: la dirección tal cual salía ambigua o
 * sin resultado y la normalizada dio algo mejor.
 */
export type AiGeocodePreview = Schemas['AiGeocodePreviewView']

export function normalizeAddress(companyId: string, request: GeocodePreviewRequest): Promise<AddressNormalizationView> {
  return apiRequest<AddressNormalizationView>(`${BASE}/addresses/normalize`, { method: 'POST', companyId, body: request })
}

export function aiGeocodePreview(companyId: string, request: GeocodePreviewRequest): Promise<AiGeocodePreview> {
  return apiRequest<AiGeocodePreview>(`${BASE}/addresses/geocode-preview`, { method: 'POST', companyId, body: request })
}

/** Para las filas ambiguas de «Geocodificar sin coordenadas». No escribe nada. */
export function aiLocationGeocodePreview(companyId: string, locationId: string): Promise<AiGeocodePreview> {
  return apiRequest<AiGeocodePreview>(
    `${BASE}/addresses/locations/${encodeURIComponent(locationId)}/geocode-preview`, { method: 'POST', companyId },
  )
}

// --- IA-4: pedidos desde texto libre -----------------------------------------------------------

export type OrderIntakeSource = OrderIntakeView['source']
export type MasterMatchStatus = MasterMatch['status']
export type AiConfidence = OrderDraftLine['confidence']

/** `id` es `null` para un material (se identifican por código), y `name` si no tiene descripción. */
export type MasterCandidate = Schemas['MasterMatchCandidate']

/** Cómo resolvió Java (no el modelo) una referencia del texto contra los maestros. `query` es lo que decía el texto. */
export type MasterMatch = Schemas['MasterMatch']

export type DraftIssue = Schemas['OrderDraftViewIssue']

export type OrderDraftLine = Schemas['OrderDraftViewLine']

/** `confidence`: origin, destination, customer, serviceDate, window, lines -> HIGH | MEDIUM | LOW. */
export type OrderDraft = Schemas['OrderDraftView']

export type OrderIntakeView = Schemas['OrderIntakeView']

/** Lee borradores de pedido de un texto pegado. No crea nada; 429 si se agotó el cupo del día. */
export function readOrdersFromText(
  companyId: string, request: Schemas['OrderIntakeRequest'],
): Promise<OrderIntakeView> {
  return apiRequest<OrderIntakeView>(`${BASE}/orders/intake`, { method: 'POST', companyId, body: request })
}

/** Lo mismo desde un archivo .txt, .eml, .csv o .xlsx (máx. 2 MB). El archivo no se guarda. */
export function readOrdersFromFile(
  companyId: string, file: File, source?: OrderIntakeSource,
): Promise<OrderIntakeView> {
  const formData = new FormData()
  formData.append('file', file)
  if (source) formData.append('source', source)
  return apiUpload<OrderIntakeView>(`${BASE}/orders/intake/file`, { companyId, formData })
}

// --- IA-6: asistente del conductor (portal) ----------------------------------------------------

export type ProblemContext = ProblemClassificationView['context']

/** `category` es un valor de `allowed` (tipo de incidencia o resultado de entrega); `null` sin sugerencia. */
export type ProblemClassificationView = Schemas['ProblemClassificationView']

/** Sugiere categoría, descripción y urgencia. No registra nada: el conductor confirma y envía. */
export function classifyPortalProblem(
  companyId: string, tripId: string,
  request: Schemas['ProblemClassificationRequest'],
  signal?: AbortSignal,
): Promise<ProblemClassificationView> {
  return apiRequest<ProblemClassificationView>(
    `/portal/trips/${encodeURIComponent(tripId)}/assist/classify-problem`,
    { method: 'POST', companyId, body: request, signal },
  )
}
