# ADR-036 - Predictive delay risk learned from the company's own history (IA-8)

- **Status:** Accepted and implemented (V84, 2026-11-30)
- **Date:** 2026-11-30
- **Relates to:** ADR-005 (tenant RLS), ADR-007 (positions inform, never move a lifecycle), ADR-011
  (stamped stop ETA), ADR-018 (carrier boundary), ADR-032 (customer notifications), ADR-033 (live fleet
  map), ADR-035 (AI assistance core: rules decide, the model words, a person acts).
- **Migration:** `V84__delay_risk_model.sql`
- **Code:** `com.ebim.tms.intelligence.application.delayrisk`, `planning.application.StopPunctualityService`

## Context

The control-tower copilot (ADR-035) had one delay rule: a stop whose stamped ETA (ADR-011) already
falls outside its window (`STOP_ETA_MISSES_WINDOW`). It is right when it fires and silent the rest of
the time - and the rest of the time is where the delays come from: the carrier that is always late in
one zone, the leg that always takes a third longer than the router says, the Friday-afternoon window.
A competitor sells this as "anticipating incidents". The company's own history already holds the
answer: every served stop has a window, a stamped ETA, a recorded arrival, a carrier, a destination
and a route.

Three ways it could go wrong: a black box nobody can question ("the AI says 72 %" - why?), a model that
overfits a few weeks of data and cries wolf, and a prediction that starts acting (re-planning a trip,
telling a customer they will be late).

## Decision

### 1. A transparent statistical model in Java, not ML infrastructure

No Python, no model server, no external API. For each served stop the fit counts, per **feature
value**, how many stops there were and how many arrived after the window closed:

