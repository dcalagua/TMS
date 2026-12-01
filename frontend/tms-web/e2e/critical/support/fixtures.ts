import { expect, test as base, type BrowserContext, type Page } from "@playwright/test";
import { E2E, USERS, demoPassword, storageStatePath, type Role } from "./env";

/**
 * The browser may only talk to this machine. Map tiles (OpenStreetMap), fonts or any other third party are
 * answered with an empty response, so no test ever reaches a real external service and a slow network
 * cannot make a map screen flaky. `extraAllowed` lets one test serve a fake third-party page itself (the
 * customer's web site that embeds the tracking widget).
 */
export async function isolateNetwork(context: BrowserContext): Promise<void> {
  await context.route(/^https?:\/\/(?!localhost[:/]|127\.0\.0\.1[:/])/, async (route) => {
    const type = route.request().resourceType();
    if (type === "image") {
      // A 1x1 transparent PNG: Leaflet draws grey tiles instead of logging broken images.
      await route.fulfill({
        status: 200,
        contentType: "image/png",
        body: Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=", "base64"),
      });
    } else {
      await route.fulfill({ status: 204, body: "" });
    }
  });
}

/** Signs in through the real login screen (Supabase Auth) and waits until the app has left /login. */
export async function signIn(page: Page, role: Role): Promise<void> {
  await page.goto("/login");
  await page.getByLabel(/correo electrónico/i).fill(USERS[role]);
  await page.getByLabel(/^contraseña$/i).fill(demoPassword());
  await page.getByRole("button", { name: /^ingresar$/i }).click();
  await expect(page).not.toHaveURL(/\/login/, { timeout: 30_000 });
}

/** A Supabase access token for API calls a test makes to set up its own data (never what it asserts). */
const tokens = new Map<Role, { token: string; until: number }>();

export async function accessToken(role: Role): Promise<string> {
  const cached = tokens.get(role);
  if (cached && cached.until > Date.now()) return cached.token;
  const response = await fetch(`${E2E.supabaseUrl}/auth/v1/token?grant_type=password`, {
    method: "POST",
    headers: { apikey: E2E.anonKey, "Content-Type": "application/json" },
    body: JSON.stringify({ email: USERS[role], password: demoPassword() }),
  });
  if (!response.ok) throw new Error(`sign-in of ${role} failed: HTTP ${response.status}`);
  const body = (await response.json()) as { access_token: string; expires_in: number };
  tokens.set(role, { token: body.access_token, until: Date.now() + (body.expires_in - 60) * 1000 });
  return body.access_token;
}

let companyId: string | undefined;

/** The TMS API as `role`, scoped to Grupo Valle Norte. */
export async function api<T = unknown>(role: Role, method: string, path: string, body?: unknown): Promise<T> {
  const token = await accessToken(role);
  if (!companyId) {
    const me = await fetch(`${E2E.apiUrl}/me`, { headers: { Authorization: `Bearer ${token}` } });
    const view = (await me.json()) as { companies: Array<{ id: string; code: string }> };
    companyId = view.companies.find((company) => company.code === "QAS-VALLE-NORTE")?.id;
    if (!companyId) throw new Error("the Valle Norte company is not visible: was the stack seeded?");
  }
  const response = await fetch(`${E2E.apiUrl}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      "X-Company-Id": companyId,
      Accept: "application/json",
      ...(body === undefined ? {} : { "Content-Type": "application/json" }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!response.ok) throw new Error(`${method} ${path} -> HTTP ${response.status}: ${await response.text()}`);
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Today in the company's zone (America/Lima): the seed's anchor. */
export function limaToday(): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "America/Lima" }).format(new Date());
}

interface OrderRow { id: string; orderNumber: string; externalReference: string | null; status: string }

/** Today's orders (the seed's 65 ERP orders, plus whatever a test created). */
export async function todaysOrders(): Promise<OrderRow[]> {
  const day = limaToday();
  const page = await api<{ content: OrderRow[] }>("planner", "GET",
    `/orders?size=200&serviceDateFrom=${day}&serviceDateTo=${day}`);
  return page.content;
}

/** An order of today's ERP batch by its customer code (`PV-<date>-<code>`, valle_norte_demo.py). */
export async function orderByCustomerCode(code: string): Promise<OrderRow> {
  const found = (await todaysOrders()).find((order) => order.externalReference?.endsWith(`-${code}`));
  if (!found) throw new Error(`no order for customer ${code} in today's batch`);
  return found;
}

type Fixtures = { role: Role | null };

/**
 * `test.use({ role: "planner" })` opens every page of the test already signed in as that account (the
 * session the setup project created through the login screen). `role: null` is an anonymous browser.
 */
export const test = base.extend<Fixtures>({
  role: [null, { option: true }],
  storageState: async ({ role }, provide) => {
    await provide(role ? storageStatePath(role) : { cookies: [], origins: [] });
  },
  context: async ({ context }, provide) => {
    await isolateNetwork(context);
    await provide(context);
  },
});

export { expect };
