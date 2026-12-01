# Frontend robustness conventions (E3)

Goal: nothing breaks on screen in front of a client. A failure stays in the smallest box that can
hold it, says what happened in Spanish, offers the next step, and leaves a trace support can find.

This document is the checklist for every new screen. The code lives in `frontend/tms-web/src`.

---

## 1. Error containment

| Layer | Component | What the user sees |
|---|---|---|
| Screen | `RouteErrorBoundary` (`shared/errors/`) wraps the `<Outlet />` **inside** `AppLayout` and `PortalLayout`, and every route outside a shell (print pages, `/t/:token`, `/w/:key`) | «Algo salió mal en esta pantalla» + **Reintentar** + **Volver al inicio** + «Código de referencia» when the backend sent a correlation id. Menu and top bar stay. Resets on navigation. |
| Missing chunk (new deploy) | same boundary, detected by `isChunkLoadError` | «Hay una versión nueva de eTMS» + **Recargar página** (retrying the same URL never works after a deploy). |
| Widget | `WidgetBoundary` | «No se pudo mostrar el mapa.» in a dashed box + **Reintentar**; the rest of the page keeps working. |
| Boot | `main.tsx` | If the app chunk cannot load: a plain «No se pudo abrir eTMS» + **Recargar** instead of a blank page. |

Rules:

- **Maps, charts and AI panels are protected at their definition**, not at each call site: the
  exported component (`LiveFleetMap`, `TripStopMap`, `DailyColumnChart`, `ValueTrendChart`,
  `AiInsightCard`, `CopilotPanel`, `AiDocumentReader`, …) is a thin wrapper that renders the
  `…View` inside `<WidgetBoundary label="el mapa">`. A new risky widget follows the same pattern.
- The `label` is lower-case Spanish with its article («el gráfico»); it is translated inside the
  boundary and must have an entry in `lib/i18n.robustness.ts`.
- Lazy screens are declared with `lazyPage()` (`shared/errors/chunkLoad.ts`), never bare
  `React.lazy`: it retries a failed download once and exposes `preload()`.

## 2. Client error log and diagnostics

There is **no backend endpoint for client logs** and **no third-party error vendor** (it would ship
routes, messages and stacks of a private product to a third party). Instead:

- `shared/errors/clientErrorLog.ts` keeps the last **50** entries in memory (ring buffer) and writes
  them to the console in development. It records: boundary catches (`render`, `widget`,
  `chunk-load`), uncaught errors and unhandled rejections, API responses **5xx and 409** (with
  status, `code` and correlation id), the moment the server became unreachable (once per outage),
  and non-HTTP query failures.
- It never stores request/response bodies, query strings, or public tracking tokens (`/t/…`, `/w/…`
  are masked).
- **Hidden diagnostics drawer**: `Ctrl+Alt+Shift+D`, or `?diagnostico=1` in the URL. Shows the
  entries and «Copiar informe» (JSON for a support ticket). It is in no menu on purpose.
- If a client-log endpoint is ever added, `reportClientError` is the only function to change.

## 3. Network and data states

Every screen that loads data must render all of these:

