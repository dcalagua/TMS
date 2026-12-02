# ADR-041 - Cash on delivery (record only), the driver scorecard and the delivery receipt PDF

- Status: accepted
- Date: 2026-11-30
- Migration: V93 (`V93__cash_on_delivery.sql`)
- Requirement: a mass-consumption distributor migrating from Drivin (prospect «Grupo Valle Norte») that
  sells to small shops (*bodegas*) which pay the driver at the door. Drivin calls it «Recaudo».
- Related: ADR-023 (D-01, four eyes of V67), ADR-018 + V70/V82 addenda (portal, `Idempotency-Key`,
  offline outbox), ADR-029 (tracking link, minimisation), ADR-032 (customer notifications), ADR-019
  (offline capture), ADR-006/ADR-020 (evidence store).

## Context

Three gaps against Drivin matter to a distributor that sells cash on delivery:

1. **Collection on delivery.** The order says what to collect; the driver says what was collected and
   how (cash, transfer, Yape/Plin, cheque, or left on credit); the office reconciles the route and takes
   the driver's cash in. Today TMS records the goods and not the money, so the office keeps a spreadsheet.
2. **A driver scorecard.** The carrier scorecard answers "which carrier"; a distributor with its own
   drivers and subcontracted ones asks "which driver": punctuality, failed deliveries and why, proof of
   delivery, what the customer thought, the kilometres, the cash differences.
3. **A delivery receipt the customer can keep.** The «Constancia de entrega» exists as an office page
   printed from the browser (V82); the customer only sees the tracking page.

## Decision

### 0. D-01 holds: TMS records, it never moves money

Nothing in this ADR charges, transfers, refunds, issues a receipt with fiscal value, talks to a bank or a
wallet API, or books an entry. TMS records what a person reported - "the shop paid S/ 150 in cash",
"I counted S/ 1 230 in the envelope" - and hands the ERP a reconciled list. The PDF says so in its footer
(«No es un comprobante de pago ni un documento tributario»), and the screens say so in a caption. If
D-01 is ever reversed, payment execution is a new port behind `cod_collection`, not a change to this model.

### 1. The terms: `tms.order_cash_on_delivery` (orders module)

One row per order: `currency` (ISO 4217, never converted), `amount` (> 0, two decimals),
`accepted_methods` (`CASH`, `TRANSFER`, `YAPE_PLIN`, `CHECK`, `CREDIT`), `source` (`OFFICE` or
`INTEGRATION`), `notes`, versioned. A separate table rather than columns on `transport_order`: the order
entity, its views and its import stay untouched, and an order without terms has no row.

- Office: `GET|PUT|DELETE /api/v1/orders/{orderId}/cash-on-delivery` (`orders.order:read|manage`); refused
  on a cancelled order. Changeable after delivery: a wrong amount is corrected where it was typed, and the
  report then measures against the right figure. Audited on the order (`COD_EXPECTATION_SET|REMOVED`, with
  the previous values).
- ERP: an optional `cashOnDelivery` block on `POST /integration/v1/orders` (contract v1.2, additive).
  Absent leaves the terms as they are; the same terms again change nothing (no version, no audit).
- Planning reads the terms through `shared.reference.CashOnDeliveryLookupPort` (answered by orders).
- Carrier boundary: a carrier session reads the terms of the orders on its own trips (restrictive
  `p_carrier_scope` deferring to `tms.trip`) and writes none (`WITH CHECK (current_carrier_id() IS NULL)`).

### 2. The collections: `tms.cod_collection` (planning module), append-only

One row per payment taken at the door (`kind = COLLECTION`, amount > 0) or per office correction
(`ADJUSTMENT`, signed, with a mandatory `reason`). A correction is a new row: `tms_app` holds no
`UPDATE`/`DELETE`. `CREDIT` covers the order and is not money. An optional voucher photo is stored with
`EvidenceStoragePort` (ADR-006/ADR-020): key, type, size, checksum on the row, never a URL.

Rules (`CodCollectionService`, the same for the portal and the office):

- the order has terms; the collection is in their currency (no FX) and by an accepted method, > 0, two
  decimals;
- the order was handed over at that stop of that trip (`DELIVERED` or `PARTIAL`) - nothing is collected for
  goods the customer did not receive;
- the net covered for the order (every method, credit and corrections included, on any trip) never exceeds
  the terms: change given at the door is not a collection;
- a voucher is an image of the evidence allow-list and size.

Channels:

