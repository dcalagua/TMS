import { devices } from "@playwright/test";
import { api, expect, orderByCustomerCode, test, todaysOrders } from "./support/fixtures";
import { E2E, VALLE_NORTE } from "./support/env";

/**
 * Scene 6: the end customer, with no account. The tracking link sent by WhatsApp (`/t/<token>`) with the
 * delivery survey, and the tracking widget (`/w/<key>`) as it runs inside the shipper's own web site.
 */
const { defaultBrowserType: _ignored, ...phone } = devices["Pixel 7"];

interface PublicView { status: string; survey: { available: boolean; submitted: boolean } | null }

/** Orders the seed delivered today (T1, T2, T3, T4 served stops). */
const DELIVERED_TODAY = ["SUR-01", "SUR-02", "EST-01", "NOR-10", "NOR-03", "NOR-02", "CAL-01"];

interface LinkRow { id: string; state: string; issuedFor: string; createdAt: string; version: number }

/** Today's delivered orders first (the demo's), then the history's of the last five days (~100, most
 * without a survey answer): enough for many runs on one database. */
async function deliveredCandidates(): Promise<Array<{ id: string; orderNumber: string }>> {
  const today = await Promise.all(DELIVERED_TODAY.map((code) => orderByCustomerCode(code)));
  const since = new Date(Date.now() - 5 * 86_400_000).toISOString().slice(0, 10);
  const recent = await api<{ content: Array<{ id: string; orderNumber: string }> }>("tower", "GET",
    `/orders?status=DELIVERED&serviceDateFrom=${since}&size=100`);
  return [...today, ...recent.content];
}

/** A fresh tracking link (the office issues it; the token is only shown at issue) for a delivered order
 * whose survey is still open, so the test can run more than once on the same database. An order holds at
 * most five active links: the oldest one this suite may have left is revoked first, and a link issued only
 * to look at an order that does not qualify is revoked at once. */
async function linkForUnansweredDelivery(): Promise<{ token: string; orderNumber: string }> {
  for (const order of await deliveredCandidates()) {
    const base = `/orders/${order.id}/tracking-links`;
    // Only the office's own links count towards the five (the customer notices' links do not).
    const active = (await api<LinkRow[]>("tower", "GET", base))
      .filter((link) => link.state === "ACTIVE" && link.issuedFor === "OFFICE")
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt));
    if (active.length >= 5) {
      await api("tower", "POST", `${base}/${active[0].id}/revoke`, { reason: "E2E: room for a new link", version: active[0].version });
    }
    const issued = await api<{ token: string; link: LinkRow }>("tower", "POST", base, {});
    const view = await (await fetch(`${E2E.apiUrl}/public/tracking/${issued.token}`)).json() as PublicView;
    if (view.status === "DELIVERED" && view.survey?.available && !view.survey.submitted) {
      return { token: issued.token, orderNumber: order.orderNumber };
    }
    await api("tower", "POST", `${base}/${issued.link.id}/revoke`, { reason: "E2E: survey already answered", version: issued.link.version });
  }
  throw new Error("no delivered order with an open survey left: reset the stack (full-stack-up.sh)");
}

