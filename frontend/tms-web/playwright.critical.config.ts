import { defineConfig, devices } from "@playwright/test";

/**
 * Critical E2E flows (docs/testing/E2E_CRITICAL_FLOWS.md): a real browser against the REAL backend and a
 * local Supabase, on the fictitious «Grupo Valle Norte» tenant.
 *
 * It does not start anything: `scripts/e2e/full-stack-up.sh` brings the stack up and writes the
 * environment this config reads (`source ~/.cache/tms-e2e/e2e.env`). Kept apart from
 * `playwright.config.ts` so `npm run e2e` stays the backend-less smoke it has always been.
 *
 * One worker by default: the flows write to one shared tenant (they optimise a trip, register a
 * delivery, answer a survey), and serial runs make a failure reproducible. `E2E_WORKERS` overrides it.
 */
const BASE_URL = process.env.E2E_BASE_URL ?? "http://localhost:4193";

export default defineConfig({
  testDir: "./e2e/critical",
  globalSetup: "./e2e/critical/support/globalSetup.ts",
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  workers: Number(process.env.E2E_WORKERS ?? 1),
  reporter: process.env.CI
    ? [["list"], ["html", { open: "never", outputFolder: "playwright-report-critical" }]]
    : [["list"], ["html", { open: "never", outputFolder: "playwright-report-critical" }]],
  outputDir: "test-results/critical",
  timeout: 60_000,
  expect: { timeout: 15_000 },
  use: {
    baseURL: BASE_URL,
    locale: "es-PE",
    timezoneId: "America/Lima",
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    video: "retain-on-failure",
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
  },
  projects: [
    { name: "setup", testMatch: /auth\.setup\.ts/ },
    {
      name: "critical",
      testIgnore: /auth\.setup\.ts/,
      dependencies: ["setup"],
      use: { ...devices["Desktop Chrome"], viewport: { width: 1440, height: 900 } },
    },
  ],
});
