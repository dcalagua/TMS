import { writeFileSync } from "node:fs";
import { test, type Page } from "@playwright/test";
import { installDemoBackend } from "../screenshots/demoApi";

/**
 * Métricas de carga al estilo Lighthouse, medidas con la Performance API de Chromium contra un
 * `vite preview` y el backend de demostración. No es una prueba: no afirma nada.
 *
 *     PERF=1 E2E_BASE_URL=http://localhost:4185 npx playwright test e2e/perf --workers=1
 *
 * Con `PERF_OUT=fichero.json` deja los números en un JSON. La red se limita como el «Slow 4G» de
 * Lighthouse (150 ms de latencia, 1,6 Mbps de bajada) y la CPU se ralentiza 4x, para que la
 * diferencia de tamaño del arranque se note como se notaría en un portátil de oficina modesto.
 */

const ENABLED = process.env.PERF === "1";
const RUNS = Number(process.env.PERF_RUNS ?? 3);

interface Sample { fcp: number; lcp: number; domContentLoaded: number; load: number; ready: number; jsKb: number; requests: number }

async function throttle(page: Page) {
  const cdp = await page.context().newCDPSession(page);
  await cdp.send("Network.enable");
  await cdp.send("Network.setCacheDisabled", { cacheDisabled: true });
  await cdp.send("Network.emulateNetworkConditions", {
    offline: false, latency: 150, downloadThroughput: (1.6 * 1024 * 1024) / 8, uploadThroughput: (750 * 1024) / 8,
  });
  await cdp.send("Emulation.setCPUThrottlingRate", { rate: 4 });
}

async function measure(page: Page, path: string, readySelector: () => Promise<void>): Promise<Sample> {
  await page.addInitScript(() => {
    (window as unknown as { __lcp: number }).__lcp = 0;
    new PerformanceObserver((list) => {
      for (const entry of list.getEntries()) (window as unknown as { __lcp: number }).__lcp = entry.startTime;
    }).observe({ type: "largest-contentful-paint", buffered: true });
  });
  await throttle(page);
  const started = Date.now();
  await page.goto(path, { waitUntil: "load" });
  await readySelector();
  const ready = Date.now() - started;
  await page.waitForTimeout(500);
  return page.evaluate((readyMs) => {
    const nav = performance.getEntriesByType("navigation")[0] as PerformanceNavigationTiming;
    const paint = performance.getEntriesByName("first-contentful-paint")[0];
    const resources = performance.getEntriesByType("resource") as PerformanceResourceTiming[];
    const js = resources.filter((entry) => entry.name.endsWith(".js"));
    return {
      fcp: Math.round(paint?.startTime ?? 0),
      lcp: Math.round((window as unknown as { __lcp: number }).__lcp),
      domContentLoaded: Math.round(nav.domContentLoadedEventEnd),
      load: Math.round(nav.loadEventEnd),
      ready: readyMs,
      jsKb: Math.round(js.reduce((sum, entry) => sum + (entry.transferSize || entry.encodedBodySize), 0) / 1024),
      requests: js.length,
    };
  }, ready);
}

function median(samples: Sample[]): Sample {
  const pick = (key: keyof Sample) => samples.map((sample) => sample[key]).sort((a, b) => a - b)[Math.floor(samples.length / 2)];
  return { fcp: pick("fcp"), lcp: pick("lcp"), domContentLoaded: pick("domContentLoaded"), load: pick("load"), ready: pick("ready"), jsKb: pick("jsKb"), requests: pick("requests") };
}

test.describe("métricas de carga", () => {
  test.skip(!ENABLED, "PERF=1 para medir");
  test.describe.configure({ mode: "serial" });
  test.setTimeout(240_000);
  const results: Record<string, Sample> = {};

  test("login (sin sesión)", async ({ browser }) => {
    const samples: Sample[] = [];
    for (let run = 0; run < RUNS; run += 1) {
      const context = await browser.newContext();
      const page = await context.newPage();
      await installDemoBackend(page, { signedIn: false });
      samples.push(await measure(page, "/login", () => page.getByRole("button", { name: /ingresar/i }).waitFor()));
      await context.close();
    }
    results.login = median(samples);
  });

  test("inicio (con sesión)", async ({ browser }) => {
    const samples: Sample[] = [];
    for (let run = 0; run < RUNS; run += 1) {
      const context = await browser.newContext();
      const page = await context.newPage();
      await installDemoBackend(page);
      samples.push(await measure(page, "/", () => page.getByRole("button", { name: /Buscar o ejecutar un comando/ }).waitFor()));
      await context.close();
    }
    results.home = median(samples);
    console.log(JSON.stringify(results, null, 2));
    if (process.env.PERF_OUT) writeFileSync(process.env.PERF_OUT, JSON.stringify(results, null, 2));
  });
});
