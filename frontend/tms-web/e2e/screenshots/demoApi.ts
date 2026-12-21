import type { Page, Route } from "@playwright/test";
import { HUB_FIXTURE } from "../../src/pages/ai/aiHubFixtures";

/**
 * Un backend de demostración, servido desde Playwright, para fotografiar la interfaz.
 *
 * NO es un backend: solo responde a las lecturas que las pantallas fotografiadas piden, con datos
 * ficticios y deterministas (una distribuidora de Lima inventada). Toda escritura responde 200
 * vacío. Sirve para que `capture.spec.ts` produzca las imágenes del deck comercial sin necesitar
 * Spring Boot, Supabase ni una cuenta real; las pruebas de verdad siguen siendo las de `e2e/`.
 *
 * Los valores por defecto de `src/shared/config/env.ts` son los que se interceptan: el bundle se
 * construye sin `.env.local`, así que la API vive en `http://localhost:8080/api/v1` y Supabase en
 * `http://localhost:54321`.
 */

// The same values the bundle is built with: CI builds with VITE_* pointing at `.invalid` hosts, a laptop
// without `.env.local` falls back to the defaults of `src/shared/config/env.ts`. Intercepting anything
// else would leave the page talking to nobody.
export const API = (process.env.VITE_API_BASE_URL ?? "http://localhost:8080/api/v1").replace(/\/+$/, "");
const SUPABASE = (process.env.VITE_SUPABASE_URL ?? "http://localhost:54321").replace(/\/+$/, "");
// supabase-js keys the session by the first label of the project host (`sb-<label>-auth-token`).
const SESSION_KEY = `sb-${new URL(SUPABASE).hostname.split(".")[0]}-auth-token`;

export const COMPANY_ID = "c0000000-0000-4000-8000-000000000001";
const ORG_ID = "o0000000-0000-4000-8000-000000000001";
const USER_ID = "u0000000-0000-4000-8000-000000000001";

const CAPABILITIES = [
  "TRANSPORT_MONITOR_VIEW", "ORDERS_VIEW", "PLANNING_VIEW", "TRIPS_VIEW", "DOCUMENT_DELIVERY_VIEW",
  "CARRIER_SCORECARD_VIEW", "CLAIMS_VIEW", "APPOINTMENTS_VIEW", "SETTLEMENT_VIEW", "SETTLEMENT_MANAGE",
  "ACCRUAL_VIEW", "COST_TO_SERVE_VIEW", "WORK_ASSIGNMENT_VIEW", "MASTER_DATA_VIEW", "FLEET_VIEW",
  "RATES_VIEW", "OWN_FLEET_COSTING_VIEW", "IAM_VIEW", "INTEGRATION_VIEW", "CUSTOMER_NOTIFICATIONS_VIEW",
  "AUDIT_VIEW", "AI_COPILOT_VIEW", "AI_SETTINGS_MANAGE", "EMISSIONS_VIEW", "ORDERS_MANAGE", "PLANNING_MANAGE",
];
const PERMISSIONS = [
  "planning.trip:read", "planning.trip:manage", "orders.order:read", "orders.order:manage",
  "masterdata.location:read", "masterdata.material_profile:read", "fleet.document:read",
  "monitoring.transport:read", "intelligence.copilot:read", "settlement.invoice:read",
];

export const COMPANY = {
  id: COMPANY_ID, code: "GVN", name: "Grupo Valle Norte · Lima", timeZone: "America/Lima", defaultCountry: "PE",
  organization: { id: ORG_ID, code: "GVN", name: "Grupo Valle Norte" },
  permissions: PERMISSIONS, capabilities: CAPABILITIES, carrierId: null, carrierName: null,
  operationalStatus: { state: "ACTIVE", reason: null, appliedAt: null },
};

const CARRIER_COMPANY = {
  ...COMPANY, id: "c0000000-0000-4000-8000-000000000002", name: "Transportes Rímac (transportista)",
  capabilities: ["CARRIER_PORTAL", "CARRIER_INVOICES"], permissions: ["portal.trip:read", "portal.invoice:read", "portal.stop:execute", "portal.delivery:report", "portal.incident:report"],
  carrierId: "k0000000-0000-4000-8000-000000000001", carrierName: "Transportes Rímac",
};

