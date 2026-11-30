import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { AiGeocodePreview } from "../../shared/api/intelligenceApi";
import type { GeocodeMissingItem } from "../../shared/api/geocodingApi";

/**
 * IA-5 (ADR-035, adenda): con la IA encendida, «Ubicar en el mapa» pasa por el servidor, que
 * normaliza la dirección y la reintenta si salía ambigua; la pantalla enseña el antes y el después.
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: (c: string) => c === "AI_COPILOT_VIEW",
    hasPermission: () => true,
  }),
}));

import { GeocodeCandidatesPanel } from "./GeocodeCandidatesPanel";
import { aiRetryCandidates } from "./GeocodeMissingDrawer";

const ASSISTED: AiGeocodePreview = {
  locationId: null,
  normalization: {
    aiStatus: "GENERATED", aiModel: "claude-opus-5-5", aiCached: false,
    original: "Av. Javier Prado E. 4200 - Surco (frente al Jockey), Perú",
    street: "Avenida Javier Prado Este", number: "4200", district: "Santiago de Surco", city: "Lima",
    region: "Lima", country: "PE", reference: "Frente al Jockey Plaza",
    normalizedLine: "Avenida Javier Prado Este 4200, Santiago de Surco, Lima", confidence: 0.9,
  },
  preview: {
    provider: "NOMINATIM", available: true, status: "FOUND",
    query: "Avenida Javier Prado Este 4200, Santiago de Surco, Lima, Lima, Perú",
    candidates: [
      { latitude: -12.0866, longitude: -76.975, label: "Av. Javier Prado Este 4200", precision: "ADDRESS",
        confidence: 0.9, provider: "NOMINATIM" },
      { latitude: -12.09, longitude: -76.98, label: "Javier Prado Este", precision: "STREET",
        confidence: 0.5, provider: "NOMINATIM" },
    ],
  },
  usedNormalized: true, rawStatus: "FOUND", rawOutcome: "AMBIGUOUS", outcome: "GEOCODED", reason: "MATCHED",
};

function stubFetch() {
  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const path = new URL(String(input)).pathname;
    const body = path.endsWith("/intelligence/settings")
      ? { availability: "ENABLED", installationEnabled: true, companyEnabled: true, model: "m", dailyTokenBudget: 1,
        tokensUsedToday: 0 }
      : path.endsWith("/intelligence/addresses/geocode-preview") ? ASSISTED : {};
    return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

afterEach(() => vi.unstubAllGlobals());

describe("dirección normalizada por IA", () => {
  it("enseña el antes y el después y ofrece usar la normalizada, sin guardar nada", async () => {
    const fetchMock = stubFetch();
    const onUse = vi.fn();
    const onCandidates = vi.fn();
    const client = new QueryClient();
    render(
      <QueryClientProvider client={client}>
        <GeocodeCandidatesPanel
          companyId="company-1"
          readAddress={() => ({ address: "Av. Javier Prado E. 4200 - Surco (frente al Jockey)", country: "PE" })}
          chosen={null}
          onPick={vi.fn()}
          onCandidatesChange={onCandidates}
          onUseNormalized={onUse}
        />
      </QueryClientProvider>,
    );
    // Espera a saber que la IA está encendida antes de buscar.
    await waitFor(() => expect(client.getQueryData(["intelligence", "settings", "company-1"])).toBeTruthy());

    fireEvent.click(screen.getByRole("button", { name: "Ubicar en el mapa" }));

    expect(await screen.findByText("Dirección normalizada por IA")).toBeInTheDocument();
    expect(screen.getByText("Avenida Javier Prado Este 4200, Santiago de Surco, Lima")).toBeInTheDocument();
    expect(screen.getByText(/Frente al Jockey Plaza/)).toBeInTheDocument();
    expect(screen.getByText("Encontrada gracias a la normalización")).toBeInTheDocument();
    expect(onCandidates).toHaveBeenLastCalledWith(ASSISTED.preview.candidates);

    fireEvent.click(screen.getByRole("button", { name: "Usar dirección normalizada" }));
    expect(onUse).toHaveBeenCalledWith(ASSISTED.normalization);
    // Ninguna escritura: solo la lectura de ajustes y la vista previa.
    const paths = fetchMock.mock.calls.map(([url]) => new URL(String(url)).pathname);
    expect(paths.every((path) => path.endsWith("/settings") || path.endsWith("/geocode-preview"))).toBe(true);
  });

  it("en el lote solo se reintentan las ambiguas o sin resultado que tienen dirección", () => {
    const item = (id: string, outcome: GeocodeMissingItem["outcome"], reason: GeocodeMissingItem["reason"]) =>
      ({ locationId: id, code: id, name: id, outcome, reason, candidate: null, candidateCount: 0 });
    const items: GeocodeMissingItem[] = [
      item("a", "GEOCODED", "MATCHED"), item("b", "AMBIGUOUS", "MULTIPLE_MATCHES"),
      item("c", "FAILED", "NOT_FOUND"), item("d", "FAILED", "NO_ADDRESS"), item("e", "FAILED", "PROVIDER_UNAVAILABLE"),
    ];
    expect(aiRetryCandidates(items, {}).map((i) => i.locationId)).toEqual(["b", "c"]);
    expect(aiRetryCandidates(items, { b: {} }).map((i) => i.locationId)).toEqual(["c"]);
  });
});
