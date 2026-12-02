import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { OrderAttempts } from "../../shared/api/ordersApi";
import { OrderAttemptChips } from "./OrderAttemptChips";

const NONE: OrderAttempts = {
  rescheduleCount: 0, lastReschedule: null, redeliveryOf: null, rootOrderId: null,
  redeliveryAttempt: null, redeliveredBy: null,
};

describe("OrderAttemptChips", () => {
  it("no pinta nada sin intentos ni con un backend anterior", () => {
    const { container, rerender } = render(<OrderAttemptChips attempts={NONE} />);
    expect(container).toBeEmptyDOMElement();
    rerender(<OrderAttemptChips attempts={undefined} />);
    expect(container).toBeEmptyDOMElement();
  });

  it("cuenta las reprogramaciones", () => {
    render(<OrderAttemptChips attempts={{
      ...NONE, rescheduleCount: 2,
      lastReschedule: { fromServiceDate: "2026-12-02", toServiceDate: "2026-12-04", reasonCode: "NO_STOCK", createdAt: "2026-12-01T10:00:00Z" },
    }} />);
    expect(screen.getByText("Reprogramado (2)")).toBeInTheDocument();
  });

  it("enlaza la cadena de reediciones y abre el otro pedido", () => {
    const onOpenOrder = vi.fn();
    render(<OrderAttemptChips onOpenOrder={onOpenOrder} attempts={{
      ...NONE,
      redeliveryOf: { id: "o-1", orderNumber: "PV-100", status: "DELIVERY_FAILED" },
      redeliveredBy: { id: "o-3", orderNumber: "PV-100-R2", status: "READY_FOR_PLANNING" },
    }} />);
    fireEvent.click(screen.getByText("Reeditado → PV-100-R2"));
    expect(onOpenOrder).toHaveBeenCalledWith("o-3");
    fireEvent.click(screen.getByText("Reedición de PV-100"));
    expect(onOpenOrder).toHaveBeenCalledWith("o-1");
  });
});
