import { describe, expect, it } from "vitest";
import type { LiveVehicle } from "../../shared/api/liveFleetApi";
import {
  carriersOf, countByState, filterVehicles, formatAge, mappable, secondsSince, sortVehicles, sourceLabel, stoppedLabel, toMapRoute,
  toMapVehicles,
} from "./liveMap";

function vehicle(patch: Partial<LiveVehicle>): LiveVehicle {
  return {
    tripId: "t-1", shipmentNumber: "SH-1", tripStatus: "IN_TRANSIT", carrierId: "c-1", carrierName: "Transportes Andinos",
    vehiclePlate: "ABC-123", driverName: "Juan Quispe", departedAt: null, state: "ON_TIME", signal: "LIVE",
    scheduleState: "ON_TIME",
    position: { latitude: -12.05, longitude: -77.04, recordedAt: "2026-12-01T15:00:00Z", source: "carrier-portal",
      speedKph: 30, headingDegrees: 90, ageSeconds: 10 },
    nextStop: null, stopsDone: 1, stopsTotal: 3, openIncidents: 0, vehicleHasGps: false, stoppedSince: null,
    stoppedMinutes: null,
    ...patch,
  };
}

describe("liveMap", () => {
  it("filtra por texto sin tildes, transportista y estado", () => {
    const list = [
      vehicle({ tripId: "a", vehiclePlate: "XYZ-987", driverName: "José Pérez" }),
      vehicle({ tripId: "b", carrierId: "c-2", carrierName: "Rutas del Sur", state: "LATE" }),
    ];
    expect(filterVehicles(list, { q: "jose", carrierId: "", state: "" }).map((v) => v.tripId)).toEqual(["a"]);
    expect(filterVehicles(list, { q: "", carrierId: "c-2", state: "" }).map((v) => v.tripId)).toEqual(["b"]);
    expect(filterVehicles(list, { q: "", carrierId: "", state: "LATE" }).map((v) => v.tripId)).toEqual(["b"]);
  });

  it("ordena lo urgente primero: atrasado, en riesgo, sin señal, sin ETA, a tiempo", () => {
    const sorted = sortVehicles([
      vehicle({ tripId: "ok", state: "ON_TIME" }),
      vehicle({ tripId: "gone", state: "NO_SIGNAL" }),
      vehicle({ tripId: "late", state: "LATE" }),
      vehicle({ tripId: "risk", state: "AT_RISK" }),
    ]);
    expect(sorted.map((v) => v.tripId)).toEqual(["late", "risk", "gone", "ok"]);
  });

  it("cuenta por estado y lista los transportistas presentes", () => {
    const list = [vehicle({ state: "LATE" }), vehicle({ tripId: "b", state: "LATE", carrierId: "c-2", carrierName: "B" })];
    expect(countByState(list).LATE).toBe(2);
    expect(carriersOf(list).map((c) => c.id)).toEqual(["c-2", "c-1"]);
  });

  it("dice la antigüedad en s, min y h", () => {
    expect(formatAge(12.7)).toBe("12 s");
    expect(formatAge(185)).toBe("3 min");
    expect(formatAge(7500)).toBe("2 h 5 min");
    expect(secondsSince("2026-12-01T15:00:00Z", Date.parse("2026-12-01T15:00:30Z"))).toBe(30);
    expect(secondsSince(null, 0)).toBe(0);
  });

  it("nombra la fuente: celular, simulación o GPS del proveedor", () => {
    expect(sourceLabel("carrier-portal").text).toBe("Celular del conductor");
    expect(sourceLabel("demo-simulator").text).toBe("Simulación (demo)");
    expect(sourceLabel("geotab")).toEqual({ text: "GPS {{provider}}", provider: "Geotab" });
    // V85: el nombre comercial del proveedor; un slug desconocido se muestra tal cual.
    expect(sourceLabel("wialon").provider).toBe("Wialon");
    expect(sourceLabel("sitrack").provider).toBe("Sitrack");
    expect(sourceLabel("acme-gps").provider).toBe("acme-gps");
    expect(sourceLabel("carrier-app").text).toBe("App del conductor");
  });

  it("solo pone en el mapa lo que tiene posición, con el color de su estado", () => {
    const list = [vehicle({ tripId: "a", state: "LATE" }), vehicle({ tripId: "b", position: null })];
    expect(mappable(list)).toHaveLength(1);
    const markers = toMapVehicles(list);
    expect(markers).toHaveLength(1);
    expect(markers[0]).toMatchObject({ id: "a", color: "#D32F2F", heading: 90, label: "ABC-123" });
  });

  it("dibuja la ruta con las paradas que tienen coordenadas, hechas y pendientes", () => {
    const route = toMapRoute({
      vehicle: vehicle({}),
      origin: { name: "CD Lima", latitude: -12, longitude: -77 },
      stops: [
        { stopId: "s1", sequence: 1, name: "A", address: null, latitude: -12.1, longitude: -77.1, executionStatus: "COMPLETED",
          windowStart: null, windowEnd: null, plannedEtaAt: null, actualArrivalAt: null, actualDepartureAt: null },
        { stopId: "s2", sequence: 2, name: "B", address: null, latitude: null, longitude: null, executionStatus: "PENDING",
          windowStart: null, windowEnd: null, plannedEtaAt: null, actualArrivalAt: null, actualDepartureAt: null },
      ],
      track: [{ latitude: -12.01, longitude: -77.01, recordedAt: "2026-12-01T15:00:00Z", source: "carrier-portal" }],
      nextStopOrders: [],
    });
    expect(route?.origin?.name).toBe("CD Lima");
    expect(route?.stops).toEqual([expect.objectContaining({ id: "s1", done: true })]);
    expect(route?.track).toHaveLength(1);
    expect(toMapRoute(undefined)).toBeNull();
  });
});

describe("stoppedLabel", () => {
  it("dice cuánto lleva detenido solo cuando el servidor lo manda", () => {
    expect(stoppedLabel(vehicle({ stoppedMinutes: 25 }))).toBe("Detenido 25 min");
    expect(stoppedLabel(vehicle({ stoppedMinutes: 75 }))).toBe("Detenido 1 h 15 min");
    expect(stoppedLabel(vehicle({ stoppedMinutes: null }))).toBeNull();
    expect(stoppedLabel(vehicle({}))).toBeNull();
  });
});
