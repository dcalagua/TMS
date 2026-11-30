import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { DiscrepancyExplanationView } from "../../shared/api/intelligenceApi";
import { DiscrepancyAiExplainer } from "./DiscrepancyAiExplainer";

/**
 * IA-3 (ADR-035): "Explicar con IA" en una diferencia. Recomienda y no toca nada: la recomendación
 * por reglas se ve siempre, la de la IA al lado con su confianza.
 */

const EXPLANATION: DiscrepancyExplanationView = {
  discrepancyId: "d-1", invoiceId: "i-1", type: "LINE_AMOUNT",
  expectedAmount: 1450, invoicedAmount: 1800, differenceAmount: 350, currency: "PEN",
  baselineRecommendation: "REQUEST_CREDIT_NOTE", baselineReason: "OVERBILLED",
  aiStatus: "GENERATED", aiModel: "claude-opus-5-5", aiCached: false,
  summary: "El transportista facturó 350 PEN por encima de la tarifa.",
  likelyCauses: ["Recargo de combustible no pactado"],
  recommendation: "REQUEST_CREDIT_NOTE", confidence: "HIGH",
  generatedAt: "2026-12-01T15:00:00Z",
};

function stub(body: unknown, status = 200) {
  const fetchMock = vi.fn(async () => new Response(JSON.stringify(body), {
    status, headers: { "content-type": status >= 400 ? "application/problem+json" : "application/json" },
  }));
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

afterEach(() => vi.unstubAllGlobals());

function renderExplainer() {
  return render(
    <QueryClientProvider client={new QueryClient()}>
      <DiscrepancyAiExplainer companyId="company-1" discrepancyId="d-1" />
    </QueryClientProvider>,
  );
}

describe("explicar una diferencia con IA", () => {
  it("no llama a nada hasta que se pide, y luego enseña la explicación junto a la recomendación por reglas", async () => {
    const fetchMock = stub(EXPLANATION);
    renderExplainer();
    expect(fetchMock).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Explicar con IA" }));

    expect(await screen.findByText("El transportista facturó 350 PEN por encima de la tarifa.")).toBeInTheDocument();
    expect(screen.getByText("Recargo de combustible no pactado")).toBeInTheDocument();
    expect(screen.getAllByText("Pedir nota de crédito")).toHaveLength(2);
    expect(screen.getByText("confianza alta")).toBeInTheDocument();
    expect(screen.getByText(/verifique antes de actuar/)).toBeInTheDocument();
    expect(screen.getByText(/la decisión la toma usted/)).toBeInTheDocument();
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(new URL(url).pathname).toMatch(/\/intelligence\/settlement\/discrepancies\/d-1\/explanation$/);
    expect(init.method).toBe("POST");
  });

  it("con la IA apagada enseña la recomendación por reglas y por qué no hay texto", async () => {
    stub({ ...EXPLANATION, aiStatus: "INSTALLATION_DISABLED", summary: null, likelyCauses: [], recommendation: null, confidence: null });
    renderExplainer();
    fireEvent.click(screen.getByRole("button", { name: "Explicar con IA" }));

    expect(await screen.findByText(/no está activada en esta instalación/)).toBeInTheDocument();
    expect(screen.getByText("Pedir nota de crédito")).toBeInTheDocument();
    expect(screen.getByText(/facturó por encima de lo esperado/)).toBeInTheDocument();
    expect(screen.queryByText(/verifique antes de actuar/)).not.toBeInTheDocument();
  });

  it("con el cupo agotado (429) lo dice", async () => {
    stub({ status: 429, code: "rate-limited", title: "Too many requests" }, 429);
    renderExplainer();
    fireEvent.click(screen.getByRole("button", { name: "Explicar con IA" }));
    expect(await screen.findByText(/cupo diario de IA/)).toBeInTheDocument();
  });
});
