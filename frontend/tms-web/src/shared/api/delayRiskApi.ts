import { apiRequest } from './httpClient'

//
// IA-8: riesgo de retraso predictivo aprendido del historial de la empresa (ADR-036). Una
// predicción informa a una persona: no mueve ningún estado, no fija una ETA y nunca avisa a un
// cliente. Leer pide `intelligence.copilot:read` y `monitoring.transport:read`; recalcular el
// modelo, `intelligence.settings:manage`.
//

const BASE = '/intelligence/delay-risk'

export type RiskBand = 'LOW' | 'MEDIUM' | 'HIGH'
/** `HISTORY`: el modelo de la empresa; `RULE`: poco historial, responde la regla sobre la ETA. */
export type RiskProvenance = 'HISTORY' | 'RULE'

export type DelayRiskFeature =
  | 'CARRIER'
  | 'CARRIER_ZONE'
  | 'DESTINATION'
  | 'ROUTE'
  | 'VEHICLE_TYPE'
  | 'WEEKDAY'
  | 'HOUR_BUCKET'
  | 'PLAN_SLACK'
  | 'RUNNING_DELAY'
  | 'OPEN_INCIDENTS'
  | 'LEG_SLOWNESS'

/** Mirrors `DelayRiskPredictor.Factor`: un motivo, con la cifra que lo sostiene. */
export interface DelayRiskFactor {
  code: DelayRiskFeature
  value: string | null
  /** Cómo se llama el valor (transportista, zona, destino), o `null`. */
  label: string | null
  /** En `CARRIER_ZONE`, el nombre del transportista. */
  secondaryLabel: string | null
  /** Parte de las paradas con este valor que llegaron tarde (solo HISTORY). */
  lateRate: number | null
  sampleSize: number | null
  weight: number
  /** Holgura (PLAN_SLACK) o atraso del viaje (RUNNING_DELAY), en minutos. */
  minutes: number | null
  /** Tiempo real / planificado de los tramos (LEG_SLOWNESS). */
  ratio: number | null
}

export interface DelayRiskModelInfo {
  provenance: RiskProvenance
  sampleSize: number
  lateCount: number
  baseRate: number | null
  fittedAt: string | null
  windowFrom: string | null
  windowTo: string | null
  minSamples: number
}

export interface DelayRiskStop {
  stopId: string
  sequence: number
  destinationId: string | null
  destinationCode: string | null
  destinationName: string | null
  executionStatus: string
  windowStart: string | null
  windowEnd: string | null
  plannedEtaAt: string | null
  projectedArrivalAt: string | null
  /** `null` cuando la parada no se predice (ya atendida, en curso o sin ventana). */
  probability: number | null
  band: RiskBand | null
  expectedDelayMinutes: number | null
  provenance: RiskProvenance | null
  sampleSize: number | null
  factors: DelayRiskFactor[]
}

export interface DelayRiskTrip {
  tripId: string
  shipmentNumber: string | null
  tripStatus: string
  carrierName: string | null
  probability: number | null
  band: RiskBand | null
  expectedDelayMinutes: number | null
  provenance: RiskProvenance | null
  /** Paradas atendidas detrás de la predicción (las del modelo; 0 con la regla). */
  sampleSize: number | null
  worstStopId: string | null
  worstStopSequence: number | null
  worstStopName: string | null
  factors: DelayRiskFactor[]
  runningDelayMinutes: number | null
  liveEstimate: boolean
  stops: DelayRiskStop[]
}

export interface DelayRiskTrips {
  date: string
  generatedAt: string
  model: DelayRiskModelInfo
  trips: DelayRiskTrip[]
}

export interface DelayRiskFit {
  fittedAt: string
  windowFrom: string
  windowTo: string
  sampleSize: number
  lateCount: number
  baseRate: number | null
  lambda: number
  offset: number
  destinationsMeasured: number
  provenance: RiskProvenance
  minSamples: number
}

export interface CalibrationBucket {
  label: string
  from: number
  to: number
  stops: number
  meanPredicted: number | null
  actualRate: number | null
}

export interface DelayRiskBacktest {
  from: string
  to: string
  trainFrom: string
  trainTo: string
  trainSampleSize: number
  provenance: RiskProvenance
  calibration: {
    stops: number
    late: number
    brierScore: number | null
    baseRateBrier: number | null
    bands: CalibrationBucket[]
    bins: CalibrationBucket[]
  }
}

/**
 * Lo que una pantalla necesita de la respuesta (E2, `docs/performance/SCALE_10K_2026-12.md`): un
 * viaje (`tripId`, el espacio de trabajo) o el resumen por viaje sin paradas (`stops: false`, el mapa
 * en vivo y la tarjeta del modelo). Sin opciones, la respuesta completa de siempre.
 */
export type DelayRiskTripsOptions = { tripId?: string; stops?: boolean }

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
