import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import { PortalProblemDrawer } from "./PortalProblemDrawer";

/**
 * IA-6 «Contar el problema» en el portal, en un teléfono de 390 px: el conductor cuenta, la IA
 * sugiere del catálogo del formulario, el conductor aplica y envía con la acción de siempre. Sin
 * señal el asistente no está; nunca bloquea el reporte.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "22222222-2222-4222-8222-222222222222";

let store: ReturnType<typeof createMemoryStore>;
let fetchMock: ReturnType<typeof vi.fn>;
let assistAnswer: Record<string, unknown>;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderDrawer(mode: "incident" | "fail", onSaved = vi.fn()) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <PortalOfflineProvider userId="u-1" store={store} send={() => Promise.reject(new TypeError("Failed to fetch"))}>
        <PortalProblemDrawer
          companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" mode={mode}
          stop={{ id: "s-1", label: "Parada 1 · Bodega" }} onClose={() => {}} onSaved={onSaved}
        />
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
  return onSaved;
}

function assistCalls() {
  return fetchMock.mock.calls.filter(([url]) => String(url).includes("/assist/classify-problem"));
}

beforeEach(() => {
  emulatePhoneViewport(390);
  store = createMemoryStore();
  assistAnswer = {
    aiStatus: "GENERATED", aiModel: "scripted", context: "STOP_FAILURE", category: "CUSTOMER_CLOSED",
    description: "Llegué a las 10:20 y el local estaba cerrado; nadie contestó.", urgency: "MEDIUM", confidence: "HIGH",
    allowed: ["CUSTOMER_CLOSED", "ADDRESS_NOT_FOUND", "DELIVERY_REJECTED", "DELIVERY_FAILED", "OTHER"],
    generatedAt: "2026-11-30T15:00:00Z",
  };
  fetchMock = vi.fn(async (input: string) => {
    if (String(input).includes("/assist/classify-problem")) return json(assistAnswer);
    return json({ trip: { tripId: TRIP }, stops: [], incidents: [] });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("contar el problema (asistente del conductor)", () => {
  it("sugiere el motivo del catálogo; al usarla rellena el formulario y se envía por la acción de siempre", async () => {
    const onSaved = renderDrawer("fail");

    await userEvent.type(screen.getByLabelText("Qué pasó, con tus palabras"), "llegue y estaba cerrado nadie contesta");
    await userEvent.click(screen.getByRole("button", { name: "Sugerir qué elegir" }));

    expect(await screen.findByTestId("assist-suggestion")).toHaveTextContent("Cliente cerrado");
    const [, init] = assistCalls()[0] as [string, RequestInit];
    expect(JSON.parse(init.body as string)).toEqual({
      context: "STOP_FAILURE", text: "llegue y estaba cerrado nadie contesta", stopId: "s-1",
    });
    // Sugerir no registra nada.
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes("/fail"))).toBe(false);

    await userEvent.click(screen.getByRole("button", { name: "Usar sugerencia" }));
    expect(screen.getByRole("radio", { name: "Cliente cerrado" })).toBeChecked();
    expect(screen.getByDisplayValue("Llegué a las 10:20 y el local estaba cerrado; nadie contestó.")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Guardar como no atendida" }));
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("sent"));
    const failCall = fetchMock.mock.calls.find(([url]) => String(url).includes("/stops/s-1/fail")) as [string, RequestInit];
    expect(JSON.parse(failCall[1].body as string)).toMatchObject({
      exceptionType: "CUSTOMER_CLOSED", notes: "Llegué a las 10:20 y el local estaba cerrado; nadie contestó.",
    });
  });

  it("con la IA apagada no hay sugerencia y se elige a mano", async () => {
    assistAnswer = { ...assistAnswer, aiStatus: "COMPANY_DISABLED", category: null, description: null };
    renderDrawer("incident");

    await userEvent.type(screen.getByLabelText("Qué pasó, con tus palabras"), "mucho tráfico");
    await userEvent.click(screen.getByRole("button", { name: "Sugerir qué elegir" }));

    expect(await screen.findByText("El asistente no está disponible ahora. Elija la opción a mano.")).toBeInTheDocument();
    expect(screen.queryByTestId("assist-suggestion")).not.toBeInTheDocument();
  });

  it("sin señal el asistente dice «Sin señal» y no llama, pero el reporte sigue funcionando", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    renderDrawer("incident");

    await userEvent.type(screen.getByLabelText("Qué pasó, con tus palabras"), "se pinchó la llanta");
    const button = screen.getByRole("button", { name: "Sin señal" });
    expect(button).toBeDisabled();
    expect(assistCalls()).toHaveLength(0);
    expect(screen.getByRole("button", { name: "Reportar" })).toBeEnabled();
  });

  it("sin reconocimiento de voz en el navegador no hay botón de micrófono", async () => {
    renderDrawer("incident");
    expect(screen.queryByRole("button", { name: "Dictar con el micrófono" })).not.toBeInTheDocument();
  });
});

describe("micrófono", () => {
  it("dicta en es-PE y añade lo oído al texto", async () => {
    const instances: { lang: string; start: () => void; onresult: ((e: unknown) => void) | null; onend: (() => void) | null }[] = [];
    class FakeRecognition {
      lang = ""; interimResults = true; continuous = true;
      onresult: ((e: unknown) => void) | null = null;
      onerror = null;
      onend: (() => void) | null = null;
      start = vi.fn();
      stop = vi.fn(() => this.onend?.());
      constructor() { instances.push(this); }
    }
    vi.stubGlobal("webkitSpeechRecognition", FakeRecognition);
    renderDrawer("incident");

    await userEvent.click(screen.getByRole("button", { name: "Dictar con el micrófono" }));
    expect(instances[0].lang).toBe("es-PE");
    expect(instances[0].start).toHaveBeenCalled();
    expect(screen.getByText("Escuchando... hable ahora")).toBeInTheDocument();

    act(() => {
      instances[0].onresult?.({ resultIndex: 0, results: [Object.assign([{ transcript: "se reventó la llanta" }], { isFinal: true })] });
      instances[0].onend?.();
    });
    expect(await screen.findByDisplayValue("se reventó la llanta")).toBeInTheDocument();
  });
});
