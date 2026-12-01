import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HUB_FIXTURE, INSIGHTS_FIXTURE, VALUE_FIXTURE } from "./aiHubFixtures";
import { ASK_AI_EVENT } from "../../shared/ui/askAiBus";

/**
 * Centro de IA: el catálogo de capacidades con su estado y su uso, los avisos del día con
 * «Preguntar a la IA» (que abre el asistente con la pregunta escrita), y las alertas proactivas, que
 * solo un administrador de IA puede cambiar.
 */

let permissions: string[] = [];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasPermission: (permission: string) => permissions.includes(permission),
    hasCapability: () => true,
  }),
}));

import { AiHubPage } from "./AiHubPage";
import { axe } from "../../a11y/axe";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;

beforeEach(() => {
  permissions = [];
  fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.includes("/intelligence/hub/insights")) return json(INSIGHTS_FIXTURE);
    if (url.includes("/intelligence/hub/proactive/scan")) {
      return json({ enabled: true, delayRisks: 2, criticalFindings: 1, raised: 3, scannedAt: "2026-11-30T15:00:00Z" });
    }
    if (url.includes("/intelligence/hub")) return json(HUB_FIXTURE);
    if (url.includes("/intelligence/value")) return json(VALUE_FIXTURE);
    return json({}, 404);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AiHubPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("AiHubPage", () => {
  it("shows the promise, every capability with its status, and the usage against the budget", async () => {
    renderPage();

    expect(await screen.findByText("IA que lee, explica, predice y propone — usted decide")).toBeInTheDocument();
    const copilot = screen.getByTestId("capability-CONTROL_TOWER_COPILOT");
    expect(within(copilot).getByText("Copiloto de la torre de control")).toBeInTheDocument();
    expect(within(copilot).getByText("ON")).toBeInTheDocument();
    expect(within(copilot).getByText("12")).toBeInTheDocument();
    expect(within(screen.getByTestId("capability-DELAY_RISK")).getByText(/812 paradas/)).toBeInTheDocument();
    // A capability whose screen the caller may not open says so instead of linking.
    expect(within(screen.getByTestId("capability-DOCUMENT_READER")).getByText("Sin permiso")).toBeInTheDocument();
    expect(screen.getByTestId("ai-tokens-today").textContent).toMatch(/50[.,\s]?000/);
  });

  it("lists today's insights and opens the assistant with the question written", async () => {
    const asked = vi.fn();
    const listener = (event: Event) => asked((event as CustomEvent<{ question: string }>).detail.question);
    window.addEventListener(ASK_AI_EVENT, listener);
    renderPage();

    const rows = await screen.findAllByTestId("ai-insight");
    expect(rows).toHaveLength(2);
    expect(within(rows[0]).getByText(/SH-000123/)).toBeInTheDocument();
    await userEvent.click(within(rows[0]).getByRole("button", { name: "Preguntar a la IA" }));
    window.removeEventListener(ASK_AI_EVENT, listener);

    expect(asked).toHaveBeenCalledWith("¿Por qué el viaje SH-000123 tiene riesgo de retraso y qué puedo hacer ahora?");
    expect(within(rows[0]).getByRole("link", { name: /Ver/ })).toHaveAttribute("href", "/trips/t-1");
  });

  it("offers the proactive switch and «Revisar ahora» only to an AI administrator", async () => {
    renderPage();
    await screen.findByText("Uso y cupo");
    expect(screen.queryByRole("button", { name: "Revisar ahora" })).not.toBeInTheDocument();
  });

  it("shows the operator's per-feature switches, and a feature switched off with the property that did it", async () => {
    const off = {
      ...HUB_FIXTURE,
      capabilities: HUB_FIXTURE.capabilities.map((capability) => capability.code === "DOCUMENT_READER"
        ? { ...capability, on: false, reason: "FEATURE_DISABLED",
            detail: { featureSwitch: false, featureSwitchProperty: "tms.ai.features.document-reader.enabled" } }
        : capability),
      featureSwitches: HUB_FIXTURE.featureSwitches!.map((featureSwitch) => featureSwitch.feature === "DOCUMENT_READER"
        ? { ...featureSwitch, enabled: false } : featureSwitch),
    };
    fetchMock.mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/intelligence/hub/insights")) return json(INSIGHTS_FIXTURE);
      if (url.includes("/intelligence/hub")) return json(off);
      if (url.includes("/intelligence/value")) return json(VALUE_FIXTURE);
      return json({}, 404);
    });
    renderPage();

    const card = await screen.findByTestId("ai-feature-switches");
    expect(within(card).getByText("1 apagadas")).toBeInTheDocument();
    expect(within(card).getByText(/Apagadas por el operador: Lector de documentos/)).toBeInTheDocument();
    expect(within(card).getByText("tms.ai.features.document-reader.enabled=false")).toBeInTheDocument();
    expect(within(card).getByTestId("feature-switch-DOCUMENT_READER")).toHaveTextContent("OFF");
    expect(within(card).getByTestId("feature-switch-ASK_TMS")).toHaveTextContent("ON");
    const reader = screen.getByTestId("capability-DOCUMENT_READER");
    expect(within(reader).getByText("OFF")).toBeInTheDocument();
    expect(within(reader).getAllByText(/Desactivada por el operador.*document-reader/).length).toBeGreaterThan(0);
  });

  it("lets an AI administrator sweep now and says what it found", async () => {
    permissions = ["intelligence.settings:manage"];
    renderPage();

    await userEvent.click(await screen.findByRole("button", { name: "Revisar ahora" }));

    expect(await screen.findByText(/2 viajes con riesgo alto y 1 con hallazgos críticos/)).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([url, init]) => String(url).includes("/proactive/scan")
      && (init as RequestInit | undefined)?.method === "POST")).toBe(true);
  });
});

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPage();
    await screen.findByText("IA que lee, explica, predice y propone — usted decide");
    expect(await axe(container)).toHaveNoViolations();
  });
});
