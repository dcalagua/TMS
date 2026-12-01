import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { TrackingProofOfDeliveryPage } from "./TrackingProofOfDeliveryPage";

/** `/t/:token/constancia` (ADR-041 §3): el enlace del mensaje «Entregado» va directo al PDF del mismo token. */

const TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcde";

afterEach(() => vi.restoreAllMocks());

describe("TrackingProofOfDeliveryPage", () => {
  it("navega al PDF público de ese token y deja un enlace a mano y otro al seguimiento", () => {
    const replace = vi.fn();
    vi.spyOn(window, "location", "get").mockReturnValue({ ...window.location, replace } as Location);
    render(
      <MemoryRouter initialEntries={[`/t/${TOKEN}/constancia`]}>
        <Routes><Route path="/t/:token/constancia" element={<TrackingProofOfDeliveryPage />} /></Routes>
      </MemoryRouter>,
    );

    expect(replace).toHaveBeenCalledWith(expect.stringMatching(new RegExp(`/public/tracking/${TOKEN}/proof-of-delivery$`)));
    expect(screen.getByRole("link", { name: "descárgala aquí" }).getAttribute("href"))
      .toMatch(/\/proof-of-delivery$/);
    expect(screen.getByRole("link", { name: "Ver el seguimiento del pedido" })).toHaveAttribute("href", `/t/${TOKEN}`);
  });
});
