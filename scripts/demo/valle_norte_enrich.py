#!/usr/bin/env python3
"""Grupo Valle Norte - enrich step: fills the screens the base load leaves empty (QAS or local).

Runs AFTER `valle_norte_demo.py` (same flags, same guards, same secrets from YOUR terminal):

    python3 scripts/demo/valle_norte_enrich.py --target remote --api-base https://<api> \\
        --supabase-url https://<ref>.supabase.co --i-understand-this-writes-to-a-shared-environment [--dry-run]

What it adds, all for QAS-VALLE-NORTE only and idempotent (a second run adds nothing):

  value        «Valor generado»: ~40 % of the 90-day history trips carry an applied optimisation (V78
               sequence_source/baseline/result km) - guarded SQL, the history rows are fictitious seed rows.
  recovered    three past carrier invoices that overcharged, matched, and their differences REJECTED by
               finanzas@ (money recovered); one clean invoice approved, exported and paid (payables).
  evidence     POD photo + signature on today's delivered stops (evidence store of the target).
  cod          cash-on-delivery terms on today's orders, the office's collections on the delivered ones.
  docks        dock appointments today and tomorrow at CD Callao / CD Lurín.
  workdays     today's work assignments (vehicle + driver + trips) for the trucks on the road.
  ownfleet     an own-fleet cost profile per vehicle type.
  holds        one non-blocking commercial hold on a released order.

Never touches the demo scenes: no incident is resolved, no draft trip applied, F001-122 / E001-457 /
F002-981 and the urgent order are left exactly as they are.
"""
import argparse
import datetime as dt
import pathlib
import struct
import sys
import uuid
import zlib

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE / "valle_norte"))

import valle_norte_demo as vn  # noqa: E402
import sql_guard  # noqa: E402

LIMA = dt.timezone(dt.timedelta(hours=-5))
COMPANY_CODE = "QAS-VALLE-NORTE"
SCENE_INVOICES = ("F001-000122", "E001-000457", "F002-000981")

VALUE_SQL = """
BEGIN;
-- «Valor generado» (V78): ~40 % of the fictitious 90-day history trips had their stop order applied from an
-- optimiser proposal. Deterministic per trip (hashtext), so a re-run selects the same trips and, as they
-- already carry a source, writes nothing.
UPDATE tms.trip t
   SET sequence_source = 'OPTIMIZED',
       sequence_changed_at = (t.planning_date + time '06:40') AT TIME ZONE 'America/Lima',
       sequence_result_km = x.result_km,
       sequence_baseline_km = round(x.result_km / (1 - x.saving), 3)
  FROM (SELECT s.trip_id,
               round((16 + 7.5 * count(*) + (abs(hashtext(s.trip_id::text)) % 900) / 100.0)::numeric, 3) AS result_km,
               (8 + abs(hashtext(s.trip_id::text || 'saving')) % 18) / 100.0 AS saving
          FROM tms.trip_stop s
         GROUP BY s.trip_id) x
 WHERE t.company_id = (SELECT c.id FROM tms.company c WHERE c.code = 'QAS-VALLE-NORTE')
   AND x.trip_id = t.id
   AND t.shipment_number LIKE 'VNV-H%'
   AND t.sequence_source IS NULL
   AND abs(hashtext(t.id::text)) % 100 < 40;
COMMIT;
"""


# --- tiny PNGs (no PIL): a POD photo-like card and a signature scribble -------------------------------------

def _png(width, height, pixel):
    raw = bytearray()
    for y in range(height):
        raw.append(0)
        for x in range(width):
            raw.extend(pixel(x, y))
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b""))