const now = new Date();
const iso = (minutesFromNow: number) => new Date(now.getTime() + minutesFromNow * 60_000).toISOString();
const today = now.toISOString().slice(0, 10);

const PLACES = [
  { name: "CD Lurín", lat: -12.2745, lng: -76.8706 },
  { name: "Bodega San Isidro", lat: -12.0977, lng: -77.0365 },
  { name: "Minimarket Miraflores", lat: -12.1211, lng: -77.0297 },
  { name: "Tienda Surco", lat: -12.1447, lng: -76.9910 },
  { name: "Autoservicio Los Olivos", lat: -11.9918, lng: -77.0703 },
  { name: "Mayorista Ate", lat: -12.0262, lng: -76.9187 },
  { name: "Market Callao", lat: -12.0566, lng: -77.1181 },
  { name: "Bodega Chorrillos", lat: -12.1683, lng: -77.0186 },
  { name: "Tambo San Miguel", lat: -12.0776, lng: -77.0866 },
  { name: "Mercado SJL", lat: -11.9826, lng: -77.0035 },
];

const CARRIERS = ["Transportes Rímac", "Cargo Andino", "Flota propia", "Logística Pacífico"];
const DRIVERS = ["J. Quispe", "M. Huamán", "L. Torres", "R. Mendoza", "C. Flores", "A. Rojas", "P. Salazar", "D. Chávez"];
const PLATES = ["ABX-712", "C4K-208", "F2M-993", "BHT-450", "D7R-116", "AQZ-381", "B9L-674", "E3N-529"];
const STATES = ["ON_TIME", "ON_TIME", "AT_RISK", "ON_TIME", "LATE", "ON_TIME", "NO_SIGNAL", "ON_TIME"] as const;

function dimension(used: number, limit: number) {
  return { used, limit, remaining: limit - used, percentUsed: Math.round((used / limit) * 100), exceeded: used > limit, unlimited: false };
}

function trip(index: number, status: string) {
  const id = `t000000${index}-0000-4000-8000-00000000000${index}`;
  return {
    id, companyId: COMPANY_ID, planningRunId: "r0000000-0000-4000-8000-000000000001", planNumber: "PL-2611",
    planningDate: today, tripNumber: 1040 + index, shipmentNumber: `SH-${today.replaceAll("-", "").slice(2)}-${String(index + 1).padStart(3, "0")}`,
    status, originId: "o1", originCode: "LUR", originName: "CD Lurín", originLatitude: PLACES[0].lat, originLongitude: PLACES[0].lng,
    vehicleId: `v${index}`, vehicleCode: `V-${index + 10}`, vehicleLicensePlate: PLATES[index % PLATES.length], vehicleTypeCode: index % 2 ? "C10T" : "C5T",
    carrierId: `k${index % 4}`, carrierName: CARRIERS[index % 4], acceptedCarrierId: null, acceptedCarrierName: null, awaitsCarrierVehicle: false,
    driverId: `d${index}`, driverCode: `D-${index}`, driverName: DRIVERS[index % DRIVERS.length], driverPhone: null,
    driverLicenseNumber: null, driverLicenseExpiresOn: null, driverLicenseStatus: "VALID",
    routeId: "rt1", routeCode: `R-0${(index % 4) + 1}`, routeName: ["Lima Sur", "Lima Centro", "Lima Norte", "Lima Este"][index % 4],
    plannedDepartureAt: iso(-180 + index * 25), readyAt: null, actualDepartureAt: status === "IN_TRANSIT" || status === "COMPLETED" ? iso(-170 + index * 25) : null,
    actualCompletionAt: status === "COMPLETED" ? iso(-20) : null, cancelledAt: null, cancelReason: null,
    allowedTransitions: [], stopCount: 6 + (index % 5), orderCount: 9 + index, version: 1, createdAt: iso(-1440), updatedAt: iso(-30),
    capacity: {
      tripId: id, source: "LIVE", orderCount: 9 + index, withinCapacity: true, bindingDimension: "WEIGHT",
      weight: dimension(3200 + index * 410, 5000 + (index % 2) * 5000), volume: dimension(18 + index * 2, 34 + (index % 2) * 20),
      pallets: dimension(8 + index, 14 + (index % 2) * 8), floor: null, height: null,
    },
  };
}

