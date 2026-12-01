import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../../shared/api/httpClient";
import type { RouteStopOptimizationView } from "../../shared/api/routesApi";
import { describeOptimizeError, RouteStopProposal } from "./RouteStopProposal";

/**
 * «Optimizar paradas» (ADR-030): cuando el orden propuesto ya se aplicó, el banner dice cuánto se
 * ahorra, que las distancias son estimadas, y ofrece descartarlo. Nada más.
 */

function proposal(overrides: Partial<RouteStopOptimizationView> = {}): RouteStopOptimizationView {
  return {
    destinationIds: ["near", "far"],
    currentDistanceKm: 52.89,
    proposedDistanceKm: 48.43,
    improved: true,
    estimated: true,
    rationale: "Primero la parada 2, que está más cerca del origen.",
    model: "claude-opus-5-5",
    ...overrides,
  };
}

describe("el banner de la propuesta de orden del asistente de IA", () => {
  it("enseña el título, el ahorro y la nota de estimación, y descarta al pedirlo", async () => {
    const onDiscard = vi.fn();
    render(<RouteStopProposal proposal={proposal()} onDiscard={onDiscard} />);

    expect(screen.getByText("Orden propuesto")).toBeInTheDocument();
    expect(screen.getByText(/48,43 km en lugar de 52,89 km \(8 % menos\)/)).toBeInTheDocument();
    expect(screen.getByText(/Distancias estimadas a partir de las coordenadas/)).toBeInTheDocument();
    // El porqué del modelo y el orden nuevo ya no se enseñan: la lista misma es el orden nuevo.
    expect(screen.queryByText(/Primero la parada 2/)).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Aplicar orden" })).not.toBeInTheDocument();

    await userEvent.setup().click(screen.getByRole("button", { name: "Descartar" }));
    expect(onDiscard).toHaveBeenCalledOnce();
  });

  it("si no acorta nada lo dice, y sin estimaciones no lleva la nota", () => {
    render(<RouteStopProposal
      proposal={proposal({ improved: false, proposedDistanceKm: 52.89, estimated: false })}
      onDiscard={vi.fn()} />);

    expect(screen.getByText(/El orden actual ya es el más corto/)).toBeInTheDocument();
    expect(screen.queryByText(/Distancias estimadas/)).not.toBeInTheDocument();
  });
});

describe("por qué no se pudieron optimizar las paradas", () => {
  function problem(status: number, code: string): ApiError {
    return new ApiError(status, { code, detail: "detail" } as never, "corr", "fallback");
  }

  it("un 503 dice que la IA está desactivada para la empresa o sin configurar", () => {
    expect(describeOptimizeError(problem(503, "feature-not-configured"))).toMatch(/IA desactivada para esta empresa/);
  });

  it("un 429 es el cupo diario de IA gastado, no demasiados intentos", () => {
    expect(describeOptimizeError(problem(429, "rate-limited"))).toMatch(/cupo diario de IA/);
  });

  it("lo demás usa el texto de siempre", () => {
    expect(describeOptimizeError(problem(502, "ai-unavailable"))).toMatch(/asistente de IA no respondió/);
  });
});
