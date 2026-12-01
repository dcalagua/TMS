-- TMS by EBIM - «GRUPO VALLE NORTE»: 90 DÍAS DE HISTORIA. NO ES UNA MIGRACIÓN. DATOS FICTICIOS.
--
-- Segundo fichero del tenant `QAS-VALLE-NORTE` (el primero es valle_norte_demo_seed.sql, que tiene que
-- haber corrido antes). SOLO PARA UN STACK LOCAL DESECHABLE, o QAS con autorización humana expresa.
--
-- QUÉ ES. Los viajes ya cerrados de los 90 días anteriores al ancla: de lo que aprenden el riesgo de
-- retraso predictivo (ADR-036), la tarjeta de transportistas, los KPI, el costo por servir y la huella.
-- No pueden entrar por la API: la API fecha cada confirmación, despacho y llegada con el reloj (y el
-- CHECK de V25 exige confirmado <= listo <= despachado), así que un viaje de hace 40 días sólo se puede
-- escribir aquí. Se escriben con la misma forma que deja el producto: plan CONFIRMED, viaje COMPLETED
-- con instantánea de capacidad, paradas COMPLETED con llegada y salida, pedidos DELIVERED con su
-- asignación activa y su entrega, y los eventos de transporte.
--
-- EL PATRÓN QUE EL MODELO TIENE QUE ENCONTRAR. Cinco viajes por día (uno por corredor: Norte, Sur,
-- Este, Lima Moderna o Centro, Callao), cuatro paradas cada uno: 90 x 5 x 4 = 1.800 paradas servidas
-- con ventana y llegada registrada. Un viaje «se tuerce» a partir de una parada y desde ahí llega
-- tarde a todas las que le quedan:
--   * Carga Express del Norte en Lima Norte: el 72 % de sus viajes se tuerce -> ~45 % de paradas tarde;
--   * todos los demás (CEN en otras zonas, Rímac, Andina): el 13 % -> ~8 % de paradas tarde.
-- La mitad de los viajes torcidos reporta además una incidencia de tráfico antes de la primera parada
-- tarde (la variable «incidencias abiertas» del modelo). Determinista: el azar sale de md5(día, viaje,
-- parada), así que dos corridas con el mismo ancla escriben exactamente lo mismo.
--
-- NÚMEROS ESTABLES. El plan es VNH-PL-D<días antes del ancla>-LUR|CAL y el viaje VNV-H<días>-<corredor>
-- (1 Norte, 2 Sur, 3 Este, 4 Lima Moderna/Centro, 5 Callao): «VNV-H002-1» es siempre el viaje de Lima
-- Norte de anteayer, sea cual sea el ancla. La factura de ejemplo (docs/demo/valle-norte-samples) lo cita.
--
-- RE-EJECUTABLE: un día cuyo plan ya existe se salta entero, así que una segunda corrida no escribe nada.
-- Los números son relativos al ancla con que se escribieron: cambiar el ancla NO mueve la historia. Para
-- mover la demo de día, reconstruir la base local (`scripts/demo/valle-norte-up.sh reset`).
--
--     psql "$DB" -v ON_ERROR_STOP=1 -v anchor=2026-12-01 -f supabase/seeds/valle_norte_demo_history.sql

\if :{?anchor}
\else
SELECT to_char((now() AT TIME ZONE 'America/Lima')::date, 'YYYY-MM-DD') AS anchor \gset
\endif
\echo 'Grupo Valle Norte - historia de 90 días hasta el día anterior a' :anchor

BEGIN;

SELECT set_config('vn.anchor', :'anchor', true) AS vn_anchor \gset

-- Un número en [0, 1) a partir de un texto: el azar determinista del histórico. Función TEMPORAL
-- (pg_temp): desaparece con la sesión y no toca el esquema de la aplicación.
CREATE OR REPLACE FUNCTION pg_temp.vn_rand(seed text) RETURNS numeric
LANGUAGE sql IMMUTABLE AS $$
    SELECT (('x' || substr(md5(seed), 1, 8))::bit(32)::bigint)::numeric / 4294967296
