# eTMS design system v2

Status: implemented on `feat/ui-ux-v2` (2026-11-30). Library decision: ADR-008 (MUI) and its v2
addendum. Source of truth for every value below: `frontend/tms-web/src/theme.ts`.

The goal of v2 is a product that reads as one confident system: calm surfaces, one strong brand
colour, a distinct and *exclusive* colour for anything an AI wrote, numbers that line up, and motion
that confirms rather than entertains. Everything is applied through the MUI theme and a small set of
shared components, so screens inherit it without per-screen work.

## 1. Colour

### Brand and action

| Token | Light | Dark | Use |
|---|---|---|---|
| `primary.main` (forest) | `#1D7A52` (5.31:1 with white) | `#4CC38A` with ink text `#0B1F16` | Filled buttons, active states, icon tiles |
| `primary.dark` | `#14613F` | `#2E9D69` | Hover / pressed |
| `accentDeep` | `#14613F` | `#6FD8A2` | **All text links and text buttons** (AA as text) |
| `BRAND.greenBrand` `#5AA97F` | decoration only | | Never text, never under white text (2.45:1) |

The five selectable themes (forest, indigo, cobalt, teal, graphite, asfalto) and the white-label
`brand` theme keep working; v2 deepened every sidebar gradient (`SIDEBAR`) to a near-ink tone so the
frame reads as a frame.

### Surfaces

Canvas `#F3F5F5` / `#0F1715`; paper `#FFFFFF` / `#172320`; divider `#E2E8E7` / `#27332E`.
**Borders before shadows**: cards are 1 px outlined with the `sm` shadow; floating layers (menus,
popovers, autocomplete) use `md`; dialogs use `hero`. The top bar is translucent paper with a
backdrop blur, separated by a hairline.

### Status (unchanged, AA)

`STATUS.{open,inProgress,done,overdue,cancelled}` in light and dark, consumed through
`StatusChip` / `StatusTone`. Status colours are semantic and identical across themes.

### Data visualisation (unchanged)

`DATAVIZ` + `datavizSeries(mode)` — validated for colour-vision deficiency (worst adjacent pair
ΔE ≥ 16). Assign series in `datavizSeries` order, not raw `DATAVIZ` order.

### The AI accent — AI surfaces only

| Token | Value | Use |
|---|---|---|
| `AI.main` / `--tms-ai` (light) | `#6D4AE0` (5.67:1 on white) | AI text and icons |
| `AI.onDark` / `--tms-ai` (dark) | `#B9A4FF` (7.56:1 on `#172320`) | AI text and icons in dark mode |
| `AI.gradient` / `--tms-ai-gradient` | `#5B3FD0 → #7C4DDB → #0E7490` | Card edge, AI glyph tile, primary AI button (white text passes on every stop) |
| `--tms-ai-soft`, `--tms-ai-border`, `--tms-ai-gradient-soft` | | Tinted backgrounds and borders |

Rules:

1. Only things a model produced or an AI action uses this colour: `AiInsightCard`, «Pregúntale al
   TMS», the shift briefing, «Crear pedidos con IA», the AI hub. Nothing else, ever — recognising
   AI output at a glance is a trust rule.
