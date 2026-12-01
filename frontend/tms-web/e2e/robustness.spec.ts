import { expect, test } from "@playwright/test";
import { installDemoBackend } from "./screenshots/demoApi";

/**
 * E3: lo que ve un cliente cuando algo falla, contra el bundle real (`vite preview`) y el backend
 * de demostración de `screenshots/demoApi.ts`. Sin Spring Boot ni Supabase: las rutas de red se
 * interceptan, y cada prueba rompe a propósito la parte que quiere ver fallar.
 */

const API = "http://localhost:8080/api/v1";

test.describe("robustez de la oficina", () => {
  // El service worker de producción sirve los trozos desde su caché, y `page.route` no ve lo que
  // pide un service worker: sin bloquearlo, las pruebas que rompen la red no romperían nada.
  test.use({ serviceWorkers: "block" });

  test("el servidor cae: aviso de conexión, el armazón sigue y la pantalla conserva sus datos", async ({ page }) => {
    await installDemoBackend(page);
    await page.goto("/control-tower");
    await expect(page.getByRole("heading", { name: "Torre de control" })).toBeVisible();

    // A partir de aquí, ninguna petición al backend obtiene respuesta.
    await page.route(`${API}/**`, (route) => route.abort("connectionrefused"));
    await page.getByRole("button", { name: "Recargar" }).first().click();

    await expect(page.getByText(/No se puede contactar con el servidor de eTMS/)).toBeVisible({ timeout: 15_000 });
    await expect(page.getByRole("heading", { name: "Torre de control" })).toBeVisible();
    await expect(page.getByRole("navigation", { name: "Navegación principal" }).or(page.getByLabel("Navegación principal"))).toBeVisible();
  });

  test("una lista que falla con 500 explica el error, ofrece reintentar y da el código de referencia", async ({ page }) => {
    await installDemoBackend(page);
    await page.route(`${API}/monitoring/live-fleet**`, (route) => route.fulfill({
      status: 500,
      contentType: "application/problem+json",
      headers: { "X-Correlation-Id": "corr-e2e-500" },
      body: JSON.stringify({ status: 500, code: "internal-error", correlationId: "corr-e2e-500", detail: "boom" }),
    }));
    await page.goto("/live-map");

    // Tres reintentos con espera creciente antes de rendirse (1 + 2 + 4 s).
    await expect(page.getByText("Ocurrió un error de nuestro lado. Vuelve a intentarlo.")).toBeVisible({ timeout: 20_000 });
    await expect(page.getByRole("button", { name: "Reintentar" })).toBeVisible();
    await expect(page.getByText("corr-e2e-500")).toBeVisible();
    // El menú sigue ahí: se puede ir a otra pantalla.
    await expect(page.getByRole("button", { name: /Buscar o ejecutar un comando/ })).toBeVisible();
  });

  test("un 403 se explica y no ofrece reintentar", async ({ page }) => {
    await installDemoBackend(page);
    await page.route(`${API}/monitoring/live-fleet**`, (route) => route.fulfill({
      status: 403,
      contentType: "application/problem+json",
      body: JSON.stringify({ status: 403, code: "access-denied", correlationId: "corr-e2e-403" }),
    }));
    await page.goto("/live-map");
    await expect(page.getByText("Sin permiso")).toBeVisible();
    await expect(page.getByText("No tienes permiso para realizar esta acción.")).toBeVisible();
    await expect(page.getByRole("button", { name: "Reintentar" })).toHaveCount(0);
  });

  test("el código de una pantalla no se puede descargar (despliegue nuevo): se pide recargar, sin página en blanco", async ({ page }) => {
    await installDemoBackend(page);
    await page.goto("/");
    await expect(page.getByRole("button", { name: /Buscar o ejecutar un comando/ })).toBeVisible();
    await page.route("**/assets/ReportsPage-*.js", (route) => route.fulfill({ status: 404, body: "" }));
    await page.goto("/reporting");
    await expect(page.getByText("Hay una versión nueva de eTMS")).toBeVisible({ timeout: 15_000 });
    await expect(page.getByRole("button", { name: "Recargar página" })).toBeVisible();
    await expect(page.getByRole("button", { name: /Buscar o ejecutar un comando/ })).toBeVisible();
  });

  test("el cajón de diagnóstico se abre con el atajo y muestra el error registrado", async ({ page }) => {
    await installDemoBackend(page);
    await page.route(`${API}/monitoring/live-fleet**`, (route) => route.fulfill({
      status: 502, contentType: "application/problem+json",
      body: JSON.stringify({ status: 502, code: "internal-error", correlationId: "corr-diag" }),
    }));
    await page.goto("/live-map");
    await expect(page.getByText("corr-diag").first()).toBeVisible({ timeout: 20_000 });
    await page.keyboard.press("Control+Alt+Shift+KeyD");
    await expect(page.getByRole("heading", { name: "Diagnóstico" })).toBeVisible();
    // Uno por intento: la consulta se reintentó antes de rendirse, y cada 5xx queda anotado.
    await expect(page.getByLabel("Errores registrados").getByText("corr-diag").first()).toBeVisible();
  });
});
