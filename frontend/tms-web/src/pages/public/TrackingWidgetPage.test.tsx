import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { axe } from "../../a11y/axe";
import type { PublicTrackingView } from "../../shared/api/trackingLinksApi";
import { embeddingOrigin, widgetSnippet } from "../../shared/api/trackingWidgetApi";
import { TrackingWidgetPage } from "./TrackingWidgetPage";

/**
 * El widget de seguimiento (V86, addendum 2 de ADR-029) dentro del iframe de la web del embarcador: el
 * formulario, que la búsqueda sale sin sesión con lo que escribió el cliente, la tarjeta del pedido al
 * encontrarlo, y el mismo mensaje para toda negativa.
 */

const KEY = "wk_AbCdEfGhIjKlMnOpQrStUvWx";
const TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcde";

const VIEW: PublicTrackingView = {
  companyName: "Distribuidora Andina",
  orderNumber: "TO-000123",
  reference: "PED-778",
  destinationName: "Tienda Miraflores",
  status: "IN_TRANSIT",
  timeline: [
    { code: "RECEIVED", state: "DONE", at: "2026-11-29T14:00:00Z", outcome: null },
    { code: "PLANNED", state: "DONE", at: "2026-11-30T13:00:00Z", outcome: null },
    { code: "IN_TRANSIT", state: "DONE", at: "2026-11-30T13:10:00Z", outcome: null },
    { code: "ARRIVED", state: "PENDING", at: null, outcome: null },
    { code: "OUTCOME", state: "PENDING", at: null, outcome: null },
  ],
  arrivalWindow: { from: "2026-11-30T19:00:00Z", to: "2026-11-30T20:00:00Z", basis: "ESTIMATE" },
  carrierName: "Transportes Rápidos",
  vehiclePlate: "•••-123",
  proofOfDelivery: null,
  timeZone: "America/Lima",
  expiresAt: "2026-11-30T15:00:00Z",
  generatedAt: "2026-11-30T14:30:00Z",
  survey: { available: false, submitted: false, rating: null },
};

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderWidget(path = `/w/${KEY}?c=%230A7D3B`) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/w/:widgetKey" element={<TrackingWidgetPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function fill(orderNumber: string, digits: string) {
  fireEvent.change(screen.getByRole("textbox", { name: "Número de pedido" }), { target: { value: orderNumber } });
  fireEvent.change(screen.getByRole("textbox", { name: "Últimos 4 dígitos del teléfono" }), { target: { value: digits } });
}

beforeEach(() => {
  fetchMock = vi.fn(async (url: string) => {
    if (String(url).includes("/lookup")) {
      return json({ trackingToken: TOKEN, trackingPath: `/t/${TOKEN}`, tracking: VIEW });
    }
    return json(VIEW);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("TrackingWidgetPage", () => {
  it("asks for the order number and four digits, and only then lets the customer search", async () => {
    const { container } = renderWidget();
    expect(screen.getByRole("heading", { name: "¿Dónde está mi pedido?" })).toBeInTheDocument();
    const search = screen.getByRole("button", { name: "Buscar" });
    expect(search).toBeDisabled();

    fill("TO-000123", "43a2-1");
    expect(screen.getByRole("textbox", { name: "Últimos 4 dígitos del teléfono" })).toHaveValue("4321");
    expect(search).toBeEnabled();
    expect(await axe(container)).toHaveNoViolations();
  });

  it("looks the order up anonymously and shows the same card as a tracking link, without the expiry", async () => {
    renderWidget();
    fill(" TO-000123 ", "4321");
    fireEvent.click(screen.getByRole("button", { name: "Buscar" }));

    expect(await screen.findByText("TO-000123")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "En ruta" })).toBeInTheDocument();
    expect(screen.getByText(/Tienda Miraflores/)).toBeInTheDocument();
    expect(screen.queryByText(/Este enlace vence/)).not.toBeInTheDocument();

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toMatch(new RegExp(`/public/tracking/widget/${KEY}/lookup$`));
    expect(init.method).toBe("POST");
    expect(init.credentials).toBe("omit");
    expect(new Headers(init.headers).get("Authorization")).toBeNull();
    expect(JSON.parse(String(init.body))).toEqual({ orderNumber: "TO-000123", verification: "4321", embedOrigin: null });

    fireEvent.click(screen.getByRole("button", { name: "Buscar otro pedido" }));
    expect(screen.getByRole("textbox", { name: "Últimos 4 dígitos del teléfono" })).toHaveValue("");
  });

  it("says the same thing for every refusal, and asks to wait when throttled", async () => {
    fetchMock.mockImplementationOnce(async () => json({ status: 404, code: "resource-not-found" }, 404));
    renderWidget();
    fill("TO-999", "0000");
    fireEvent.click(screen.getByRole("button", { name: "Buscar" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "No encontramos un pedido con esos datos. Revisa el número y los 4 últimos dígitos del teléfono de quien recibe.");

    fetchMock.mockImplementationOnce(async () => json({ status: 429 }, 429));
    fireEvent.click(screen.getByRole("button", { name: "Buscar" }));
    await waitFor(() => expect(screen.getByRole("alert")).toHaveTextContent("Demasiados intentos seguidos"));
  });
});

describe("the widget's helpers", () => {
  it("builds the snippet the shipper pastes: the TMS script, the key and the colour", () => {
    expect(widgetSnippet(KEY, "#0A7D3B", "https://tms.example.com/"))
      .toBe(`<script src="https://tms.example.com/widget.js" data-key="${KEY}" data-color="#0A7D3B" async></script>`);
  });

  it("reads the embedding origin from ancestorOrigins, then the referrer, and fails closed", () => {
    const top = {} as Window;
    const framed = (ancestors: string[] | null, referrer: string) => ({
      self: {} as Window,
      top,
      location: ancestors === null ? {} : {
        ancestorOrigins: { length: ancestors.length, item: (index: number) => ancestors[index] ?? null },
      },
      document: { referrer },
    }) as unknown as Window;

    expect(embeddingOrigin(framed(["https://shop.example.pe"], "https://other.example.com/x"))).toBe("https://shop.example.pe");
    expect(embeddingOrigin(framed(null, "https://shop.example.pe/tienda?x=1"))).toBe("https://shop.example.pe");
    expect(embeddingOrigin(framed(null, ""))).toBe("null");
    const alone = { location: {}, document: { referrer: "" } } as unknown as Window;
    (alone as unknown as { self: Window; top: Window }).self = alone;
    (alone as unknown as { self: Window; top: Window }).top = alone;
    expect(embeddingOrigin(alone)).toBeNull();
  });
});