2. Every model text carries `AiDisclaimer` ("Generado por IA · verifique…").
3. In code use `AI_ACCENT`, `AI_SOFT`, `AI_BORDER`, `AI_GRADIENT`, `AI_GRADIENT_SOFT`, `aiAlpha(x)`
   from `shared/ui/AiInsightCard`. They are CSS variables: **never** pass them to MUI's `alpha()`,
   `lighten()`, `darken()` (they throw MUI error #9) and never append a hex suffix.
4. Building blocks: `AiGlyph` (gradient tile with the sparkle), `AiBadge` («IA» pill).

## 2. Typography

- **Inter** (400–800) for everything you read and operate: body, tables, forms. Features `cv11`,
  `ss01` are on so `1`, `l` and `I` differ in plates and order codes.
- **Plus Jakarta Sans** (600–800) via `FONT_DISPLAY` for what you look at: page titles (`h1`–`h5`),
  the greeting, KPI figures, card titles on the home screen.
- Figures in KPIs and numeric columns always use `font-variant-numeric: tabular-nums`.
- Scale (`T`, px): hero 30 · KPI 28/24 · page title 21–22 · card title 14.5 · body 13 · label 11 ·
  micro 10. Weights: display 800, card titles/buttons 700, body 500.
- Both families load from Google Fonts in `index.html`; no other font source.

### Money (F-10, mandatory)

- **One formatter:** every amount on screen goes through `formatMoney(value, currency, options?)` in
  `src/lib/locale.ts`. It uses `Intl.NumberFormat` with the currency **of the data** (an explicit
  argument, never a default). Without a valid ISO 4217 code it shows the bare number and never makes
  up a currency. Options: `signed` (explicit `+`/`-`, for differences) and `maximumFractionDigits`
  (unit costs below a cent, such as the cost per kg).
- **Never** `toFixed`, `${fmtDecimal(x)} ${currency}` or a translated message with
  `{{amount}} {{currency}}`: pass `formatMoney(...)` as `{{amount}}`. A decimal held as text
  (`"1234.50"`) is formatted exactly, without going through `number`.
- **Totals are computed by the database** (`numeric` columns). The few sums the browser still makes
  (a line total shown beside a document, the tax proposed by «Calcular», the totals of rows the user
  filtered, the driver's offline balance) use `src/lib/decimal.ts`: an exact `bigint` decimal with
  `HALF_UP` rounding, never binary floating point.
- `src/lib/formatMoney.test.ts` enforces these rules over the source and fails with the file and
  line of whatever slips through.

## 3. Spacing, radius, elevation

- Spacing base 4 (`S`): 4 · 8 · 12 · 16 · 20 · 24 · 32 · 40.
- Radius (`R`): sm 8 (menu items, chips inside lists) · md 12 (buttons, inputs 9) · lg 14 (cards) ·
  xl 18 (hero cards, dialogs, palette) · pill.
- Elevation (`SH`): sm (cards) · md (floating layers, right drawers) · lg · hero (dialogs).
- Density (`DENSITY`): cómoda / equilibrada (default) / compacta drive control height, row height
  and cell padding everywhere.
- Content max width 1600 px, centred.

## 4. Iconography

- `@mui/icons-material`, **Rounded** variant only. 19 px in navigation, 17–18 px in cards, 21 px in
  page-header tiles.
- Icons are decorative (`aria-hidden`) unless they are the only label; icon buttons always carry an
  `aria-label` and a tooltip.
- Page header tile: primary colour with a soft top highlight; sidebar items: bare icons, active item
  gets the accent colour + left bar (never 40 coloured tiles).

## 5. Motion

`MOTION`: fast 120 ms (hover, press) · base 180 ms (collapse, drawers) · slow 280 ms · page 320 ms;
easing `cubic-bezier(.2,.7,.2,1)` (out) and `cubic-bezier(.4,0,.2,1)` (in-out). MUI transitions are
wired to the same scale. No bounce. Page entrance = fade + 6 px rise. KPIs count up
(`CountUp`). Live indicators pulse. **Everything stops under `prefers-reduced-motion`**, including
the login map illustration (static) and the "live" pulse.

## 6. States

- **Loading**: skeletons in the final shape (MUI `Skeleton`, `wave`), never a bare spinner for a
  card. `SkeletonTable` for tables; `LoadingState` only for whole-route Suspense.
- **Empty**: `EmptyState` — icon in two concentric rings, a bold title, one sentence, an optional
  action.
- **Error**: `ErrorState` / inline `Alert` with a retry; a failed secondary widget hides or says so
  in place and never takes the screen down.
  Error boundaries, stale-data notices, offline banner, retries and the diagnostics drawer are
  specified in [`ROBUSTNESS.md`](ROBUSTNESS.md).
- **Toasts**: `toast()` / `notifySuccess()` / `notifyError()` / `notifyWithAction()` from
  `src/lib/ui.tsx` (filled `Alert` in a `Snackbar`). Confirmations go through `confirmDialog` /
  `promptDialog` only.

## 7. App shell and information architecture

- Sidebar grouped by job: **Operación** (torre, mapa en vivo, incidencias, seguimientos) ·
  **Planificación** (pedidos, programación, planificación, días de trabajo) · **Ejecución** (viajes,
  citas, documentos) · **Finanzas** (auditoría de flete, reclamos, tolerancias, provisiones, cuentas
  por pagar, costo para servir, tarifarios, costo de flota propia) · **Inteligencia** (reportes,
  scorecard, Centro de IA, Valor generado) · **Maestros** (ubicaciones … flota) · **Configuración**.
  Groups collapse (persisted); Maestros and Configuración start collapsed; the group of the open
  screen is always expanded. Rail mode on desktop.
- Every leaf keeps its own capability/permission; reorganising never offers or hides a screen
  (`navConfig.test.tsx`).
- Counters next to Torre de control (overdue), Mapa en vivo (in transit), Centro de incidencias
  (open) and Planificación (orders to plan) come from the control-tower summary, with the same query
  key as Inicio and the tower — no extra request.
- Top bar: menu · breadcrumb (sección › pantalla) · company switcher · palette trigger (Ctrl/⌘K) ·
  «Preguntar a la IA» · light/dark · notifications · account.
- **Command palette** (`shared/ui/CommandPalette.tsx`): screens (same filter as the menu), orders /
  trips / locations by number (existing list endpoints, `size=5`, only with their capability), quick
  actions (Crear pedidos con IA, Optimizar plan, Mapa en vivo, Torre de control, Importación
  inteligente) and «Preguntar a la IA: …» which pre-fills «Pregúntale al TMS» through `askAi`
  without sending. ARIA combobox/listbox, arrows/Home/End/Enter, "/" also opens it.

## 8. Accessibility checklist (per screen)

AA contrast in both modes (use `accentDeep` for text links, the AI tokens for AI text) · visible
focus (2 px ring) · every icon button named · headings in order (the page title is the `h1`) ·
keyboard reachable without a mouse · reduced motion respected · works at 390 px width (portal and
Inicio verified) · `npx vitest run src/a11y src/shared/ui` green.

## 9. Screenshots

`docs/frontend/screenshots/v2/before` (feature/tms-vs-drivin) and `.../after` (v2), captured with
`SCREENSHOTS=1 npx playwright test e2e/screenshots` against `vite preview` and the fictitious demo
backend in `e2e/screenshots/demoApi.ts`.
