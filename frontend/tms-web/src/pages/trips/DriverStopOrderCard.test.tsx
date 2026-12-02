import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { StopSequenceProposals } from "../../shared/api/driverRouteApi";

/**
 * La tarjeta de la oficina (ADR-045): «Orden cambiado por el conductor» y las propuestas del conductor con
 * «Aprobar» (confirmDialog) y «Rechazar» (promptDialog con el motivo).
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "t-1";

const confirmDialog = vi.fn(async () => true);
const promptDialog = vi.fn(async () => "El cliente cierra a las 11" as string | null);
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  promptDialog: (...args: unknown[]) => promptDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

import { DriverStopOrderCard } from "./DriverStopOrderCard";

const PENDING: StopSequenceProposals = {
  tripId: TRIP, shipmentNumber: "SH-0042", tripStatus: "IN_TRANSIT", tripVersion: 9, sequenceSource: null,
  sequenceChangedAt: null, sequenceBaselineKm: null, sequenceResultKm: null,
  proposals: [{
    id: "p-1", status: "PENDING", proposedByName: "Pedro Quispe", createdAt: "2026-12-02T15:10:00Z", tripVersion: 9,
    stops: [{ stopId: "s-3", sequence: 2, locationName: "Cliente Cerca" }, { stopId: "s-2", sequence: 3, locationName: "Cliente Medio" }],
    distanceKmBefore: 26.6, distanceKmAfter: 22.1, windowViolationsBefore: 0, windowViolationsAfter: 0,
    decidedByName: null, decidedAt: null, decisionReason: null, applicable: true,
  }],
};

let view: StopSequenceProposals;
let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderCard(canManage = true, onChanged = vi.fn()) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <DriverStopOrderCard companyId={COMPANY} tripId={TRIP} tripVersion={9} canManage={canManage} onChanged={onChanged} />
    </QueryClientProvider>,
  );
  return onChanged;
}

function posts(fragment: string): [string, RequestInit][] {
  return (fetchMock.mock.calls as [string, RequestInit][]).filter(([url, init]) => init?.method === "POST" && url.includes(fragment));
}

beforeEach(() => {
  view = PENDING;
  confirmDialog.mockClear();
  promptDialog.mockClear();
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.endsWith("/approve")) {
      return json({ ...view, sequenceSource: "DRIVER", sequenceChangedAt: "2026-12-02T15:20:00Z",
        proposals: [{ ...view.proposals[0], status: "APPROVED", decidedByName: "Ana", applicable: false }] });
    }
    if (url.endsWith("/reject")) {
      return json({ ...view, proposals: [{ ...view.proposals[0], status: "REJECTED", decidedByName: "Ana",
        decisionReason: JSON.parse(String(init?.body)).reason, applicable: false }] });
    }
    return json(view);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("DriverStopOrderCard", () => {
  it("sin orden del conductor ni propuestas no aparece", async () => {
    view = { ...PENDING, proposals: [] };
    const { container } = render(
      <QueryClientProvider client={new QueryClient()}>
        <DriverStopOrderCard companyId={COMPANY} tripId={TRIP} tripVersion={9} canManage onChanged={() => {}} />
      </QueryClientProvider>,
    );
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });

  it("aprobar pide confirmación, manda la versión y avisa a la pantalla", async () => {
    const user = userEvent.setup();
    const onChanged = renderCard();
    expect(await screen.findByText("Pedro Quispe propone un nuevo orden")).toBeInTheDocument();
    expect(screen.getByText("Cliente Cerca")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Aprobar" }));
    await waitFor(() => expect(posts("/approve")).toHaveLength(1));
    expect(confirmDialog).toHaveBeenCalledTimes(1);
    expect(JSON.parse(String(posts("/approve")[0][1].body))).toEqual({ version: 9 });
    expect(onChanged).toHaveBeenCalled();
    expect(await screen.findByText(/Orden cambiado por el conductor/)).toBeInTheDocument();
  });

  it("rechazar pide el motivo con promptDialog y lo envía", async () => {
    const user = userEvent.setup();
    renderCard();
    await user.click(await screen.findByRole("button", { name: "Rechazar" }));
    await waitFor(() => expect(posts("/reject")).toHaveLength(1));
    expect(promptDialog).toHaveBeenCalledTimes(1);
    expect(JSON.parse(String(posts("/reject")[0][1].body))).toEqual({ reason: "El cliente cierra a las 11" });
    expect(await screen.findByText(/El cliente cierra a las 11/)).toBeInTheDocument();
  });

  it("una propuesta que ya no aplica no se puede aprobar; sin permiso no hay botones", async () => {
    view = { ...PENDING, proposals: [{ ...PENDING.proposals[0], applicable: false }] };
    renderCard();
    expect(await screen.findByText(/Ya no se puede aplicar/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Aprobar" })).toBeDisabled();
  });

  it("sin planning.trip:manage solo se lee", async () => {
    renderCard(false);
    expect(await screen.findByText("Pedro Quispe propone un nuevo orden")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Aprobar" })).toBeNull();
  });
});
