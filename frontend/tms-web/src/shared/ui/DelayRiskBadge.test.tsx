import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import type { DelayRiskFactor } from "../api/delayRiskApi";
import { DelayRiskBadge } from "./DelayRiskBadge";
import { factorText, riskPercent, riskSummary } from "./delayRisk";

/**
 * La insignia del riesgo de retraso predictivo (ADR-036) y cómo se dicen sus motivos: la cifra en el
 * color de su banda, los motivos con sus números, de dónde sale, y nada cuando no hay predicción.
 */

const CARRIER_ZONE: DelayRiskFactor = {
  code: "CARRIER_ZONE", value: "c|Z:n", label: "Zona Norte", secondaryLabel: "Transportes X", lateRate: 0.4,
  sampleSize: 25, weight: 0.8, minutes: null, ratio: null,
};
const SLOW_LEG: DelayRiskFactor = {
  code: "LEG_SLOWNESS", value: "SLOWER", label: "Bodega", secondaryLabel: null, lateRate: 0.3, sampleSize: 40,
  weight: 0.3, minutes: null, ratio: 1.25,
};

describe("DelayRiskBadge", () => {
  it("muestra el porcentaje con su banda y explica los motivos en el tooltip", async () => {
    const user = userEvent.setup();
    render(<DelayRiskBadge probability={0.724} band="HIGH" provenance="HISTORY" sampleSize={180}
      factors={[CARRIER_ZONE, SLOW_LEG]} expectedDelayMinutes={18} />);

    const badge = screen.getByLabelText("Riesgo de retraso 72 % · Riesgo alto");
    expect(badge).toHaveTextContent("72 %");
    expect(badge).toHaveAttribute("data-band", "HIGH");
    expect(badge.className).toMatch(/colorError/);

    await user.hover(badge);
    expect(await screen.findByText(/Transportes X llega tarde a Zona Norte el 40 % de las veces/)).toBeInTheDocument();
    expect(screen.getByText(/tramo 25 % más lento que lo planificado/)).toBeInTheDocument();
    expect(screen.getByText("Retraso esperado: 18 min")).toBeInTheDocument();
    expect(screen.getByText("Aprendido de 180 paradas del historial de la empresa.")).toBeInTheDocument();
    expect(screen.getByText(/no cambia el viaje ni avisa al cliente/)).toBeInTheDocument();
  });

  it("un riesgo bajo va en verde y contorneado; uno medio en ámbar", () => {
    const { rerender } = render(<DelayRiskBadge probability={0.12} band="LOW" />);
    expect(screen.getByLabelText(/Riesgo bajo/).className).toMatch(/colorSuccess/);
    expect(screen.getByLabelText(/Riesgo bajo/).className).toMatch(/outlined/i);
    rerender(<DelayRiskBadge probability={0.45} band="MEDIUM" />);
    expect(screen.getByLabelText(/Riesgo medio/).className).toMatch(/colorWarning/);
  });

  it("con la regla lo dice", async () => {
    const user = userEvent.setup();
    render(<DelayRiskBadge probability={0.85} band="HIGH" provenance="RULE" sampleSize={0} />);
    await user.hover(screen.getByLabelText(/Riesgo alto/));
    expect(await screen.findByText("Poco historial: lo estima la regla sobre la ETA del plan.")).toBeInTheDocument();
  });

  it("sin probabilidad no pinta nada", () => {
    const { container } = render(<DelayRiskBadge probability={null} band={null} />);
    expect(container).toBeEmptyDOMElement();
  });
});

describe("delayRisk texts", () => {
  it("dice cada motivo con su cifra", () => {
    expect(riskPercent(0.724)).toBe("72");
    expect(factorText(CARRIER_ZONE)).toBe("Transportes X llega tarde a Zona Norte el 40 % de las veces");
    expect(factorText(SLOW_LEG)).toBe("tramo 25 % más lento que lo planificado");
    expect(factorText({ ...SLOW_LEG, code: "PLAN_SLACK", minutes: -12 }))
      .toBe("la ETA ya cae 12 min después del cierre de la ventana");
    expect(factorText({ ...SLOW_LEG, code: "RUNNING_DELAY", minutes: 35 })).toBe("viaje 35 min atrasado respecto al plan");
    expect(factorText({ ...SLOW_LEG, code: "WEEKDAY", value: "FRIDAY", lateRate: 0.5 }))
      .toBe("los viernes se llega tarde el 50 % de las veces");
    expect(factorText({ ...CARRIER_ZONE, label: null, secondaryLabel: null }))
      .toBe("el transportista llega tarde a esta zona el 40 % de las veces");
  });

  it("resume el riesgo con sus factores en una línea", () => {
    expect(riskSummary(0.72, [CARRIER_ZONE, SLOW_LEG])).toBe(
      "Riesgo de retraso 72 % · factores: Transportes X llega tarde a Zona Norte el 40 % de las veces; "
        + "tramo 25 % más lento que lo planificado");
    expect(riskSummary(0.1, [])).toBe("Riesgo de retraso 10 %");
  });
});