$$;

DO $history$
DECLARE
    v_anchor   date := current_setting('vn.anchor')::date;
    v_company  uuid;
    v_operator uuid;
    v_zone     text := 'America/Lima';
    v_day      date;
    d          int;
    k          int;
    j          int;
    v_route    record;
    v_carrier  record;
    v_vehicle  record;
    v_driver   uuid;
    v_run_lur  uuid;
    v_run_cal  uuid;
    v_run      uuid;
    v_trip     uuid;
    v_stop     uuid;
    v_order    uuid;
    v_line_no  int;
    v_trip_no  int;
    v_carrier_code text;
    v_route_code   text;
    v_bad      boolean;
    v_bad_from int;
    v_n        int;
    v_offset   int;
    v_dest     record;
    v_planned  timestamptz;
    v_actual   timestamptz;
    v_eta      timestamptz;
    v_eta_dep  timestamptz;
    v_prev_dep timestamptz;
    v_arrival  timestamptz;
    v_depart   timestamptz;
    v_wstart   timestamptz;
    v_wend     timestamptz;
    v_leg      int;
    v_confirm  timestamptz;
    v_ready    timestamptz;
    v_used     text[];
    v_used_drivers uuid[];
    v_mat      record;
    v_qty      int;
    v_tw       numeric;
    v_tv       numeric;
    v_seed     text;
    v_first_late timestamptz;
    v_exception  boolean;
    v_written  int := 0;
