import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { IncidentCentreView } from "../../shared/api/claimsApi";

/**
 * Centro de incidencias (V71), con la API simulada en `fetch`.
 *
 * Lo que se protege: una incidencia y un reclamo conviven en la misma lista con su vocabulario y su
 * antigüedad; resolver una incidencia usa el endpoint de planificación con la nota que se pidió; y
 * «Abrir reclamo» lleva a los reclamos con la incidencia como origen. Sin permiso de ejecutar viajes
 * no se ofrece resolver.
 */

let permissions: string[] = ["planning.trip:execute", "planning.trip:read"];
let capabilities: string[] = ["CLAIMS_VIEW", "CLAIMS_MANAGE"];

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "PLAPASA", name: "PLAPASA" },
    hasCapability: (c: string) => capabilities.includes(c),
    hasPermission: (p: string) => permissions.includes(p),
  }),
}));

const promptDialog = vi.fn(async () => "Se liberó la vía" as string | null);
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  promptDialog: (...args: unknown[]) => promptDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

import { IncidentsPage } from "./IncidentsPage";

const VIEW: IncidentCentreView = {
  rows: [
    {
      kind: "EXCEPTION", id: "exc-1", reference: "SH-00000042", type: "TRAFFIC_DELAY", status: "OPEN", open: true,
      tripId: "trip-1", shipmentNumber: "SH-00000042", carrierId: "car-1", carrierName: "TRLIT Transportes",
      occurredAt: "2026-09-01T10:00:00Z", closedAt: null, ageDays: 51, amount: null, currency: null,
      summary: "Paro en la Panamericana", claims: ["RC-000002"],
    },
    {
      kind: "EXCEPTION", id: "exc-2", reference: "SH-00000044", type: "LOAD_DISCREPANCY", status: "OPEN", open: true,
      tripId: "trip-3", shipmentNumber: "SH-00000044", carrierId: "car-1", carrierName: "TRLIT Transportes",
      occurredAt: "2026-10-21T10:00:00Z", closedAt: null, ageDays: 1, amount: null, currency: null,
      summary: "Faltan 3 cajas", claims: [],
    },
    {
      kind: "CLAIM", id: "claim-1", reference: "RC-000001", type: "DAMAGE", status: "UNDER_REVIEW", open: true,
      tripId: "trip-2", shipmentNumber: "SH-00000043", carrierId: "car-1", carrierName: "TRLIT Transportes",
      occurredAt: "2026-10-20T10:00:00Z", closedAt: null, ageDays: 2, amount: 45.5, currency: "USD",
      summary: "2 sillas rotas", claims: [],
    },
  ],
  totals: { openExceptions: 1, activeClaims: 1, ageing: { upTo7: 1, from8To30: 0, from31To60: 1, over60: 0 } },
  truncated: false,
  limit: 200,
};

