import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ControlTowerTripView } from "../../shared/api/controlTowerApi";
import type { TripDetailView } from "../../shared/api/planningApi";

/**
 * El seguimiento de reparto responde «¿lo entregaron?, ¿quién firmó?» sin salir del panel: cada
 * pedido de la parada con su resultado, quién recibió, las fotos y la firma, el video y la
 * constancia. Un pedido sin registrar se ve como pendiente, no desaparece.
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasPermission: () => true,
  }),
}));

const download = vi.fn(async () => ({ blob: new Blob(["x"], { type: "image/png" }), fileName: "f.png" }));
vi.mock("../../shared/api/planningApi", async (original) => ({
  ...(await original<typeof import("../../shared/api/planningApi")>()),
  downloadDeliveryEvidence: (...args: unknown[]) => download(...(args as [])),
}));

let detail: TripDetailView;
vi.mock("../trips/tripQueries", () => ({
  useTripDetail: () => ({ data: detail, isPending: false, isError: false }),
  useTripTracking: () => ({ data: undefined, isPending: true, isError: false }),
  useTripWarehouse: () => ({ data: undefined, isPending: true, isError: false }),
}));
vi.mock("../trips/TripTrackingCard", () => ({ TripTrackingCard: () => null }));
vi.mock("../trips/TripWarehouseCard", () => ({ TripWarehouseCard: () => null }));

import { DeliveryTripDrawer } from "./DeliveryTripDrawer";

const trip = {
  id: "trip-1", shipmentNumber: "VNV-00000063", status: "IN_TRANSIT", carrierName: "Transportes Rímac SAC",
  vehicleLicensePlate: "ABC-123", driverName: "Juan Pérez", routeName: "Lima Sur", routeCode: "SUR",
  plannedDepartureAt: "2026-12-01T13:00:00Z", actualDepartureAt: "2026-12-01T13:10:00Z", driverPhone: null,
};

const stop = (id: string, sequence: number, destinationId: string, name: string) => ({
  id, sequence, destinationId, destinationCode: null, destinationName: name, latitude: null, longitude: null,
  address: null, serviceWindowStart: null, serviceWindowEnd: null, orderCount: 1, executionStatus: "COMPLETED",
  allowedExecutionTransitions: [], actualArrivalAt: "2026-12-01T14:00:00Z", serviceStartedAt: null,
  actualDepartureAt: null, executionNotes: null, dwellMinutes: null, openExceptionCount: 0,
  etaArrivalAt: null, etaDepartureAt: null, etaSource: null, etaCalculatedAt: null, etaMissesWindow: false,
});

const assignment = (orderId: string, orderNumber: string, destinationId: string) => ({
  assignmentId: `a-${orderId}`, orderId, orderNumber, destinationId, destinationCode: null, destinationName: null,
  customerName: null, serviceDate: "2026-12-01", priority: "NORMAL", requestedWindowStart: null, requestedWindowEnd: null,
  assignedWeightKg: 100, assignedVolumeM3: 1, assignedPallets: 1, wholeOrder: true, assignedAt: "2026-12-01T12:00:00Z",
});

const evidence = (id: string, evidenceType: string, contentType: string) => ({
  id, evidenceType, contentType, sizeBytes: 10, checksumSha256: "x", originalFilename: `${id}.bin`,
  capturedAt: null, uploadedAt: "2026-12-01T14:05:00Z",
});

beforeEach(() => {
  download.mockClear();
  detail = {
    trip,
    stops: [stop("s1", 1, "d1", "Bodega San Martín"), stop("s2", 2, "d2", "Minimarket Sol")],
    assignments: [assignment("o1", "VN-00000340", "d1"), assignment("o2", "VN-00000341", "d2")],
    exceptions: [],
    deliveries: [{
      id: "del-1", tripStopId: "s1", stopSequence: 1, orderId: "o1", orderNumber: "VN-00000340", result: "PARTIAL",
      deliveredAt: "2026-12-01T14:04:00Z", receiverName: "María Quispe", receiverDocument: "44556677",
      notes: "Faltaron 2 cajas", source: "CARRIER_PORTAL", recordedByName: "conductor.rimac", recordedAt: "2026-12-01T14:05:00Z",
      evidence: [
        evidence("ev-photo", "PHOTO", "image/jpeg"),
        evidence("ev-sign", "SIGNATURE", "image/png"),
        evidence("ev-video", "VIDEO", "video/mp4"),
      ],
      quantities: null,
      lines: [],
    }],
    routing: {},
  } as unknown as TripDetailView;
});

function renderDrawer() {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } })}>
      <MemoryRouter>
        <DeliveryTripDrawer
          row={{ trip, departureTimeliness: "ON_TIME", departureDelayMinutes: null, stopsTotal: 2, stopsResolved: 1,
            stopsPastWindow: 0, nextStopSequence: 2, nextStopDueAt: null, openExceptions: 0 } as unknown as ControlTowerTripView}
          onClose={() => {}}
        />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("el panel del seguimiento de reparto muestra la entrega de cada pedido", () => {
  it("abre la parada con entrega: resultado, quién recibió, motivo, evidencias, video y constancia", async () => {
    renderDrawer();

    expect(screen.getByText(/María Quispe/)).toBeInTheDocument();
    expect(screen.getByText(/44556677/)).toBeInTheDocument();
    expect(screen.getByText("Faltaron 2 cajas")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Ver video/ })).toBeInTheDocument();

    const constancia = screen.getByRole("link", { name: /Constancia de entrega/ });
    expect(constancia).toHaveAttribute("href", "/trips/trip-1/stops/s1/pod");
    expect(constancia).toHaveAttribute("target", "_blank");

    // Foto y firma como miniaturas, pedidas por la API autenticada; el video no se descarga hasta verlo.
    await waitFor(() => expect(download).toHaveBeenCalledTimes(2));
    const requested = download.mock.calls.map((call) => (call as unknown[])[3]);
    expect(requested.sort()).toEqual(["ev-photo", "ev-sign"]);
  });

  it("una parada sin entrega empieza cerrada y, al abrirla, muestra el pedido como pendiente", async () => {
    renderDrawer();

    expect(screen.queryByText(/todavía no registró la entrega/)).not.toBeInTheDocument();
    const header = screen.getByText("Minimarket Sol").closest("[role=button]") as HTMLElement;
    await userEvent.click(header);

    const pending = await screen.findByText(/todavía no registró la entrega/);
    expect(within(pending.parentElement as HTMLElement).getByText(/VN-00000341/)).toBeInTheDocument();
  });
});
