import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { LocationProposal, TripMessageThread } from "../../shared/api/driverAppApi";
import { UiHost } from "../../lib/ui";

/** V82, el lado de la oficina: el chat del viaje y la revisión de ubicaciones propuestas. */

const COMPANY = "22222222-2222-4222-8222-222222222222";
let permissions = ["planning.trip:read", "planning.trip:execute", "masterdata.location:read", "masterdata.location:manage"];

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({ selected: { id: COMPANY, name: "Acme" }, hasPermission: (p: string) => permissions.includes(p) }),
}));
// Leaflet no dibuja en jsdom: el mapa de la comparación se sustituye por nada.
vi.mock("leaflet", () => {
  const chain = () => ({ addTo: () => chain(), pad: () => ({}), extend: () => undefined });
  const L = {
    map: () => ({ fitBounds: () => undefined, remove: () => undefined }),
    latLng: (lat: number, lng: number) => ({ lat, lng }),
    latLngBounds: () => ({ extend: () => undefined, pad: () => ({}) }),
    marker: chain, circle: chain, polyline: chain, tileLayer: chain, divIcon: () => ({}),
  };
  return { default: L, ...L };
});
vi.mock("../../shared/maps/leafletMap", () => ({ tileLayer: () => ({ addTo: () => undefined }), pinIcon: () => ({}) }));

import { TripChatButton } from "./TripChatDrawer";
import { LocationProposalsPage } from "../masters/LocationProposalsPage";

const THREAD: TripMessageThread = {
  tripId: "t-9", shipmentNumber: "SH-0099", unreadCount: 2, photosEnabled: true,
  messages: [
    { id: "m-1", authorSide: "CARRIER", authorName: "Juan", body: "Tráfico en la Panamericana", hasPhoto: false,
      sentAt: "2026-10-12T13:00:00Z", readAt: null, mine: false },
    { id: "m-2", authorSide: "CARRIER", authorName: "Juan", body: "Llego 14:30", hasPhoto: false,
      sentAt: "2026-10-12T13:01:00Z", readAt: null, mine: false },
  ],
};

const PROPOSAL: LocationProposal = {
  id: "p-1", locationId: "l-1", locationCode: "CLIENTE-1", locationName: "Cliente Uno", locationAddress: "Av. Perú 1",
  currentLatitude: -12.05, currentLongitude: -77.04, tripId: "t-9", shipmentNumber: "SH-0099", tripStopId: "s-1",
  stopSequence: 1, proposedByName: "Juan", latitude: -12.0461, longitude: -77.0428, accuracyM: 8.4,
  previousLatitude: -12.05, previousLongitude: -77.04, distanceFromCurrentM: 460, note: "Portón azul",
  capturedAt: "2026-10-12T13:00:00Z", status: "PENDING", reviewedByName: null, reviewedAt: null, reviewNote: null,
  createdAt: "2026-10-12T13:00:00Z",
};

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

function posts(fragment: string): [string, RequestInit][] {
  return (fetchMock.mock.calls as [string, RequestInit][])
    .filter(([url, init]) => init?.method === "POST" && url.includes(fragment));
}

function wrap(children: React.ReactNode) {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{children}</MemoryRouter>
      <UiHost />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  permissions = ["planning.trip:read", "planning.trip:execute", "masterdata.location:read", "masterdata.location:manage"];
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.includes("/messages/read")) return json({ ...THREAD, unreadCount: 0 });
    if (url.includes("/messages")) return json(THREAD);
    if (url.includes("/approve")) return json({ ...PROPOSAL, status: "APPROVED" });
    if (url.includes("/location-proposals")) return json(init?.method === "POST" ? PROPOSAL : [PROPOSAL]);
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("el chat del viaje en la oficina", () => {
  it("el botón cuenta lo no leído; abrirlo lo marca leído y responder sale con su clave", async () => {
    const user = userEvent.setup();
    wrap(<TripChatButton companyId={COMPANY} tripId="t-9" shipmentNumber="SH-0099" canWrite />);

    const button = await screen.findByRole("button", { name: "Chat con conductor (2 sin leer)" });
    await user.click(button);
    const drawer = await screen.findByRole("presentation");
    expect(within(drawer).getByText("Tráfico en la Panamericana")).toBeInTheDocument();
    await waitFor(() => expect(posts("/planning/trips/t-9/messages/read")).toHaveLength(1));

    await user.type(within(drawer).getByRole("textbox", { name: "Mensaje al conductor" }), "Ok, avisamos al cliente");
    await user.click(within(drawer).getByRole("button", { name: "Enviar" }));
    await waitFor(() => expect(posts("/planning/trips/t-9/messages").filter(([url]) => !url.endsWith("/read"))).toHaveLength(1));
    const [, init] = posts("/planning/trips/t-9/messages").find(([url]) => !url.endsWith("/read"))!;
    expect((init.body as FormData).get("body")).toBe("Ok, avisamos al cliente");
    expect((init.headers as Record<string, string>)["Idempotency-Key"]).toBeTruthy();
  });

  it("sin planning.trip:execute se lee pero no se escribe", async () => {
    const user = userEvent.setup();
    wrap(<TripChatButton companyId={COMPANY} tripId="t-9" shipmentNumber="SH-0099" canWrite={false} />);
    await user.click(await screen.findByRole("button", { name: /Chat con conductor/ }));
    expect(await screen.findByText("Llego 14:30")).toBeInTheDocument();
    expect(screen.queryByRole("textbox", { name: "Mensaje al conductor" })).not.toBeInTheDocument();
  });
});

describe("ubicaciones propuestas por conductores", () => {
  it("lista lo pendiente con la distancia y la precisión, y aprobar pide confirmación", async () => {
    const user = userEvent.setup();
    wrap(<LocationProposalsPage />);

    const row = await screen.findByRole("row", { name: /Cliente Uno/ });
    expect(within(row).getByText("460 m")).toBeInTheDocument();
    expect(within(row).getByText(/± 8,4 m|± 8.4 m/)).toBeInTheDocument();
    await user.click(row);

    await user.click(await screen.findByRole("button", { name: "Aprobar y corregir ubicación" }));
    await user.click(await screen.findByRole("button", { name: "Aprobar" }));
    await waitFor(() => expect(posts("/masterdata/location-proposals/p-1/approve")).toHaveLength(1));
  });

  it("sin masterdata.location:manage no se ofrece aprobar", async () => {
    permissions = ["masterdata.location:read"];
    const user = userEvent.setup();
    wrap(<LocationProposalsPage />);
    await user.click(await screen.findByRole("row", { name: /Cliente Uno/ }));
    expect(await screen.findByText("Solo quien gestiona ubicaciones puede aprobarla.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Aprobar y corregir ubicación" })).not.toBeInTheDocument();
  });
});