BEGIN
    SELECT c.id INTO v_company
    FROM tms.company c JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
    WHERE c.code = 'QAS-VALLE-NORTE';
    IF v_company IS NULL THEN
        RAISE EXCEPTION 'QAS-VALLE-NORTE no existe: correr antes supabase/seeds/valle_norte_demo_seed.sql';
    END IF;
    SELECT id INTO v_operator FROM tms.app_user WHERE email = 'torre@vallenorte.example';

    FOR d IN 1..90 LOOP
        v_day := v_anchor - d;
        IF EXISTS (SELECT 1 FROM tms.planning_run WHERE plan_number = 'VNH-PL-D' || lpad(d::text, 3, '0') || '-LUR') THEN
            CONTINUE;
        END IF;
        v_confirm := (v_day + time '05:45') AT TIME ZONE v_zone;
        v_ready   := (v_day + time '06:30') AT TIME ZONE v_zone;
        v_used    := ARRAY[]::text[];
        v_used_drivers := ARRAY[]::uuid[];

        INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, mode, status, notes,
                                      confirmed_at, confirmed_by, created_at, created_by)
        SELECT v_company, 'VNH-PL-D' || lpad(d::text, 3, '0') || '-LUR', l.id, v_day, 'MANUAL', 'CONFIRMED',
               'Histórico de demostración (seed)', v_confirm, v_operator, v_confirm - interval '2 hours', v_operator
        FROM tms.location l WHERE l.company_id = v_company AND l.code = 'CD-LURIN'
        RETURNING id INTO v_run_lur;
        INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, mode, status, notes,
                                      confirmed_at, confirmed_by, created_at, created_by)
        SELECT v_company, 'VNH-PL-D' || lpad(d::text, 3, '0') || '-CAL', l.id, v_day, 'MANUAL', 'CONFIRMED',
               'Histórico de demostración (seed)', v_confirm, v_operator, v_confirm - interval '2 hours', v_operator
        FROM tms.location l WHERE l.company_id = v_company AND l.code = 'CD-CALLAO'
        RETURNING id INTO v_run_cal;

        FOR k IN 1..5 LOOP
            v_route_code := CASE k WHEN 1 THEN 'RUTA-NORTE' WHEN 2 THEN 'RUTA-SUR' WHEN 3 THEN 'RUTA-ESTE'
                                   WHEN 4 THEN CASE WHEN d % 2 = 0 THEN 'RUTA-LIMA-MODERNA' ELSE 'RUTA-CENTRO' END
                                   ELSE 'RUTA-CALLAO' END;
            v_carrier_code := CASE WHEN k = 1 THEN CASE WHEN d % 2 = 0 THEN 'CEN' WHEN d % 4 = 1 THEN 'RIMAC' ELSE 'ANDINA' END
                                   ELSE (ARRAY['RIMAC', 'ANDINA', 'CEN'])[1 + (d + k) % 3] END;
            SELECT r.id, r.code, r.origin_id, o.code AS origin_code INTO v_route
            FROM tms.route r JOIN tms.location o ON o.id = r.origin_id
            WHERE r.company_id = v_company AND r.code = v_route_code;
            SELECT id, code INTO v_carrier FROM tms.carrier WHERE company_id = v_company AND code = v_carrier_code;

            -- A vehicle of the carrier not yet used today (5 t or 8 t first), and one of its drivers.
            SELECT ve.id, ve.code, vt.max_weight_kg, vt.max_volume_m3, vt.max_pallets INTO v_vehicle
            FROM tms.vehicle ve JOIN tms.vehicle_type vt ON vt.id = ve.vehicle_type_id
            WHERE ve.company_id = v_company AND ve.carrier_id = v_carrier.id AND NOT (ve.code = ANY (v_used))
            ORDER BY (vt.code = 'FURGON-3T'), abs(hashtext(ve.code || d::text))
            LIMIT 1;
            v_used := v_used || v_vehicle.code;
            SELECT dr.id INTO v_driver FROM tms.driver dr
            WHERE dr.company_id = v_company AND dr.carrier_id = v_carrier.id AND NOT (dr.id = ANY (v_used_drivers))
            ORDER BY abs(hashtext(dr.code || d::text || k::text)) LIMIT 1;
            v_used_drivers := v_used_drivers || v_driver;

            v_run := CASE WHEN v_route.origin_code = 'CD-CALLAO' THEN v_run_cal ELSE v_run_lur END;
            SELECT count(*) + 1 INTO v_trip_no FROM tms.trip WHERE planning_run_id = v_run;
            v_seed := 'vn-h-' || d || '-' || k;
            v_bad := pg_temp.vn_rand(v_seed || '-bad') < CASE WHEN v_carrier_code = 'CEN' AND k = 1 THEN 0.72 ELSE 0.13 END;
            v_bad_from := 1 + floor(pg_temp.vn_rand(v_seed || '-from') * 4)::int;
            v_exception := v_bad AND pg_temp.vn_rand(v_seed || '-exc') < 0.5;
            v_planned := (v_day + time '07:00') AT TIME ZONE v_zone + make_interval(mins => (k - 1) * 10);
            v_actual := v_planned + make_interval(mins => floor(pg_temp.vn_rand(v_seed || '-dep') * 15)::int);

            INSERT INTO tms.trip (company_id, planning_run_id, trip_number, vehicle_id, carrier_id, driver_id, route_id,
                                  planned_departure_at, status, snapshot_max_weight_kg, snapshot_max_volume_m3,
                                  snapshot_max_pallets, capacity_snapshot_at, confirmed_at, confirmed_by, planning_date,
                                  shipment_number, ready_at, ready_by, actual_departure_at, dispatched_by,
                                  dispatch_source, actual_completion_at, completed_by, created_at, created_by)
            VALUES (v_company, v_run, v_trip_no, v_vehicle.id, v_carrier.id, v_driver, v_route.id, v_planned, 'COMPLETED',
                    v_vehicle.max_weight_kg, v_vehicle.max_volume_m3, v_vehicle.max_pallets, v_confirm, v_confirm,
                    v_operator, v_day, 'VNV-H' || lpad(d::text, 3, '0') || '-' || k, v_ready, v_operator, v_actual,
                    v_operator, 'OPERATOR', v_actual, v_operator, v_confirm - interval '1 hour', v_operator)
            RETURNING id INTO v_trip;

            INSERT INTO tms.transport_event (company_id, trip_id, event_type, event_time, recorded_at, source,
                                             actor_app_user_id)
            VALUES (v_company, v_trip, 'TRIP_DISPATCHED', v_actual, v_actual, 'OPERATOR', v_operator);

            -- Four consecutive destinations of the route (by sequence, wrapping), those with coordinates.
            SELECT count(*) INTO v_n FROM tms.route_stop rs JOIN tms.location l ON l.id = rs.destination_id
            WHERE rs.route_id = v_route.id AND l.latitude IS NOT NULL;
            v_offset := floor(pg_temp.vn_rand(v_seed || '-off') * v_n)::int;
            v_prev_dep := v_actual;
            v_eta_dep := v_planned;
            v_first_late := NULL;
            j := 0;
            FOR v_dest IN
                SELECT l.id, l.code, l.name, l.contact_name, l.service_time_minutes, x.pos
                FROM (SELECT rs.destination_id, row_number() OVER (ORDER BY rs.sequence) - 1 AS pos
                      FROM tms.route_stop rs JOIN tms.location l2 ON l2.id = rs.destination_id
                      WHERE rs.route_id = v_route.id AND l2.latitude IS NOT NULL) x
                JOIN tms.location l ON l.id = x.destination_id
                WHERE (x.pos - v_offset + v_n) % v_n < 4
                ORDER BY (x.pos - v_offset + v_n) % v_n
            LOOP
                j := j + 1;
                v_leg := CASE WHEN j = 1 THEN CASE k WHEN 1 THEN 40 WHEN 2 THEN 35 WHEN 3 THEN 55 WHEN 4 THEN 50 ELSE 25 END
                              ELSE 15 + floor(pg_temp.vn_rand(v_seed || '-leg-' || j) * 15)::int END;
                v_eta := v_eta_dep + make_interval(mins => v_leg);
                v_eta_dep := v_eta + make_interval(mins => v_dest.service_time_minutes + 5);
                -- A three-hour window around the plan: an hour before the planned hour, two after.
                v_wstart := date_trunc('hour', v_eta) - interval '60 minutes';
                v_wend := v_wstart + interval '180 minutes';
                IF v_bad AND j >= v_bad_from THEN
                    v_arrival := greatest(v_wend + make_interval(mins => 10 + floor(pg_temp.vn_rand(v_seed || '-late-' || j) * 35)::int
                                                                      + 8 * (j - v_bad_from)),
                                          v_prev_dep + make_interval(mins => v_leg));
                    v_first_late := coalesce(v_first_late, v_arrival);
                ELSE
                    v_arrival := greatest(v_eta + make_interval(mins => -10 + floor(pg_temp.vn_rand(v_seed || '-ok-' || j) * 30)::int),
                                          v_prev_dep + make_interval(mins => (v_leg * 0.8)::int));
                END IF;
                v_depart := v_arrival + make_interval(mins => v_dest.service_time_minutes + 5);

                INSERT INTO tms.trip_stop (trip_id, company_id, destination_id, sequence, service_window_start,
                                           service_window_end, execution_status, actual_arrival_at, service_started_at,
                                           actual_departure_at, eta_arrival_at, eta_departure_at, eta_source,
                                           eta_calculated_at, eta_misses_window, created_at, created_by)
                VALUES (v_trip, v_company, v_dest.id, j, (v_wstart AT TIME ZONE v_zone)::time,
                        (v_wend AT TIME ZONE v_zone)::time, 'COMPLETED', v_arrival, v_arrival + interval '2 minutes',
                        v_depart, v_eta, v_eta_dep, 'FALLBACK', v_confirm, false, v_confirm, v_operator)
                RETURNING id INTO v_stop;

                -- The order: one or two lines of the catalogue's boxes, 150-450 kg.
                v_tw := 0; v_tv := 0;
                INSERT INTO tms.transport_order (company_id, order_number, external_source, external_reference, origin_id,
                                                 destination_id, customer_name, customer_reference, service_date, priority,
                                                 requested_window_start, requested_window_end, status, total_weight_kg,
                                                 total_volume_m3, total_pallets, totals_source, planning_volume_m3,
                                                 created_at, created_by)
                VALUES (v_company, 'VNH-D' || lpad(d::text, 3, '0') || '-' || k || '-' || j, 'ERP_VN',
                        'PV-H' || lpad(d::text, 3, '0') || '-' || k || '-' || j, v_route.origin_id, v_dest.id, v_dest.name,
                        v_dest.code, v_day, 'NORMAL', (v_wstart AT TIME ZONE v_zone)::time,
                        (v_wend AT TIME ZONE v_zone)::time, 'DELIVERED', 0, 0, 0, 'CALCULATED', 0,
                        v_confirm - interval '1 day', v_operator)
                RETURNING id INTO v_order;
                v_line_no := 0;
                FOR v_mat IN
                    SELECT mp.material_code, mp.description, mp.unit_weight_kg, mp.unit_volume_m3
                    FROM tms.material_profile mp
                    WHERE mp.company_id = v_company AND mp.stack_mode = 'STACKABLE'
                    ORDER BY md5(v_seed || '-mat-' || j || mp.material_code)
                    LIMIT 1 + floor(pg_temp.vn_rand(v_seed || '-lines-' || j) * 2)::int
                LOOP
                    v_line_no := v_line_no + 1;
                    v_qty := 8 + floor(pg_temp.vn_rand(v_seed || '-qty-' || j || '-' || v_line_no) * 14)::int;
                    INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,
                                                          quantity, uom, unit_weight_kg, unit_volume_m3, line_weight_kg,
                                                          line_volume_m3)
                    VALUES (v_order, v_line_no, v_mat.material_code, v_mat.description, v_qty, 'CJ',
                            v_mat.unit_weight_kg, v_mat.unit_volume_m3, round(v_qty * v_mat.unit_weight_kg, 3),
                            round(v_qty * v_mat.unit_volume_m3, 4));
                    v_tw := v_tw + round(v_qty * v_mat.unit_weight_kg, 3);
                    v_tv := v_tv + round(v_qty * v_mat.unit_volume_m3, 4);
                END LOOP;
                UPDATE tms.transport_order
                SET total_weight_kg = v_tw, total_volume_m3 = v_tv, planning_volume_m3 = v_tv,
                    allocated_weight_kg = v_tw, allocated_volume_m3 = v_tv
                WHERE id = v_order;

                INSERT INTO tms.trip_order_assignment (company_id, trip_id, order_id, whole_order, status,
                                                       assigned_weight_kg, assigned_volume_m3, assigned_pallets,
                                                       assigned_at, assigned_by)
                VALUES (v_company, v_trip, v_order, true, 'ACTIVE', v_tw, v_tv, 0, v_confirm - interval '30 minutes',
                        v_operator);

                INSERT INTO tms.order_delivery (company_id, trip_id, trip_stop_id, order_id, result, delivered_at,
                                                receiver_name, source, recorded_at, actor_app_user_id)
                VALUES (v_company, v_trip, v_stop, v_order, 'DELIVERED', v_depart - interval '3 minutes',
                        coalesce(split_part(v_dest.contact_name, ' ', 1), 'Recepción') || ' - recepción', 'OPERATOR',
                        v_depart, v_operator);

                INSERT INTO tms.transport_event (company_id, trip_id, trip_stop_id, event_type, event_time, recorded_at,
                                                 source, actor_app_user_id)
                VALUES (v_company, v_trip, v_stop, 'ARRIVED_AT_STOP', v_arrival, v_arrival, 'OPERATOR', v_operator),
                       (v_company, v_trip, v_stop, 'DELIVERY_RECORDED', v_depart - interval '3 minutes', v_depart,
                        'OPERATOR', v_operator),
                       (v_company, v_trip, v_stop, 'STOP_COMPLETED', v_depart, v_depart, 'OPERATOR', v_operator);
                v_prev_dep := v_depart;
                v_written := v_written + 1;
            END LOOP;

            UPDATE tms.trip
            SET actual_completion_at = v_prev_dep + interval '35 minutes', completed_by = v_operator
            WHERE id = v_trip;
            INSERT INTO tms.transport_event (company_id, trip_id, event_type, event_time, recorded_at, source,
                                             actor_app_user_id)
            VALUES (v_company, v_trip, 'TRIP_COMPLETED', v_prev_dep + interval '35 minutes',
                    v_prev_dep + interval '35 minutes', 'OPERATOR', v_operator);

            -- Half of the trips that went wrong told the office before the first late stop.
            IF v_exception AND v_first_late IS NOT NULL THEN
                INSERT INTO tms.trip_exception (company_id, trip_id, exception_type, status, reported_at, reported_by,
                                                notes, resolved_at, resolved_by, resolution_notes)
                VALUES (v_company, v_trip, 'TRAFFIC_DELAY', 'RESOLVED', v_first_late - interval '40 minutes', v_operator,
                        CASE WHEN k = 1 THEN 'Congestión en la Panamericana Norte / Av. Túpac Amaru'
                             ELSE 'Tráfico lento en la vía de evitamiento' END,
                        v_prev_dep, v_operator, 'Viaje terminado con retraso');
            END IF;
        END LOOP;
    END LOOP;
    RAISE NOTICE 'Grupo Valle Norte: % paradas históricas escritas', v_written;
