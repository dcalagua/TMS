# Critical E2E flows

The demo-critical flows of TMS by EBIM, in a real browser (Playwright, Chromium) against the **real**
backend and a **local** Supabase, on the fictitious «Grupo Valle Norte» tenant
(`docs/demo/VALLE_NORTE_DEMO.md`, scenes of `docs/demo/DEMO_VS_DRIVIN.md`). Nothing is mocked: sign-in goes
through Supabase Auth, every screen reads and writes through Spring Boot, and the data is what
`scripts/demo/valle_norte_demo.py` drove through the API.

It is separate from `npm run e2e` (the backend-less smoke in `frontend/tms-web/e2e/*.spec.ts`), which stays
as it was: `playwright.config.ts` ignores `e2e/critical/**`, and the critical flows have their own config,
`frontend/tms-web/playwright.critical.config.ts`.

## How to run

Requirements: Docker running, Supabase CLI, `psql`, Java 21, Node 20+, Python 3. Nothing else: no `.env`,
no secret, no external API.

```sh
scripts/e2e/full-stack-up.sh             # reset + start + seed, ~4 min the first time (~2 min after)

cd frontend/tms-web
set -a; . ~/.cache/tms-e2e/e2e.env; set +a
npm run e2e:critical                     # ~1 min, one worker
npx playwright show-report playwright-report-critical

scripts/e2e/full-stack-down.sh           # stop it all and drop this project's volumes (--keep keeps them)
```

What `full-stack-up.sh` starts, all on this machine:

| Piece | Where | Notes |
|---|---|---|
| Supabase | project `tms-vn-e2e`, ports **573xx** (API 57321, DB 57322) | a copy of `supabase/config.toml` under `~/.cache/tms-e2e/supabase-workdir` with its own `project_id` and ports, so it never collides with the repository's default stack (54321/54322) or another project's. Only Postgres, Auth, Kong and PostgREST are started |
| Backend | `http://localhost:18181` | the jar, profiles `local,demo`, JVM in UTC, position simulator ON, evidence on a local volume, `TMS_AI_ENABLED=false` and `ANTHROPIC_API_KEY` removed from the environment, routing `GEODESIC`, geocoding `NONE`; the public tracking/widget **per-address** rate limits raised (every browser of every run is 127.0.0.1 here; per-order, per-link and per-key limits keep their defaults). Rebuilt when a source file is newer than the jar |
| Frontend | `http://localhost:4193` | the built bundle (`vite build` into `~/.cache/tms-e2e/web-dist`) served by `vite preview`. Not 4190: browsers refuse it (`ERR_UNSAFE_PORT`) |
| Data | «Grupo Valle Norte» | `scripts/demo/valle_norte_demo.py` (users, master/history SQL, the day through the API, live SQL). `VN_DEMO_AT` defaults to *now*, so the late trip is already late |

It is `scripts/demo/valle-norte-up.sh` with an isolated home (`E2E_HOME`, default `~/.cache/tms-e2e`) and
`VN_FRONTEND_MODE=preview`. `--no-reset` keeps the data (faster, but the write flows then find what an earlier
run left; see *Re-running* below). Ports: `E2E_SUPABASE_PREFIX` (default `573`), `E2E_API_PORT`, `E2E_WEB_PORT`.
It writes `~/.cache/tms-e2e/e2e.env` (URLs, the local anon key, the path of the password file; the password
itself is never printed).

The suite refuses a non-local target (`support/globalSetup.ts`) and the browser cannot leave the machine:
every request that is not to `localhost` is answered locally (`support/fixtures.ts#isolateNetwork`; map tiles
become a transparent pixel).

## What is covered

`frontend/tms-web/e2e/critical/`, 22 tests (5 sign-ins + 17 flows):