const TRIP_STATUSES = ["IN_TRANSIT", "IN_TRANSIT", "IN_TRANSIT", "IN_TRANSIT", "IN_TRANSIT", "COMPLETED", "CONFIRMED", "COMPLETED", "READY_FOR_DISPATCH", "IN_TRANSIT"];
const TRIPS = TRIP_STATUSES.map((status, index) => trip(index, status));

const SUMMARY = {
  tripsDraft: 3, tripsScheduled: 9, tripsInTransit: 18, tripsCompleted: 27, tripsCancelled: 1,
  tripsDepartedLate: 2, tripsOverdue: 1, openExceptions: 4, outstandingStops: 96, stopsPastWindow: 3,
  ordersUnplanned: 142, blockedShipments: 1, openAdvisories: 5,
};

function liveVehicles() {
  return TRIPS.filter((item) => item.status === "IN_TRANSIT").concat(TRIPS.slice(0, 3).map((item, i) => ({ ...item, id: `${item.id}x${i}` })))
    .map((item, index) => {
      const target = PLACES[(index % (PLACES.length - 1)) + 1];
      const state = STATES[index % STATES.length];
      return {
        tripId: item.id, shipmentNumber: item.shipmentNumber, tripStatus: "IN_TRANSIT", carrierId: item.carrierId,
        carrierName: item.carrierName, vehiclePlate: item.vehicleLicensePlate, driverName: item.driverName, departedAt: iso(-150),
        state, signal: state === "NO_SIGNAL" ? "NONE" : "LIVE", scheduleState: state === "NO_SIGNAL" ? "UNKNOWN" : state,
        position: state === "NO_SIGNAL" ? null : {
          latitude: target.lat + 0.018 * Math.sin(index), longitude: target.lng + 0.022 * Math.cos(index),
          recordedAt: iso(-1), source: "GPS", speedKph: 28 + index * 3, headingDegrees: (index * 47) % 360, ageSeconds: 40,
        },
        nextStop: {
          stopId: `s${index}`, sequence: 3 + (index % 4), name: target.name, latitude: target.lat, longitude: target.lng,
          executionStatus: "PENDING", windowStart: iso(10), windowEnd: iso(70), etaAt: iso(15 + index * 4),
          etaBasis: "LIVE_POSITION", etaSource: "ROAD", minutesLate: state === "LATE" ? 22 : state === "AT_RISK" ? 6 : 0,
        },
        stopsDone: 2 + (index % 5), stopsTotal: 8 + (index % 3), openIncidents: state === "LATE" ? 1 : 0,
      };
    });
}

const LIVE = liveVehicles();
const LIVE_FLEET = {
  generatedAt: iso(0), staleAfterSeconds: 300, refreshSeconds: 25,
  totals: {
    total: LIVE.length, onTime: LIVE.filter((v) => v.state === "ON_TIME").length, atRisk: LIVE.filter((v) => v.state === "AT_RISK").length,
    late: LIVE.filter((v) => v.state === "LATE").length, noSignal: LIVE.filter((v) => v.state === "NO_SIGNAL").length, unknown: 0,
  },
  vehicles: LIVE,
};

const BRIEFING = {
  date: today, generatedAt: iso(-3), aiStatus: "GENERATED", aiModel: "claude", aiCached: false,
  summary:
    "Turno estable: 18 viajes en ruta y 27 entregados, con 94 % de puntualidad. Atención a SH-003 (Lima Norte), "
    + "que llegará ~22 min tarde a Autoservicio Los Olivos, y a 3 facturas de Cargo Andino con diferencias por S/ 1 280. "
    + "Quedan 142 pedidos por planificar para mañana: conviene cerrar el plan antes de las 16:00.",
  findings: [
    { code: "DELAY_RISK", severity: "HIGH", count: 2, link: "/live-map", whyItMatters: null, whatToDo: null,
      items: [{ reference: "SH-003", kind: null, metric: 22, amount: null, currency: null, link: "/live-map", factors: [] }] },
    { code: "SETTLEMENT_DISCREPANCIES", severity: "MEDIUM", count: 3, link: "/settlement", whyItMatters: null, whatToDo: null,
      items: [{ reference: "F001-00482", kind: null, metric: null, amount: 1280, currency: "PEN", link: "/settlement", factors: [] }] },
    { code: "FLEET_DOCUMENTS_EXPIRING", severity: "MEDIUM", count: 2, link: "/fleet/documents", whyItMatters: null, whatToDo: null,
      items: [{ reference: "SOAT · BHT-450", kind: null, metric: 4, amount: null, currency: null, link: "/fleet/documents", factors: [] }] },
    { code: "STOPS_PAST_WINDOW", severity: "HIGH", count: 3, link: "/control-tower", whyItMatters: null, whatToDo: null, items: [] },
    { code: "UNPLANNED_ORDERS", severity: "LOW", count: 142, link: "/planning", whyItMatters: null, whatToDo: null, items: [] },
  ],
};