END
$history$;

-- Clientes que califican la entrega (enlace de seguimiento + encuesta, V74/V80) ---------------------
--
-- Las entregas de los últimos 14 días que el cliente calificó: un enlace emitido por el aviso
-- «entregado» (su token es aleatorio y no se guarda en ningún lado: sólo su hash, como siempre) y la
-- encuesta. Promedio ~4,5 estrellas. Una de cada tres entregas responde.
INSERT INTO tms.tracking_link (company_id, order_id, token_hash, expires_at, issued_for, created_at, last_viewed_at,
                               view_count)
SELECT t.company_id, a.order_id, md5(random()::text || clock_timestamp()::text) || md5(a.order_id::text || random()::text),
       od.delivered_at + interval '7 days', 'CUSTOMER_NOTIFICATION', od.delivered_at + interval '1 minute',
       od.delivered_at + interval '25 minutes', 1 + abs(hashtext(a.order_id::text)) % 3
FROM tms.trip t
JOIN tms.company c ON c.id = t.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.trip_order_assignment a ON a.trip_id = t.id AND a.status = 'ACTIVE'
JOIN tms.order_delivery od ON od.order_id = a.order_id AND od.trip_id = t.id
WHERE t.shipment_number LIKE 'VNV-H%'
  AND t.planning_date >= :'anchor'::date - 14
  AND abs(hashtext('survey' || a.order_id::text)) % 3 = 0
  AND NOT EXISTS (SELECT 1 FROM tms.tracking_link l WHERE l.order_id = a.order_id);

