import { apiRequest } from './httpClient'
import type { Schemas } from './schemas'

//
// Centro de IA y Valor generado (ADR-035, adenda «AI hub»). Nada de esto llama al modelo: el
// catálogo de capacidades, los avisos del día y el valor son lectura determinista de los datos de
// la empresa. Las cifras llegan con los insumos de su fórmula (`inputs`) para que la pantalla pueda
// decir exactamente qué se multiplicó por qué.
//

const BASE = '/intelligence'

export type CapabilityKind = AiCapability['kind']

/**
 * The backend's `AiHubView.Capability` record. `feature` es el código con que se mide en
 * `tms.ai_usage` (null si no gasta tokens); `accessible`, si quien mira tiene los permisos de la
 * pantalla donde vive. `reason`: ENABLED, INSTALLATION_DISABLED, NOT_CONFIGURED, FEATURE_DISABLED
 * (interruptor del operador), COMPANY_DISABLED, ALWAYS_ON, HISTORY, RULE, PROACTIVE_ON/OFF.
 */
export type AiCapability = Schemas['AiHubViewCapability']

export type AiFeatureUsage = Schemas['AiHubViewFeatureUsage']

export type AiHubUsage = Schemas['AiHubViewUsage']

/** `featureSwitches`: los interruptores del operador por función (`tms.ai.features.<código>.enabled`), solo lectura aquí. */
export type AiHubView = Schemas['AiHubView']

/**
 * Un interruptor por función de IA: configuración de la instalación, no de la empresa (ADR-035, adenda
 * «Evals»). `feature` es el código de medición (`tms.ai_usage.feature`); `property`, la propiedad que lo
 * cambia, p. ej. `tms.ai.features.order-intake.enabled`.
 */
export type AiFeatureSwitch = Schemas['AiHubViewFeatureSwitch']

export type InsightSeverity = AiInsight['severity']

/**
 * The backend's `AiInsightsService.Insight` record. `kind`: DELAY_RISK, INVOICE_DISCREPANCY,
 * FLEET_DOCUMENT_EXPIRED, FLEET_DOCUMENT_EXPIRING, ADDRESS_MISSING_COORDINATES, ADDRESS_IMPRECISE,
 * DRIVER_MESSAGE_UNREAD.
 */
export type AiInsight = Schemas['AiInsightsServiceInsight']

export type AiInsightsView = Schemas['AiInsightsServiceInsightsView']

export type AiValueAssumptions = Schemas['AiValueAssumptionsView']

export type AiHubSettings = Schemas['AiHubSettingsView']

export type ValueUnit = ValueMetric['unit']

export type ValueMetric = Schemas['AiValueViewsValueMetric']

export type ValueTrendPoint = Schemas['AiValueViewsTrendPoint']

export type ValueReport = Schemas['AiValueViewsValueReportView']

export type ProactiveScanResult = Schemas['ProactiveAiAlertServiceScanResult']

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