function daily(days: number) {
  return Array.from({ length: days }, (_, i) => {
    const date = new Date(now.getTime() - (days - 1 - i) * 86_400_000).toISOString().slice(0, 10);
    const trips = 38 + ((i * 7) % 11);
    const late = (i * 3) % 4;
    return {
      date, trips, tripsCancelled: i % 5 === 0 ? 1 : 0, tripsCompleted: trips - 2, departuresMeasured: trips - 2, departuresLate: late,
      onTimeDeparturePercent: Math.round(((trips - 2 - late) / (trips - 2)) * 1000) / 10,
      deliveriesRecorded: trips * 6, deliveriesDelivered: trips * 6 - late * 2,
      deliverySuccessPercent: Math.round(((trips * 6 - late * 2) / (trips * 6)) * 1000) / 10, exceptions: late, exceptionsOpen: i === days - 1 ? 4 : 0,
    };
  });
}

const KPIS = {
  from: today, to: today, days: 7, generatedAt: iso(0),
  shipments: {
    trips: 290, tripsRun: 286, tripsCancelled: 4, tripsCompleted: 268,
    byStatus: { DRAFT: 3, CONFIRMED: 6, READY_FOR_DISPATCH: 3, IN_TRANSIT: 18, COMPLETED: 268, CANCELLED: 4 },
    departuresMeasured: 270, departuresLate: 16, onTimeDeparturePercent: 94.1, completionPercent: 93.7,
  },
  service: {
    stops: 1720, stopsCompleted: 1650, stopsSkipped: 12, stopsFailed: 18, serviceWindowsMeasured: 1600, serviceWindowsMissed: 96,
    onTimeServicePercent: 94.0, deliveriesRecorded: 1700, deliveriesDelivered: 1662, deliveriesShort: 30, deliveriesNotAttempted: 8,
    deliverySuccessPercent: 97.8,
  },
  exceptions: { exceptions: 21, open: 4, resolved: 17, per100Trips: 7.3 },
  utilization: { trips: 268, weightUsedKg: 1_240_000, weightCapacityKg: 1_527_000, weightPercent: 81.2, volumeUsedM3: 6200, volumeCapacityM3: 8320, volumePercent: 74.5, palletsUsed: 2900, palletCapacity: 4200, palletsPercent: 69.0 },
  orders: { inputOrders: 2480, planned: 2290, unplanned: 142, readyToPlan: 142, notReady: 37, cancelled: 11, plannedPercent: 92.3 }, tenders: null, cost: null, settlement: null, finance: null,
  daily: daily(7),
};

function order(index: number) {
  const place = PLACES[(index % (PLACES.length - 1)) + 1];
  return {
    id: `ord-${index}`, orderNumber: `PED-${String(48210 + index)}`, externalSource: index % 3 === 0 ? "SHOPIFY" : null,
    externalReference: null, originId: "o1", originCode: "LUR", originName: "CD Lurín", destinationId: `dst-${index}`,
    destinationCode: `D${100 + index}`, destinationName: place.name, customerName: ["Bodegas Unidas", "Market Express", "Tambo+", "Mayorista Lima"][index % 4],
    customerReference: null, serviceDate: today, priority: index % 7 === 0 ? "URGENT" : "NORMAL",
    requestedWindowStart: "08:00", requestedWindowEnd: "13:00", status: index % 3 === 0 ? "PLANNED" : "READY_FOR_PLANNING",
    fulfillmentStatus: index % 3 === 0 ? "ALLOCATED" : "UNALLOCATED", cancelReason: null,
    totalWeightKg: 120 + index * 17, totalVolumeM3: 0.8 + index * 0.1, totalPallets: 1 + (index % 3),
    declaredWeightKg: null, declaredVolumeM3: null, declaredPallets: null, totalsSource: "LINES", lineCount: 3 + (index % 4),
    version: 1, createdAt: iso(-600), updatedAt: iso(-60), routeResolution: "RESOLVED", routeCode: "R-01", routeName: "Lima Sur",
    zoneCode: "LS", zoneName: "Lima Sur",
  };
}
const ORDERS = Array.from({ length: 14 }, (_, i) => order(i));

