import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RouteChangeBanner } from "./RouteChangeBanner";

/** ADR-037: el aviso al conductor cuando la oficina cambia el orden en ruta, hasta que lo da por visto. */
describe("el aviso «La oficina reordenó tus paradas»", () => {
  const store = new Map<string, string>();
  beforeEach(() => {
    store.clear();
    vi.stubGlobal("localStorage", {
      getItem: (key: string) => store.get(key) ?? null,
      setItem: (key: string, value: string) => { store.set(key, value); },
      removeItem: (key: string) => { store.delete(key); },
      clear: () => store.clear(),
    });
  });
  afterEach(() => vi.unstubAllGlobals());

  const change = { changedAt: "2026-11-30T15:10:00Z", source: "OPTIMIZED" as const, baselineKm: 21.4, resultKm: 15.6 };

  it("sale cuando hay un cambio y se va con «Entendido», también al volver a pintar", async () => {
    const { rerender } = render(<RouteChangeBanner tripId="trip-1" change={change} onOpenChat={vi.fn()} />);
    expect(screen.getByText("La oficina reordenó tus paradas")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Entendido" }));
    expect(screen.queryByText("La oficina reordenó tus paradas")).not.toBeInTheDocument();

    rerender(<RouteChangeBanner tripId="trip-1" change={change} onOpenChat={vi.fn()} />);
    expect(screen.queryByText("La oficina reordenó tus paradas")).not.toBeInTheDocument();
  });

  it("un cambio nuevo vuelve a avisar, y «Ver mensaje» abre el chat", async () => {
    store.set("tms.portal.routeChangeSeen.trip-1", change.changedAt);
    const onOpenChat = vi.fn();
    render(<RouteChangeBanner tripId="trip-1" change={{ ...change, changedAt: "2026-11-30T16:00:00Z" }} onOpenChat={onOpenChat} />);

    await userEvent.click(screen.getByRole("button", { name: "Ver mensaje" }));
    expect(onOpenChat).toHaveBeenCalled();
  });

  it("sin cambio no pinta nada", () => {
    const { container } = render(<RouteChangeBanner tripId="trip-1" change={null} onOpenChat={vi.fn()} />);
    expect(container).toBeEmptyDOMElement();
  });
});
