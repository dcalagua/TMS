import { describe, expect, it } from "vitest";
import { advisoryExplanation } from "./advisories";

/** La torre explica sus avisos en castellano aunque el servidor redacte el `detail` en inglés. */
describe("advisoryExplanation", () => {
  it("la llegada fuera de ventana nombra el destino y no muestra el inglés del servidor", () => {
    const text = advisoryExplanation({
      type: "STOP_ETA_MISSES_WINDOW",
      detail: "The estimated arrival at Supermercados El Progreso falls outside its service window. Nobody is late yet - this is an estimate, and it is still early enough to do something about it.",
    });
    expect(text).toContain("Supermercados El Progreso");
    expect(text).toContain("queda fuera de su ventana horaria");
    expect(text).not.toMatch(/falls outside/);
  });

  it("sin destino reconocible usa la frase genérica", () => {
    expect(advisoryExplanation({ type: "STOP_ETA_MISSES_WINDOW", detail: "The estimated arrival at a stop falls outside its service window." }))
      .toContain("a una parada");
  });

  it("un tipo que esta versión no conoce muestra el detalle del servidor", () => {
    expect(advisoryExplanation({ type: "SOMETHING_NEW", detail: "Texto del servidor" })).toBe("Texto del servidor");
  });
});
