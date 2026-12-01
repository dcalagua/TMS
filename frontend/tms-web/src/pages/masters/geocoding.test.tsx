import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { GeocodeCandidate, GeocodeMissingReport, GeocodePreview } from "../../shared/api/geocodingApi";

/**
 * Geocodificación del maestro de ubicaciones (V79).
 *
 * Lo que se protege: que elegir un candidato entregue sus coordenadas y su precisión al
 * formulario; que «no configurado», «no encontrado» y «no respondió» se digan distinto; que el
 * lote informe ubicadas / para revisar / sin resultado y ofrezca continuar con el cursor; y que la
 * tabla diga de dónde salen las coordenadas y con qué precisión.
 */

const api = vi.hoisted(() => ({
  geocodePreview: vi.fn(),
  geocodeMissing: vi.fn(),
  applyGeocode: vi.fn(),
}));

vi.mock("../../shared/api/geocodingApi", () => api);
// Sin empresa ni sesión en esta prueba: el botón de IA (ADR-035) no se ofrece.
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => { throw new Error("no CompanyProvider in this test"); },
}));

import { GeocodeCandidatesPanel } from "./GeocodeCandidatesPanel";
import { GeocodeMissingDrawer } from "./GeocodeMissingDrawer";
import { describeGeo } from "./geoProvenance";

afterEach(() => {
  vi.clearAllMocks();
});

const STREET: GeocodeCandidate = {
  latitude: -12.0897, longitude: -76.9714, label: "Av. Javier Prado Este 4200, Surco", precision: "ADDRESS",
  confidence: 0.8, provider: "NOMINATIM",
};
const DISTRICT: GeocodeCandidate = {
  latitude: -12.145, longitude: -76.991, label: "Santiago de Surco, Lima", precision: "LOCALITY",
  confidence: 0.47, provider: "NOMINATIM",
};

function preview(partial: Partial<GeocodePreview>): GeocodePreview {
  return { provider: "NOMINATIM", available: true, status: "FOUND", query: "Av. X", candidates: [], ...partial };
}

function renderPanel(onPick = vi.fn(), onCandidatesChange = vi.fn(), address = "Av. Javier Prado Este 4200") {
  render(
    <GeocodeCandidatesPanel
      companyId="c1"
      readAddress={() => ({ address, district: "Surco", country: "PE" })}
      chosen={null}
      onPick={onPick}
      onCandidatesChange={onCandidatesChange}
    />,
  );
  return { onPick, onCandidatesChange };
}

describe("«Ubicar en el mapa»", () => {
  it("ofrece los candidatos con su precisión y confianza, y elegir uno lo entrega al formulario", async () => {
    const user = userEvent.setup();
    api.geocodePreview.mockResolvedValue(preview({ candidates: [STREET, DISTRICT] }));
    const { onPick, onCandidatesChange } = renderPanel();

    await user.click(screen.getByRole("button", { name: "Ubicar en el mapa" }));

    const list = await screen.findByRole("list", { name: "Candidatos para la dirección" });
    expect(list).toBeInTheDocument();
    expect(screen.getByText("Dirección exacta")).toBeInTheDocument();
    expect(screen.getByText("Distrito o localidad")).toBeInTheDocument();
    expect(screen.getByText("Confianza 80 %")).toBeInTheDocument();
    expect(onCandidatesChange).toHaveBeenLastCalledWith([STREET, DISTRICT]);
    expect(api.geocodePreview).toHaveBeenCalledWith("c1", expect.objectContaining({ address: "Av. Javier Prado Este 4200" }));

    await user.click(screen.getByText("Santiago de Surco, Lima"));
    expect(onPick).toHaveBeenCalledWith(DISTRICT);
  });

  it("un único candidato a nivel de calle se aplica sin pedir confirmación", async () => {
    const user = userEvent.setup();
    api.geocodePreview.mockResolvedValue(preview({ candidates: [STREET] }));
    const { onPick } = renderPanel();

    await user.click(screen.getByRole("button", { name: "Ubicar en el mapa" }));

    await waitFor(() => expect(onPick).toHaveBeenCalledWith(STREET));
  });

  it("con la geocodificación apagada lo dice, en vez de decir que la dirección no existe", async () => {
    const user = userEvent.setup();
    api.geocodePreview.mockResolvedValue(preview({ provider: "NONE", available: false, status: "UNAVAILABLE" }));
    renderPanel();

    await user.click(screen.getByRole("button", { name: "Ubicar en el mapa" }));

    expect(await screen.findByText(/La geocodificación no está configurada/)).toBeInTheDocument();
  });

  it("una dirección sin resultados pide revisarla", async () => {
    const user = userEvent.setup();
    api.geocodePreview.mockResolvedValue(preview({ status: "NOT_FOUND", query: "Pasaje 9, Surco, Perú" }));
    renderPanel();

    await user.click(screen.getByRole("button", { name: "Ubicar en el mapa" }));

    expect(await screen.findByText(/No se encontró «Pasaje 9, Surco, Perú»/)).toBeInTheDocument();
  });

  it("sin dirección ni distrito no pregunta nada", async () => {
    const user = userEvent.setup();
    render(
      <GeocodeCandidatesPanel companyId="c1" readAddress={() => ({ address: " ", country: "PE" })} chosen={null}
        onPick={vi.fn()} onCandidatesChange={vi.fn()} />,
    );

    await user.click(screen.getByRole("button", { name: "Ubicar en el mapa" }));

    expect(await screen.findByText(/Escribe al menos la dirección/)).toBeInTheDocument();
    expect(api.geocodePreview).not.toHaveBeenCalled();
  });
});