export const RUN = {
  id: "r0000000-0000-4000-8000-000000000001", planNumber: "PL-2611", originId: "o1", originCode: "LUR", originName: "CD Lurín",
  planningDate: today, mode: "AUTOMATIC", status: "DRAFT", notes: null, tripCount: 6, assignedOrderCount: 69,
  confirmedAt: null, cancelledAt: null, cancelReason: null, version: 3, createdAt: iso(-200), updatedAt: iso(-15),
};

const PORTAL_TRIPS =TRIPS.slice(0, 3).map((item, index) => ({
  tripId: item.id, shipmentNumber: item.shipmentNumber, status: index === 0 ? "IN_TRANSIT" : "SCHEDULED", planningDate: today,
  dispatchedAt: index === 0 ? iso(-120) : null, originName: "CD Lurín", vehicleLicensePlate: item.vehicleLicensePlate,
  driverName: item.driverName, stopCount: item.stopCount, documentCount: item.stopCount * 2, pendingCount: index === 0 ? 7 : item.stopCount * 2,
  deliveredCount: index === 0 ? 5 : 0, rejectedCount: 0, notDeliveredCount: 0, returnedCount: 0, orderCount: item.orderCount, recordedOrderCount: index === 0 ? 4 : 0,
}));

function page<T>(content: T[], size = 20) {
  return { content: content.slice(0, size), page: 0, size, totalElements: content.length };
}

function json(route: Route, body: unknown, status = 200) {
  return route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
}

