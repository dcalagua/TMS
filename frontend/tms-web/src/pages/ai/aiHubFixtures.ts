import type { AiHubView, AiInsightsView, ValueReport } from "../../shared/api/aiHubApi";

// Fijaciones compartidas por las pruebas del Centro de IA y de Valor generado.

export const HUB_FIXTURE: AiHubView = {
  generatedAt: "2026-11-30T15:00:00Z",
  availability: "ENABLED",
  installationEnabled: true,
  companyEnabled: true,
  model: "claude-opus-5-5",
  capabilities: [
    { code: "CONTROL_TOWER_COPILOT", kind: "LANGUAGE_MODEL", feature: "CONTROL_TOWER_BRIEFING", on: true, reason: "ENABLED", link: "/control-tower", accessible: true, lastUsedAt: "2026-11-30T14:00:00Z", callsThisMonth: 12, okCallsThisMonth: 12, tokensThisMonth: 40000, detail: {} },
    { code: "ASK_TMS", kind: "LANGUAGE_MODEL", feature: "ASK_TMS", on: true, reason: "ENABLED", link: null, accessible: true, lastUsedAt: null, callsThisMonth: 0, okCallsThisMonth: 0, tokensThisMonth: 0, detail: {} },
    { code: "DELAY_RISK", kind: "STATISTICAL", feature: null, on: true, reason: "HISTORY", link: "/live-map", accessible: true, lastUsedAt: "2026-11-29T08:30:00Z", callsThisMonth: null, okCallsThisMonth: null, tokensThisMonth: null, detail: { sampleSize: 812, minSamples: 30 } },
    { code: "DOCUMENT_READER", kind: "LANGUAGE_MODEL", feature: "DOCUMENT_READER", on: true, reason: "ENABLED", link: "/settlement", accessible: false, lastUsedAt: null, callsThisMonth: 4, okCallsThisMonth: 4, tokensThisMonth: 9000, detail: {} },
    { code: "ROUTE_OPTIMIZATION", kind: "ALGORITHM", feature: null, on: true, reason: "ALWAYS_ON", link: "/trips", accessible: true, lastUsedAt: null, callsThisMonth: 37, okCallsThisMonth: null, tokensThisMonth: null, detail: { optimizedTripsThisMonth: 37 } },
    { code: "PROACTIVE_ALERTS", kind: "ALGORITHM", feature: null, on: true, reason: "PROACTIVE_ON", link: "/ai", accessible: true, lastUsedAt: null, callsThisMonth: null, okCallsThisMonth: null, tokensThisMonth: null, detail: { scheduled: false, intervalMinutes: 10 } },
  ],
  usage: {
    dailyTokenBudget: 200000, tokensUsedToday: 50000, tokensThisMonth: 49000, callsThisMonth: 16,
    byFeatureToday: [], byFeatureThisMonth: [{ feature: "CONTROL_TOWER_BRIEFING", calls: 12, okCalls: 12, tokens: 40000 }],
    costPerMillionTokens: 10, costCurrency: "USD", estimatedCostToday: 0.5, estimatedCostThisMonth: 0.49,
  },
  proactive: { enabled: true, scheduled: false, intervalMinutes: 10 },
  featureSwitches: [
    { feature: "CONTROL_TOWER_BRIEFING", enabled: true, property: "tms.ai.features.control-tower-briefing.enabled" },
    { feature: "ASK_TMS", enabled: true, property: "tms.ai.features.ask-tms.enabled" },
    { feature: "DOCUMENT_READER", enabled: true, property: "tms.ai.features.document-reader.enabled" },
  ],
};