- **Portal / driver app**: with the delivery, in the same multipart (`collectionMethod`,
  `collectionAmount`, `collectionCurrency`, `collectionReference`, part `voucher`) - one offline entry for
  "delivered and paid", and the «Entregado» message already sees the amount - or on its own,
  `POST /portal/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections` for a split or late payment.
  Both are portal actions (V70): trip `IN_TRANSIT`, carrier boundary, `Idempotency-Key` in
  `tms.portal_action_receipt` with the new action `COD_COLLECT` (both receipt constraints restated); a
  replay records nothing, the same key on another action is a 409. Permission `portal.delivery:report`.
- **Office**: `POST /cash-on-delivery/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections` (the driver
  could not enter it) and `POST /cash-on-delivery/trips/{tripId}/orders/{orderId}/adjustments`, trip
  `IN_TRANSIT` or `COMPLETED`, `settlement.payment:record`.
- Audited on the trip: `COD_COLLECTED`, `COD_ADJUSTED`. The trip row is locked first, so two collections
  for the same order cannot both pass the ceiling.

### 3. The driver's cash hand-over: `tms.cod_handover` (four eyes)

Per trip and currency: `expected_amount` (cash and cheques - what the driver physically holds - net of
corrections, **frozen when the count is recorded**), `handed_amount` (what the office counted), generated
`difference`, `PENDING -> CONFIRMED | REJECTED`. One live (pending or confirmed) per trip and currency
(partial unique index); a rejected count leaves room for a recount.

- Record the count: `POST /cash-on-delivery/trips/{tripId}/handovers`, `settlement.payment:record`.
- Confirm: `POST /cash-on-delivery/handovers/{id}/confirm`, `settlement.payment:confirm`, **never by whoever
  recorded it** - V67's rule, in the service (409) and in the database (`ck_cod_handover_four_eyes`).
  Refused on a stale version and when the collections changed since the count ("reject and count again").
- Reject: `.../reject` with a reason, by anyone who may confirm - the counter included, V67's asymmetry:
  refusing commits nothing.
- Audit: aggregate `COD_HANDOVER`, actions `COD_HANDOVER_RECORDED|CONFIRMED|REJECTED`.

Transfers and wallet payments are not handed in - they went to the company's account - and the ERP
reconciles them from the export.

### 4. «Cobranza en ruta» (office screen)

`GET /cash-on-delivery?from&to&carrierId&driverId` - per trip and currency: orders with terms, **due**
(terms of orders handed over), **pending** (no result yet; a failed attempt owes nothing on that trip),
collected per method, paid, credit, **difference = covered - due**, to hand in, and the live hand-over;
totals per currency. `GET /cash-on-delivery/trips/{tripId}` - every order with its payments and vouchers,
and the hand-over per currency with its history. `GET /cash-on-delivery/export` - one CSV row per order and
trip (the screen saves it as Excel, `saveCsvAsExcel`) for the ERP. Range: the KPI report's (`KpiRange`,
92 days). Read with `settlement.invoice:read`.

### 5. A deliberate cross-module read

The report statements (`CodCollectionStore.tripRows|orderRows`) join `tms.order_cash_on_delivery`, which
orders owns, as `TripLoadCheckStore` joins `tms.transport_order`: read-only, because a port asked for the
terms of every order of a month of trips would carry hundreds of thousands of ids across a Java boundary
to answer one `GROUP BY` (scale target: 10 000+ orders a day). Writes stay in the owning module; the
portal and the rules use the port.

### 6. No new permission

| What | Permission |
|---|---|
| Portal: collect, with the delivery or alone | `portal.delivery:report` |
| Order terms: read / set, remove | `orders.order:read` / `orders.order:manage` |
| «Cobranza en ruta», detail, export, voucher | `settlement.invoice:read` |
| Office collection, correction, record a count | `settlement.payment:record` |
| Confirm or reject a count | `settlement.payment:confirm` |
| Driver scorecard | `monitoring.transport:read` (+ `settlement.invoice:read` for its COD column) |

Capabilities (UX only): `CASH_ON_DELIVERY_VIEW|RECORD|CONFIRM`, `DRIVER_SCORECARD_VIEW`. Permission and
role-permission counts are unchanged (`TenancyConstraintIntegrationTest`).

### 7. The driver scorecard

