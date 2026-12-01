-- Scale dataset for one company (workstream E2, docs/performance/SCALE_10K_2026-12.md).
--
-- Loaded by com.ebim.tms.performance.ScaleDataset, never by Flyway: this is TEST DATA for a
-- throwaway database (Testcontainers or a loopback container), not schema. Statements are separated
-- by a line holding only `-- @@`. Placeholders, substituted by the loader from test constants only:
--   {{C}} company id      {{P}} code prefix (one capital letter)   {{N}} orders per day
--   {{DAYS}} days of history ending today (inclusive)            {{TODAY}} today in America/Lima
--   {{U}} the app_user that plays every actor column            {{V}} vehicles (one trip per vehicle per day)
--   {{L}} customer locations                                     {{SEED}} 0..1 seed for setseed()
--
-- Shape per operating day: {{V}} trips (one per vehicle, uq_trip_vehicle_active_planning_date), 2%
-- extra cancelled trips, {{N}} orders of which 97% are assigned (one order per stop, ~N/V stops per
-- trip) and 3% cancelled. History is closed (COMPLETED/DELIVERED); today is live (IN_TRANSIT trips
-- with ETAs and a position trail, confirmed and ready trips, a completed tenth); tomorrow holds the
-- planning pool (N orders READY_FOR_PLANNING / NOT_READY). Everything is set-based (INSERT ...
-- SELECT generate_series) so the whole load is a few statements per table.

SELECT setseed({{SEED}})
-- @@
INSERT INTO tms.company_settings (company_id, ai_enabled, fiscal_country, cost_allocation_basis)
VALUES ('{{C}}', true, 'PE', NULL)
ON CONFLICT (company_id) DO UPDATE SET ai_enabled = true
-- @@
INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type, tax_id_value, payment_terms_days)
SELECT '{{C}}', '{{P}}-CAR-' || g, 'Carrier {{P}} ' || g, 'RUC',
       '20' || lpad((ascii('{{P}}') * 1000 + g)::text, 9, '0'), 30
FROM generate_series(1, 15) g
-- @@
INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg, max_volume_m3, max_pallets,
                              emission_factor_kg_co2e_per_km)
SELECT '{{C}}', '{{P}}-VT' || g, 'Type ' || g, 4000 + g * 3000, 20 + g * 10, 8 + g * 4, 0.6 + g * 0.1
FROM generate_series(1, 5) g
-- @@
INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id, vehicle_type_id)
SELECT '{{C}}', '{{P}}-V' || lpad(g::text, 4, '0'), '{{P}}' || lpad(g::text, 5, '0'),
       c.ids[1 + g % 15], t.ids[1 + g % 5]
FROM generate_series(1, {{V}}) g,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.carrier WHERE company_id = '{{C}}') c,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.vehicle_type WHERE company_id = '{{C}}') t
-- @@
INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type, document_number,
                        license_number, license_expires_on, carrier_id, phone)
SELECT '{{C}}', '{{P}}-D' || lpad(g::text, 4, '0'), 'Driver', '{{P}}' || g, 'DNI',
       lpad((ascii('{{P}}') * 100000 + g)::text, 8, '0'), 'Q' || lpad(g::text, 8, '0'),
       DATE '{{TODAY}}' + (g % 400), c.ids[1 + g % 15], '+51900' || lpad(g::text, 6, '0')
FROM generate_series(1, {{V}}) g,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.carrier WHERE company_id = '{{C}}') c
-- @@
INSERT INTO tms.location (company_id, code, name, location_type, country, time_zone, latitude, longitude,
                          geo_source, service_time_minutes, address, district)
SELECT '{{C}}', '{{P}}-ORG-' || g, 'Warehouse {{P}} ' || g, 'WAREHOUSE', 'PE', 'America/Lima',
       lat, lon, 'MANUAL', 30,
       'Av. Almacen ' || g, 'Lurin'
FROM (SELECT g, round((-12.20 + g * 0.02)::numeric, 6) lat, round((-76.90 + g * 0.01)::numeric, 6) lon
      FROM generate_series(1, 5) g) s
-- @@
INSERT INTO tms.location (company_id, code, name, location_type, country, time_zone, latitude, longitude,
                          geo_source, service_time_minutes, address, district, contact_phone,
                          geofence_radius_m)
