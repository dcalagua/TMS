import { apiRequest, apiUpload } from './httpClient'
import type { GeocodePreview, GeocodePreviewRequest } from './geocodingApi'

//
// Asistencia IA (ADR-035). Toda respuesta trae primero lo determinista (hallazgos, cifras, una
// recomendación base) y, aparte, lo que redactó el modelo con su `aiStatus`. La pantalla nunca
// deduce de la prosa del modelo algo que no esté en los campos deterministas.
//

const BASE = '/intelligence'

/** Por qué la IA está o no disponible para la empresa, en el orden en que se comprueba. */
/** `FEATURE_DISABLED`: el operador apagó esa función para toda la instalación (`tms.ai.features.<código>.enabled`). */
export type AiAvailability = 'INSTALLATION_DISABLED' | 'NOT_CONFIGURED' | 'FEATURE_DISABLED' | 'COMPANY_DISABLED' | 'ENABLED'

/** Si el texto vino del modelo y, si no, por qué. Solo `GENERATED` trae prosa. */
export type AiNarrationStatus =
  | 'GENERATED'
  | 'INSTALLATION_DISABLED'
  | 'NOT_CONFIGURED'
  | 'FEATURE_DISABLED'
  | 'COMPANY_DISABLED'
  | 'BUDGET_EXHAUSTED'
  | 'REFUSED'
  | 'TRUNCATED'
  | 'FAILED'
  | 'NOTHING_TO_NARRATE'

export interface AiSettingsView {
  availability: AiAvailability
  installationEnabled: boolean
  companyEnabled: boolean
  model: string | null
  dailyTokenBudget: number
  tokensUsedToday: number
}

export function fetchAiSettings(companyId: string, signal?: AbortSignal): Promise<AiSettingsView> {
  return apiRequest<AiSettingsView>(`${BASE}/settings`, { companyId, signal })
}

export function updateAiSettings(companyId: string, aiEnabled: boolean): Promise<AiSettingsView> {
  return apiRequest<AiSettingsView>(`${BASE}/settings`, { method: 'PUT', companyId, body: { aiEnabled } })
}

// --- IA-1: copiloto de la torre de control ---------------------------------------------------

export type FindingSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW'

export type FindingCode =
  | 'STOPS_PAST_WINDOW'
  | 'DELAY_RISK'
  | 'TRIPS_OVERDUE'
  | 'TRIPS_DEPARTED_LATE'
  | 'OPEN_EXCEPTIONS'
  | 'DISPATCH_BLOCKED'
  | 'AWAITING_DISPATCH_CONFIRMATION'
  | 'ORDER_HOLD_ON_COMMITTED_TRIP'
  | 'SETTLEMENT_DISCREPANCIES'
  | 'FLEET_DOCUMENTS_EXPIRED'
  | 'FLEET_DOCUMENTS_EXPIRING'
  | 'UNPLANNED_ORDERS'
  | 'DRAFT_TRIPS'

export interface FindingItem {
  /** Número de envío, código de destino o del documento. Nunca un nombre de persona. */
  reference: string | null
  kind: string | null
  /** Minutos fuera de ventana, o días para el vencimiento (negativo = vencido). */
  metric: number | null
  amount: number | null
  currency: string | null
  link: string | null
  /** ADR-036: en un riesgo de retraso predicho, los motivos (para el modelo, sin nombres). */
  factors?: string[]
}

export interface BriefingFindingView {
  code: FindingCode | string
  severity: FindingSeverity
  count: number
  link: string | null
  items: FindingItem[]
  /** Prosa del modelo; `null` sin IA. */
  whyItMatters: string | null
  whatToDo: string | null
}

export interface BriefingView {
  date: string
  generatedAt: string
  findings: BriefingFindingView[]
  aiStatus: AiNarrationStatus
  aiModel: string | null
  aiCached: boolean
  summary: string | null
}

export function fetchControlTowerBriefing(
  companyId: string, date?: string, signal?: AbortSignal,
): Promise<BriefingView> {
  return apiRequest<BriefingView>(`${BASE}/control-tower/briefing`, { companyId, signal, query: { date } })
}

// --- IA-3: explicar una diferencia de factura --------------------------------------------------

export type DiscrepancyRecommendation = 'APPROVE' | 'REJECT' | 'REQUEST_CREDIT_NOTE' | 'INVESTIGATE'

