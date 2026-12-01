import { describe, expect, it } from "vitest";
import type { AutoPlanView, ProposedTripView } from "../../shared/api/planningApi";
import { proposalRoutes } from "./autoPlanMap";

function trip(code: string, stops: ProposedTripView["stops"]): ProposedTripView {
  return { vehicleId: `v-${code}`, vehicleCode: code, routeId: null, orderNumbers: [], stopCount: stops?.length ?? 0, stops };
}

function plan(proposed: ProposedTripView[], origin: AutoPlanView["origin"]): AutoPlanView {
  return { proposed, origin } as AutoPlanView;
}

const ORIGIN = { locationId: "o", name: "CD Lurín", latitude: -12.27, longitude: -76.87 };

describe("proposalRoutes", () => {
  it("draws each trip from the origin through its stops, in visiting order", () => {
    const routes = proposalRoutes(plan([
      trip("ABC-123", [
        { locationId: "a", name: "Tienda A", latitude: -12.1, longitude: -77.0, orderNumbers: ["P-1", "P-2"] },
        { locationId: "b", name: "Tienda B", latitude: -12.2, longitude: -77.1, orderNumbers: ["P-3"] },
      ]),
    ], ORIGIN));

    expect(routes).toHaveLength(1);
    expect(routes[0].label).toBe("ABC-123");
    expect(routes[0].path).toEqual([[-12.27, -76.87], [-12.1, -77.0], [-12.2, -77.1]]);
    expect(routes[0].stopNames).toEqual(["Tienda A · P-1, P-2", "Tienda B · P-3"]);
  });

  it("gives every trip its own colour and skips stops without coordinates", () => {
    const routes = proposalRoutes(plan([
      trip("T1", [{ locationId: "a", name: "A", latitude: -12.1, longitude: -77, orderNumbers: [] }]),
      trip("T2", [
        { locationId: "x", name: "Sin GPS", latitude: null, longitude: null, orderNumbers: ["P-9"] },
        { locationId: "b", name: "B", latitude: -12.3, longitude: -77.2, orderNumbers: [] },
      ]),
    ], ORIGIN));

    expect(routes.map((route) => route.label)).toEqual(["T1", "T2"]);
    expect(routes[0].color).not.toBe(routes[1].color);
    expect(routes[1].stopNames).toEqual(["B"]);
  });

  it("leaves out a trip with no located stop, and an older backend's trips without stops", () => {
    const routes = proposalRoutes(plan([
      trip("T1", [{ locationId: "x", name: "X", latitude: null, longitude: null, orderNumbers: [] }]),
      trip("T2", undefined),
    ], ORIGIN));
    expect(routes).toEqual([]);
  });

  it("starts at the first stop when the origin has no coordinates", () => {
    const routes = proposalRoutes(plan([
      trip("T1", [{ locationId: "a", name: "A", latitude: -12.1, longitude: -77, orderNumbers: [] }]),
    ], null));
    expect(routes[0].path).toEqual([[-12.1, -77], [-12.1, -77]]);
  });
});
