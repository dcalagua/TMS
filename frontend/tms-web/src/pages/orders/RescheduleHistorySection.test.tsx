import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RescheduleHistorySection } from "./RescheduleHistorySection";

let fetchMock: ReturnType<typeof vi.fn>;

function renderSection() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(
    <QueryClientProvider client={queryClient}>
      <RescheduleHistorySection companyId="c-1" orderId="o-1" />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  fetchMock = vi.fn(async () => new Response(JSON.stringify([
    {
      id: "r-2", fromServiceDate: "2026-12-03", toServiceDate: "2026-12-05", reasonCode: "OTHER",
      note: "Feriado local", releasedTripId: "t-1", releasedShipmentNumber: "SH-00000012",
      createdAt: "2026-12-02T15:00:00Z", createdBy: "ana@ebim.pe",
    },
    {
      id: "r-1", fromServiceDate: "2026-12-02", toServiceDate: "2026-12-03", reasonCode: "NO_STOCK",
      note: null, releasedTripId: null, releasedShipmentNumber: null,
      createdAt: "2026-12-01T15:00:00Z", createdBy: null,
    },
  ]), { status: 200, headers: { "content-type": "application/json" } }));
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("RescheduleHistorySection", () => {
  it("lista las reprogramaciones con motivo, nota y el viaje del que salió", async () => {
    renderSection();
    expect(await screen.findByText("Feriado local")).toBeInTheDocument();
    expect(screen.getByText("Otro")).toBeInTheDocument();
    expect(screen.getByText("Sin stock")).toBeInTheDocument();
    expect(screen.getByText(/salió del viaje SH-00000012/)).toBeInTheDocument();
    expect(String(fetchMock.mock.calls[0][0])).toContain("/orders/o-1/reschedules");
  });
});