/** Responde a una lectura de la API. `null` = no hay fixture: la pantalla ve una lista vacía. */
function answer(path: string, search: URLSearchParams, carrier: boolean): unknown {
  if (path === "/me") return { user: { id: USER_ID, email: "ana.rivera@vallenorte.pe", fullName: "Ana Rivera" }, companies: carrier ? [CARRIER_COMPANY] : [COMPANY] };
  if (path === "/system/info") return { application: "etms-api", version: "2.0.0", status: "UP", profiles: ["demo"], timestamp: iso(0) };
  if (path === "/notifications") {
    return {
      unreadCount: 3,
      notifications: [
        { id: "n1", type: "TRIP_DELAYED", severity: "WARNING", entityType: "TRIP", entityId: TRIPS[2].id, entityLabel: TRIPS[2].shipmentNumber, messageArgs: { minutes: 22 }, occurredAt: iso(-8), readAt: null, resolvedAt: null },
        { id: "n2", type: "EXCEPTION_OPENED", severity: "CRITICAL", entityType: "TRIP", entityId: TRIPS[4].id, entityLabel: TRIPS[4].shipmentNumber, messageArgs: {}, occurredAt: iso(-25), readAt: null, resolvedAt: null },
        { id: "n3", type: "TRIP_COMPLETED", severity: "INFO", entityType: "TRIP", entityId: TRIPS[5].id, entityLabel: TRIPS[5].shipmentNumber, messageArgs: {}, occurredAt: iso(-40), readAt: null, resolvedAt: null },
      ],
    };
  }
  if (path === "/monitoring/control-tower") {
    return {
      date: today, generatedAt: iso(0), summary: SUMMARY,
      workload: TRIPS.slice(0, 6).map((item) => ({ trip: item, percentUsed: item.capacity.weight.percentUsed })),
      openExceptions: [
        { id: "e1", tripId: TRIPS[4].id, shipmentNumber: TRIPS[4].shipmentNumber, tripStatus: "IN_TRANSIT", tripStopId: null, exceptionType: "VEHICLE_BREAKDOWN", reportedAt: iso(-25), notes: "Llanta baja en Av. Javier Prado" },
        { id: "e2", tripId: TRIPS[2].id, shipmentNumber: TRIPS[2].shipmentNumber, tripStatus: "IN_TRANSIT", tripStopId: null, exceptionType: "CUSTOMER_ABSENT", reportedAt: iso(-50), notes: null },
      ],
      outstandingStops: [], blockers: [
        { tripId: TRIPS[6].id, tripNumber: TRIPS[6].tripNumber, shipmentNumber: TRIPS[6].shipmentNumber, reason: "DRIVER_UNAVAILABLE", detail: "El conductor asignado no tiene turno a las 14:00" },
      ],
      advisories: [
        { type: "SETTLEMENT_DISCREPANCY_OPEN", tripId: TRIPS[1].id, shipmentNumber: TRIPS[1].shipmentNumber, sourceId: "inv1", amount: 1280, currency: "PEN", detail: "Factura F001-00482 de Cargo Andino supera la tarifa" },
        { type: "STOP_ETA_MISSES_WINDOW", tripId: TRIPS[2].id, shipmentNumber: TRIPS[2].shipmentNumber, sourceId: null, amount: null, currency: null, detail: "ETA 13:22 frente a ventana hasta 13:00" },
      ],
    };
  }
  if (path === "/monitoring/control-tower/trips") {
    return page(TRIPS.map((item, index) => ({
      trip: item, departureTimeliness: index === 2 ? "LATE" : index === 6 ? "OVERDUE" : item.actualDepartureAt ? "ON_TIME" : "NOT_DUE",
      departureDelayMinutes: index === 2 ? 18 : null, stopsTotal: item.stopCount, stopsResolved: Math.min(item.stopCount, 2 + index),
      stopsPastWindow: index === 2 ? 2 : 0, nextStopSequence: 3, nextStopDueAt: iso(20 + index * 5), openExceptions: index === 4 ? 1 : 0,
    })), 25);
  }
  if (path === "/intelligence/control-tower/briefing") return BRIEFING;
  if (path === "/intelligence/hub") return { ...HUB_FIXTURE, generatedAt: iso(0) };
  if (path === "/intelligence/hub/insights") {
    const insight = (kind: string, severity: string, reference: string, metric: number | null, amount: number | null, args: Record<string, unknown>, link: string) =>
      ({ kind, severity, reference, metric, amount, currency: amount === null ? null : "PEN", link, args });
    return {
      date: today, generatedAt: iso(-2), totals: {}, recoverable: { PEN: 1280 }, unavailable: [],
      insights: [
        insight("DELAY_RISK", "HIGH", TRIPS[2].shipmentNumber, 82, null, { stop: 4 }, "/live-map"),
        insight("INVOICE_DISCREPANCY", "MEDIUM", "F001-00482", null, 1280, { carrier: "Cargo Andino" }, "/settlement"),
        insight("FLEET_DOCUMENT_EXPIRING", "MEDIUM", "SOAT · BHT-450", 4, null, {}, "/fleet/documents"),
        insight("ADDRESS_IMPRECISE", "LOW", "D117", null, null, { name: "Mercado SJL" }, "/masters/locations"),
        insight("DRIVER_MESSAGE_UNREAD", "LOW", TRIPS[1].shipmentNumber, 2, null, {}, "/trips"),
      ],
    };
  }
  if (path === "/intelligence/value") {
    const metric = (code: string, unit: string, value: number, money: number | null) =>
      ({ code, available: true, unavailableReason: null, value, unit, money, currency: money === null ? null : "PEN", assumption: false, inputs: {} });
    return {
      from: search.get("from"), to: search.get("to"), currency: "PEN", bucketing: "WEEK", generatedAt: iso(0),
      assumptions: { costPerKm: 2.1, currency: "PEN", planningMinutesPerOptimizedTrip: 12, minutesPerDocumentRead: 4, minutesPerOrderIntake: 3,
        hourlyLaborCost: 28, fallbackEmissionFactorKgPerKm: 0.9, aiCostPerMillionTokens: null, aiCostCurrency: "USD" },
      costPerKm: { value: 2.1, currency: "PEN", source: "SETTING", profiles: 0 },
      metrics: [
        metric("KM_SAVED", "KM", 3184, 6686), metric("OPTIMIZATION_SAVINGS", "MONEY", 6686, 6686),
        metric("INVOICE_RECOVERED", "MONEY", 4920, 4920), metric("CO2_AVOIDED", "KG_CO2E", 2866, null),
        metric("PLANNING_HOURS_SAVED", "HOURS", 61.5, 1722),
      ],
      totalMoney: 13328, totalHours: 74.2, otherCurrencyRecovered: {}, trend: [], omitted: [],
    };
  }
  if (path === "/monitoring/live-fleet") return LIVE_FLEET;
  if (path === "/reporting/kpis") return KPIS;
  if (path === "/orders") {
    const status = search.get("status");
    const number = search.get("orderNumber");
    let rows = ORDERS;
    if (status === "READY_FOR_PLANNING") return { ...page(rows.filter((o) => o.status === status), Number(search.get("size") ?? 20)), totalElements: 142 };
    if (status === "NOT_READY") return { content: [], page: 0, size: 1, totalElements: 37 };
    if (status === "PLANNED") return { content: [], page: 0, size: 1, totalElements: 211 };
    if (number) rows = rows.filter((o) => o.orderNumber.toLowerCase().includes(number.toLowerCase()));
    return { ...page(rows, Number(search.get("size") ?? 20)), totalElements: rows.length === ORDERS.length ? 390 : rows.length };
  }
  if (path === "/fleet/vehicles") return { content: [], page: 0, size: 1, totalElements: 124 };
  if (path === "/portal/trips") return PORTAL_TRIPS;
  if (path === "/portal/invoices") return [];
  if (path.startsWith("/portal/trips/")) {
    const summary = PORTAL_TRIPS[0];
    const stop = (sequence: number, status: string, allowed: string[], name: string, delivered: boolean) => ({
      stopId: `ps-${sequence}`, sequence, destinationName: name, address: `Av. ${name.split(" ")[1] ?? "Principal"} ${120 + sequence * 7}, Lima`,
      contactName: "Recepción", contactPhone: "+51 999 000 000", deliveryInstructions: sequence === 3 ? "Entrar por el portón lateral" : null,
      latitude: PLACES[sequence].lat, longitude: PLACES[sequence].lng, documents: [],
      executionStatus: status, allowedExecutionTransitions: allowed,
      actualArrivalAt: status !== "PENDING" ? iso(-90 + sequence * 20) : null, serviceStartedAt: null, actualDepartureAt: delivered ? iso(-70 + sequence * 20) : null,
      orders: [{
        orderId: `po-${sequence}`, orderNumber: `PED-${48300 + sequence}`, customerName: ["Bodegas Unidas", "Market Express", "Tambo+"][sequence % 3],
        assignedWeightKg: 180, assignedVolumeM3: 1.2, assignedPallets: 2,
        delivery: delivered ? { result: "DELIVERED", recordedAt: iso(-60), evidenceCount: 2, source: "CARRIER_PORTAL", refusedLines: [] } : null,
      }],
    });
    return {
      trip: summary, evidenceEnabled: true, incidents: [], routeChange: null,
      stops: [
        stop(1, "COMPLETED", [], "Bodega San Isidro", true),
        stop(2, "COMPLETED", [], "Minimarket Miraflores", true),
        stop(3, "ARRIVED", ["IN_SERVICE", "FAILED"], "Tienda Surco", false),
        stop(4, "PENDING", ["ARRIVED"], "Autoservicio Los Olivos", false),
      ],
    };
  }
  if (path === "/delivery-surveys/summary") {
    return {
      count: 412, averageRating: 4.6, distribution: { 1: 4, 2: 6, 3: 22, 4: 96, 5: 284 }, promoters: 284, passives: 96, detractors: 32,
      score: 61, recent: [{ orderId: "ord-1", orderNumber: "PED-48211", rating: 5, comment: "Llegó antes de la hora y avisaron por WhatsApp.", createdAt: iso(-90) }],
    };
  }
  if (path === "/settlement/payables/summary") {
    return {
      asOf: today, dueSoonDays: 7, pendingPaymentRequests: 1,
      currencies: [{ currency: "PEN", openCount: 18, openAmount: 84250, overdueCount: 2, overdueAmount: 6420, dueSoonCount: 5, dueSoonAmount: 21300 }],
    };
  }
  if (path === "/settlement/invoices") {
    const rows = [
      ["F001-00482", "Cargo Andino", 18450, 17170, "DISCREPANCY", "DISCREPANCY", 3],
      ["F002-01977", "Transportes Rímac", 9620, 9620, "MATCHED", "MATCHED", 0],
      ["E001-00311", "Logística Pacífico", 12880, 12940, "APPROVED", "MATCHED", 0],
      ["F001-00479", "Cargo Andino", 7400, 7400, "EXPORTED", "MATCHED", 0],
      ["F003-00088", "Transportes Rímac", 5310, 4980, "UNDER_REVIEW", "DISCREPANCY", 1],
      ["F002-01971", "Transportes Rímac", 11240, 11240, "PAID", "MATCHED", 0],
    ] as const;
    return page(rows.map(([number, carrier, total, expected, status, match, open], index) => ({
      id: `inv-${index}`, carrierId: `k${index}`, carrierName: carrier, invoiceNumber: number, invoiceDate: today, currency: "PEN",
      totalAmount: total, status, matchStatus: match, expectedAmount: expected, differenceAmount: total - expected,
      openDiscrepancyCount: open, documentKind: "INVOICE", fiscalDocumentCode: "01", dueDate: today, paidAmount: status === "PAID" ? total : 0,
      onHoldReason: null,
    })));
  }
  if (path === "/planning/runs") return page([RUN, { ...RUN, id: "r2", planNumber: "PL-2610", status: "CONFIRMED", tripCount: 9, assignedOrderCount: 131 }]);
  if (path === `/planning/runs/${RUN.id}`) {
    return { run: RUN, trips: TRIPS.slice(0, 6).map((item) => ({ ...item, status: item.status === "IN_TRANSIT" || item.status === "COMPLETED" ? "DRAFT" : item.status })) };
  }
  if (path === "/planning/eligible-orders") {
    return { ...page(ORDERS.filter((o) => o.status === "READY_FOR_PLANNING").map((o) => ({
      id: o.id, orderNumber: o.orderNumber, originId: o.originId, destinationId: o.destinationId, destinationCode: o.destinationCode,
      destinationName: o.destinationName, customerName: o.customerName, customerReference: null, serviceDate: o.serviceDate,
      priority: o.priority, requestedWindowStart: o.requestedWindowStart, requestedWindowEnd: o.requestedWindowEnd,
      totalWeightKg: o.totalWeightKg, totalVolumeM3: o.totalVolumeM3, totalPallets: o.totalPallets,
      pendingWeightKg: o.totalWeightKg, pendingVolumeM3: o.totalVolumeM3, pendingPallets: o.totalPallets, partiallyAllocated: false,
    }))), totalElements: 142 };
  }
  if (path === "/planning/trips") {
    const number = (search.get("shipmentNumber") ?? "").toLowerCase();
    return page(number ? TRIPS.filter((item) => item.shipmentNumber.toLowerCase().includes(number)) : TRIPS);
  }
  return null;
}