export interface DiscrepancyExplanationView {
  discrepancyId: string
  invoiceId: string
  type: string
  expectedAmount: number | null
  invoicedAmount: number | null
  differenceAmount: number | null
  currency: string | null
  baselineRecommendation: DiscrepancyRecommendation
  baselineReason: string
  aiStatus: AiNarrationStatus
  aiModel: string | null
  aiCached: boolean
  summary: string | null
  likelyCauses: string[]
  recommendation: DiscrepancyRecommendation | null
  confidence: 'LOW' | 'MEDIUM' | 'HIGH' | null
  generatedAt: string
}

// --- «Pregúntale al TMS»: preguntas con herramientas de solo lectura (ADR-035, adenda) ----------

/** Un turno anterior de la conversación. La conversación vive solo en el cliente. */
export interface AskTurn {
  role: 'user' | 'assistant'
  content: string
}

export interface AskToolUse {
  /** Nombre técnico de la herramienta (`trips_status`, `carrier_scorecard`...). */
  name: string
  /** Los argumentos que pasó el modelo, ya acotados por el servidor. Nunca la empresa. */
  params: Record<string, unknown>
  rowCount: number
  /** Por qué se rechazó o falló la lectura; `null` si fue bien. */
  error: string | null
}

/** Una pantalla que muestra los datos de la respuesta. La decide el servidor, no el modelo. */
export interface AskLink {
  label: string
  path: string
}

export interface AskView {
  /** Markdown en español redactado por el modelo; `null` salvo con `aiStatus` GENERATED. */
  answer: string | null
  toolsUsed: AskToolUse[]
  links: AskLink[]
  aiStatus: AiNarrationStatus
  aiModel: string | null
  generatedAt: string
}

/** Máximo de mensajes de historial que acepta el servidor (seis intercambios). */
export const ASK_MAX_HISTORY = 12