| Feature | Value |
|---|---|
| `CARRIER` | who ran the trip (vehicle's carrier, else accepted tender, else own fleet) |
| `CARRIER_ZONE` | carrier x (route's zone, else the destination) |
| `DESTINATION`, `ROUTE`, `VEHICLE_TYPE` | the ids |
| `WEEKDAY`, `HOUR_BUCKET` | the planning day; when the window closes (<10, 10-13, 13-16, 16+) |
| `PLAN_SLACK` | window end minus (stamped ETA + running delay): projected late / <15 / <60 / ample / no ETA |
| `RUNNING_DELAY` | how late the trip runs against its plan: <=5 / <=20 / <=60 / more / unknown |
| `OPEN_INCIDENTS` | none / some |
| `LEG_SLOWNESS` | the destination's median actual/planned leg ratio: faster / as planned / <=1.3 / more |

A served stop is described as it stood **when the vehicle left the previous stop** (running delay =
that departure against its stamped departure; incidents = those open on arrival), which is exactly
what is known about a stop still ahead. The same `StopFeatures` builds both, so history speaks about
the future.

The score is a weight-of-evidence (naive-Bayes) scorecard:

```
p0        = (late + 0.5) / (n + 1)
rate(f,v) = (late_fv + k*p0) / (n_fv + k)          k = prior-strength (8)
woe(f,v)  = logit(rate(f,v)) - logit(p0)
logit(p)  = logit(p0) + offset + lambda * sum_f woe(f, v_f)
```

Smoothing towards the company's base rate is what makes it **robust with sparse data**: a value seen
three times barely moves the score, an unseen value does not move it at all. `lambda` and `offset` are
the only fitted coefficients, found by a bounded grid search (31 x 31) maximising the
**leave-one-out** log-likelihood - each stop scored with weights computed without it - so a value
cannot explain itself and correlated features (carrier, carrier x zone, destination) are not counted
twice. Cost: O(stops x features) once per fit; prediction is a few map lookups.

**Why** is part of the answer: the factors are the feature values with the largest positive weight
(at least `factor-min-support` stops behind them), each returned with its observed late rate and
sample size - "Transportes X llega tarde a Zona Norte el 40 % de las veces (25 paradas)", "tramo
25 % más lento que lo planificado".

Expected delay = p x max(projected minutes past the window, the carrier's typical minutes late when
late, smoothed towards the company's mean). The projection pushes the stamped ETA by the running delay
(or, on the road, by the live estimate of the next stop from ADR-033), by history's slow legs and by
history's long services at the stops before it.

### 2. Fallback to the rule when history is thin

Below `tms.delay-risk.min-samples` served stops (30), with no model, or with a model of an older
`model_version`, the **deterministic rule** answers, graded on the projected slack (projected late
0.85, <15 min 0.55, <60 min 0.25, else 0.08; +0.15 with an open incident) with rule-derived factors.
Every prediction says which it is: `provenance` `HISTORY` | `RULE`, plus the sample size. Nothing
pretends to know more than it does.

### 3. Storage: one row per company (V84)

`tms.delay_risk_model` (company_id PK): version, fit window, sample size, late count and `model_json`
(counts, rates, per-destination leg/service stats, the two scalars - **no names, plates or free
text**). Replaced by each fit (upsert); DELETE withheld; RLS `p_tenant_company_scope` plus the
restrictive `p_carrier_scope` (a carrier session sees no model that ranks carriers). A fit is
reproducible from planning's history at any time, so previous versions are not kept; the audit trail
records who refitted when.

### 4. Fitting: on request, or nightly when switched on

- `POST /api/v1/intelligence/delay-risk/fit` - `intelligence.settings:manage` (the AI administrator):
  reads the last `fit.lookback-days` (120) of served stops, at most `fit.max-observations` (50 000),
  newest first. Audited.
- `DelayRiskFitJob` - `tms.delay-risk.fit.enabled=false` by default; `fit.cron` (03:30). One
  cross-tenant question on the owner connection (which companies ran trips in the window), then each
  fit bound to its company through `SystemJobAuthentication`, so RLS applies to the reads and the write.

### 5. Reading: on read, cheap, company-scoped

- `GET /api/v1/intelligence/delay-risk/trips?date=` - `intelligence.copilot:read` **and**
  `monitoring.transport:read` (the copilot adds judgement to facts the caller may already see; it
  never widens them). The day's `CONFIRMED`/`READY_FOR_DISPATCH`/`IN_TRANSIT` trips, plus every trip on
  the road when the date is today; per trip the worst pending stop, per stop probability, band
  (`LOW` < 0.30 <= `MEDIUM` < 0.60 <= `HIGH`), expected delay, projected arrival, top factors,
  provenance and sample size.
- `GET /api/v1/intelligence/delay-risk/backtest?from=&to=` - see section 6.
- No new permission. Facts come from planning through `StopPunctualityService` (planning's own tables;
  names through the lookup ports), never from intelligence reading planning's tables (ADR-035,
  `ModuleBoundaryTest`).

### 6. The claim is measured: backtest

The backtest fits on the `lookback-days` **before** `from` - never on the period itself - and scores
every stop served between `from` and `to` (at most 92 days) as it stood when the vehicle left the
previous stop. It returns, per band and per tenth of probability, the stops, the mean predicted
probability and the share actually late, plus the Brier score next to the base rate's. The AI
settings card shows the last 30 days.

### 7. Where it shows

- Copilot (`DELAY_RISK`): predicted MEDIUM/HIGH stops lead, riskiest first (`kind`
  `PREDICTED_HISTORY`|`PREDICTED_RULE`, `metric` = probability %), each with its factors as plain
  English lines **without names** for the narrating model; the rule's `STOP_ETA_MISSES_WINDOW`
  advisories follow for any stop the prediction did not cover - the rule is augmented, never lost. The
  prompt (`copilot-briefing-v2`) tells the model it is a prediction, to explain the one or two heaviest
  factors in Spanish, and that it never contacts a customer by itself.
- Live map (`/live-map`): a risk badge per truck (list and marker label for MEDIUM/HIGH) and, in the
  side panel, "Riesgo de retraso 72 % · factores: ...".
- Trip workspace: a risk badge on each pending stop.

### 8. Predictions inform; they never act

A prediction moves no lifecycle, stamps no ETA, raises no alert (*amended: a HIGH prediction for a trip
already on the road may ring the office bell - ADR-035 addendum "AI hub", V92*) and **never triggers a
customer notification** (ADR-032's events are facts, not predictions). ADR-007's rule - a position informs a
person and never moves a lifecycle - applies to a probability with more reason. A person reads it and
decides.

## Consequences

- A company with history gets explainable predictions on day one of a fit; a new company gets the
  rule, labelled as such, until it has `min-samples` served stops.
- Stops without a window are not predicted (nothing to be late for); stops without a stamped ETA are
  still predicted from the other features (`PLAN_SLACK = UNKNOWN`).
- The feature set is versioned (`DelayRiskModel.CURRENT_VERSION`); changing it ignores older rows until
  the next fit, and the rule answers meanwhile.
- Deliberately not done: gradient boosting or any opaque model, per-stop GPS-derived features beyond
  the live ETA of the next stop, automatic re-planning, customer warnings. Each would need a concrete
  requirement and its own decision.