SELECT '{{C}}', '{{P}}-L' || lpad(g::text, 5, '0'), 'Customer {{P}} ' || g, 'CUSTOMER', 'PE', 'America/Lima',
       lat, lon, 'MANUAL', 10 + g % 20,
       'Calle ' || g, 'District ' || (g % 43), '+5101' || lpad(g::text, 7, '0'), 150
FROM (SELECT g, round((-12.25 + random() * 0.40)::numeric, 6) lat, round((-77.15 + random() * 0.30)::numeric, 6) lon
      FROM generate_series(1, {{L}}) g) s
-- @@
INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, status, confirmed_at, confirmed_by)
SELECT '{{C}}', '{{P}}-PL-' || to_char(d, 'YYYYMMDD') || '-' || o, org.ids[o], d::date, 'CONFIRMED',
       (d::date + time '05:00') AT TIME ZONE 'America/Lima' - interval '1 day', '{{U}}'
FROM generate_series(DATE '{{TODAY}}' - ({{DAYS}} - 1), DATE '{{TODAY}}', interval '1 day') d,
     generate_series(1, 5) o,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'WAREHOUSE') org
-- @@
-- One trip per vehicle per day (trip_number = vehicle number, unique inside its run), on the run of
-- origin (v % 5) + 1. Today's trips are live relative to now(); history is closed.
CREATE TEMP TABLE perf_trip ON COMMIT PRESERVE ROWS AS
SELECT gen_random_uuid() AS id, d::date AS d, v,
       CASE WHEN d::date < DATE '{{TODAY}}' THEN 'COMPLETED'
            WHEN v % 10 = 0 THEN 'COMPLETED'
            WHEN v % 10 IN (1, 2) THEN 'CONFIRMED'
            WHEN v % 10 = 3 THEN 'READY_FOR_DISPATCH'
            ELSE 'IN_TRANSIT' END AS status,
       CASE WHEN d::date < DATE '{{TODAY}}' THEN (d::date + time '07:05') AT TIME ZONE 'America/Lima'
            ELSE now() - interval '150 minutes' END AS departed_at,
       (v * 7) % 25 AS done_stops
FROM generate_series(DATE '{{TODAY}}' - ({{DAYS}} - 1), DATE '{{TODAY}}', interval '1 day') d,
     generate_series(1, {{V}}) v
-- @@
INSERT INTO tms.trip (id, company_id, planning_run_id, planning_date, trip_number, shipment_number, vehicle_id,
                      carrier_id, driver_id, status, planned_departure_at, snapshot_max_weight_kg,
                      snapshot_max_volume_m3, snapshot_max_pallets, capacity_snapshot_at, confirmed_at, confirmed_by,
                      ready_at, ready_by, actual_departure_at, dispatched_by, dispatch_source,
                      actual_completion_at, completed_by, sequence_source, sequence_changed_at,
                      sequence_baseline_km, sequence_result_km)
SELECT t.id, '{{C}}', pr.id, t.d, t.v, '{{P}}-SH-' || to_char(t.d, 'YYYYMMDD') || '-' || lpad(t.v::text, 4, '0'),
       ve.id, ve.carrier_id, dr.id, t.status, t.departed_at - interval '5 minutes',
       vt.max_weight_kg, vt.max_volume_m3, vt.max_pallets, t.departed_at - interval '3 hours',
       t.departed_at - interval '3 hours', '{{U}}',
       CASE WHEN t.status <> 'CONFIRMED' THEN t.departed_at - interval '30 minutes' END,
       CASE WHEN t.status <> 'CONFIRMED' THEN '{{U}}'::uuid END,
       CASE WHEN t.status IN ('IN_TRANSIT', 'COMPLETED') THEN t.departed_at END,
       CASE WHEN t.status IN ('IN_TRANSIT', 'COMPLETED') THEN '{{U}}'::uuid END,
       CASE WHEN t.status IN ('IN_TRANSIT', 'COMPLETED') THEN 'OPERATOR' END,
       CASE WHEN t.status = 'COMPLETED' THEN least(t.departed_at + interval '9 hours', now() - interval '5 minutes') END,
       CASE WHEN t.status = 'COMPLETED' THEN '{{U}}'::uuid END,
       CASE WHEN t.v % 3 = 0 THEN 'OPTIMIZED' END,
       CASE WHEN t.v % 3 = 0 THEN t.departed_at - interval '4 hours' END,
       CASE WHEN t.v % 3 = 0 THEN 120 + t.v % 40 END,
       CASE WHEN t.v % 3 = 0 THEN 100 + t.v % 30 END
