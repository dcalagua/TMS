import { describe, expect, it } from "vitest";
import type { PortalStop } from "../../shared/api/portalApi";
import { codeKeys, filterStops, findStopByCode, scannedCandidates, tripMatches } from "./stopFinder";

function stop(id: string, name: string, orders: [string, string][], docs: [string, string[]][] = []): PortalStop {
  return {
    stopId: id, sequence: Number(id), destinationName: name, address: "Av. Siempre Viva 123",
    documents: docs.map(([number, orderNumbers], index) => ({
      id: `d${id}${index}`, documentId: `doc${id}${index}`, documentType: "REMISSION_GUIDE", documentNumber: number,
      orderNumbers, customerName: null, status: "PENDING", reasonCode: null, remark: null, reportedAt: null,
      recordedAt: null, returnedAt: null, editable: true, evidence: [],
    })),
    orders: orders.map(([orderNumber, customerName]) => ({
      orderId: orderNumber, orderNumber, customerName, assignedWeightKg: null, assignedVolumeM3: null,
      assignedPallets: null, delivery: null,
    })),
  } as PortalStop;
}

const STOPS = [
  stop("1", "Bodega San Martín", [["VN-00000340", "Minimarket Doña Rosa"]], [["T001-00004587", ["VN-00000340"]]]),
  stop("2", "Market Lurín", [["VN-00000341", "Distribuidora Los Andes"]]),
];

describe("stopFinder", () => {
  it("normalises codes: leading zeros and separators do not matter", () => {
    expect(codeKeys("T001-00004587")).toContain("T001-4587");
    expect(codeKeys("t001 4587")).toContain("T001-4587");
  });

  it("finds a stop by customer, ignoring accents and case", () => {
    expect(filterStops(STOPS, "dona rosa").map((s) => s.stopId)).toEqual(["1"]);
    expect(filterStops(STOPS, "LOS ANDES").map((s) => s.stopId)).toEqual(["2"]);
    expect(filterStops(STOPS, "")).toHaveLength(2);
  });

  it("finds a stop by a scanned order number or guide, however it is printed", () => {
    expect(findStopByCode(STOPS, "VN00000341")?.stop.stopId).toBe("2");
    expect(findStopByCode(STOPS, "vn-341")?.stop.stopId).toBe("2");
    const guide = findStopByCode(STOPS, "T001-4587");
    expect(guide?.stop.stopId).toBe("1");
    expect(guide?.match).toEqual({ kind: "document", code: "T001-00004587" });
  });

  it("reads the code out of a QR that carries more text", () => {
    expect(scannedCandidates("https://x.example/p?id=VN-00000341")).toContain("VN-00000341");
    expect(findStopByCode(STOPS, "PEDIDO: VN-00000340 / CLIENTE 9")?.stop.stopId).toBe("1");
  });

  it("returns null for a code the trip does not carry", () => {
    expect(findStopByCode(STOPS, "VN-00009999")).toBeNull();
  });

  it("matches a trip by shipment number or plate", () => {
    const trip = { shipmentNumber: "VNV-00000063", vehicleLicensePlate: "ABC-123", driverName: "Juan Pérez", originName: "CD Lurín" };
    expect(tripMatches(trip, "vnv-63")).toBe(true);
    expect(tripMatches(trip, "abc")).toBe(true);
    expect(tripMatches(trip, "juan perez")).toBe(true);
    expect(tripMatches(trip, "callao")).toBe(false);
  });
});
