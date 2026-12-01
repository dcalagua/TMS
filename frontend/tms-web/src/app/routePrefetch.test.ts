import { describe, expect, it } from "vitest";
import { ALL_NAV_LEAVES } from "../shared/ui/navConfig";
import { PREFETCHABLE_ROUTES, prefetchRoute } from "./routePrefetch";

/** E3: cada entrada del menú (salvo el inicio, que no es perezoso) se puede pedir al pasar el ratón. */
describe("routePrefetch", () => {
  it("cubre todas las pantallas del menú", () => {
    const missing = ALL_NAV_LEAVES.map((leaf) => leaf.to).filter((to) => to !== "/" && !PREFETCHABLE_ROUTES.includes(to));
    expect(missing).toEqual([]);
  });

  it("una ruta desconocida no hace nada y no lanza", () => {
    expect(() => prefetchRoute("/no-existe")).not.toThrow();
  });
});