FROM perf_trip t
JOIN tms.planning_run pr ON pr.company_id = '{{C}}' AND pr.planning_date = t.d
     AND pr.plan_number = '{{P}}-PL-' || to_char(t.d, 'YYYYMMDD') || '-' || (t.v % 5 + 1)
JOIN tms.vehicle ve ON ve.company_id = '{{C}}' AND ve.code = '{{P}}-V' || lpad(t.v::text, 4, '0')
JOIN tms.vehicle_type vt ON vt.id = ve.vehicle_type_id
JOIN tms.driver dr ON dr.company_id = '{{C}}' AND dr.code = '{{P}}-D' || lpad(t.v::text, 4, '0')
-- @@
-- 2% cancelled trips beside the active ones (the unique index ignores CANCELLED).
INSERT INTO tms.trip (company_id, planning_run_id, planning_date, trip_number, shipment_number, status,
                      cancelled_at, cancelled_by, cancel_reason)
SELECT '{{C}}', pr.id, pr.planning_date, 9000 + g, pr.plan_number || '-X' || g,
       'CANCELLED', (pr.planning_date + time '06:00') AT TIME ZONE 'America/Lima', '{{U}}', 'perf: replanned'
FROM tms.planning_run pr, generate_series(1, greatest(1, {{V}} / 50 / 5)) g
WHERE pr.company_id = '{{C}}'
-- @@
-- The orders of every operating day: index i in 0..N-1; the first 97% ride trip (i % V) + 1 at stop
-- sequence i / V + 1, the rest are cancelled. Destination is unique per trip by construction.
CREATE TEMP TABLE perf_order ON COMMIT PRESERVE ROWS AS
SELECT gen_random_uuid() AS id, gen_random_uuid() AS stop_id, d::date AS d, i,
       (i < ({{N}} * 97) / 100) AS assigned,
       1 + i % {{V}} AS v, 1 + i / {{V}} AS seq,
       (50 + (i * 37) % 450)::numeric AS weight, round((0.2 + ((i * 13) % 180) / 100.0)::numeric, 3) AS volume,
       (1 + i % 3)::numeric AS pallets,
       (i % 10 = 0) AS tight_window
FROM generate_series(DATE '{{TODAY}}' - ({{DAYS}} - 1), DATE '{{TODAY}}', interval '1 day') d,
     generate_series(0, {{N}} - 1) i
-- @@
ALTER TABLE perf_order ADD COLUMN trip_id uuid, ADD COLUMN trip_status text, ADD COLUMN departed_at timestamptz,
    ADD COLUMN done_stops int, ADD COLUMN destination_id uuid, ADD COLUMN origin_id uuid, ADD COLUMN order_status text,
    ADD COLUMN stop_status text
-- @@
UPDATE perf_order o
SET trip_id = t.id, trip_status = t.status, departed_at = t.departed_at, done_stops = t.done_stops,
    destination_id = loc.ids[1 + ((o.v * 37 + o.seq) % {{L}})],
    origin_id = org.ids[o.v % 5 + 1]
FROM perf_trip t,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'CUSTOMER') loc,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'WAREHOUSE') org
WHERE t.d = o.d AND t.v = o.v
-- @@
UPDATE perf_order SET
    stop_status = CASE WHEN NOT assigned THEN NULL
                       WHEN trip_status = 'COMPLETED' THEN 'COMPLETED'
                       WHEN trip_status = 'IN_TRANSIT' AND seq <= done_stops THEN 'COMPLETED'
                       WHEN trip_status = 'IN_TRANSIT' AND seq = done_stops + 1 THEN 'ARRIVED'
                       ELSE 'PENDING' END,
    order_status = CASE WHEN NOT assigned THEN 'CANCELLED'
                        WHEN trip_status = 'COMPLETED' OR (trip_status = 'IN_TRANSIT' AND seq <= done_stops) THEN
                            CASE WHEN i % 100 = 7 THEN 'PARTIALLY_DELIVERED' WHEN i % 100 = 13 THEN 'DELIVERY_FAILED'
                                 ELSE 'DELIVERED' END
                        WHEN trip_status = 'IN_TRANSIT' THEN 'IN_EXECUTION'
                        ELSE 'PLANNED' END