/** Instala la sesión falsa y las rutas de red. `carrier` sirve la cuenta como transportista. */
export async function installDemoBackend(page: Page, options: { carrier?: boolean; signedIn?: boolean } = {}) {
  const { carrier = false, signedIn = true } = options;

  if (signedIn) {
    const fakeJwt = [
      Buffer.from(JSON.stringify({ alg: "HS256", typ: "JWT" })).toString("base64url"),
      Buffer.from(JSON.stringify({ sub: USER_ID, email: "ana.rivera@vallenorte.pe", exp: 4_102_444_800, role: "authenticated" })).toString("base64url"),
      "demo-signature",
    ].join(".");
    const session = {
      access_token: fakeJwt, token_type: "bearer", expires_in: 3600, expires_at: 4_102_444_800, refresh_token: "demo-refresh",
      user: { id: USER_ID, aud: "authenticated", role: "authenticated", email: "ana.rivera@vallenorte.pe", app_metadata: {}, user_metadata: {}, created_at: iso(-100000) },
    };
    await page.addInitScript(([key, value, companyId]) => {
      try {
        localStorage.setItem(key, value);
        localStorage.setItem("etms.auth.remember", "1");
        localStorage.setItem("tms.selectedCompanyId", companyId);
      } catch { /* noop */ }
    }, [SESSION_KEY, JSON.stringify(session), carrier ? CARRIER_COMPANY.id : COMPANY_ID]);
  }

  await page.route(`${SUPABASE}/**`, (route) => json(route, {}));
  await page.route(`${API}/**`, (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname.replace(new RegExp(`^${new URL(API).pathname}`), "");
    if (route.request().method() !== "GET") return json(route, {});
    const body = answer(path, url.searchParams, carrier);
    if (body === null) return json(route, { content: [], page: 0, size: 20, totalElements: 0 });
    return json(route, body);
  });
}