/** POST porque gasta tokens. Solo lee; 429 si se agotó el cupo diario de IA de la empresa. */
export function askTms(companyId: string, question: string, history: AskTurn[]): Promise<AskView> {
  return apiRequest<AskView>(`${BASE}/ask`, {
    method: 'POST', companyId, body: { question, history: history.slice(-ASK_MAX_HISTORY) },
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

export type ReadableDocumentType = 'INVOICE' | 'REMISSION_GUIDE' | 'SIGNED_CARGO'

export type CrossCheckStatus = 'MATCH' | 'MISMATCH' | 'INVALID' | 'NOT_FOUND' | 'INFO'

/** Mirrors `CrossCheck`: decidido por reglas en Java, nunca por el modelo. */
export interface CrossCheck {
  code: string
  status: CrossCheckStatus
  /** El campo leído al que se refiere (`vehiclePlate`, `lines[2]`...). */
  field: string | null
  documentValue: string | null
  tmsValue: string | null
  /** El registro de TMS que encontró (transportista, viaje, documento), si alguno. */
  referenceId: string | null
}

export interface ExtractedFieldView {
  value: string
  /** 0..1, la seguridad del modelo. */
  confidence: number
}

export interface ExtractedLineView {
  description: string | null
  shipmentReference: string | null
  tripId: string | null
  shipmentNumber: string | null
  quantity: number | null
  unitAmount: number | null
  lineAmount: number | null
}

export interface ExtractionWarning {
  code: 'LOW_CONFIDENCE' | 'UNREADABLE_VALUE' | 'NOT_EXPECTED_DOCUMENT' | (string & {})
  field: string | null
}

/** Mirrors `DocumentExtractionView`. Una propuesta: el endpoint no guarda nada. */
export interface DocumentExtractionView {
  documentType: ReadableDocumentType
  aiStatus: AiNarrationStatus
  aiModel: string | null
  aiCached: boolean
  fields: Record<string, ExtractedFieldView>
  lines: ExtractedLineView[]
  warnings: ExtractionWarning[]
  crossChecks: CrossCheck[]
  /** Observaciones del modelo para quien revisa (texto de IA). */
  notes: string[]
  suggestedCarrierId: string | null
  suggestedCarrierName: string | null
  generatedAt: string
}

export interface DocumentExtractionContext {
  tripId?: string | null
  orderId?: string | null
  documentDeliveryId?: string | null
  carrierId?: string | null
}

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

/** Mirrors `AddressNormalizationView`. Las partes son `null` salvo con `aiStatus` GENERATED. */
export interface AddressNormalizationView {
  aiStatus: AiNarrationStatus
  aiModel: string | null
  aiCached: boolean
  original: string
  street: string | null
  number: string | null
  district: string | null
  city: string | null
  region: string | null
  country: string | null
  reference: string | null
  normalizedLine: string | null
  confidence: number | null
}

export type GeocodeVerdictOutcome = 'GEOCODED' | 'AMBIGUOUS' | 'FAILED'

/** Mirrors `AiGeocodePreviewView`. */
export interface AiGeocodePreview {
  locationId: string | null
  normalization: AddressNormalizationView
  preview: GeocodePreview
  /** La dirección tal cual salía ambigua o sin resultado y la normalizada dio algo mejor. */
  usedNormalized: boolean
  rawStatus: GeocodePreview['status']
  rawOutcome: GeocodeVerdictOutcome
  outcome: GeocodeVerdictOutcome
  reason: string
}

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

export type OrderIntakeSource = 'EMAIL' | 'WHATSAPP' | 'SPREADSHEET' | 'TEXT'
export type MasterMatchStatus = 'RESOLVED' | 'AMBIGUOUS' | 'UNKNOWN'
export type AiConfidence = 'HIGH' | 'MEDIUM' | 'LOW'

export interface MasterCandidate {
  /** `null` para un material: se identifican por código. */
  id: string | null
  code: string
  name: string
  score: number
}

/** Cómo resolvió Java (no el modelo) una referencia del texto contra los maestros de la empresa. */
export interface MasterMatch {
  status: MasterMatchStatus
  /** Lo que decía el texto. */
  query: string
  matchedBy: 'CODE' | 'NAME' | 'ONLY_ONE' | null
  id: string | null
  code: string | null
  name: string | null
  score: number
  candidates: MasterCandidate[]
}

export interface DraftIssue {
  field: string
  severity: 'ERROR' | 'WARNING'
  code: string
  detail: string | null
}

export interface OrderDraftLine {
  lineNumber: number
  material: MasterMatch
  materialCode: string | null
  materialDescription: string | null
  quantity: number | null
  uom: string | null
  confidence: AiConfidence
}

export interface OrderDraft {
  index: number
  origin: MasterMatch
  destination: MasterMatch
  customerName: string | null
  customerReference: string | null
  serviceDate: string | null
  priority: 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'
  windowStart: string | null
  windowEnd: string | null
  declaredWeightKg: number | null
  declaredPallets: number | null
  lines: OrderDraftLine[]
  /** origin, destination, customer, serviceDate, window, lines -> HIGH | MEDIUM | LOW */
  confidence: Record<string, AiConfidence>
  issues: DraftIssue[]
  sourceExcerpt: string | null
  ready: boolean
}

export interface OrderIntakeView {
  aiStatus: AiNarrationStatus
  aiModel: string | null
  aiCached: boolean
  source: OrderIntakeSource
  drafts: OrderDraft[]
  warnings: string[]
  readyCount: number
  generatedAt: string
}

/** Lee borradores de pedido de un texto pegado. No crea nada; 429 si se agotó el cupo del día. */
export function readOrdersFromText(
  companyId: string, request: { text: string; source: OrderIntakeSource; fileName?: string | null },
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

export type ProblemContext = 'INCIDENT' | 'STOP_FAILURE' | 'DELIVERY'

export interface ProblemClassificationView {
  aiStatus: AiNarrationStatus
  aiModel: string | null
  context: ProblemContext
  /** Un valor de `allowed`: tipo de incidencia o resultado de entrega. `null` sin sugerencia. */
  category: string | null
  description: string | null
  urgency: AiConfidence | null
  confidence: AiConfidence | null
  allowed: string[]
  generatedAt: string
}

/** Sugiere categoría, descripción y urgencia. No registra nada: el conductor confirma y envía. */
export function classifyPortalProblem(
  companyId: string, tripId: string,
  request: { context: ProblemContext; text: string; stopId?: string | null },
  signal?: AbortSignal,
): Promise<ProblemClassificationView> {
  return apiRequest<ProblemClassificationView>(
    `/portal/trips/${encodeURIComponent(tripId)}/assist/classify-problem`,
    { method: 'POST', companyId, body: request, signal },
  )
}
