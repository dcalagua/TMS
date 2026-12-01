import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { axe } from "../../a11y/axe";

/**
 * La paleta de comandos (diseño v2): ofrece solo lo que la cuenta puede abrir, busca registros por
 * número en las listas de siempre, ejecuta con el teclado y manda la pregunta a «Pregúntale al TMS».
 */

let capabilities: string[] = [];
let permissions: string[] = [];

vi.mock("../company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1" },
    status: "ready",
    hasCapability: (c: string) => capabilities.includes(c),
    hasPermission: (p: string) => permissions.includes(p),
  }),
}));

const askListener = vi.fn();

import { CommandPalette } from "./CommandPalette";
import { onAskAi } from "./askAiBus";

let stopListening: () => void = () => {};

let fetchMock: ReturnType<typeof vi.fn>;

function Where() {
  const location = useLocation();
  return <div data-testid="where">{location.pathname}{location.search}</div>;
}

function renderPalette(onClose = vi.fn()) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const utils = render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/"]}>
        <CommandPalette open onClose={onClose} />
        <Routes><Route path="*" element={<Where />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { ...utils, onClose };
}

beforeEach(() => {
  capabilities = ["ORDERS_VIEW", "PLANNING_VIEW", "TRANSPORT_MONITOR_VIEW"];
  permissions = [];
  askListener.mockClear();
  fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    const body = url.includes("/orders")
      ? { content: [{ id: "o-1", orderNumber: "PED-48210", customerName: "Bodegas Unidas", destinationName: "San Isidro" }], page: 0, size: 5, totalElements: 1 }
      : { content: [], page: 0, size: 5, totalElements: 0 };
    return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
  });
  vi.stubGlobal("fetch", fetchMock);
});
afterEach(() => { vi.unstubAllGlobals(); stopListening(); });

describe("paleta de comandos", () => {
  it("ofrece las pantallas que la cuenta puede abrir y no las demás", () => {
    renderPalette();
    expect(screen.getByRole("combobox", { name: "Buscar o ejecutar un comando" })).toHaveFocus();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "tarif" } });
    // RATES_VIEW no está concedida: Tarifarios no se ofrece.
    expect(screen.queryByRole("option", { name: /Tarifarios/ })).not.toBeInTheDocument();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "planif" } });
    expect(screen.getAllByRole("option", { name: /Planificación/ }).length).toBeGreaterThan(0);
  });

  it("encuentra un pedido por número y lo abre con Intro", async () => {
    const { onClose } = renderPalette();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "PED-4821" } });

    expect(await screen.findByRole("option", { name: /PED-48210/ })).toBeInTheDocument();
    const url = String(fetchMock.mock.calls.find((call) => String(call[0]).includes("/orders"))?.[0]);
    expect(url).toContain("orderNumber=PED-4821");
    expect(url).toContain("size=5");
    // Sin TRIPS_VIEW ni MASTER_DATA_VIEW no se consulta ni viajes ni ubicaciones.
    expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/planning/trips"))).toBe(false);
    expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/masterdata/locations"))).toBe(false);

    await waitFor(() => expect(screen.getAllByRole("option")[0]).toHaveAttribute("aria-selected", "true"));
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(onClose).toHaveBeenCalled();
    expect(screen.getByTestId("where")).toHaveTextContent("/orders?order=o-1");
  });

  it("las flechas mueven la opción activa", () => {
    renderPalette();
    const input = screen.getByRole("combobox");
    const first = screen.getAllByRole("option")[0];
    expect(first).toHaveAttribute("aria-selected", "true");
    fireEvent.keyDown(input, { key: "ArrowDown" });
    expect(screen.getAllByRole("option")[1]).toHaveAttribute("aria-selected", "true");
    expect(input).toHaveAttribute("aria-activedescendant", screen.getAllByRole("option")[1].id);
  });

  it("una pregunta va primero a la IA y abre «Pregúntale al TMS» con el texto (askAi)", () => {
    capabilities.push("AI_COPILOT_VIEW");
    stopListening = onAskAi(askListener);
    renderPalette();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "¿qué viajes van tarde hoy?" } });
    const options = screen.getAllByRole("option");
    expect(options[0]).toHaveTextContent("Preguntar a la IA: «¿qué viajes van tarde hoy?»");
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(askListener).toHaveBeenCalledWith("¿qué viajes van tarde hoy?");
  });

  it("el nombre de una pantalla de tres palabras la abre con Intro, no se lo pregunta a la IA", () => {
    capabilities.push("AI_COPILOT_VIEW", "TRANSPORT_MONITOR_VIEW");
    stopListening = onAskAi(askListener);
    renderPalette();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Mapa en vivo" } });
    expect(screen.getAllByRole("option")[0]).toHaveTextContent("Mapa en vivo");
    expect(screen.getByRole("option", { name: /Preguntar a la IA: «Mapa en vivo»/ })).toBeInTheDocument();
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(askListener).not.toHaveBeenCalled();
    expect(screen.getByTestId("where")).toHaveTextContent("/live-map");
  });

  it("sin AI_COPILOT_VIEW no se ofrece «Preguntar a la IA»", () => {
    renderPalette();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "¿qué viajes van tarde hoy?" } });
    expect(screen.queryByText(/Preguntar a la IA/)).not.toBeInTheDocument();
  });

  it("crear pedidos con IA solo con permiso de crear pedidos y de copiloto", () => {
    renderPalette();
    expect(screen.queryByRole("option", { name: /Crear pedidos con IA/ })).not.toBeInTheDocument();
  });

  it("importación inteligente: acción rápida solo con permiso de gestionar ubicaciones", () => {
    renderPalette();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "importa" } });
    expect(screen.queryByRole("option", { name: /Importación inteligente/ })).not.toBeInTheDocument();
  });

  it("importación inteligente se ofrece con MASTER_DATA_VIEW y masterdata.location:manage", () => {
    capabilities.push("MASTER_DATA_VIEW");
    permissions.push("masterdata.location:manage");
    renderPalette();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "importa" } });
    expect(screen.getAllByRole("option", { name: /Importación inteligente/ }).length).toBeGreaterThan(0);
  });

  it("no tiene violaciones de accesibilidad detectables", async () => {
    renderPalette();
    expect(await axe(document.body)).toHaveNoViolations();
  });
});