-- @@
INSERT INTO tms.transport_order (id, company_id, order_number, origin_id, destination_id, customer_name,
                                 customer_reference, service_date, priority, requested_window_start,
                                 requested_window_end, status, cancel_reason, total_weight_kg, total_volume_m3,
                                 total_pallets, planning_volume_m3, allocated_weight_kg, allocated_volume_m3,
                                 allocated_pallets, created_by, created_at)
SELECT o.id, '{{C}}', '{{P}}' || to_char(o.d, 'YYYYMMDD') || '-' || lpad(o.i::text, 6, '0'),
       coalesce(o.origin_id, org.ids[o.v % 5 + 1]), coalesce(o.destination_id, loc.ids[1 + o.i % {{L}}]),
       'Customer ' || (o.i % 900), 'PO-' || o.i, o.d,
       CASE WHEN o.i % 50 = 0 THEN 'URGENT' WHEN o.i % 10 = 0 THEN 'HIGH' ELSE 'NORMAL' END,
       time '08:00', CASE WHEN o.tight_window THEN time '12:00' ELSE time '18:00' END,
       o.order_status, CASE WHEN o.order_status = 'CANCELLED' THEN 'perf: customer cancelled' END,
       o.weight, o.volume, o.pallets, o.volume,
       CASE WHEN o.assigned THEN o.weight ELSE 0 END, CASE WHEN o.assigned THEN o.volume ELSE 0 END,
       CASE WHEN o.assigned THEN o.pallets ELSE 0 END, '{{U}}',
       (o.d - 1 + time '16:00') AT TIME ZONE 'America/Lima'
FROM perf_order o,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'CUSTOMER') loc,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'WAREHOUSE') org
-- @@
-- Tomorrow's planning pool: released and not yet released orders, no trip.
INSERT INTO tms.transport_order (company_id, order_number, origin_id, destination_id, customer_name, service_date,
                                 status, total_weight_kg, total_volume_m3, total_pallets, planning_volume_m3,
                                 requested_window_start, requested_window_end, created_by)
SELECT '{{C}}', '{{P}}' || to_char(DATE '{{TODAY}}' + 1, 'YYYYMMDD') || '-' || lpad(i::text, 6, '0'),
       org.ids[i % 5 + 1], loc.ids[1 + (i * 7) % {{L}}], 'Customer ' || (i % 900), DATE '{{TODAY}}' + 1,
       CASE WHEN i % 5 = 0 THEN 'NOT_READY' ELSE 'READY_FOR_PLANNING' END,
       50 + (i * 37) % 450, round((0.2 + ((i * 13) % 180) / 100.0)::numeric, 3), 1 + i % 3,
       round((0.2 + ((i * 13) % 180) / 100.0)::numeric, 3), time '08:00', time '18:00', '{{U}}'
FROM generate_series(0, {{N}} - 1) i,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'CUSTOMER') loc,
     (SELECT array_agg(id ORDER BY code) ids FROM tms.location WHERE company_id = '{{C}}' AND location_type = 'WAREHOUSE') org
-- @@
-- Two lines per order (history and pool alike).
INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description, quantity, uom,
                                      unit_weight_kg, line_weight_kg, line_volume_m3, pallet_quantity)
SELECT o.id, l, 'MAT-' || (abs(hashtext(o.order_number)) % 2000 + l), 'Material ' || l, 10 * l, 'UN',
       round(o.total_weight_kg / (20 * l), 3) + 0.001, round(o.total_weight_kg / 2, 3), round(o.total_volume_m3 / 2, 3), 0
FROM tms.transport_order o, generate_series(1, 2) l
WHERE o.company_id = '{{C}}'
-- @@
INSERT INTO tms.trip_stop (id, trip_id, company_id, destination_id, sequence, service_window_start, service_window_end,
                           execution_status, actual_arrival_at, service_started_at, actual_departure_at,
                           eta_arrival_at, eta_departure_at, eta_source, eta_calculated_at, eta_misses_window)