| State | How |
|---|---|
| Loading | Skeleton in the final shape (`SkeletonTable`, MUI `Skeleton`); `LoadingState` only for a whole route. |
| Empty | `EmptyState` (or `DataTable`'s `emptyTitle`/`emptyMessage`). An error must **never** render as "empty". |
| Error, no data | `QueryErrorState error={q.error} onRetry={() => q.refetch()}` — title, message and correlation id derived from the error; «Reintentar» only when retrying can help (not on 403/404/AI budget). For tables: `DataTable error={describeError(q.error)} onRetry=…`. |
| Error, stale data | Keep showing the data with `StaleDataNotice` («No se pudo actualizar. Mostrando los datos de las 10:42.»). `DataTable` does this by itself when it has rows and an error. **Never** replace a screen that has data with an error page because a poll failed. |
| Offline / server down | `ConnectivityBanner` in `AppLayout` (office only; the carrier portal has its own offline mode, ADR-019). Fed by `navigator.onLine` plus `httpClient`, which flags "server unreachable" when `fetch` gets no response at all and clears it on the next response. |

HTTP outcomes (all through `describeApiError` / `describeError` in `shared/api/problemMessages.ts`,
branching on `code`, status and `instance`, **never** on `detail`):

| Status | Behaviour |
|---|---|
| 401 | One silent refresh+retry (`httpClient`). If that fails, the session is closed, the login says «Tu sesión expiró…», and after signing in the user returns to the **full** route (path + query + hash, `shared/auth/returnPath.ts`). |
| 403 | «Sin permiso» + explanation; no retry button. |
| 409 | «Alguien cambió esto mientras lo tenías abierto. Recarga para ver la versión actual…». Planning, import and payments keep their documented `detail` exceptions. |
| 423 | `tenant-suspended` copy; reads keep working (`TenantSuspendedBanner`). |
| 429 | AI endpoints (`/intelligence/…`, `/assist`): «Se agotó el presupuesto diario de IA…» (resets 00:00 UTC), not retried. Elsewhere: «Demasiados intentos…», honouring `Retry-After`. |
| 5xx / no response | Retried automatically (see below), then the error state with the correlation id. 502/503/504 without a Problem document read as «El servidor no está disponible…». |

### Query defaults (`app/queryClient.ts`)

- No retry on 4xx (except 408/425); up to **3** retries on 5xx and network failures with jittered
  exponential backoff (1 s, 2 s, 4 s… capped at 15 s), or `Retry-After` when present.
- Mutations are **never** retried automatically (a blind repeat can duplicate an order).
- `refetchOnWindowFocus: false` globally; **on** only for screens that show "now": the control
  tower and the live map. `refetchOnReconnect: true`.

## 4. Performance

- **Start-up budget**: the initial download (entry + modulepreloads + CSS) was 1973 kB raw /
  604 kB gzip and is now **1305 kB / 399 kB**. No chunk may exceed 500 kB (Vite's warning is a
  failure for us).
- The English dictionary (`lib/i18n.en.ts`) loads on demand; `main.tsx` awaits it before importing
  `bootstrap.tsx`, so module-level `t()` still works. Add new English strings to an `i18n.*.ts`
  namespace imported by `i18n.en.ts`, never to `i18n.ts`.
- **Eager code must not import the components barrel** (`shared/ui/components/index.ts`) or
  `pages/ai/index.ts`: chunking follows imports, not used names, so the barrel drags the date
  pickers into start-up. Import the specific file. `app/bundleBoundaries.test.ts` enforces it.
- Vendor chunks (`vite.config.ts` → `VENDOR_GROUPS`): react, mui, supabase, charts, leaflet,
  data. Pickers and icons are deliberately not grouped.
- The sidebar prefetches a screen's chunk on hover/focus (`app/routePrefetch.ts`). A new menu
  entry must be added there (`routePrefetch.test.ts` checks every nav leaf).
- Lists that can exceed **200 rows** render through `useWindowedRows` (`DataTable` does it
  automatically). Trade-off: browser find (Ctrl+F) and Tab do not reach unrendered rows.
- Live map: markers are reconciled per vehicle (move/re-icon only what changed); the map and rows
  are `memo`; the per-row clock ticks every 10 s, the header clock every second.
- Measure with `PERF=1 E2E_BASE_URL=http://localhost:<port> npx playwright test e2e/perf` against
  `vite preview` (Slow-4G + 4× CPU). Last run (median of 3): login FCP 3656 → 2712 ms; home LCP
  4104 → 3124 ms; time to shell 3913 → 2925 ms.

## 5. Accessibility and i18n

- Every new screen gets an «accesibilidad (axe)» test with its data loaded (see the existing ones
  in `pages/**` and `src/a11y/newPages.a11y.test.tsx`). axe covers roughly a third of WCAG; it is a
  floor, see `ACCESSIBILITY.md`.
- `subtitle1`/`subtitle2` render `<h6>` by default in MUI. Use `component="p"`/`"span"` for
  anything that is not a section heading, and `component="h2"` for one that is.
- No row with `role="button"` may contain controls: give the controls an `actions: true` column and
  `DataTable` drops the role itself.
- No hard-coded user-facing text: always `t("…")` with the Spanish key; dates and numbers only via
  `lib/locale.ts` (`fmtDate`, `fmtDateTime`, `fmtTime`, `fmtQuantity`, `fmtMoney`…), never
  `toLocaleString()` or a hard-coded locale.

## 6. Checks

- `npx vitest run` — unit, component and axe checks.
- `npm run typecheck`, `npm run build` (no chunk > 500 kB).
- `e2e/robustness.spec.ts` (runs with the normal `npm run e2e`): server down → banner and shell
  survive; 500 → message, retry and correlation id; 403 → explained without retry; missing chunk
  → «Recargar»; diagnostics drawer. It blocks the service worker so `page.route` sees every
  request.
