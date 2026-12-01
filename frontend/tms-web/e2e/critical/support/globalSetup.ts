import { E2E, demoPassword } from "./env";

/**
 * Fails the run in one clear line when the stack is not there, instead of sixty timeouts.
 */
export default async function globalSetup(): Promise<void> {
  const missing = ["E2E_SUPABASE_URL", "E2E_SUPABASE_ANON_KEY"].filter((name) => !process.env[name]);
  if (!process.env.E2E_PASSWORD_FILE && !process.env.E2E_PASSWORD) missing.push("E2E_PASSWORD_FILE");
  if (missing.length > 0) {
    throw new Error(`Missing ${missing.join(", ")}. Start the stack with scripts/e2e/full-stack-up.sh, then `
      + "`source ~/.cache/tms-e2e/e2e.env` before `npm run e2e:critical`.");
  }
  for (const url of [E2E.baseUrl, E2E.apiUrl.replace(/\/api\/v1\/?$/, "/actuator/health"), E2E.supabaseUrl]) {
    const host = new URL(url).hostname;
    if (!["localhost", "127.0.0.1"].includes(host)) {
      throw new Error(`Refusing a non-local target (${url}): the critical suite only runs against a local stack.`);
    }
  }
  for (const url of [E2E.baseUrl, E2E.apiUrl.replace(/\/api\/v1\/?$/, "/actuator/health")]) {
    try {
      const response = await fetch(url);
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
    } catch (error) {
      throw new Error(`${url} is not reachable (${String(error)}). Is scripts/e2e/full-stack-up.sh running?`);
    }
  }
  demoPassword();
}
