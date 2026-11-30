import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { TripRouteCard } from "./TripRouteCard";
import type { TripRouteMetrics } from "../../shared/api/planningApi";

/**
 * La tarjeta de recorrido (migración V38).
 *
 * Lo que se protege no es el maquetado: es que la pantalla no presente una estimación como una
 * medición, y que un total corto por falta de coordenadas lo diga. Las dos son la clase de
 * regresión que un typechecker no ve y que en producción se convierte en una hora prometida a un
 * cliente sobre una línea recta.
 */

const BASE: TripRouteMetrics = {
  totalDistanceKm: 42.5,
  totalDuration: "PT1H35M",
  provider: "LOCAL_GEODESIC_V1",
  estimated: true,
  unmeasurableLegs: 0,
  complete: true,
  legs: [
    { fromStopSequence: null, fromLabel: "Almacén Lima", toStopSequence: 1, toLabel: "Tienda Centro", distanceKm: 20.0, travelMinutes: 45, estimated: true },
    { fromStopSequence: 1, fromLabel: "Tienda Centro", toStopSequence: 2, toLabel: "Tienda Sur", distanceKm: 22.5, travelMinutes: 50, estimated: true },
  ],
};

describe("la tarjeta de recorrido", () => {
  it("dice que la distancia es una estimación en línea recta cuando no hay proveedor de rutas", () => {
    render(<TripRouteCard routing={BASE} />);

    expect(screen.getByText("Estimación en línea recta")).toBeInTheDocument();
    expect(screen.queryByText("Distancia por carretera")).not.toBeInTheDocument();
  });

  it("dice «Distancia por carretera» cuando un proveedor de rutas midió todos los tramos", () => {
    render(<TripRouteCard routing={{
      ...BASE,
      estimated: false,
      provider: "OSRM_DRIVING",
      legs: BASE.legs.map((leg) => ({ ...leg, estimated: false })),
    }} />);

    expect(screen.getByText("Distancia por carretera")).toBeInTheDocument();
    expect(screen.queryByText("Estimación en línea recta")).not.toBeInTheDocument();
    expect(screen.queryByText(/línea recta/)).not.toBeInTheDocument();
  });

  it("con carretera y estimación mezcladas, el total es estimado y el tramo estimado lo dice", () => {
    render(<TripRouteCard routing={{
      ...BASE,
      estimated: true,
      provider: "OSRM_DRIVING",
      legs: [{ ...BASE.legs[0], estimated: false }, BASE.legs[1]],
    }} />);

    expect(screen.getByText("Estimación en línea recta")).toBeInTheDocument();
    expect(screen.getAllByText(/· línea recta/)).toHaveLength(1);
  });

  it("muestra la distancia total y el tiempo en horas y minutos", () => {
    render(<TripRouteCard routing={BASE} />);

    expect(screen.getByText(/42[.,]5/)).toBeInTheDocument();
    // 95 minutos son 1 h 35 min: nadie lee un viaje en minutos sueltos.
    expect(screen.getByText("1 h 35 min")).toBeInTheDocument();
  });

  it("el tiempo total es la suma de sus tramos, tal como llega del servidor", () => {
    render(<TripRouteCard routing={{
      ...BASE,
      totalDistanceKm: 19.33,
      totalDuration: "PT47M",
      legs: [
        { fromStopSequence: null, fromLabel: "CD Guayaquil", toStopSequence: 1, toLabel: "Costa Azul", distanceKm: 14.97, travelMinutes: 36, estimated: true },
        { fromStopSequence: 1, fromLabel: "Costa Azul", toStopSequence: 2, toLabel: "Ferretería", distanceKm: 4.36, travelMinutes: 11, estimated: true },
      ],
    }} />);

    expect(screen.getByText("47 min")).toBeInTheDocument();
  });

  it("avisa cuando un tramo no se pudo medir, en vez de mostrar un total corto en silencio", () => {
    render(<TripRouteCard routing={{ ...BASE, complete: false, unmeasurableLegs: 2 }} />);

    expect(screen.getByText(/2 tramo\(s\) sin medir/)).toBeInTheDocument();
  });

  it("no avisa nada cuando el recorrido está completo", () => {
    render(<TripRouteCard routing={BASE} />);

    expect(screen.queryByText(/sin medir/)).not.toBeInTheDocument();
  });

  it("lista cada tramo con su origen y destino", () => {
    render(<TripRouteCard routing={BASE} />);

    expect(screen.getByText("Almacén Lima → Tienda Centro")).toBeInTheDocument();
    expect(screen.getByText("Tienda Centro → Tienda Sur")).toBeInTheDocument();
  });

  it("dice que el tiempo es solo de conducción", () => {
    render(<TripRouteCard routing={BASE} />);

    expect(screen.getByText(/Solo conducción/)).toBeInTheDocument();
  });

  it("un viaje sin tramos medibles lo dice en lugar de mostrar ceros", () => {
    render(<TripRouteCard routing={{ ...BASE, legs: [], totalDistanceKm: 0, totalDuration: "PT0S" }} />);

    expect(screen.getByText(/no tiene paradas con coordenadas/)).toBeInTheDocument();
  });
});
