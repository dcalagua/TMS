import { apiRequest } from './httpClient'
import type { AiAvailability } from './intelligenceApi'

//
// Centro de IA y Valor generado (ADR-035, adenda «AI hub»). Nada de esto llama al modelo: el
// catálogo de capacidades, los avisos del día y el valor son lectura determinista de los datos de
// la empresa. Las cifras llegan con los insumos de su fórmula (`inputs`) para que la pantalla pueda
// decir exactamente qué se multiplicó por qué.
//

const BASE = '/intelligence'

export type CapabilityKind = 'LANGUAGE_MODEL' | 'STATISTICAL' | 'ALGORITHM'

export interface AiCapability {
  code: string
  kind: CapabilityKind
  /** El código con que se mide en `tms.ai_usage`; null si no gasta tokens. */
  feature: string | null
  on: boolean
  /** ENABLED, INSTALLATION_DISABLED, NOT_CONFIGURED, FEATURE_DISABLED (interruptor del operador), COMPANY_DISABLED,
   * ALWAYS_ON, HISTORY, RULE, PROACTIVE_ON/OFF */
  reason: string
  link: string | null
  /** Si quien mira tiene los permisos de la pantalla donde vive. */
  accessible: boolean
  lastUsedAt: string | null
  callsThisMonth: number | null
  okCallsThisMonth: number | null
  tokensThisMonth: number | null
  detail: Record<string, unknown>
}

export interface AiFeatureUsage {
  feature: string
  calls: number
  okCalls: number
  tokens: number
}

export interface AiHubUsage {
  dailyTokenBudget: number
  tokensUsedToday: number
  tokensThisMonth: number
  callsThisMonth: number
  byFeatureToday: AiFeatureUsage[]
  byFeatureThisMonth: AiFeatureUsage[]
  costPerMillionTokens: number | null
  costCurrency: string
  estimatedCostToday: number | null
  estimatedCostThisMonth: number | null
}

export interface AiHubView {
  generatedAt: string
  availability: AiAvailability
  installationEnabled: boolean
  companyEnabled: boolean
  model: string | null
  capabilities: AiCapability[]
  usage: AiHubUsage
  proactive: { enabled: boolean; scheduled: boolean; intervalMinutes: number }
  /** Los interruptores del operador por función (`tms.ai.features.<código>.enabled`): solo lectura aquí. */
  featureSwitches?: AiFeatureSwitch[]
}

/** Un interruptor por función de IA: configuración de la instalación, no de la empresa (ADR-035, adenda «Evals»). */
export interface AiFeatureSwitch {
  /** El código de medición (`tms.ai_usage.feature`). */
  feature: string
  enabled: boolean
  /** La propiedad que lo cambia, p. ej. `tms.ai.features.order-intake.enabled`. */
  property: string
}

export type InsightSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW'

export interface AiInsight {
  /** DELAY_RISK, INVOICE_DISCREPANCY, FLEET_DOCUMENT_EXPIRED, FLEET_DOCUMENT_EXPIRING,
   * ADDRESS_MISSING_COORDINATES, ADDRESS_IMPRECISE, DRIVER_MESSAGE_UNREAD */
  kind: string
  severity: InsightSeverity
  reference: string | null
  metric: number | null
  amount: number | null
  currency: string | null
  link: string | null
  args: Record<string, string | number | boolean | null>
}

export interface AiInsightsView {
  date: string
  generatedAt: string
  insights: AiInsight[]
  totals: Record<string, number>
  recoverable: Record<string, number>
  unavailable: string[]
}

export interface AiValueAssumptions {
  costPerKm: number | null
  currency: string
  planningMinutesPerOptimizedTrip: number
  minutesPerDocumentRead: number
  minutesPerOrderIntake: number
  hourlyLaborCost: number | null
  fallbackEmissionFactorKgPerKm: number | null
  aiCostPerMillionTokens: number | null
  aiCostCurrency: string
}

export interface AiHubSettings {
  proactiveAlerts: boolean
  assumptions: AiValueAssumptions
}

export type ValueUnit = 'KM' | 'KG_CO2E' | 'HOURS' | 'COUNT' | 'MONEY' | 'RATING'

export interface ValueMetric {
  code: string
  available: boolean
  unavailableReason: string | null
  value: number | null
  unit: ValueUnit
  money: number | null
  currency: string | null
  assumption: boolean
  inputs: Record<string, unknown>
}

export interface ValueTrendPoint {
  start: string
  end: string
  kmSaved: number
  optimizationMoney: number | null
  recoveredMoney: number | null
  laborMoney: number | null
  hoursSaved: number
  co2Kg: number
  satisfactionAverage: number | null
  surveys: number
}

export interface ValueReport {
  from: string
  to: string
  currency: string
  bucketing: 'WEEK' | 'MONTH'
  generatedAt: string
  assumptions: AiValueAssumptions
  costPerKm: { value: number | null; currency: string; source: 'SETTING' | 'OWN_FLEET_PROFILES' | 'NONE'; profiles: number }
  metrics: ValueMetric[]
  totalMoney: number
  totalHours: number
  otherCurrencyRecovered: Record<string, number>
  trend: ValueTrendPoint[]
  omitted: { code: string; reason: string }[]
}

export interface ProactiveScanResult {
  enabled: boolean
  delayRisks: number
  criticalFindings: number
  raised: number
  scannedAt: string
}

export const aiHubKeys = {
  hub: (companyId: string) => ['intelligence', 'hub', companyId] as const,
  insights: (companyId: string) => ['intelligence', 'hub', 'insights', companyId] as const,
  settings: (companyId: string) => ['intelligence', 'hub', 'settings', companyId] as const,
  value: (companyId: string, from: string, to: string) => ['intelligence', 'value', companyId, from, to] as const,
}

export function fetchAiHub(companyId: string, signal?: AbortSignal): Promise<AiHubView> {
  return apiRequest<AiHubView>(`${BASE}/hub`, { companyId, signal })
}

export function fetchAiInsights(companyId: string, signal?: AbortSignal): Promise<AiInsightsView> {
  return apiRequest<AiInsightsView>(`${BASE}/hub/insights`, { companyId, signal })
}

export function fetchAiHubSettings(companyId: string, signal?: AbortSignal): Promise<AiHubSettings> {
  return apiRequest<AiHubSettings>(`${BASE}/hub/settings`, { companyId, signal })
}

export function updateAiHubSettings(
  companyId: string,
  settings: { proactiveAlerts?: boolean; assumptions?: Partial<AiValueAssumptions> },
): Promise<AiHubSettings> {
  return apiRequest<AiHubSettings>(`${BASE}/hub/settings`, { method: 'PUT', companyId, body: settings })
}

export function runProactiveScan(companyId: string): Promise<ProactiveScanResult> {
  return apiRequest<ProactiveScanResult>(`${BASE}/hub/proactive/scan`, { method: 'POST', companyId })
}

export function fetchValueReport(companyId: string, from: string, to: string, signal?: AbortSignal): Promise<ValueReport> {
  return apiRequest<ValueReport>(`${BASE}/value`, { companyId, signal, query: { from, to } })
}
