import { mkdirSync } from "node:fs";
import { test as setup } from "@playwright/test";
import { USERS, storageStatePath, type Role } from "./support/env";
import { isolateNetwork, signIn } from "./support/fixtures";

/**
 * One real sign-in per account through the login screen (Supabase Auth on the local stack), kept as a
 * storage state the specs reuse. The office login itself is asserted in `office-home.spec.ts`.
 */
mkdirSync("e2e/critical/.auth", { recursive: true });

for (const role of Object.keys(USERS) as Role[]) {
  setup(`sign in as ${role}`, async ({ page, context }) => {
    await isolateNetwork(context);
    await signIn(page, role);
    await context.storageState({ path: storageStatePath(role) });
  });
}