| Spec | Account | Flow |
|---|---|---|
| `auth.setup.ts` | all five | a real sign-in per account through the login screen; the session is reused by the specs |
| `office-home.spec.ts` | `torre@` | login through Supabase Auth → «Inicio» with its KPIs (trips on the road, orders to plan, open incidents, punctuality) · the shift briefing with its rule-based findings (AI off) · the command palette (Ctrl/⌘+K) finds «Mapa en vivo» and Enter navigates |
| `planning.spec.ts` | `planificacion@` | «Planificar automáticamente» on the empty CD Lurín plan → «Comparación de motores»: OPTIMIZED_VRP_V1 has «Menos km» and fewer km than HEURISTIC_V1 · «Optimizar secuencia» on the zig-zag DRAFT trip (VN3-301): saving shown, «Aplicar» + confirmation, the new order is stored and the optimiser then finds nothing better |
| `live-map.spec.ts` | `torre@` | «Mapa en vivo»: the five trucks with their states, the state chips filter, the late truck (T3, VN3-302) opens its panel (next stop «Supermercados El Progreso», open incident) and «Reoptimizar en ruta» renders a proposal from the truck's position (not applied) |
| `orders-urgent.spec.ts` | `torre@` | Pedidos › «Insertar como urgente» on the urgent order (CAL-10): today's trips from CD Callao listed with their added km; choosing one shows the before/after route (not inserted) |
| `carrier-portal.spec.ts` | `conductor.rimac@`, Pixel 7 | T5 (VN1-101): «Llegué» → «Registrar entrega» with a photo (`docs/demo/valle-norte-samples/cargo-firmado-…png`) and a drawn signature → stored with `PHOTO+SIGNATURE` · offline (`context.setOffline`) on T1: «Llegué» and a delivery with photo are kept in the phone («Sin conexión · 2»), nothing reaches the server, back online the outbox replays both and the chip returns to «En línea» |
| `customer.spec.ts` | anonymous, Pixel 7 | `/t/<token>` (a link the office issues for a delivered order): status, timeline, masked plate, 5-star survey with a comment → stored · an unknown token explains itself · `/w/<key>` inside an iframe on the shipper's allowed origin (`https://www.vallenorte.example`, served by the test): wrong last-4 digits refused, right ones show the order |
| `finance-ai.spec.ts` | `finanzas@`, `admin@` | Auditoría de flete: F001-122 «Con diferencias», expected + difference = invoiced on screen, the invoice workspace shows the comparison and the lines that differ · «Centro de IA» with the generative AI off: the four families, the delay-risk model learnt from the history, the optimiser's trips this month · «Valor generado» renders its numbers |
| `onboarding-integrations.spec.ts` | `admin@` | Importación inteligente with the Drivin customer export: preset «Exportación de Drivin» maps the columns (AI off), preview validates the rows (nothing imported) · Proveedores GPS lists «Sitrack» · Integraciones › «Conectores de pedidos» shows the Shopify connector |

Traces, screenshots and videos are kept for failures (`test-results/critical/`), the HTML report goes to
`playwright-report-critical/`.

## Re-running and test data

`full-stack-up.sh` resets by default (drops schema `tms` of the local database; Flyway rebuilds it, the seed
runs again), so every run starts from the same day. The write flows are written to survive a second run on the
same database anyway:

- «Optimizar secuencia» puts the zig-zag back through the API first when it is not there;
- the portal flows take the first stop still `PENDING` of their trip (T5 has 4, T1 has 3), and skip - saying
  «reset the stack» - when none is left;