SELECT o.stop_id, o.trip_id, '{{C}}', o.destination_id, o.seq, time '08:00',
       CASE WHEN o.tight_window THEN time '12:00' ELSE time '18:00' END,
       o.stop_status,
       CASE WHEN o.stop_status IN ('COMPLETED', 'ARRIVED') THEN o.departed_at + o.seq * interval '4 minutes' END,
       CASE WHEN o.stop_status = 'COMPLETED' THEN o.departed_at + o.seq * interval '4 minutes' + interval '1 minute' END,
       CASE WHEN o.stop_status = 'COMPLETED' THEN o.departed_at + o.seq * interval '4 minutes' + interval '3 minutes' END,
       CASE WHEN o.stop_status = 'PENDING' AND o.trip_status = 'IN_TRANSIT' THEN now() + (o.seq - o.done_stops) * interval '12 minutes' END,
       CASE WHEN o.stop_status = 'PENDING' AND o.trip_status = 'IN_TRANSIT' THEN now() + (o.seq - o.done_stops) * interval '12 minutes' + interval '10 minutes' END,
       CASE WHEN o.stop_status = 'PENDING' AND o.trip_status = 'IN_TRANSIT' THEN 'MEASURED_ROUTE' END,
       CASE WHEN o.stop_status = 'PENDING' AND o.trip_status = 'IN_TRANSIT' THEN now() - interval '5 minutes' END,
       (o.stop_status = 'PENDING' AND o.trip_status = 'IN_TRANSIT' AND o.tight_window)
FROM perf_order o
WHERE o.assigned
-- @@
INSERT INTO tms.trip_order_assignment (company_id, trip_id, order_id, whole_order, status, assigned_weight_kg,
                                       assigned_volume_m3, assigned_pallets, assigned_by, assigned_at)
SELECT '{{C}}', o.trip_id, o.id, true, 'ACTIVE', o.weight, o.volume, o.pallets, '{{U}}', o.departed_at - interval '4 hours'
FROM perf_order o
WHERE o.assigned
-- @@
INSERT INTO tms.order_delivery (company_id, trip_id, trip_stop_id, order_id, result, delivered_at, receiver_name,
                                notes, source, actor_app_user_id, recorded_at)
SELECT '{{C}}', o.trip_id, o.stop_id, o.id,
       CASE o.order_status WHEN 'PARTIALLY_DELIVERED' THEN 'PARTIAL' WHEN 'DELIVERY_FAILED' THEN 'FAILED' ELSE 'DELIVERED' END,
       CASE WHEN o.order_status <> 'DELIVERY_FAILED' THEN o.departed_at + o.seq * interval '4 minutes' + interval '2 minutes' END,
       CASE WHEN o.order_status <> 'DELIVERY_FAILED' THEN 'Receiver ' || o.i END,
       CASE WHEN o.order_status <> 'DELIVERED' THEN 'perf: shortfall' END,
       'OPERATOR', '{{U}}', o.departed_at + o.seq * interval '4 minutes' + interval '2 minutes'
FROM perf_order o
WHERE o.stop_status = 'COMPLETED'
-- @@
INSERT INTO tms.transport_event (company_id, trip_id, trip_stop_id, event_type, event_time, source, actor_app_user_id)
SELECT '{{C}}', o.trip_id, o.stop_id, e.event_type,
       o.departed_at + o.seq * interval '4 minutes' + e.offset_minutes * interval '1 minute', 'OPERATOR', '{{U}}'
FROM perf_order o
CROSS JOIN (VALUES ('ARRIVED_AT_STOP', 0), ('DELIVERY_RECORDED', 2), ('STOP_COMPLETED', 3)) e(event_type, offset_minutes)
WHERE o.stop_status = 'COMPLETED' OR (o.stop_status = 'ARRIVED' AND e.event_type = 'ARRIVED_AT_STOP')
-- @@
INSERT INTO tms.transport_event (company_id, trip_id, event_type, event_time, source, actor_app_user_id)
SELECT '{{C}}', t.id, e.event_type, e.at, 'OPERATOR', '{{U}}'
FROM tms.trip t
CROSS JOIN LATERAL (VALUES ('TRIP_CONFIRMED', t.confirmed_at), ('TRIP_READY', t.ready_at),
                           ('TRIP_DISPATCHED', t.actual_departure_at), ('TRIP_COMPLETED', t.actual_completion_at)) e(event_type, at)