INSERT INTO tms.delivery_survey (company_id, order_id, tracking_link_id, rating, comment, created_at)
SELECT l.company_id, l.order_id, l.id, v.rating, v.comment, l.last_viewed_at
FROM tms.tracking_link l
JOIN tms.company c ON c.id = l.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.transport_order o ON o.id = l.order_id AND o.order_number LIKE 'VNH-%'
JOIN (VALUES
    (0, 5::smallint, 'Llegó a la hora y el conductor muy amable.'),
    (1, 5::smallint, NULL),
    (2, 4::smallint, 'Bien, pero llegó al final de la ventana.'),
    (3, 5::smallint, 'Excelente, me avisaron por WhatsApp antes de llegar.'),
    (4, 5::smallint, NULL),
    (5, 4::smallint, NULL),
    (6, 5::smallint, 'Todo conforme.'),
    (7, 3::smallint, 'Vinieron tarde y tuve que cerrar la tienda para recibir.'),
    (8, 5::smallint, NULL),
    (9, 4::smallint, 'Faltó firmar el cargo, lo demás bien.')
) AS v(bucket, rating, comment) ON v.bucket = abs(hashtext(l.order_id::text)) % 10
WHERE l.issued_for = 'CUSTOMER_NOTIFICATION'
  AND NOT EXISTS (SELECT 1 FROM tms.delivery_survey s WHERE s.order_id = l.order_id);