- the survey takes the first delivered order whose survey is still open (today's 7, then ~100 delivered in the
  history's last five days); links it issued only to look are revoked, and an order with five office links
  gets its oldest revoked first (the per-order cap);
- the widget's wrong digits go against a random other order of the day, never the one looked up with the
  right digits (five wrong tries lock an order for 24 h).

Read-only flows (comparison, live map, urgent insertion, settlement, AI screens, import preview) do not write.

## CI

`.github/workflows/ci.yml`, job `e2e-critical`: **nightly** (15:00 UTC = 10:00 in Lima, the hour the demo
day is written for) and **on demand** (`workflow_dispatch` with `e2e_critical: true`). It never runs on a push
or a pull request, so PR CI does not depend on it. It runs `full-stack-up.sh` on the runner, then
`npm run e2e:critical` (one retry in CI), uploads the report, traces and stack logs on failure, and always
runs `full-stack-down.sh`. The `backend` and `frontend` jobs are skipped on the nightly schedule.

## Product bugs this suite found (fixed)

| # | Where | Bug | Fix | Test |
|---|---|---|---|---|
| 1 | `frontend/tms-web/src/shared/ui/CommandPalette.tsx` | Typing a three-word screen name («Mapa en vivo», «Torre de control») and pressing Enter opened «Pregúntale al TMS» with the text instead of the screen: three words «look like a question», so the AI item went first | navigation first when an action or screen name starts with what was typed | `CommandPalette.test.tsx`, `office-home.spec.ts` |
| 2 | `backend/.../settlement/application/SettlementService.java` (`list`) | `GET /api/v1/settlement/invoices` without `page`/`size` → **500** (`NullPointerException` on `PageQuery.page()`); and `size` was not capped at `PageQuery.MAX_SIZE` like every other list | `pageNumber()`/`pageSize()` | `SettlementApiIntegrationTest$Authority#queueDefaultsAndCapsPaging` |
| 3 | `CarrierInvoiceSummaryView` + `SettlementPage.tsx` + `InvoiceDiscrepanciesTool` | The audit queue put «Esperado» (before taxes) beside «Facturado» = the document total **with** IGV, next to a «Diferencia» computed before taxes: F002-981 read 666,60 / 786,59 / **0**, F001-122 read 605,21 / 760,44 / +39,23. «Pregúntale al TMS» was fed the same mismatched pair | the summary carries `invoicedAmount` (what the match compared); the column shows it, with «Total con impuestos …» underneath; the AI tool gets billed and expected on the same basis plus the document total apart | `settlement.test.ts`, `AskToolsTest`, `finance-ai.spec.ts` |
| 4 | `scripts/demo/valle-norte-up.sh` (tooling) | the frontend's background subshell kept the script's stdout open: `valle-norte-up.sh … \| tee log` never returned | redirections on the subshell, `exec`, stdin from `/dev/null` | `full-stack-up.sh` |

## Results (2026-11-30, local, macOS, Chromium 1254)

After a reset: `npm run e2e:critical` **22 passed** (~30 s-1.4 min), and again 22 passed on the same database
without reset. The flows that do not consume a finite resource (all but the portal) also passed
`--repeat-each=3`. Backend focused tests (`SettlementApiIntegrationTest`, `AskToolsTest`, `ModuleBoundaryTest`,
`LayeringTest`, `EndpointContractTest`) green; frontend typecheck and the vitest files touched green.
`npm run lint` fails on one **pre-existing** error not touched here (`src/shared/ui/useAiAssist.ts:32`,
`rules-of-hooks` on a hook inside `try`, intentional per its comment). The CI job itself has not been run on
GitHub yet.

## Known gaps

- **AI with a provider** is not covered: the stack runs with the generative AI off (never the real Anthropic
  API, and there is no local stub of it yet). The AI screens are tested in their «off» state, and the
  rule-based parts (briefing findings, delay risk, optimiser) are what is asserted.
- **Map rendering** is not asserted pixel-wise: tiles are blanked; the tests assert the lists, panels and
  numbers around the maps.
- **Applying** «Reoptimizar en ruta» and «Insertar como urgente», the tender cascade, the warehouse dispatch
  scene, the driver chat and the load check are not covered (the first two are read-only here on purpose).
- The live-map states depend on the clock: T3 is «Atrasado» or «En riesgo» depending on the time against
  `VN_DEMO_AT`; the test accepts both, other trucks are not asserted by state.
- Observations not fixed (left for the team): `CarrierInvoiceSummaryView.openDiscrepancyCount` is always `0`
  in the list (unused by the web, but a lying field); «Centro de IA» shows the optimiser's «Último uso» as
  midnight of the last optimised day (documented as such in `AiHubView`); `OrdersPage` decides «today» for
  «Insertar como urgente» with the browser's zone, not the company's (an office in another zone loses the
  action in the evening); clickable table rows are exposed as `button` and contain other buttons (row menus).
