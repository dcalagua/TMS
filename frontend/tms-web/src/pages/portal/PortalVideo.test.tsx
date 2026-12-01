import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildProblemFormData } from "../../shared/api/portalApi";
import { MAX_OFFLINE_VIDEO_BYTES, MAX_VIDEO_BYTES, videoProblem } from "../../lib/videos";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import type { ShownOrder } from "./offline/overlay";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import type { ExecutionOutboxEntry } from "./offline/types";
import { PortalDeliveryDrawer } from "./PortalDeliveryDrawer";
import { PortalProblemDrawer } from "./PortalProblemDrawer";

/**
 * Video en la entrega y en la incidencia (V88, ADR-020 addendum), en un teléfono de 390 px: «Grabar
 * video» abre la cámara trasera, la subida con señal va por XHR para enseñar su avance, y la cola sin
 * señal no guarda un video de más de 15 MB.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "22222222-2222-4222-8222-222222222222";
const STOP = "33333333-3333-4333-8333-333333333333";
const MB = 1024 * 1024;

const ORDER: ShownOrder = {
  orderId: "44444444-4444-4444-8444-444444444444", orderNumber: "TO-00000042", customerName: "Bodega San Martín",
  assignedWeightKg: 1000, assignedVolumeM3: 10, assignedPallets: 10, delivery: null,
  pendingSync: false, syncFailed: false,
};

const TRIP_DETAIL = {
  trip: { tripId: TRIP, shipmentNumber: "SH-0042", status: "IN_TRANSIT" }, evidenceEnabled: true, stops: [], incidents: [],
};

/** Un `XMLHttpRequest` de mentira: guarda lo enviado, informa de avance y responde con el viaje. */
class FakeXhr {
  static sent: FakeXhr[] = [];
  static fail = false;
  method = "";
  url = "";
  headers: Record<string, string> = {};
  body: FormData | null = null;
  status = 0;
  response: string | null = null;
  responseText = "";
  responseType = "";
  upload: { onprogress: ((event: { lengthComputable: boolean; loaded: number; total: number }) => void) | null } =
    { onprogress: null };
  onload: (() => void) | null = null;
  onerror: (() => void) | null = null;
  ontimeout: (() => void) | null = null;
  onabort: (() => void) | null = null;
  open(method: string, url: string) { this.method = method; this.url = url; }
  setRequestHeader(name: string, value: string) { this.headers[name] = value; }
  getAllResponseHeaders() { return "content-type: application/json\r\n"; }
  abort() { this.onabort?.(); }
  send(body: FormData) {
    this.body = body;
    FakeXhr.sent.push(this);
    setTimeout(() => {
      if (FakeXhr.fail) { this.onerror?.(); return; }
      this.upload.onprogress?.({ lengthComputable: true, loaded: 40, total: 100 });
      this.status = 200;
      this.response = JSON.stringify(TRIP_DETAIL);
      this.responseText = this.response;
      this.onload?.();
    }, 0);
  }
}

/** Un video «grande» sin reservar sus megas: el tamaño es lo que mira la regla. */
function video(sizeBytes: number, type = "video/mp4"): File {
  const file = new File([new Uint8Array([0, 0, 0, 0x20, 0x66, 0x74, 0x79, 0x70])], "entrega.mp4", { type });
  Object.defineProperty(file, "size", { value: sizeBytes });
  return file;
}

let store: ReturnType<typeof createMemoryStore>;
let fetchMock: ReturnType<typeof vi.fn>;

function wrap(children: React.ReactNode) {
  return (
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } })}>
      <PortalOfflineProvider userId="u-1" store={store} send={() => Promise.reject(new TypeError("Failed to fetch"))}>
        {children}
      </PortalOfflineProvider>
    </QueryClientProvider>
  );
}

function renderDelivery(onSaved?: (outcome: string) => void) {
  return render(wrap(
    <PortalDeliveryDrawer
      companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP} stopLabel="Parada 1"
      order={ORDER} evidenceEnabled onClose={() => {}} onSaved={onSaved}
    />,
  ));
}