-- Avisos ya enviados de los dos últimos días (V80): «salió», «llegó» y «entregado» por WhatsApp, y
-- «entregado» también por correo, como los deja el proveedor LOG. Los de HOY los genera el producto
-- cuando el runner despacha y entrega.
INSERT INTO tms.customer_notification (company_id, order_id, trip_id, stop_id, event_type, channel, status,
                                       recipient_address, recipient_masked, body, include_tracking_link, carrier_id,
                                       vehicle_id, provider, attempts, next_attempt_at, dedupe_key, occurred_at, sent_at,
                                       created_at)
SELECT t.company_id, o.id, t.id, s.id, e.event_type, e.channel, 'SENT',
       CASE e.channel WHEN 'EMAIL' THEN l.contact_email ELSE replace(l.contact_phone, ' ', '') END,
       CASE e.channel WHEN 'EMAIL' THEN 'recepcion.***@clientes.vallenorte.example'
            ELSE '+51 900 *** ' || right(replace(l.contact_phone, ' ', ''), 3) END,
       CASE e.event_type
           WHEN 'TRIP_DISPATCHED' THEN 'Hola ' || l.name || ' 👋 Tu pedido ' || o.order_number
               || ' de Grupo Valle Norte ya salió y va en camino. Llegada estimada: '
               || to_char(s.eta_arrival_at AT TIME ZONE 'America/Lima', 'HH24:MI') || '.'
           WHEN 'DRIVER_ARRIVED' THEN 'Hola ' || l.name || ', el vehículo ' || left(v.license_plate, 3) || '-*** de '
               || ca.business_name || ' llegó a ' || l.name || ' con tu pedido ' || o.order_number || '.'
           ELSE '¡Listo, ' || l.name || '! Tu pedido ' || o.order_number || ' fue entregado ✅'
       END,
       e.event_type <> 'DRIVER_ARRIVED', t.carrier_id, t.vehicle_id, 'LOG', 1,
       e.at, 'seed:' || o.id || ':' || e.event_type || ':' || e.channel, e.at, e.at + interval '20 seconds', e.at
