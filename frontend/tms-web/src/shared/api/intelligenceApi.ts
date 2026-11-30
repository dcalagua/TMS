import { apiRequest } from './httpClient'

//
// Asistencia IA (ADR-035). Toda respuesta trae primero lo determinista (hallazgos, cifras, una
// recomendación base) y, aparte, lo que redactó el modelo con su `aiStatus`. La pantalla nunca
// deduce de la prosa del modelo algo que no esté en los campos deterministas.
//

const BASE = '/intelligence'

/** Por qué la IA está o no disponible para la empresa, en el orden en que se comprueba. */
export type AiAvailability = 'INSTALLATION_DISABLED' | 'NOT_CONFIGURED' | 'COMPANY_DISABLED' | 'ENABLED'

/** Si el texto vino del modelo y, si no, por qué. Solo `GENERATED` trae prosa. */
export type AiNarrationStatus =
  | 'GENERATED'
  | 'INSTALLATION_DISABLED'
  | 'NOT_CONFIGURED'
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