beforeEach(() => {
  emulatePhoneViewport(390);
  store = createMemoryStore();
  FakeXhr.sent = [];
  FakeXhr.fail = false;
  fetchMock = vi.fn(async () => new Response(JSON.stringify(TRIP_DETAIL), {
    status: 200, headers: { "content-type": "application/json" },
  }));
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("XMLHttpRequest", FakeXhr);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("video en la entrega del portal", () => {
  it("«Grabar video» abre la cámara trasera en modo video", async () => {
    renderDelivery();
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));

    const input = screen.getByTestId("video-input");
    expect(input).toHaveAttribute("type", "file");
    expect(input).toHaveAttribute("accept", "video/*");
    expect(input).toHaveAttribute("capture", "environment");
  });

  it("con señal sube el video en el mismo multipart, por XHR, y enseña el avance", async () => {
    const onSaved = vi.fn();
    renderDelivery(onSaved);
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));
    await userEvent.upload(screen.getByTestId("video-input"), video(2 * MB));
    expect(screen.getByText(/Video listo · 2 MB/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Guardar entrega" }));
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("sent"));
    expect(fetchMock).not.toHaveBeenCalledWith(expect.stringContaining("/delivery"), expect.anything());
    const [request] = FakeXhr.sent;
    expect(request.method).toBe("POST");
    expect(request.url).toContain(`/portal/trips/${TRIP}/stops/${STOP}/orders/${ORDER.orderId}/delivery`);
    expect(request.headers["Idempotency-Key"]).toMatch(/^[0-9a-f-]{36}$/);
    expect(request.body?.get("result")).toBe("DELIVERED");
    expect(request.body?.get("video")).toBeInstanceOf(File);
    expect(store.outbox.size).toBe(0);
  });

  it("un video de más de 30 MB se rechaza al elegirlo, antes de subir nada", async () => {
    renderDelivery();
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));
    await userEvent.upload(screen.getByTestId("video-input"), video(MAX_VIDEO_BYTES + 1));

    expect(screen.getByText("El video pesa más de 30 MB. Grábalo más corto.")).toBeInTheDocument();
    expect(screen.queryByText(/Video listo/)).not.toBeInTheDocument();
  });

  it("sin señal, un video de más de 15 MB no se guarda en el teléfono; uno pequeño va a la cola con la entrega", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    const onSaved = vi.fn();
    renderDelivery(onSaved);
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));

    await userEvent.upload(screen.getByTestId("video-input"), video(20 * MB));
    expect(screen.getByText(
      "Sin señal solo se guardan videos de hasta 15 MB. Grábalo más corto o espera a tener señal.")).toBeInTheDocument();
    expect(screen.queryByText(/Video listo/)).not.toBeInTheDocument();

    const small = video(3 * MB);
    await userEvent.upload(screen.getByTestId("video-input"), small);
    await userEvent.click(screen.getByRole("button", { name: "Guardar sin conexión" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("queued"));
    expect(FakeXhr.sent).toHaveLength(0);
    const [entry] = [...store.outbox.values()] as ExecutionOutboxEntry[];
    expect(entry.action).toMatchObject({ type: "DELIVERY", input: { result: "DELIVERED" } });
    expect(entry.action.type === "DELIVERY" && entry.action.input.video).toBe(small);
  });

  it("si con señal el envío se cae y el video pesa más de lo que guarda la cola, lo dice y no encola", async () => {
    FakeXhr.fail = true;
    const onSaved = vi.fn();
    renderDelivery(onSaved);
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));
    await userEvent.upload(screen.getByTestId("video-input"), video(MAX_OFFLINE_VIDEO_BYTES + MB));
    await userEvent.click(screen.getByRole("button", { name: "Guardar entrega" }));

    expect(await screen.findByText(/No se pudo enviar y el video pesa demasiado para guardarlo en el teléfono/))
      .toBeInTheDocument();
    expect(onSaved).not.toHaveBeenCalled();
    expect(store.outbox.size).toBe(0);
  });
});

describe("video en la incidencia del portal", () => {
  it("una incidencia con video sale en multipart a /incidents con el tipo, la nota y el video", async () => {
    const onSaved = vi.fn();
    render(wrap(
      <PortalProblemDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" mode="incident" stop={null}
        evidenceEnabled onClose={() => {}} onSaved={onSaved} />,
    ));

    await userEvent.click(screen.getByRole("radio", { name: "Avería del vehículo" }));
    await userEvent.type(screen.getByLabelText("Observación (opcional)"), "Llanta pinchada");
    await userEvent.upload(screen.getByTestId("video-input"), video(MB, "video/webm"));
    await userEvent.click(screen.getByRole("button", { name: "Reportar" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("sent"));
    const [request] = FakeXhr.sent;
    expect(request.url).toContain(`/portal/trips/${TRIP}/incidents`);
    expect(request.body?.get("exceptionType")).toBe("VEHICLE_BREAKDOWN");
    expect(request.body?.get("notes")).toBe("Llanta pinchada");
    expect((request.body?.get("video") as File).name).toBe("entrega.mp4");
  });

  it("sin almacén de evidencias no ofrece grabar video", () => {
    render(wrap(
      <PortalProblemDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" mode="incident" stop={null}
        onClose={() => {}} />,
    ));
    expect(screen.queryByTestId("video-input")).not.toBeInTheDocument();
  });
});

describe("las reglas del video", () => {
  it("tipo, tamaño y cola", () => {
    expect(videoProblem(video(MB), false)).toBeNull();
    expect(videoProblem(video(MB, ""), false)).toBeNull();
    expect(videoProblem(video(MB, "image/jpeg"), false)).toBe("type");
    expect(videoProblem(video(0), false)).toBe("type");
    expect(videoProblem(video(MAX_VIDEO_BYTES + 1), false)).toBe("size");
    expect(videoProblem(video(MAX_OFFLINE_VIDEO_BYTES + 1), true)).toBe("offlineSize");
    expect(videoProblem(video(MAX_OFFLINE_VIDEO_BYTES + 1), false)).toBeNull();
  });

  it("el multipart de una parada no atendida con video lleva los nombres del contrato", () => {
    const body = buildProblemFormData({
      exceptionType: "CUSTOMER_CLOSED", occurredAt: "2026-11-30T10:00:00Z", notes: "Cerrado", video: video(MB, "video/webm"),
    });
    expect(body.get("exceptionType")).toBe("CUSTOMER_CLOSED");
    expect(body.get("occurredAt")).toBe("2026-11-30T10:00:00Z");
    expect(body.get("notes")).toBe("Cerrado");
    expect(body.get("tripStopId")).toBeNull();
    expect(body.get("video")).toBeInstanceOf(File);
  });
});
