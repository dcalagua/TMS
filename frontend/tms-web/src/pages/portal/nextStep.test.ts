import { describe, expect, it } from "vitest";
import type { PortalDocument, PortalStop } from "../../shared/api/portalApi";
import { nextStep } from "./nextStep";

const doc = { documentId: "doc-1", documentNumber: "T001-1" } as PortalDocument;
function stop(id: string, status: string, orders: { orderNumber: string; delivered: boolean }[] = []): PortalStop {
  return {
    stopId: id, sequence: Number(id), destinationName: `Cliente ${id}`, address: null, documents: [],
    executionStatus: status as PortalStop["executionStatus"],
    orders: orders.map((o) => ({ orderId: o.orderNumber, orderNumber: o.orderNumber, customerName: null,
      assignedWeightKg: null, assignedVolumeM3: null, assignedPallets: null,
      delivery: o.delivered ? ({ result: "DELIVERED" } as never) : null })),
  } as PortalStop;
}

describe("nextStep", () => {
  const road = { onTheRoad: true, canReport: true, nextDocument: doc };

  it("skips finished stops and goes to the first pending one", () => {
    const next = nextStep([stop("1", "COMPLETED"), stop("2", "FAILED"), stop("3", "PENDING")], road);
    expect(next).toMatchObject({ kind: "stop", stop: { stopId: "3" } });
  });

  it("opens the delivery of the first order without one once the driver arrived", () => {
    const next = nextStep([stop("1", "ARRIVED", [{ orderNumber: "VN-1", delivered: true }, { orderNumber: "VN-2", delivered: false }])], road);
    expect(next).toMatchObject({ kind: "delivery", order: { orderNumber: "VN-2" } });
  });

  it("stays on an arrived stop whose orders are all recorded (it still has to be completed)", () => {
    expect(nextStep([stop("1", "IN_SERVICE", [{ orderNumber: "VN-1", delivered: true }])], road))
      .toMatchObject({ kind: "stop", stop: { stopId: "1" } });
  });

  it("falls back to the next pending document when every stop is done or the trip is not on the road", () => {
    expect(nextStep([stop("1", "COMPLETED")], road)).toEqual({ kind: "document", document: doc });
    expect(nextStep([stop("1", "PENDING")], { ...road, onTheRoad: false })).toEqual({ kind: "document", document: doc });
    expect(nextStep([stop("1", "COMPLETED")], { ...road, nextDocument: null })).toBeNull();
  });
});