test.describe("customer, on a phone, without an account", () => {
  test.use({ ...phone });

  test("the tracking link shows the delivered order and takes the 5-star survey", async ({ page }) => {
    const { token, orderNumber } = await linkForUnansweredDelivery();
    await page.goto(`/t/${token}`);

    await expect(page.getByRole("heading", { level: 1, name: "Entregado" })).toBeVisible();
    await expect(page.getByText(orderNumber)).toBeVisible();
    await expect(page.getByRole("list", { name: "Recorrido del pedido" }).getByRole("listitem")).toHaveCount(5);
    await expect(page.getByText("Grupo Valle Norte").first()).toBeVisible();
    await expect(page.getByText(/Recibido a las/)).toBeVisible();
    // Minimal projection: the plate is masked (ADR-029), never in full.
    await expect(page.getByText(/VN1-102/)).toHaveCount(0);

    await expect(page.getByText("¿Cómo fue tu entrega?")).toBeVisible();
    // MUI Rating: the radios are visually hidden; a person taps the star, which is the radio's <label>.
    const five = page.getByRole("radio", { name: "5 de 5 estrellas" });
    await page.locator(`label[for="${await five.getAttribute("id")}"]`).click();
    await expect(five).toBeChecked();
    await page.getByLabel("Comentario (opcional)").fill("Llegó a tiempo y completo (prueba E2E)");
    await page.getByRole("button", { name: "Enviar" }).click();
    await expect(page.getByText("¡Gracias por tu opinión!")).toBeVisible();

    // The answer is stored: the same link no longer asks.
    const view = await (await fetch(`${E2E.apiUrl}/public/tracking/${token}`)).json() as PublicView;
    expect(view.survey?.submitted).toBe(true);
  });

  test("an unknown tracking link explains itself without saying why", async ({ page }) => {
    await page.goto("/t/this-token-does-not-exist-0000000000000000000");
    await expect(page.getByText(/Este enlace de seguimiento no existe o ya no está disponible/)).toBeVisible();
  });
});

test.describe("tracking widget inside the shipper's web site", () => {
  const SITE = `${VALLE_NORTE.widgetOrigin}/seguimiento`;

  test.beforeEach(async ({ context }) => {
    // In the test the TMS is on localhost, so Chrome's Local Network Access asks before a public site may
    // frame it; in production both are public and nothing asks.
    await context.grantPermissions(["local-network-access"], { origin: VALLE_NORTE.widgetOrigin });
    // The shipper's page is served by the test itself (never the real domain): an iframe on the widget's
    // allowed origin, as the `widget.js` snippet would draw it.
    await context.route(SITE, (route) => route.fulfill({
      status: 200,
      contentType: "text/html",
      body: `<!doctype html><html><body><h1>Valle Norte</h1>
        <iframe title="Seguimiento" src="${E2E.baseUrl}/w/${VALLE_NORTE.widgetKey}" style="width:480px;height:720px;border:0"></iframe>
        </body></html>`,
    }));
  });

  test("finds an order with its number and the right four digits, and refuses the wrong ones", async ({ page }) => {
    const order = await orderByCustomerCode("SUR-01");
    const location = await api<{ content: Array<{ code: string; contactPhone: string | null }> }>(
      "planner", "GET", "/masterdata/locations?search=SUR-01&size=5");
    const phoneNumber = location.content.find((candidate) => candidate.code === "SUR-01")?.contactPhone ?? "";
    const right = phoneNumber.replace(/\D/g, "").slice(-4);
    expect(right).toMatch(/^\d{4}$/);
    // The wrong digits go against another of today's orders, picked at random: five wrong tries lock an order
    // for 24 h (tracking-widget.max-misses-per-order), and the order looked up with the right digits must
    // not be the one a few runs on the same database have locked. Every seeded phone ends in 0nnn: 9999
    // matches none.
    const others = (await todaysOrders()).filter((candidate) => candidate.id !== order.id);
    const decoy = others[Math.floor(Math.random() * others.length)];

    await page.goto(SITE);
    const widget = page.frameLocator('iframe[title="Seguimiento"]');
    await expect(widget.getByRole("heading", { name: "¿Dónde está mi pedido?" })).toBeVisible();

    await widget.getByLabel("Número de pedido").fill(decoy.orderNumber);
    await widget.getByLabel("Últimos 4 dígitos del teléfono").fill("9999");
    await widget.getByRole("button", { name: "Buscar" }).click();
    await expect(widget.getByRole("alert")).toContainText("No encontramos un pedido con esos datos");

    await widget.getByLabel("Número de pedido").fill(order.orderNumber);
    await widget.getByLabel("Últimos 4 dígitos del teléfono").fill(right);
    await widget.getByRole("button", { name: "Buscar" }).click();
    await expect(widget.getByText(order.orderNumber)).toBeVisible();
    await expect(widget.getByRole("button", { name: "Buscar otro pedido" })).toBeVisible();
  });
});