export const INSIGHTS_FIXTURE: AiInsightsView = {
  date: "2026-11-30",
  generatedAt: "2026-11-30T15:00:00Z",
  insights: [
    { kind: "DELAY_RISK", severity: "HIGH", reference: "SH-000123", metric: 82, amount: null, currency: null, link: "/trips/t-1", args: { stop: 3, band: "HIGH" } },
    { kind: "INVOICE_DISCREPANCY", severity: "HIGH", reference: "F001-77", metric: null, amount: 350, currency: "PEN", link: "/settlement?invoice=i-1", args: { carrier: "Transportes Sur" } },
  ],
  totals: { DELAY_RISK: 1, INVOICE_DISCREPANCY: 1 },
  recoverable: { PEN: 350 },
  unavailable: [],
};

export const VALUE_FIXTURE: ValueReport = {
  from: "2026-09-02",
  to: "2026-11-30",
  currency: "PEN",
  bucketing: "WEEK",
  generatedAt: "2026-11-30T15:00:00Z",
  assumptions: {
    costPerKm: null, currency: "PEN", planningMinutesPerOptimizedTrip: 10, minutesPerDocumentRead: 5,
    minutesPerOrderIntake: 4, hourlyLaborCost: null, fallbackEmissionFactorKgPerKm: null, aiCostPerMillionTokens: null,
    aiCostCurrency: "USD",
  },
  costPerKm: { value: 2.5, currency: "PEN", source: "OWN_FLEET_PROFILES", profiles: 2 },
  metrics: [
    { code: "KM_SAVED", available: true, unavailableReason: null, value: 50, unit: "KM", money: null, currency: null, assumption: false, inputs: { trips: 3, baselineKm: 250, resultKm: 200 } },
    { code: "OPTIMIZATION_SAVINGS", available: true, unavailableReason: null, value: 125, unit: "MONEY", money: 125, currency: "PEN", assumption: false, inputs: { kmSaved: 50, costPerKm: 2.5, costPerKmSource: "OWN_FLEET_PROFILES", profiles: 2 } },
    { code: "CO2_AVOIDED", available: true, unavailableReason: null, value: 32, unit: "KG_CO2E", money: null, currency: null, assumption: false, inputs: { kmWithFactor: 40, kmWithFallback: 0, kmWithoutFactor: 10, fallbackFactor: null } },
    { code: "PLANNING_HOURS_SAVED", available: true, unavailableReason: null, value: 0.5, unit: "HOURS", money: null, currency: null, assumption: true, inputs: { trips: 3, minutesPerTrip: 10, hourlyLaborCost: null } },
    { code: "INVOICE_RECOVERED", available: true, unavailableReason: null, value: 400, unit: "MONEY", money: 400, currency: "PEN", assumption: false, inputs: { observed: 600, invoicesWithDiscrepancy: 5, otherCurrencies: { USD: 80 } } },
    { code: "DOCUMENTS_READ", available: true, unavailableReason: null, value: 12, unit: "COUNT", money: null, currency: null, assumption: true, inputs: { count: 12, minutesEach: 5, hours: 1, hourlyLaborCost: null } },
    { code: "ORDER_INTAKES", available: true, unavailableReason: null, value: 3, unit: "COUNT", money: null, currency: null, assumption: true, inputs: { count: 3, minutesEach: 4, hours: 0.2, hourlyLaborCost: null } },
    { code: "CUSTOMER_SATISFACTION", available: false, unavailableReason: "NO_PERMISSION", value: null, unit: "RATING", money: null, currency: null, assumption: false, inputs: {} },
  ],
  totalMoney: 525,
  totalHours: 1.7,
  otherCurrencyRecovered: { USD: 80 },
  trend: [
    { start: "2026-11-02", end: "2026-11-08", kmSaved: 40, optimizationMoney: 100, recoveredMoney: 300, laborMoney: null, hoursSaved: 1, co2Kg: 32, satisfactionAverage: null, surveys: 0 },
    { start: "2026-11-09", end: "2026-11-15", kmSaved: 10, optimizationMoney: 25, recoveredMoney: 100, laborMoney: null, hoursSaved: 0.7, co2Kg: 0, satisfactionAverage: null, surveys: 0 },
  ],
  omitted: [{ code: "LATE_DELIVERIES_AVOIDED", reason: "NOT_OBSERVABLE" }],
};
