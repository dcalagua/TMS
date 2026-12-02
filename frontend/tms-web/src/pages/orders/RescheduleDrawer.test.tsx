import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * «Reprogramar»: un pedido va al endpoint propio, varios al de bloque (un 207 enseña el resultado
 * fila por fila); sacar un pedido de un viaje confirmado se pregunta antes; un 409 trae su frase.
 */

const ui = vi.hoisted(() => ({
  confirmDialog: vi.fn(async (_options: unknown) => true),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  ...ui,
}));

import { RescheduleDrawer } from "./RescheduleDrawer";
import { tomorrowIso } from "./orderAttempts";

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function posted(path: string): Record<string, unknown> | null {
  const call = fetchMock.mock.calls.find(([url, init]) =>
    String(url).includes(path) && (init as RequestInit | undefined)?.method === "POST");
  return call ? JSON.parse(String((call[1] as RequestInit).body)) : null;
}

async function chooseReason(user: ReturnType<typeof userEvent.setup>, label: string) {
  await user.click(screen.getByRole("combobox", { name: /Motivo/ }));
  await user.click(await screen.findByRole("option", { name: label }));
}

beforeEach(() => {
  ui.confirmDialog.mockClear();
  ui.confirmDialog.mockResolvedValue(true);
  ui.notifySuccess.mockClear();
  fetchMock = vi.fn();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("RescheduleDrawer", () => {
  it("reprograma un pedido con la fecha de mañana y el motivo elegido", async () => {
    fetchMock.mockResolvedValue(json({ id: "o-1", orderNumber: "PV-100", serviceDate: tomorrowIso() }));
    const onRescheduled = vi.fn();
    const onClose = vi.fn();
    const user = userEvent.setup();
    render(<RescheduleDrawer companyId="c-1" onClose={onClose} onRescheduled={onRescheduled}
      orders={[{ id: "o-1", orderNumber: "PV-100", serviceDate: "2020-01-01", status: "READY_FOR_PLANNING" }]} />);

    await chooseReason(user, "Sin stock");
    await user.click(screen.getByRole("button", { name: "Reprogramar" }));

    await waitFor(() => expect(onRescheduled).toHaveBeenCalled());
    expect(posted("/orders/o-1/reschedule")).toEqual({ serviceDate: tomorrowIso(), reasonCode: "NO_STOCK" });
    expect(ui.confirmDialog).not.toHaveBeenCalled();
    expect(onClose).toHaveBeenCalled();
  });

  it("con «Otro» exige la nota antes de enviar", async () => {
    const user = userEvent.setup();
    render(<RescheduleDrawer companyId="c-1" onClose={vi.fn()} onRescheduled={vi.fn()}
      orders={[{ id: "o-1", orderNumber: "PV-100" }]} />);

    await chooseReason(user, "Otro");
    await user.click(screen.getByRole("button", { name: "Reprogramar" }));

    expect(await screen.findByText("Con el motivo «Otro», explica el motivo en la nota")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("avisa antes de sacar el pedido de un viaje confirmado, y no envía si se cancela", async () => {
    ui.confirmDialog.mockResolvedValue(false);
    const user = userEvent.setup();
    render(<RescheduleDrawer companyId="c-1" onClose={vi.fn()} onRescheduled={vi.fn()}
      orders={[{ id: "o-1", orderNumber: "PV-100", committedShipment: "SH-00000012" }]} />);

    await chooseReason(user, "Cliente ausente");
    await user.click(screen.getByRole("button", { name: "Reprogramar" }));

    await waitFor(() => expect(ui.confirmDialog).toHaveBeenCalled());
    expect(ui.confirmDialog.mock.calls[0][0]).toMatchObject({
      text: "El pedido saldrá del viaje SH-00000012 ya confirmado y se avisará al almacén.",
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("muestra la frase de un rechazo 409", async () => {
    fetchMock.mockResolvedValue(new Response(JSON.stringify({
      type: "about:blank", title: "Conflict", status: 409, code: "conflict",
      detail: "El pedido ya salió a ruta en el viaje SH-00000012.",
    }), { status: 409, headers: { "content-type": "application/problem+json" } }));
    const user = userEvent.setup();
    render(<RescheduleDrawer companyId="c-1" onClose={vi.fn()} onRescheduled={vi.fn()}
      orders={[{ id: "o-1", orderNumber: "PV-100" }]} />);

    await chooseReason(user, "Sin capacidad");
    await user.click(screen.getByRole("button", { name: "Reprogramar" }));

    expect(await screen.findByText("El pedido ya salió a ruta en el viaje SH-00000012.")).toBeInTheDocument();
  });

  it("en bloque usa el endpoint de bloque y, con un 207, enseña qué no se pudo", async () => {
    fetchMock.mockResolvedValue(json({
      submitted: 2, rescheduled: 1, refused: 1,
      results: [
        { index: 0, orderId: "o-1", orderNumber: "PV-100", rescheduled: true, fromServiceDate: "2026-12-02",
          serviceDate: tomorrowIso(), releasedFromShipment: "SH-00000012", message: null },
        { index: 1, orderId: "o-2", orderNumber: "PV-101", rescheduled: false, fromServiceDate: null,
          serviceDate: null, releasedFromShipment: null, message: "El pedido ya salió a ruta." },
      ],
    }, 207));
    const onRescheduled = vi.fn();
    const user = userEvent.setup();
    render(<RescheduleDrawer companyId="c-1" onClose={vi.fn()} onRescheduled={onRescheduled}
      orders={[{ id: "o-1", orderNumber: "PV-100", status: "PLANNED" }, { id: "o-2", orderNumber: "PV-101" }]} />);

    expect(screen.getByText("Reprogramar 2 pedidos")).toBeInTheDocument();
    await chooseReason(user, "Pedido del cliente");
    await user.click(screen.getByRole("button", { name: "Reprogramar" }));

    expect(await screen.findByText("Resultado de la reprogramación")).toBeInTheDocument();
    expect(ui.confirmDialog).toHaveBeenCalledTimes(1);
    expect(posted("/orders/reschedule")).toEqual({
      orderIds: ["o-1", "o-2"], serviceDate: tomorrowIso(), reasonCode: "CUSTOMER_REQUEST",
    });
    expect(screen.getByText("El pedido ya salió a ruta.")).toBeInTheDocument();
    expect(screen.getByText(/salió del viaje SH-00000012/)).toBeInTheDocument();
    expect(onRescheduled).toHaveBeenCalled();
  });
});
