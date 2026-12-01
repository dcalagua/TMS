import { devices, type Locator, type Page } from "@playwright/test";
import { api, expect, test } from "./support/fixtures";
import { tripByPlate, tripStops } from "./support/data";

/**
 * Scene 5: the driver's phone. conductor.rimac@ (Transportes Rímac) works T5 (VN1-101, Cercado / La Victoria /
 * Rímac, just left): «Llegué», the delivery with a photo and the customer's signature; then, without signal,
 * a report that waits in the phone's outbox and goes out by itself when the signal comes back.
 */
const { defaultBrowserType: _ignored, ...pixel } = devices["Pixel 7"];
test.use({ role: "driver", ...pixel });
test.describe.configure({ mode: "serial" });

const PHOTO = "../../docs/demo/valle-norte-samples/cargo-firmado-T001-00004587.png";

async function openTrip(page: Page, shipmentNumber: string): Promise<void> {
  await page.goto("/portal");
  await expect(page.getByRole("heading", { name: "Mis viajes" })).toBeVisible();
  await page.getByRole("button", { name: `Abrir viaje ${shipmentNumber}` })
    .or(page.getByRole("link", { name: `Abrir viaje ${shipmentNumber}` })).click();
  await expect(page).toHaveURL(/\/portal\/trips\//);
}

/** The block of one stop on the trip page («Paradas» list, one item per stop named after its customer). */
function stopBlock(page: Page, name: string): Locator {
  return page.getByRole("list", { name: "Paradas" }).getByRole("listitem", { name, exact: true });
}

async function sign(page: Page, pad: Locator): Promise<void> {
  await pad.scrollIntoViewIfNeeded();
  const box = await pad.boundingBox();
  if (!box) throw new Error("the signature pad is not on screen");
  await page.mouse.move(box.x + 20, box.y + box.height / 2);
  await page.mouse.down();
  for (let i = 1; i <= 8; i++) await page.mouse.move(box.x + 20 + i * 25, box.y + box.height / 2 + (i % 2 ? -30 : 30));
  await page.mouse.up();
}

test("the driver arrives and registers the delivery with a photo and the customer's signature", async ({ page }) => {
  const trip = await tripByPlate("VN1-101");
  // The first stop nobody has worked yet (the first one on a fresh seed).
  const first = (await tripStops(trip.id)).find((stop) => stop.executionStatus === "PENDING");
  test.skip(!first, "every stop of T5 was already worked: reset the stack (full-stack-up.sh)");
  if (!first) return;

  await openTrip(page, trip.shipmentNumber);
  const stop = stopBlock(page, first.destinationName);
  await stop.getByRole("button", { name: "Llegué" }).click();
  await expect(stop.getByRole("button", { name: "Registrar entrega" }).first()).toBeVisible();

  await stop.getByRole("button", { name: "Registrar entrega" }).first().click();
  const drawer = page.getByRole("dialog").filter({ hasText: "¿Qué pasó con el pedido?" });
  await drawer.getByRole("button", { name: /Entregado completo/ }).click();
  await drawer.getByLabel(/Quién recibió/).fill("Recepción E2E");
  await drawer.locator('input[type="file"][accept^="image"]').first().setInputFiles(PHOTO);
  await drawer.getByRole("button", { name: "Añadir firma del cliente (opcional)" }).click();
  await sign(page, drawer.getByRole("img", { name: "Recuadro de firma" }));
  await expect(drawer.getByRole("button", { name: "Borrar firma" })).toBeEnabled();
  await drawer.getByRole("button", { name: "Guardar entrega" }).click();
  await expect(drawer).toBeHidden({ timeout: 30_000 });
  await expect(page.getByText("Entrega registrada").first()).toBeVisible();

  // Stored in the TMS with its evidence: the office sees the delivery with the photo and the signature.
  await expect.poll(async () => {
    const detail = await api<{ deliveries: Array<{ tripStopId: string; result: string; receiverName: string | null;
      evidence: Array<{ evidenceType: string }> }> }>("planner", "GET", `/planning/trips/${trip.id}`);
    const delivery = detail.deliveries.find((candidate) => candidate.tripStopId === first.id);
    return delivery && [delivery.result, delivery.receiverName, delivery.evidence.map((e) => e.evidenceType).sort().join("+")];
  }).toEqual(["DELIVERED", "Recepción E2E", "PHOTO+SIGNATURE"]);
});

test("without signal the reports wait in the phone and are sent when the signal comes back", async ({ page, context }) => {
  // T1 (VN1-102, Lima Sur): two stops served by the seed, the rest pending. Its own trip, so this test does
  // not depend on the previous one.
  const trip = await tripByPlate("VN1-102");
  const next = (await tripStops(trip.id)).find((stop) => stop.executionStatus === "PENDING");
  test.skip(!next, "T1 has no pending stop left: reset the stack (full-stack-up.sh)");
  if (!next) return;
  const stopState = async () => (await tripStops(trip.id)).find((s) => s.id === next.id)?.executionStatus;

  await openTrip(page, trip.shipmentNumber);
  const stop = stopBlock(page, next.destinationName);
  await expect(stop.getByRole("button", { name: "Llegué" })).toBeVisible();

  await context.setOffline(true);
  await expect(page.getByRole("button", { name: /^Sincronización: Sin conexión/ })).toBeVisible();

  // «Llegué» and the delivery (with its photo) are kept in the phone.
  await stop.getByRole("button", { name: "Llegué" }).click();
  await stop.getByRole("button", { name: "Registrar entrega" }).first().click();
  const drawer = page.getByRole("dialog").filter({ hasText: "¿Qué pasó con el pedido?" });
  await expect(drawer.getByText(/Sin conexión. La entrega se guardará en el teléfono/)).toBeVisible();
  await drawer.getByRole("button", { name: /Entregado completo/ }).click();
  await drawer.locator('input[type="file"][accept^="image"]').first().setInputFiles(PHOTO);
  await drawer.getByRole("button", { name: "Guardar sin conexión" }).click();
  await expect(drawer).toBeHidden();
  await expect(page.getByRole("button", { name: /^Sincronización: Sin conexión · [1-9]/ })).toBeVisible();
  expect(await stopState(), "nothing reached the server while offline").toBe("PENDING");

  // Back online: the outbox replays both, in order, with their Idempotency-Key.
  await context.setOffline(false);
  await expect.poll(stopState, { timeout: 45_000 }).not.toBe("PENDING");
  await expect.poll(async () => {
    const detail = await api<{ deliveries: Array<{ tripStopId: string; result: string; evidence: unknown[] }> }>(
      "planner", "GET", `/planning/trips/${trip.id}`);
    const delivery = detail.deliveries.find((candidate) => candidate.tripStopId === next.id);
    return delivery ? `${delivery.result}/${delivery.evidence.length}` : "none";
  }, { timeout: 45_000 }).toBe("DELIVERED/1");
  await expect(page.getByRole("button", { name: "Sincronización: En línea" })).toBeVisible({ timeout: 30_000 });
});