WHERE t.company_id = '{{C}}' AND e.at IS NOT NULL
-- @@
-- Position trail: every 10 minutes over a closed trip's nine hours, every minute since departure
-- for today's trips on the road.
INSERT INTO tms.tracking_position (company_id, trip_id, occurred_at, received_at, latitude, longitude, speed_kph,
                                   heading_degrees, provider, external_vehicle_reference)
SELECT '{{C}}', t.id, ts, ts + interval '3 seconds',
       round((-12.20 + ((t.v * 31 + k) % 400) / 1000.0)::numeric, 6), round((-77.10 + ((t.v * 17 + k * 3) % 300) / 1000.0)::numeric, 6),
       20 + (k % 40), (k * 7) % 360, 'perf-sim', '{{P}}' || lpad(t.v::text, 5, '0')
FROM perf_trip t
CROSS JOIN LATERAL generate_series(0, CASE WHEN t.d < DATE '{{TODAY}}' THEN 53
                                           WHEN t.status IN ('IN_TRANSIT', 'COMPLETED') THEN 139 ELSE -1 END) k
CROSS JOIN LATERAL (SELECT t.departed_at + k * CASE WHEN t.d = DATE '{{TODAY}}' THEN interval '1 minute'
                                                     ELSE interval '10 minutes' END AS ts) x
-- @@
INSERT INTO tms.trip_exception (company_id, trip_id, exception_type, status, reported_at, reported_by, notes,
                                resolved_at, resolved_by, resolution_notes)
SELECT '{{C}}', t.id, CASE WHEN t.v % 2 = 0 THEN 'TRAFFIC_DELAY' ELSE 'VEHICLE_BREAKDOWN' END,
       CASE WHEN t.d < DATE '{{TODAY}}' THEN 'RESOLVED' ELSE 'OPEN' END,
       t.departed_at + interval '1 hour', '{{U}}', 'perf: reported',
       CASE WHEN t.d < DATE '{{TODAY}}' THEN t.departed_at + interval '2 hours' END,
       CASE WHEN t.d < DATE '{{TODAY}}' THEN '{{U}}'::uuid END,
       CASE WHEN t.d < DATE '{{TODAY}}' THEN 'perf: resolved' END
FROM perf_trip t
WHERE t.v % 50 = 7 AND t.status IN ('IN_TRANSIT', 'COMPLETED')
-- @@
INSERT INTO tms.notification (company_id, type, severity, entity_type, entity_id, entity_label, dedupe_key,
                              occurred_at, read_at, read_by)
SELECT '{{C}}', CASE WHEN t.v % 3 = 0 THEN 'TRIP_DELAYED' WHEN t.v % 3 = 1 THEN 'TRIP_COMPLETED' ELSE 'TRIP_DISPATCHED' END,
       CASE WHEN t.v % 3 = 0 THEN 'WARNING' ELSE 'INFO' END, 'TRIP', t.id, '{{P}}-SH-' || t.v,
       'perf:' || t.id, t.departed_at + interval '30 minutes',
       CASE WHEN t.d < DATE '{{TODAY}}' THEN t.departed_at + interval '2 hours' END,
       CASE WHEN t.d < DATE '{{TODAY}}' THEN '{{U}}'::uuid END
FROM perf_trip t
WHERE t.v % 2 = 0 AND t.status IN ('IN_TRANSIT', 'COMPLETED')
-- @@
INSERT INTO tms.trip_message (company_id, trip_id, author_app_user_id, author_side, body, sent_at, read_at,
                              idempotency_key)
SELECT '{{C}}', t.id, '{{U}}', CASE WHEN m = 1 THEN 'OFFICE' ELSE 'CARRIER' END, 'perf message ' || m,
       t.departed_at + m * interval '20 minutes',
       CASE WHEN m = 2 AND t.v % 2 = 0 THEN NULL ELSE t.departed_at + m * interval '25 minutes' END,
       'perf-' || t.id || '-' || m
FROM perf_trip t, generate_series(1, 2) m
WHERE t.status = 'IN_TRANSIT' OR (t.status = 'COMPLETED' AND t.v % 10 = 0)
-- @@
INSERT INTO tms.trip_cost (company_id, trip_id, currency, planning_date, actual_amount, actual_recorded_at,
                           actual_recorded_by)