`GET /reporting/driver-scorecard?from&to&carrierId` and `/trips?driverId` (drill-down), the carrier
scorecard's discipline per driver (`trip.driver_id`; cancelled trips and trips without a driver are not
counted): on-time arrivals (not after the window's end) and window compliance (inside it), deliveries
complete/partial/failed and the incident types of failed stops, load-check discrepancies (V82), POD
completeness (a handover with a photo **and** a signature), the customer's survey average for their
orders (through `DeliverySurveyLookupPort`), kilometres planned (the optimiser's `sequence_result_km`,
V78) vs driven (the retained positions, haversine in SQL, jitter under 15 m ignored, through
`LatestPositionPort.drivenKmByTrip`) - counted only on trips measured both ways - and COD differences per
currency. Every rate is null when nothing was measured (never 0 %). The score is the mean of the rates
that exist (survey read as a percentage); ranking by score. A roll-up per carrier recomputes the rates from
summed counts. Pure arithmetic in `DriverScorecardCalculator`.

### 8. The delivery receipt as a PDF

**Library: Apache PDFBox 3.0.5** (Apache-2.0, pure Java; pulls fontbox, pdfbox-io and commons-logging).
Nothing PDF-capable was on the classpath (POI writes no PDF). Chosen over OpenPDF (LGPL/MPL, an iText 4
fork) for the licence and the maintainer, and over a headless browser for having no process to run.
Confined to `com.ebim.tms.shared.pdf` by `ModuleBoundaryTest.pdf_library_stays_inside_shared_pdf`.

- `DeliveryReceiptPdf` draws a `DeliveryReceipt` of words and images: standard Helvetica (WinAnsi covers
  Spanish; an unencodable character is dropped), A4, pagination. Images are untrusted input: dimensions read
  before pixels, refused above 60 Mpx (decompression bombs), subsampled to 1 400 px, flattened on white and
  re-encoded as JPEG; a format the JDK cannot read (WebP, HEIC) is skipped and counted.
- Content: company, order number, reference, destination name, delivery date, arrival / delivery /
  departure times in the company's zone, receiver as first name and initial, carrier name, the plate as
  `tracking_plate_display` publishes it, what was collected per method with totals, up to 6 photos, the
  signature, the count of videos (not printable), and the D-01 footer. **Never**: driver, address, prices,
  shipment number, internal ids.
- Facts through `ProofOfDeliveryPort` (planning answers; the latest `DELIVERED`/`PARTIAL` of the order).
- Public route (ADR-029 addendum 3): `GET /api/v1/public/tracking/{token}/proof-of-delivery`.
- Linked from the «Entregado» notice (ADR-032 addendum 2): placeholder `{{constancia}}` and the email
  variable of the same name point to `/t/{token}/constancia`, which the frontend turns into the download.

## Consequences

- A distributor can run cash on delivery end to end without a spreadsheet: terms from the ERP, collection at
  the door offline, reconciliation, the cash hand-over with four eyes, an export for the ERP.
- The ERP remains the book of record for receivables. TMS never claims an order is "paid" in its own state:
  `OrderStatus` and `TripStatus` are untouched.
- One more anonymous route, a read with the same token, limits and 404 as the page.
- Positions are retained for a limited time; an old range of the scorecard has fewer km-measured trips,
  which `kmTripsMeasured` states.

## Not done (named)

Payment execution, bank or wallet APIs, receipts with fiscal value (ADR-028: received, never issued), FX,
COD terms in the bulk Excel import and in the Odoo/commerce connectors (the integration API carries them),
a WhatsApp pack template carrying the amount (the pack's «Entregado» keeps its tracking button, whose page
offers «Descargar constancia»; custom texts and email use `{{cobro}}`/`{{constancia}}`), a server-side
export of the driver scorecard (the screen builds the Excel), the office «Descargar PDF» on the POD page
(the office page keeps printing from the browser).

## Addendum (2026-12-02, V98) - configurable collection and collection tasks

ADR-046 amends sections 2-4: with `company_settings.cod_collect_on_failed_delivery` a collection is also allowed
on a `FAILED` delivery; with `cod_collect_without_delivery` the driver collects **collection tasks** (debts without
a delivery) into the same `tms.cod_collection` ledger (`collection_task_id`, exactly one of order/task); the ceiling
is read as the office sees it and serialised on the order's terms row (not the trip's); a collection after a
confirmed hand-over is handed in with a **supplementary** count (`supplement_number`); the report counts each order
once and flags payments whose delivery is no longer handed over; the terms' currency is fixed once collected; an
ERP re-send changing only the terms answers `UPDATED`. «Mi caja» (`GET /portal/cash-summary`) is new.