/** El viaje de la demora por tráfico: en ruta, con dos paradas pendientes (se puede reoptimizar). */
const TRIP_DETAIL = {
  trip: {
    id: "trip-1", shipmentNumber: "SH-00000042", status: "IN_TRANSIT", carrierId: "car-1",
    carrierName: "TRLIT Transportes", vehicleLicensePlate: "ABC-123", driverName: "Julio Quispe",
  },
  stops: [
    { id: "s1", executionStatus: "COMPLETED" },
    { id: "s2", executionStatus: "PENDING" },
    { id: "s3", executionStatus: "PENDING" },
  ],
  exceptions: [{
    id: "exc-1", tripId: "trip-1", tripStopId: "s2", stopSequence: 2, stopDestinationCode: "NOR-13",
    stopDestinationName: "Supermercados El Progreso", exceptionType: "TRAFFIC_DELAY", status: "OPEN",
    reportedAt: "2026-09-01T10:00:00Z", notes: "Paro en la Panamericana", resolvedAt: null, resolutionNotes: null,
  }],
  deliveries: [],
  routing: { totalDistanceKm: 0, totalDuration: "PT0S", legs: [], provider: null, estimated: true, unmeasurableLegs: 0, complete: true },
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;

beforeEach(() => {
  permissions = ["planning.trip:execute", "planning.trip:read"];
  capabilities = ["CLAIMS_VIEW", "CLAIMS_MANAGE"];
  promptDialog.mockClear();
  fetchMock = vi.fn(async (input: string, init?: RequestInit) => {
    const url = new URL(input);
    if (url.pathname.endsWith("/incidents")) return json(VIEW);
    if (url.pathname.endsWith("/exceptions/exc-1/resolve") && init?.method === "POST") return json({});
    if (url.pathname.endsWith("/planning/trips/trip-1")) return json(TRIP_DETAIL);
    if (url.pathname.endsWith("/portal/trips/trip-1/messages")) return json({ messages: [], unreadCount: 0 });
    if (url.pathname.endsWith("/fleet/carriers")) return json({ content: [], page: 0, size: 200, totalElements: 0 });
    return new Response("{}", { status: 404 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function Where() {
  const location = useLocation();
  return <div data-testid="where">{`${location.pathname}${location.search}`}</div>;
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/incidents"]}>
        <Routes>
          <Route path="/incidents" element={<IncidentsPage />} />
          <Route path="*" element={<Where />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("el centro de incidencias", () => {
  it("lista incidencias y reclamos juntos, con su tipo y su antigüedad, y pide los abiertos", async () => {
    renderPage();

    expect(await screen.findByText("RC-000001")).toBeInTheDocument();
    expect(screen.getByText("Paro en la Panamericana")).toBeInTheDocument();
    expect(screen.getByText("51 días")).toBeInTheDocument();
    expect(screen.getByText("Reclamado en RC-000002")).toBeInTheDocument();
    const incidentsCall = fetchMock.mock.calls.map(([input]) => new URL(input as string))
      .find((url) => url.pathname.endsWith("/incidents"));
    expect(incidentsCall?.searchParams.get("status")).toBe("OPEN");
  });

  it("resuelve una incidencia con el endpoint de planificación y la nota que se pidió", async () => {
    const user = userEvent.setup();
    renderPage();
    const row = (await screen.findByText("Paro en la Panamericana")).closest("tr") as HTMLElement;

    await user.click(within(row).getByRole("button", { name: /resolver/i }));

    await waitFor(() => expect(fetchMock.mock.calls.some(([input, init]) =>
      new URL(input as string).pathname.endsWith("/planning/trips/trip-1/exceptions/exc-1/resolve")
      && (init as RequestInit | undefined)?.method === "POST"
      && JSON.parse((init as RequestInit).body as string).notes === "Se liberó la vía")).toBe(true));
  });

  it("«Abrir reclamo» se ofrece en una diferencia de carga y lleva a los reclamos con la incidencia como origen", async () => {
    const user = userEvent.setup();
    renderPage();
    const traffic = (await screen.findByText("Paro en la Panamericana")).closest("tr") as HTMLElement;
    expect(within(traffic).queryByRole("button", { name: /abrir reclamo/i })).not.toBeInTheDocument();
    const shortage = screen.getByText("Faltan 3 cajas").closest("tr") as HTMLElement;

    await user.click(within(shortage).getByRole("button", { name: /abrir reclamo/i }));

    expect(await screen.findByTestId("where")).toHaveTextContent("/settlement/claims?fromException=exc-2");
  });

  it("al hacer clic en una incidencia la abre en un panel ahí mismo, sin salir del centro", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Paro en la Panamericana"));

    const drawer = await screen.findByRole("dialog");
    expect(screen.queryByTestId("where")).not.toBeInTheDocument();
    expect(within(drawer).getByText("Demora por tráfico")).toBeInTheDocument();
    expect(await within(drawer).findByText("ABC-123")).toBeInTheDocument();
    expect(within(drawer).getByText("Julio Quispe")).toBeInTheDocument();
    expect(within(drawer).getByRole("link", { name: /abrir el viaje/i })).toHaveAttribute("href", "/trips/trip-1");
  });

  it("una demora por tráfico trae sus pasos, reoptimizar, chat y resolver, y no ofrece reclamo", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Paro en la Panamericana"));
    const drawer = await screen.findByRole("dialog");

    expect(within(drawer).getByRole("region", { name: "¿Qué hacer?" })).toHaveTextContent(/Reoptimizar en ruta/);
    expect(await within(drawer).findByRole("button", { name: /reoptimizar en ruta/i })).toBeInTheDocument();
    expect(within(drawer).getByRole("button", { name: /chat con conductor/i })).toBeInTheDocument();
    expect(within(drawer).getByRole("link", { name: /ver en el mapa/i })).toHaveAttribute("href", "/live-map?trip=trip-1");
    expect(within(drawer).getByRole("button", { name: /^resolver$/i })).toBeInTheDocument();
    expect(within(drawer).queryByRole("link", { name: /abrir reclamo/i })).not.toBeInTheDocument();
  });

  it("sin permiso de ejecutar viajes no ofrece resolver", async () => {
    permissions = [];
    renderPage();
    const row = (await screen.findByText("Paro en la Panamericana")).closest("tr") as HTMLElement;

    expect(within(row).queryByRole("button", { name: /resolver/i })).not.toBeInTheDocument();
  });
});
