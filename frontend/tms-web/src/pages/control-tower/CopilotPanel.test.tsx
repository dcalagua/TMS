import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { BriefingView, FindingCode } from "../../shared/api/intelligenceApi";
import { aiStatusMessage, findingAction, itemLabel } from "./copilotFindings";

/**
 * IA-1 (ADR-035): el copiloto de la torre. Lo determinista se ve siempre; la prosa de la IA solo
 * cuando la hay, con su aviso. Sin AI_COPILOT_VIEW no se pinta ni se pide.
 */

let capabilities: string[] = [];

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1" },
    hasCapability: (c: string) => capabilities.includes(c),
  }),
}));

import { CopilotPanel } from "./CopilotPanel";

const FINDINGS: BriefingView["findings"] = [
  {
    code: "STOPS_PAST_WINDOW", severity: "CRITICAL", count: 4, link: "/trips/t-1",
    items: [{
      reference: "SH-000123 #2 CLI-9", kind: null, metric: 75, amount: null, currency: null, link: "/trips/t-1", factors: [],
    }],
    whyItMatters: null, whatToDo: null,
  },
  {
    code: "DRAFT_TRIPS", severity: "LOW", count: 2, link: "/trips", items: [], whyItMatters: null, whatToDo: null,
  },
];

const DETERMINISTIC: BriefingView = {
  date: "2026-12-01", generatedAt: "2026-12-01T15:00:00-05:00", findings: FINDINGS,
  aiStatus: "COMPANY_DISABLED", aiModel: null, aiCached: false, summary: null,
};

let fetchMock: ReturnType<typeof vi.fn>;

function respondWith(body: unknown, status = 200) {
  fetchMock = vi.fn(async () => new Response(JSON.stringify(body), {
    status, headers: { "content-type": "application/json" },
  }));
  vi.stubGlobal("fetch", fetchMock);
}

beforeEach(() => respondWith(DETERMINISTIC));
afterEach(() => vi.unstubAllGlobals());

function renderPanel() {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <CopilotPanel date="2026-12-01" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("el copiloto de la torre", () => {
  it("sin AI_COPILOT_VIEW no se pinta ni se pide", () => {
    capabilities = ["TRANSPORT_MONITOR_VIEW"];
    const { container } = renderPanel();
    expect(container).toBeEmptyDOMElement();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("con la IA apagada enseña los hallazgos por reglas, la acción por defecto y por qué no hay texto", async () => {
    capabilities = ["AI_COPILOT_VIEW"];
    renderPanel();

    expect(await screen.findByText("Paradas fuera de ventana")).toBeInTheDocument();
    expect(screen.getByText("Crítica")).toBeInTheDocument();
    expect(screen.getByText("Envíos en borrador")).toBeInTheDocument();
    expect(screen.getByText(/Contacte al transportista y al cliente/)).toBeInTheDocument();
    expect(screen.getByText(/desactivada para esta empresa/)).toBeInTheDocument();
    expect(screen.queryByText(/verifique antes de actuar/)).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: /SH-000123 #2 CLI-9/ })).toHaveAttribute("href", "/trips/t-1");
    const url = new URL(fetchMock.mock.calls[0][0] as string);
    expect(url.pathname).toMatch(/\/intelligence\/control-tower\/briefing$/);
    expect(url.searchParams.get("date")).toBe("2026-12-01");
  });

  it("con la IA enseña el resumen del turno, su aviso y la prosa por hallazgo", async () => {
    capabilities = ["AI_COPILOT_VIEW"];
    respondWith({
      ...DETERMINISTIC,
      aiStatus: "GENERATED", aiModel: "claude-opus-5-5",
      summary: "Cuatro paradas fuera de ventana: empiece por SH-000123.",
      findings: [
        { ...FINDINGS[0], whyItMatters: "El cliente ya está esperando.", whatToDo: "Llame al transportista ahora." },
        FINDINGS[1],
      ],
    });
    renderPanel();

    expect(await screen.findByText("Cuatro paradas fuera de ventana: empiece por SH-000123.")).toBeInTheDocument();
    expect(screen.getByText(/Generado por IA · verifique antes de actuar/)).toBeInTheDocument();
    expect(screen.getByText("El cliente ya está esperando.")).toBeInTheDocument();
    expect(screen.getByText("Llame al transportista ahora.")).toBeInTheDocument();
    // El hallazgo sin prosa conserva su acción por defecto.
    expect(screen.getByText(/Confirme o descarte los envíos en borrador/)).toBeInTheDocument();
  });

  it("sin hallazgos lo dice", async () => {
    capabilities = ["AI_COPILOT_VIEW"];
    respondWith({ ...DETERMINISTIC, findings: [], aiStatus: "NOTHING_TO_NARRATE" });
    renderPanel();
    expect(await screen.findByText(/la operación del día está bajo control/)).toBeInTheDocument();
  });
});

describe("las frases del copiloto", () => {
  it("cada elemento lleva su cifra", () => {
    expect(itemLabel("STOPS_PAST_WINDOW", { reference: "SH-1 #1", kind: null, metric: 30, amount: null, currency: null, link: "/trips", factors: [] }))
      .toMatch(/^SH-1 #1 · .*fuera de ventana$/);
    expect(itemLabel("FLEET_DOCUMENTS_EXPIRED", { reference: "DRV-01", kind: null, metric: -3, amount: null, currency: null, link: "/trips", factors: [] }))
      .toBe("DRV-01 · vencido hace 3 días");
    expect(itemLabel("FLEET_DOCUMENTS_EXPIRING", { reference: "VH-1", kind: null, metric: 1, amount: null, currency: null, link: "/trips", factors: [] }))
      .toBe("VH-1 · vence en 1 día");
  });

  it("la acción del modelo gana a la de por defecto; un código desconocido no rompe", () => {
    expect(findingAction({ code: "DELAY_RISK", whatToDo: "Haga X." })).toBe("Haga X.");
    expect(findingAction({ code: "DELAY_RISK", whatToDo: null })).toMatch(/Avise al cliente/);
    expect(findingAction({ code: "SOMETHING_NEW" as FindingCode, whatToDo: null })).toMatch(/Revise el detalle/);
  });

  it("cada estado sin texto tiene su frase, y GENERATED ninguna", () => {
    expect(aiStatusMessage("GENERATED")).toBeNull();
    expect(aiStatusMessage("BUDGET_EXHAUSTED")).toMatch(/00:00 UTC/);
    expect(aiStatusMessage("FAILED")).toMatch(/regenerar/);
  });
});
