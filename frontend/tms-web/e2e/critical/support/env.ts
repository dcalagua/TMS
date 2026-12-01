import { readFileSync } from "node:fs";

/**
 * What `scripts/e2e/full-stack-up.sh` writes to `~/.cache/tms-e2e/e2e.env`. The password of the local demo
 * accounts is read from its file (0600) and never printed.
 */
export const E2E = {
  baseUrl: process.env.E2E_BASE_URL ?? "http://localhost:4193",
  apiUrl: process.env.E2E_API_URL ?? "http://localhost:18181/api/v1",
  supabaseUrl: process.env.E2E_SUPABASE_URL ?? "",
  anonKey: process.env.E2E_SUPABASE_ANON_KEY ?? "",
  passwordFile: process.env.E2E_PASSWORD_FILE ?? "",
};

let cachedPassword: string | undefined;

export function demoPassword(): string {
  if (cachedPassword === undefined) {
    if (process.env.E2E_PASSWORD) cachedPassword = process.env.E2E_PASSWORD;
    else if (E2E.passwordFile) cachedPassword = readFileSync(E2E.passwordFile, "utf8").trim();
    else throw new Error("E2E_PASSWORD_FILE is not set: run scripts/e2e/full-stack-up.sh and source its e2e.env");
  }
  return cachedPassword;
}

/** The «Grupo Valle Norte» accounts (docs/demo/VALLE_NORTE_DEMO.md §2). All fictitious, local only. */
export const USERS = {
  admin: "admin@vallenorte.example",
  planner: "planificacion@vallenorte.example",
  tower: "torre@vallenorte.example",
  finance: "finanzas@vallenorte.example",
  driver: "conductor.rimac@transportesrimac.example",
} as const;

export type Role = keyof typeof USERS;

export function storageStatePath(role: Role): string {
  return `e2e/critical/.auth/${role}.json`;
}

/** The demo company and the fixed keys of its seed (supabase/seeds/valle_norte_demo_seed.sql). */
export const VALLE_NORTE = {
  companyCode: "QAS-VALLE-NORTE",
  widgetKey: "wk_VallenorteDemo2026Widget",
  widgetOrigin: "https://www.vallenorte.example",
};