def pod_photo(seed):
    tint = 40 + (seed * 37) % 60
    def pixel(x, y):
        if 60 <= x < 260 and 70 <= y < 190:                       # the boxes on the pallet
            return (180 - tint // 2, 140 - tint // 3, 90)
        if 50 <= x < 270 and 190 <= y < 205:                      # the pallet
            return (120, 90, 60)
        if y >= 205:                                              # the floor
            return (150, 150, 145)
        return (200 + tint // 4, 210, 215)                        # the wall
    return _png(320, 240, pixel)


def signature(seed):
    import math
    def pixel(x, y):
        wave = 60 + 22 * math.sin((x + seed * 13) / 17.0) + 10 * math.sin(x / 5.0)
        if abs(y - wave) < 2.2 and 30 < x < 290:
            return (20, 30, 90)
        if y == 100 and 20 < x < 300:
            return (170, 170, 170)
        return (255, 255, 255)
    return _png(320, 120, pixel)


def multipart(fields, file_field, filename, content, content_type):
    boundary = "vn" + uuid.uuid4().hex
    body = bytearray()
    for name, value in fields.items():
        body += f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n{value}\r\n".encode()
    body += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"{file_field}\"; filename=\"{filename}\"\r\n"
             f"Content-Type: {content_type}\r\n\r\n").encode() + content + b"\r\n"
    body += f"--{boundary}--\r\n".encode()
    return bytes(body), "multipart/form-data; boundary=" + boundary


def post_multipart(api, path, fields, filename, content, content_type, expect=(200, 201)):
    import urllib.request
    import urllib.error
    import json
    data, ctype = multipart(fields, "file", filename, content, content_type)
    request = urllib.request.Request(api.base + path, data=data, method="POST")
    request.add_header("Authorization", "Bearer " + api.token)
    request.add_header("X-Company-Id", api.company)
    request.add_header("Content-Type", ctype)
    request.add_header("Accept", "application/json")
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            payload, status = response.read(), response.status
    except urllib.error.HTTPError as failure:
        payload, status = failure.read(), failure.code
    if status not in expect:
        raise vn.ApiError(f"POST {path} -> {status}: {payload.decode(errors='replace')[:400]}")
    return json.loads(payload) if payload else None


class Enrich:
    def __init__(self, stack, api_base, password, today):
        self.stack, self.today = stack, today
        self.company = vn.query(stack, f"SELECT id FROM tms.company WHERE code = '{COMPANY_CODE}'")[0][0]
        base = api_base.rstrip("/") + "/api/v1"
        def api(email):
            return vn.Api(base, vn.sign_in(stack, email, password), self.company)
        self.admin = api("admin@vallenorte.example")
        self.planner = api("planificacion@vallenorte.example")
        self.tower = api("torre@vallenorte.example")
        self.finance = api("finanzas@vallenorte.example")
        self.report = {}

    def q(self, sql):
        return vn.query(self.stack, sql)

    def note(self, module, text):
        self.report.setdefault(module, []).append(text)
        vn.say(f"  [{module}] {text}")

    # --- 1. Valor generado -------------------------------------------------------------------------------
    def value(self):
        verdicts = sql_guard.check(VALUE_SQL)
        vn.psql(self.stack, "-f", "-", stdin=sql_guard.instrument(VALUE_SQL))
        n, saved = self.q(f"""SELECT count(*), coalesce(round(sum(sequence_baseline_km - sequence_result_km), 1), 0)
                              FROM tms.trip WHERE company_id = '{self.company}' AND sequence_source = 'OPTIMIZED'""")[0]
        self.note("value", f"guardia OK ({len(verdicts)} sentencias); {n} viajes optimizados, {saved} km ahorrados")

    # --- 2. invoices: recovered differences, a paid payable ---------------------------------------------
    def _carrier(self, code):
        return self.q(f"SELECT id, tax_id_value FROM tms.carrier WHERE company_id = '{self.company}' AND code = '{code}'")[0]

    def _free_trips(self, carrier_id, min_days, max_days, count):
        return [r[0] for r in self.q(f"""
            SELECT t.id FROM tms.trip t
            WHERE t.company_id = '{self.company}' AND t.carrier_id = '{carrier_id}' AND t.shipment_number LIKE 'VNV-H%'
              AND t.planning_date BETWEEN '{self.today - dt.timedelta(days=max_days)}' AND '{self.today - dt.timedelta(days=min_days)}'
              AND EXISTS (SELECT 1 FROM tms.trip_cost c WHERE c.trip_id = t.id AND c.estimated_amount IS NOT NULL)
              AND NOT EXISTS (SELECT 1 FROM tms.carrier_invoice_line l WHERE l.trip_id = t.id)
            ORDER BY t.planning_date DESC, t.shipment_number LIMIT {count}""")]

    def _invoice(self, carrier_code, number, trips, invoice_date, fuel_factor=1.0, extra_stops=0, notes=None):
        carrier_id, ruc = self._carrier(carrier_code)
        serie, seq = number.split("-")
        existing = self.q(f"""SELECT id, status FROM tms.carrier_invoice WHERE company_id = '{self.company}'
                              AND carrier_id = '{carrier_id}' AND invoice_number IN ('{number}', '{serie}-{int(seq)}')""")
        if existing:
            return existing[0][0], existing[0][1], False
        helper = vn.Today.__new__(vn.Today)  # reuse the base runner's line builder (rate components per trip)
        helper.stack, helper.planner = self.stack, self.planner
        lines = []
        for n, trip_id in enumerate(trips):
            lines += helper.invoice_lines(trip_id, fuel_factor, extra_stops if n == 0 else 0)
        if not lines:
            raise vn.ApiError(f"{number}: the trips have no estimated cost components")
        subtotal = round(sum(line["lineAmount"] for line in lines), 2)
        tax = round(subtotal * 0.18, 2)
        view = self.admin("POST", "/settlement/invoices", {
            "carrierId": carrier_id, "invoiceNumber": number, "invoiceDate": invoice_date.isoformat(),
            "currency": "PEN", "totalAmount": round(subtotal + tax, 2), "documentKind": "INVOICE",
            "documentNumber": number, "issuerTaxId": ruc, "subtotalAmount": subtotal, "taxRate": 18.00,
            "taxAmount": tax, "notes": notes, "lines": lines})
        invoice_id = view["id"] if "id" in view else view["invoice"]["id"]
        matched = self.admin("POST", f"/settlement/invoices/{invoice_id}/match", {})
        status = matched.get("status") or matched.get("invoice", {}).get("status")
        return invoice_id, status, True

    def recovered(self):
        specs = [("CEN", "F001-000098", 26, dict(fuel_factor=1.9, notes="Recargo de combustible al 15 % (tarifa 8 %)")),
                 ("ANDINA", "E001-000431", 19, dict(extra_stops=3, notes="Cobra 3 paradas que el viaje no tuvo")),
                 ("RIMAC", "F002-000955", 12, dict(fuel_factor=1.6, notes="Recargo de combustible fuera de tarifa"))]
        for carrier, number, days, extra in specs:
            carrier_id, _ = self._carrier(carrier)
            trips = self._free_trips(carrier_id, days, days + 10, 2)
            if not trips and not self.q(f"SELECT 1 FROM tms.carrier_invoice WHERE company_id='{self.company}' AND invoice_number='{number}'"):
                self.note("recovered", f"{number}: sin viajes libres con costo estimado, omitida")
                continue
            invoice_id, status, created = self._invoice(carrier, number, trips, self.today - dt.timedelta(days=days - 2), **extra)
            detail = self.finance("GET", f"/settlement/invoices/{invoice_id}")
            discrepancies = detail.get("discrepancies") or detail.get("invoice", {}).get("discrepancies") or []
            rejected = 0
            for d in discrepancies:
                if d.get("status") == "OPEN":
                    self.finance("POST", f"/settlement/invoices/{invoice_id}/discrepancies/{d['id']}/resolve",
                                 {"decision": "REJECTED", "notes": "Diferencia rechazada: se cobra según tarifa (demo)"})
                    rejected += 1
            self.note("recovered", f"{number} ({carrier}) {status}{' (nueva)' if created else ''}: "
                                   f"{rejected} diferencias rechazadas")

    def paid(self):
        number = "F002-000940"
        carrier_id, _ = self._carrier("RIMAC")
        trips = self._free_trips(carrier_id, 24, 40, 1)
        if not trips and not self.q(f"SELECT 1 FROM tms.carrier_invoice WHERE company_id='{self.company}' AND invoice_number='{number}'"):
            self.note("payables", f"{number}: sin viaje libre, omitida")
            return
        invoice_id, status, _ = self._invoice("RIMAC", number, trips, self.today - dt.timedelta(days=24))
        if status == "MATCHED":
            self.finance("POST", f"/settlement/invoices/{invoice_id}/approve", {"comment": "Conforme (demo)"})
            status = "APPROVED"
        if status == "APPROVED":
            self.finance("POST", f"/settlement/invoices/{invoice_id}/export", {})
            status = "EXPORTED"
        payable = self.finance("GET", f"/settlement/payables/{invoice_id}")
        if self.q(f"SELECT 1 FROM tms.carrier_payment WHERE company_id='{self.company}' AND carrier_invoice_id='{invoice_id}'"):
            self.note("payables", f"{number}: ya pagada")
            return
        pending = [r for r in self.finance("GET", "/settlement/payables/payment-requests")
                   if r.get("invoiceId") == invoice_id]
        if not pending:
            total = payable.get("openBalance") or payable.get("payableAmount") or payable.get("netAmount")
            self.admin("POST", f"/settlement/payables/{invoice_id}/payment-requests", {
                "paymentReference": "TRF-BCP-" + (self.today - dt.timedelta(days=3)).strftime("%Y%m%d") + "-0940",
                "paidOn": (self.today - dt.timedelta(days=3)).isoformat(), "amount": round(float(total), 2),
                "currency": "PEN"})
            pending = [r for r in self.finance("GET", "/settlement/payables/payment-requests")
                       if r.get("invoiceId") == invoice_id]
        request_id = pending[0]["id"]
        try:
            self.finance("POST", f"/settlement/payables/{invoice_id}/payment-requests/{request_id}/confirm",
                         {"comment": "Transferencia verificada en el banco (demo)"})
            self.note("payables", f"{number}: aprobada, exportada y PAGADA (registró admin@, confirmó finanzas@)")
        except vn.ApiError as failure:
            self.note("payables", f"{number}: pago registrado, confirmación pendiente ({str(failure)[:160]})")

    # --- 3. evidence ---------------------------------------------------------------------------------------
    def evidence(self):
        # A bounded sample, not every delivery: once there is evidence on enough deliveries, a re-run adds none.
        have = int(self.q(f"SELECT count(DISTINCT order_delivery_id) FROM tms.delivery_evidence WHERE company_id = '{self.company}'")[0][0])
        if have >= 14:
            self.note("evidence", f"ya hay evidencias en {have} entregas")
            return
        rows = self.q(f"""
            SELECT d.trip_id, d.id FROM tms.order_delivery d JOIN tms.trip t ON t.id = d.trip_id
            WHERE d.company_id = '{self.company}' AND d.result IN ('DELIVERED', 'PARTIAL')
              AND NOT EXISTS (SELECT 1 FROM tms.delivery_evidence e WHERE e.order_delivery_id = d.id)
              AND (t.planning_date = '{self.today}' OR t.planning_date >= '{self.today - dt.timedelta(days=3)}')
            ORDER BY t.planning_date DESC, d.recorded_at DESC LIMIT {14 - have}""")
        added = 0
        for n, (trip_id, delivery_id) in enumerate(rows):
            base = f"/planning/trips/{trip_id}/deliveries/{delivery_id}/evidence"
            post_multipart(self.tower, base, {"evidenceType": "PHOTO"}, f"pod-{n + 1}.png", pod_photo(n), "image/png")
            post_multipart(self.tower, base, {"evidenceType": "SIGNATURE"}, f"firma-{n + 1}.png", signature(n), "image/png")
            added += 1
        self.note("evidence", f"foto + firma en {added} entregas")

    # --- 4. cash on delivery -------------------------------------------------------------------------------
    def cod(self):
        rows = self.q(f"""
            SELECT a.order_id, s.trip_id, s.id, coalesce(d.result, ''), o.order_number
            FROM tms.trip t JOIN tms.trip_stop s ON s.trip_id = t.id
            JOIN tms.trip_order_assignment a ON a.trip_id = t.id AND a.status = 'ACTIVE'
            JOIN tms.transport_order o ON o.id = a.order_id AND o.destination_id = s.destination_id
            LEFT JOIN tms.order_delivery d ON d.trip_id = t.id AND d.order_id = a.order_id
            WHERE t.company_id = '{self.company}' AND t.planning_date = '{self.today}' AND t.status = 'IN_TRANSIT'
            ORDER BY t.shipment_number, s.sequence LIMIT 12""")
        terms = collected = 0
        for n, (order_id, trip_id, stop_id, result, number) in enumerate(rows):
            amount = round(180 + (n * 73) % 520 + 0.5 * (n % 2), 2)
            if not self.q(f"SELECT 1 FROM tms.order_cash_on_delivery WHERE order_id = '{order_id}'"):
                try:
                    self.planner("PUT", f"/orders/{order_id}/cash-on-delivery", {
                        "currency": "PEN", "amount": amount, "acceptedMethods": ["CASH", "YAPE_PLIN", "TRANSFER"],
                        "notes": "Cobrar al entregar (demo)"})
                    terms += 1
                except vn.ApiError as failure:
                    self.note("cod", f"{number}: términos no aceptados ({str(failure)[:140]})")
                    continue
            if result in ("DELIVERED", "PARTIAL") and not self.q(
                    f"SELECT 1 FROM tms.cod_collection WHERE order_id = '{order_id}'"):
                method = ("CASH", "YAPE_PLIN", "TRANSFER")[n % 3]
                try:
                    self.admin("POST", f"/cash-on-delivery/trips/{trip_id}/stops/{stop_id}/orders/{order_id}/collections", {
                        "method": method, "amount": amount, "currency": "PEN",
                        "reference": None if method == "CASH" else f"OP-{self.today:%m%d}-{n + 101}",
                        "notes": "Cobrado en la entrega (demo)",
                        "collectedAt": dt.datetime.now(LIMA).replace(microsecond=0).isoformat()})
                    collected += 1
                except vn.ApiError as failure:
                    self.note("cod", f"{number}: cobro no registrado ({str(failure)[:140]})")
        self.note("cod", f"{terms} pedidos con cobro contra entrega, {collected} cobros registrados")
        # The cash hand-over of one trip with collections: recorded by admin@, confirmed by finanzas@ (four eyes).
        trips = self.q(f"""SELECT c.trip_id, round(sum(c.amount), 2) FROM tms.cod_collection c
                           WHERE c.company_id = '{self.company}' AND c.currency = 'PEN'
                             AND NOT EXISTS (SELECT 1 FROM tms.cod_handover h WHERE h.trip_id = c.trip_id)
                           GROUP BY c.trip_id ORDER BY 2 DESC LIMIT 1""")
        if trips and not self.q(f"SELECT 1 FROM tms.cod_handover WHERE company_id = '{self.company}' LIMIT 1"):
            trip_id, total = trips[0]
            try:
                self.admin("POST", f"/cash-on-delivery/trips/{trip_id}/handovers", {
                    "currency": "PEN", "handedAmount": float(total), "notes": "Rendición del conductor en caja (demo)"})
            except vn.ApiError as failure:
                self.note("cod", f"rendición: {str(failure)[:200]}")
        for handover_id, version, amount in self.q(f"""SELECT id, version, handed_amount FROM tms.cod_handover
                                                      WHERE company_id = '{self.company}' AND status = 'PENDING'"""):
            try:
                self.finance("POST", f"/cash-on-delivery/handovers/{handover_id}/confirm", {"version": int(version)})
                self.note("cod", f"rendición de S/ {amount} confirmada con cuatro ojos (admin@ registra, finanzas@ confirma)")
            except vn.ApiError as failure:
                self.note("cod", f"rendición: {str(failure)[:200]}")

    # --- 5. dock appointments ----------------------------------------------------------------------------------
    def docks(self):
        resources = self.q(f"""
            SELECT r.id, l.code, r.code FROM tms.location_resource r JOIN tms.location l ON l.id = r.location_id
            WHERE r.company_id = '{self.company}' AND r.active ORDER BY l.code, r.code""")
        if not resources:
            self.note("docks", "sin recursos de muelle, omitido")
            return
        trips = self.q(f"""SELECT t.id, t.shipment_number FROM tms.trip t WHERE t.company_id = '{self.company}'
                           AND t.planning_date = '{self.today}' AND t.shipment_number NOT LIKE 'VNV-H%'
                           ORDER BY t.shipment_number LIMIT 6""")
        slots = [(0, "13:00", "PICKUP"), (0, "14:00", "PICKUP"), (0, "15:30", "DELIVERY"), (0, "16:30", "PICKUP"),
                 (1, "07:00", "PICKUP"), (1, "08:00", "PICKUP"), (1, "09:30", "DELIVERY"), (1, "11:00", "PICKUP")]
        made = 0
        for n, (day, hhmm, purpose) in enumerate(slots):
            resource_id, location, code = resources[n % len(resources)]
            reference = f"CITA-VN-{(self.today + dt.timedelta(days=day)):%Y%m%d}-{n + 1:02d}"
            if self.q(f"SELECT 1 FROM tms.appointment WHERE company_id = '{self.company}' AND reference = '{reference}'"):
                continue
            h, m = map(int, hhmm.split(":"))
            start = dt.datetime.combine(self.today + dt.timedelta(days=day), dt.time(h, m), LIMA)
            body = {"resourceId": resource_id, "purpose": purpose, "windowStart": start.isoformat(),
                    "windowEnd": (start + dt.timedelta(minutes=45)).isoformat(), "reference": reference,
                    "notes": "Carga programada (demo)" if purpose == "PICKUP" else "Devolución de envases (demo)"}
            if day == 0 and n < len(trips) and purpose == "PICKUP":
                body["tripId"] = trips[n][0]
            try:
                view = self.planner("POST", "/appointments", body)
            except vn.ApiError:
                body.pop("tripId", None)
                view = self.planner("POST", "/appointments", body)
            if n % 3 != 2:
                try:
                    self.planner("POST", f"/appointments/{view['id']}/confirm", {})
                except vn.ApiError:
                    pass
            made += 1
        self.note("docks", f"{made} citas de muelle (hoy y mañana) en {len(resources)} recursos")

    # --- 6. work assignments --------------------------------------------------------------------------------
    def workdays(self):
        rows = self.q(f"""SELECT t.vehicle_id, t.driver_id, array_to_string(array_agg(t.id), ','), min(t.shipment_number)
                          FROM tms.trip t WHERE t.company_id = '{self.company}' AND t.planning_date = '{self.today}'
                            AND t.vehicle_id IS NOT NULL AND t.driver_id IS NOT NULL AND t.status <> 'CANCELLED'
                          GROUP BY t.vehicle_id, t.driver_id""")
        made = 0
        for vehicle_id, driver_id, trip_ids, shipment in rows:
            if self.q(f"""SELECT 1 FROM tms.work_assignment WHERE company_id = '{self.company}'
                          AND operational_date = '{self.today}' AND vehicle_id = '{vehicle_id}'"""):
                continue
            try:
                view = self.planner("POST", "/fleet/work-assignments", {
                    "operationalDate": self.today.isoformat(), "vehicleId": vehicle_id, "driverId": driver_id,
                    "notes": "Jornada del día (demo)", "tripIds": trip_ids.split(",")})
                try:
                    self.planner("POST", f"/fleet/work-assignments/{view['id']}/confirm", {})
                except vn.ApiError:
                    pass
                made += 1
            except vn.ApiError as failure:
                self.note("workdays", f"{shipment}: {str(failure)[:140]}")
        self.note("workdays", f"{made} días de trabajo")

    # --- 7. own fleet cost profiles --------------------------------------------------------------------------
    def ownfleet(self):
        types = self.q(f"SELECT id, code FROM tms.vehicle_type WHERE company_id = '{self.company}' ORDER BY code")
        made = 0
        for n, (type_id, code) in enumerate(types):
            if self.q(f"""SELECT 1 FROM tms.own_fleet_cost_profile WHERE company_id = '{self.company}'
                          AND vehicle_type_id = '{type_id}'"""):
                continue
            size = 1 + n
            self.admin("POST", "/costing/own-fleet/profiles", {
                "vehicleTypeId": type_id, "currency": "PEN", "effectiveFrom": f"{self.today.year}-01-01",
                "fixedTripAmount": 45 + 15 * size, "fuelPerKm": round(0.85 + 0.25 * size, 2),
                "driverPerHour": 14.5, "vehiclePerHour": round(6 + 3 * size, 2),
                "maintenancePerKm": round(0.18 + 0.06 * size, 2), "depreciationPerKm": round(0.22 + 0.08 * size, 2),
                "tollAmount": 12.5, "notes": f"Perfil de costo {code} (demo, cifras ficticias)"})
            made += 1
        self.note("ownfleet", f"{made} perfiles de costo de flota propia")

    # --- 8. holds ----------------------------------------------------------------------------------------------
    def holds(self):
        if self.q(f"SELECT 1 FROM tms.order_hold WHERE company_id = '{self.company}' LIMIT 1"):
            self.note("holds", "ya existe una retención")
            return
        row = self.q(f"""SELECT o.id, o.order_number FROM tms.transport_order o
                         WHERE o.company_id = '{self.company}' AND o.status = 'READY_FOR_PLANNING'
                           AND o.service_date > '{self.today}' AND o.priority <> 'URGENT'
                         ORDER BY o.order_number LIMIT 1""") or self.q(
                      f"""SELECT o.id, o.order_number FROM tms.transport_order o
                          WHERE o.company_id = '{self.company}' AND o.status = 'READY_FOR_PLANNING' AND o.priority <> 'URGENT'
                          ORDER BY o.order_number DESC LIMIT 1""")
        if not row:
            self.note("holds", "sin pedido liberado, omitido")
            return
        order_id, number = row[0]
        self.planner("POST", f"/orders/{order_id}/holds", {
            "holdType": "COMMERCIAL", "reasonCode": "CREDITO-VENCIDO",
            "reason": "Cliente con crédito vencido: confirmar con cobranzas antes de despachar (demo)", "blocking": False})
        self.note("holds", f"retención comercial (aviso, no bloquea) en {number}")


STEPS = ["value", "recovered", "paid", "evidence", "cod", "docks", "workdays", "ownfleet", "holds"]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--target", choices=["remote"], required=True)
    parser.add_argument("--api-base", required=True)
    parser.add_argument("--supabase-url", required=True)
    parser.add_argument("--i-understand-this-writes-to-a-shared-environment", action="store_true", dest="ack")
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--only", help="comma-separated steps: " + ",".join(STEPS))
    args = parser.parse_args()
    if not args.ack:
        sys.exit("REFUSED: --i-understand-this-writes-to-a-shared-environment is required.")
    stack = vn.remote_stack(args)
    password, _ = vn.remote_password(False)
    if not password:
        sys.exit("REFUSED: run valle_norte_demo.py first (no demo password).")
    today = dt.datetime.now(LIMA).date()
    steps = args.only.split(",") if args.only else STEPS
    vn.say(f"== enriquecer {COMPANY_CODE} ({today}) - pasos: {', '.join(steps)}")
    verdicts = sql_guard.check(VALUE_SQL)
    vn.say(f"  guardia del SQL de «Valor generado»: ACEPTADO ({'; '.join(v.summary for v in verdicts)})")
    if args.dry_run:
        vn.say("  --dry-run: nada escrito")
        return
    run = Enrich(stack, args.api_base, password, today)
    for step in steps:
        try:
            getattr(run, step)()
        except (vn.ApiError, sql_guard.GuardRefusal, IndexError, KeyError, TypeError, ValueError) as failure:
            run.note(step, f"FALLÓ: {str(failure)[:300]}")
    vn.say("== resumen")
    for module, lines in run.report.items():
        vn.say(f"  {module}: " + " | ".join(lines))


if __name__ == "__main__":
    main()
