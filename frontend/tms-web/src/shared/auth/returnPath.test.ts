import { describe, expect, it } from "vitest";
import { returnPath } from "./returnPath";

/** E3: tras un 401 y volver a entrar, la persona vuelve a la misma pantalla con sus filtros. */
describe("returnPath", () => {
  it("conserva la ruta, los filtros y el ancla", () => {
    expect(returnPath({ from: { pathname: "/orders", search: "?status=OPEN&page=2", hash: "#top" } }))
      .toBe("/orders?status=OPEN&page=2#top");
  });

  it("sin estado, o con algo que no es una ruta interna, va al inicio", () => {
    expect(returnPath(null)).toBe("/");
    expect(returnPath({})).toBe("/");
    expect(returnPath({ from: { pathname: "//evil.example" } })).toBe("/");
    expect(returnPath({ from: { pathname: "https://evil.example" } })).toBe("/");
    expect(returnPath({ from: { pathname: "/login" } })).toBe("/");
  });
});