FROM tms.trip t
JOIN tms.company c ON c.id = t.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.trip_stop s ON s.trip_id = t.id
JOIN tms.trip_order_assignment a ON a.trip_id = t.id AND a.status = 'ACTIVE'
JOIN tms.transport_order o ON o.id = a.order_id AND o.destination_id = s.destination_id
JOIN tms.location l ON l.id = s.destination_id
JOIN tms.vehicle v ON v.id = t.vehicle_id
JOIN tms.carrier ca ON ca.id = t.carrier_id
CROSS JOIN LATERAL (VALUES
    ('TRIP_DISPATCHED', 'WHATSAPP', t.actual_departure_at),
    ('DRIVER_ARRIVED',  'WHATSAPP', s.actual_arrival_at),
    ('DELIVERED',       'WHATSAPP', s.actual_departure_at),
    ('DELIVERED',       'EMAIL',    s.actual_departure_at)
) AS e(event_type, channel, at)
WHERE t.shipment_number LIKE 'VNV-H%'
  AND t.planning_date >= :'anchor'::date - 2
ON CONFLICT (company_id, dedupe_key) DO NOTHING;

COMMIT;

-- Comprobación (sólo lectura): puntualidad por transportista y zona, lo que el modelo debe encontrar.
--   SELECT ca.code, z.code AS zona, count(*) AS paradas,
--          round(100.0 * count(*) FILTER (WHERE (s.actual_arrival_at AT TIME ZONE 'America/Lima')::time
--                                                > s.service_window_end) / count(*), 1) AS pct_tarde
--   FROM tms.trip t JOIN tms.trip_stop s ON s.trip_id = t.id JOIN tms.carrier ca ON ca.id = t.carrier_id
--   JOIN tms.route r ON r.id = t.route_id JOIN tms.zone z ON z.id = r.zone_id
--   WHERE t.shipment_number LIKE 'VNV-H%' GROUP BY 1, 2 ORDER BY 1, 2;