describe("geocodificar las ubicaciones sin coordenadas", () => {
  const FIRST: GeocodeMissingReport = {
    provider: "NOMINATIM", available: true, examined: 3, geocoded: 1, ambiguous: 1, failed: 1,
    items: [
      { locationId: "l1", code: "BULK-1", name: "Tienda 1", outcome: "GEOCODED", reason: "MATCHED", candidate: STREET, candidateCount: 1 },
      { locationId: "l2", code: "BULK-2", name: "Tienda 2", outcome: "AMBIGUOUS", reason: "MULTIPLE_MATCHES", candidate: STREET, candidateCount: 2 },
      { locationId: "l3", code: "BULK-3", name: "Tienda 3", outcome: "FAILED", reason: "NOT_FOUND", candidate: null, candidateCount: 0 },
    ],
    nextAfterCode: "BULK-3", remaining: 4,
  };

  it("informa ubicadas, para revisar y sin resultado, y continúa desde el cursor", async () => {
    const user = userEvent.setup();
    api.geocodeMissing.mockResolvedValueOnce(FIRST).mockResolvedValueOnce({
      ...FIRST, examined: 0, geocoded: 0, ambiguous: 0, failed: 0, items: [], nextAfterCode: null, remaining: 0,
    });
    const onChanged = vi.fn();
    const onOpenLocation = vi.fn();
    render(<GeocodeMissingDrawer companyId="c1" onClose={vi.fn()} onChanged={onChanged} onOpenLocation={onOpenLocation} />);

    expect(await screen.findByText("BULK-1")).toBeInTheDocument();
    expect(screen.getByText("Varias ubicaciones posibles")).toBeInTheDocument();
    expect(screen.getByText("Dirección no encontrada")).toBeInTheDocument();
    expect(screen.getByText("Quedan 4 ubicaciones sin coordenadas.")).toBeInTheDocument();
    expect(onChanged).toHaveBeenCalledTimes(1);

    // Las que no se ubicaron se abren en su formulario para elegir en el mapa.
    await user.click(screen.getAllByRole("button", { name: "Abrir para ubicar" })[0]);
    expect(onOpenLocation).toHaveBeenCalledWith("l2");

    await user.click(screen.getByRole("button", { name: "Continuar con las siguientes" }));
    await waitFor(() => expect(api.geocodeMissing).toHaveBeenLastCalledWith("c1", { afterCode: "BULK-3" }));
    expect(await screen.findByText("No quedan ubicaciones sin coordenadas por revisar.")).toBeInTheDocument();
  });

  it("con la geocodificación apagada explica cómo activarla", async () => {
    api.geocodeMissing.mockResolvedValue({
      provider: "NONE", available: false, examined: 0, geocoded: 0, ambiguous: 0, failed: 0, items: [],
      nextAfterCode: null, remaining: 7,
    });
    render(<GeocodeMissingDrawer companyId="c1" onClose={vi.fn()} onChanged={vi.fn()} onOpenLocation={vi.fn()} />);

    expect(await screen.findByText(/TMS_GEOCODING_PROVIDER/)).toBeInTheDocument();
  });
});

describe("el origen de las coordenadas en la tabla", () => {
  const point = { latitude: -12.05, longitude: -77.04 };

  it("dice de dónde salen y con qué precisión, y avisa cuando la precisión es gruesa", () => {
    expect(describeGeo({ ...point, geoSource: "GEOCODED", geoPrecision: "STREET" }))
      .toMatchObject({ label: "Geocodificada · Calle", tone: "done" });
    expect(describeGeo({ ...point, geoSource: "GEOCODED", geoPrecision: "LOCALITY" }))
      .toMatchObject({ tone: "inProgress" });
    expect(describeGeo({ ...point, geoSource: "MANUAL", geoPrecision: null }).label).toBe("Manual");
    expect(describeGeo({ ...point, geoSource: null, geoPrecision: null }).label).toBe("Origen no registrado");
    expect(describeGeo({ latitude: null, longitude: null, geoSource: null, geoPrecision: null }))
      .toMatchObject({ label: "Sin coordenadas", tone: "overdue" });
  });
});
