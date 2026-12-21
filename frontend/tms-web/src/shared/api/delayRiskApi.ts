import { apiRequest } from './httpClient'
import type { Query, Schemas } from './schemas'

//
// IA-8: riesgo de retraso predictivo aprendido del historial de la empresa (ADR-036). Una
// predicción informa a una persona: no mueve ningún estado, no fija una ETA y nunca avisa a un
// cliente. Leer pide `intelligence.copilot:read` y `monitoring.transport:read`; recalcular el
// modelo, `intelligence.settings:manage`.
//

const BASE = '/intelligence/delay-risk'

export type RiskBand = NonNullable<DelayRiskTrip['band']>
/** `HISTORY`: el modelo de la empresa; `RULE`: poco historial, responde la regla sobre la ETA. */
export type RiskProvenance = DelayRiskModelInfo['provenance']

export type DelayRiskFeature = DelayRiskFactor['code']

/**
 * The backend's `DelayRiskPredictor.Factor` record: un motivo, con la cifra que lo sostiene. `label`
 * es cómo se llama el valor (transportista, zona, destino); `secondaryLabel`, en `CARRIER_ZONE`, el
 * transportista; `lateRate`, la parte de las paradas con este valor que llegaron tarde (solo HISTORY);
 * `minutes`, la holgura (PLAN_SLACK) o el atraso (RUNNING_DELAY); `ratio`, tiempo real / planificado
 * de los tramos (LEG_SLOWNESS).
 */
export type DelayRiskFactor = Schemas['DelayRiskPredictorFactor']

export type DelayRiskModelInfo = Schemas['DelayRiskViewsModelInfo']

/** `probability` es `null` cuando la parada no se predice (ya atendida, en curso o sin ventana). */
export type DelayRiskStop = Schemas['DelayRiskViewsStopRisk']

/** `sampleSize`: paradas atendidas detrás de la predicción (las del modelo; 0 con la regla). */
export type DelayRiskTrip = Schemas['DelayRiskViewsTripRisk']

export type DelayRiskTrips = Schemas['DelayRiskViewsTripsView']

export type DelayRiskFit = Schemas['DelayRiskViewsFitView']

export type CalibrationBucket = Schemas['DelayRiskCalibrationBucket']

export type DelayRiskBacktest = Schemas['DelayRiskViewsBacktestView']

/**
 * Lo que una pantalla necesita de la respuesta (E2, `docs/performance/SCALE_10K_2026-12.md`): un
 * viaje (`tripId`, el espacio de trabajo) o el resumen por viaje sin paradas (`stops: false`, el mapa
 * en vivo y la tarjeta del modelo). Sin opciones, la respuesta completa de siempre.
 */
export type DelayRiskTripsOptions = Pick<Query<'/intelligence/delay-risk/trips'>, 'tripId' | 'stops'>

export const delayRiskKeys = {
  trips: (companyId: string, date: string | null, options?: DelayRiskTripsOptions) =>
    ['intelligence', 'delay-risk', 'trips', companyId, date ?? 'today', options?.tripId ?? 'all',
      options?.stops === false ? 'no-stops' : 'stops'] as const,
  backtest: (companyId: string, from: string, to: string) => ['intelligence', 'delay-risk', 'backtest', companyId, from, to] as const,
}

export function fetchDelayRiskTrips(companyId: string, date: string | null, signal?: AbortSignal,
  options?: DelayRiskTripsOptions): Promise<DelayRiskTrips> {
  const query: Record<string, string | undefined> = {
    date: date ?? undefined,
    tripId: options?.tripId,
    stops: options?.stops === false ? 'false' : undefined,
  }
  const hasQuery = Object.values(query).some((value) => value !== undefined)
  return apiRequest<DelayRiskTrips>(`${BASE}/trips`, { companyId, signal, query: hasQuery ? query : undefined })
}

export function fitDelayRisk(companyId: string): Promise<DelayRiskFit> {
  return apiRequest<DelayRiskFit>(`${BASE}/fit`, { method: 'POST', companyId })
}

export function fetchDelayRiskBacktest(companyId: string, from: string, to: string, signal?: AbortSignal): Promise<DelayRiskBacktest> {
  return apiRequest<DelayRiskBacktest>(`${BASE}/backtest`, { companyId, signal, query: { from, to } })
}