SELECT '{{C}}', t.id, 'PEN', t.d, 360 + t.v % 210, t.departed_at + interval '1 day', '{{U}}'
FROM perf_trip t
WHERE t.d < DATE '{{TODAY}}'
-- @@
-- One invoice per carrier per closed day, one line per trip it covers.
INSERT INTO tms.carrier_invoice (company_id, carrier_id, invoice_number, invoice_date, currency, total_amount, status,
                                 received_at)
SELECT '{{C}}', c.id, 'F001-' || to_char(d, 'YYYYMMDD'), d::date + 1, 'PEN', 0,
       CASE WHEN d::date < DATE '{{TODAY}}' - 14 THEN 'APPROVED' WHEN d::date < DATE '{{TODAY}}' - 3 THEN 'MATCHED' ELSE 'RECEIVED' END,
       (d::date + 1 + time '10:00') AT TIME ZONE 'America/Lima'
FROM tms.carrier c, generate_series(DATE '{{TODAY}}' - ({{DAYS}} - 1), DATE '{{TODAY}}' - 1, interval '1 day') d
WHERE c.company_id = '{{C}}'
-- @@
INSERT INTO tms.carrier_invoice_line (company_id, carrier_invoice_id, line_number, trip_id, description, line_amount,
                                      charge_code)
SELECT '{{C}}', ci.id, row_number() OVER (PARTITION BY ci.id ORDER BY t.trip_number), t.id, 'Flete ' || t.shipment_number,
       360 + t.trip_number % 210, 'FREIGHT'
FROM tms.carrier_invoice ci
JOIN tms.trip t ON t.company_id = ci.company_id AND t.carrier_id = ci.carrier_id
     AND t.planning_date = ci.invoice_date - 1 AND t.status = 'COMPLETED'
WHERE ci.company_id = '{{C}}'
-- @@
UPDATE tms.carrier_invoice ci SET total_amount = s.total
FROM (SELECT carrier_invoice_id, sum(line_amount) total FROM tms.carrier_invoice_line WHERE company_id = '{{C}}'
      GROUP BY carrier_invoice_id) s
WHERE ci.id = s.carrier_invoice_id
-- @@
-- The warehouse's dispatch confirmation (ADR-013) for every trip that left: what the shipment
-- tracking screen lists. One integration client per company stands for the warehouse system.
INSERT INTO tms.integration_client (company_id, client_id, name, secret_hash)
VALUES ('{{C}}', 'tmsc_perf{{P}}wh000000000000000', 'Perf warehouse {{P}}', repeat('a', 64))
-- @@
INSERT INTO tms.external_dispatch (company_id, trip_id, integration_client_id, source_system, dispatch_reference,
                                   revision, transport_reference, warehouse_code, actual_dispatch_at,
                                   vehicle_license_plate, driver_name, outcome, verification_status, payload_hash,
                                   raw_payload, received_at)
SELECT '{{C}}', t.id, ic.id, 'EWM', 'DSP-' || t.shipment_number, 1, t.shipment_number, 'WH1',
       t.actual_departure_at - interval '10 minutes', '{{P}}' || lpad(t.trip_number::text, 5, '0'),
       'Driver {{P}}' || t.trip_number, 'APPLIED', CASE WHEN t.trip_number % 40 = 0 THEN 'MISMATCH' ELSE 'MATCHED' END,
       md5(t.id::text) || md5(t.shipment_number), '{}', t.actual_departure_at - interval '9 minutes'
FROM tms.trip t
JOIN tms.integration_client ic ON ic.company_id = t.company_id AND ic.client_id = 'tmsc_perf{{P}}wh000000000000000'
WHERE t.company_id = '{{C}}' AND t.actual_departure_at IS NOT NULL
-- @@
INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens, output_tokens, outcome, app_user_id, created_at)
SELECT '{{C}}', CASE WHEN g % 2 = 0 THEN 'DOCUMENT_READER' ELSE 'ORDER_INTAKE' END, 'claude-opus-5-5',
       1000 + g, 200 + g % 50, 'OK', '{{U}}', now() - (g % ({{DAYS}} * 24)) * interval '1 hour'
FROM generate_series(1, 20 * {{DAYS}}) g
-- @@
DROP TABLE perf_order
-- @@
DROP TABLE perf_trip
