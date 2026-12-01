-- TMS by EBIM - «GRUPO VALLE NORTE»: LO QUE PASA HOY Y LA API NO PUEDE ESCRIBIR. NO ES UNA MIGRACIÓN.
-- DATOS FICTICIOS. SOLO PARA UN STACK LOCAL DESECHABLE, o QAS con autorización humana expresa.
--
-- Cuarto paso del tenant `QAS-VALLE-NORTE`: corre DESPUÉS de que scripts/demo/valle_norte_demo.py
-- (paso `today`) creó por la API los pedidos de hoy (external_reference PV-<ancla>-<cliente>), los viajes
-- en ruta y el conector Shopify. Encuentra cada viaje por sus pedidos, así que no depende de ningún id.
-- Si el paso `today` no corrió, este fichero no escribe nada (cada bloque se apoya en lo que encuentra).
--
-- Lo que escribe y por qué no va por la API:
--   1. Posiciones de los camiones en ruta, del origen a las paradas ya servidas y un poco más allá: el
--      «recorrido» del mapa en vivo. La API de posiciones sólo acepta la posición del momento; el
--      simulador de la demo (perfil `demo`) sigue moviéndolos desde ahí. Proveedor 'carrier-app'.
--   2. El chat del conductor con la torre en el viaje atrasado (y uno en un viaje de Rímac). La API sólo
--      escribe como el usuario que llama y con la hora del reloj.
--   3. La verificación de carga CON DIFERENCIAS del viaje de Logística Andina, con su incidencia abierta:
--      la carga se verifica antes de salir y el viaje ya salió.
--   4. Una propuesta de ubicación del conductor PENDIENTE de aprobar (escena «Corregir ubicación»).
--   5. Eventos de ejemplo del conector Shopify (apagado): uno fallido para reintentar, uno retenido.
--
-- Las horas de este fichero son relativas a now(): son «lo que está pasando», no historia. Re-ejecutable:
-- cada bloque tiene su guarda (NOT EXISTS / ON CONFLICT), las posiciones sólo se escriben si el viaje
-- todavía no tiene ninguna del proveedor 'carrier-app'.
--
--     psql "$DB" -v ON_ERROR_STOP=1 -v anchor=2026-12-01 -f supabase/seeds/valle_norte_demo_live.sql

\if :{?anchor}
\else
SELECT to_char((now() AT TIME ZONE 'America/Lima')::date, 'YYYY-MM-DD') AS anchor \gset
\endif
\echo 'Grupo Valle Norte - el día en curso:' :anchor

BEGIN;

SELECT set_config('vn.anchor', :'anchor', true) AS vn_anchor \gset

-- Los viajes de hoy, por su primer pedido (los mismos que ROAD en scripts/demo/valle_norte_demo.py).
CREATE TEMP TABLE vn_today ON COMMIT DROP AS
SELECT v.trip_key, t.id AS trip_id, t.company_id, t.planning_run_id, t.actual_departure_at, t.carrier_id
FROM (VALUES ('T1', 'SUR-01'), ('T2', 'EST-01'), ('T3', 'NOR-10'), ('T4', 'CAL-01'), ('T5', 'CTR-01'),
             ('ZZ', 'CAL-05')) AS v(trip_key, first_stop)
JOIN tms.company c ON c.code = 'QAS-VALLE-NORTE'
JOIN tms.transport_order o ON o.company_id = c.id
 AND o.external_reference = 'PV-' || to_char(:'anchor'::date, 'YYYYMMDD') || '-' || v.first_stop
JOIN tms.trip_order_assignment a ON a.order_id = o.id AND a.status = 'ACTIVE'
JOIN tms.trip t ON t.id = a.trip_id AND t.status <> 'CANCELLED';

-- 1. Posiciones ---------------------------------------------------------------------------------------
--
-- Por viaje en ruta: el origen, cada parada servida y un punto pasado la última (25 % del camino a la
-- siguiente pendiente). Entre cada par, cuatro puntos interpolados con un leve desvío para que no sea
-- una regla. El último punto es de hace 30 segundos; los anteriores, uno cada 90 segundos hacia atrás.
WITH waypoints AS (
    SELECT tt.trip_id, tt.company_id, 0 AS seq, o.latitude AS lat, o.longitude AS lon
    FROM vn_today tt
    JOIN tms.trip t ON t.id = tt.trip_id AND t.status = 'IN_TRANSIT'
    JOIN tms.planning_run r ON r.id = tt.planning_run_id
    JOIN tms.location o ON o.id = r.origin_id
    UNION ALL
    SELECT tt.trip_id, tt.company_id, s.sequence, l.latitude, l.longitude
    FROM vn_today tt
    JOIN tms.trip t ON t.id = tt.trip_id AND t.status = 'IN_TRANSIT'
    JOIN tms.trip_stop s ON s.trip_id = tt.trip_id AND s.execution_status = 'COMPLETED'
    JOIN tms.location l ON l.id = s.destination_id
    UNION ALL
    -- 25 % of the way from the last place left to the next pending stop.
    SELECT tt.trip_id, tt.company_id, 1000,
           prev.lat + (l.latitude - prev.lat) * 0.25, prev.lon + (l.longitude - prev.lon) * 0.25
    FROM vn_today tt
    JOIN tms.trip t ON t.id = tt.trip_id AND t.status = 'IN_TRANSIT'
    JOIN LATERAL (SELECT s.destination_id FROM tms.trip_stop s
                  WHERE s.trip_id = tt.trip_id AND s.execution_status = 'PENDING'
                  ORDER BY s.sequence LIMIT 1) nxt ON true
    JOIN tms.location l ON l.id = nxt.destination_id
    JOIN LATERAL (
        SELECT coalesce(ls.latitude, o.latitude) AS lat, coalesce(ls.longitude, o.longitude) AS lon
        FROM tms.planning_run r JOIN tms.location o ON o.id = r.origin_id
        LEFT JOIN LATERAL (SELECT l2.latitude, l2.longitude FROM tms.trip_stop s2 JOIN tms.location l2 ON l2.id = s2.destination_id
                           WHERE s2.trip_id = tt.trip_id AND s2.execution_status = 'COMPLETED'
                           ORDER BY s2.sequence DESC LIMIT 1) ls ON true
        WHERE r.id = tt.planning_run_id) prev ON true
),
legs AS (
    SELECT w.*, lead(w.lat) OVER (PARTITION BY w.trip_id ORDER BY w.seq) AS next_lat,
           lead(w.lon) OVER (PARTITION BY w.trip_id ORDER BY w.seq) AS next_lon
    FROM waypoints w
),
points AS (
    SELECT g.trip_id, g.company_id, g.seq, f.step,
           g.lat + (g.next_lat - g.lat) * f.step / 4.0 + (CASE WHEN f.step IN (1, 3) THEN 0.0006 ELSE -0.0004 END) * (f.step % 4 <> 0)::int AS lat,
           g.lon + (g.next_lon - g.lon) * f.step / 4.0 + (CASE WHEN f.step = 2 THEN 0.0005 ELSE -0.0003 END) * (f.step % 4 <> 0)::int AS lon,
           degrees(atan2(g.next_lon - g.lon, g.next_lat - g.lat)) AS heading
    FROM legs g
    CROSS JOIN generate_series(0, 3) AS f(step)
    WHERE g.next_lat IS NOT NULL
    UNION ALL
    SELECT g.trip_id, g.company_id, g.seq, 0, g.lat, g.lon, NULL
    FROM legs g WHERE g.next_lat IS NULL
),
numbered AS (
    SELECT p.*, row_number() OVER (PARTITION BY p.trip_id ORDER BY p.seq DESC, p.step DESC) AS back
    FROM points p
)
INSERT INTO tms.tracking_position (company_id, trip_id, occurred_at, received_at, latitude, longitude, speed_kph,
                                   heading_degrees, provider, external_vehicle_reference)
SELECT n.company_id, n.trip_id, now() - interval '30 seconds' - (n.back - 1) * interval '90 seconds',
       now() - interval '25 seconds' - (n.back - 1) * interval '90 seconds',
       round(n.lat::numeric, 6), round(n.lon::numeric, 6),
       CASE WHEN n.step = 0 AND n.back > 1 THEN 0 ELSE 18 + (n.back * 7) % 22 END,
       CASE WHEN n.heading IS NULL THEN NULL ELSE round(((n.heading::numeric + 360) % 360), 2) END,
       'carrier-app', ve.license_plate
FROM numbered n
JOIN tms.trip t ON t.id = n.trip_id
JOIN tms.vehicle ve ON ve.id = t.vehicle_id
WHERE NOT EXISTS (SELECT 1 FROM tms.tracking_position p WHERE p.trip_id = n.trip_id AND p.provider = 'carrier-app');

-- 2. Chat del conductor con la torre (V82) ----------------------------------------------------------------

INSERT INTO tms.trip_message (company_id, trip_id, author_app_user_id, author_side, body, sent_at, read_at,
                              idempotency_key)
SELECT tt.company_id, tt.trip_id, u.id, m.side, m.body, now() - m.ago, CASE WHEN m.read THEN now() - m.ago + interval '1 minute' END,
       'vn-seed-' || :'anchor' || '-' || m.n
FROM vn_today tt
JOIN (VALUES
    (1, 'T3', 'trafico@cargaexpressnorte.example', 'CARRIER',
     'Buen día. Estamos detenidos por congestión en Av. Túpac Amaru, a la altura de Collique. El conductor estima 40 minutos.',
     interval '38 minutes', true),
    (2, 'T3', 'torre@vallenorte.example', 'OFFICE',
     'Recibido. Supermercados El Progreso (Carabayllo) ya cerró su recepción; Bodega La Canasta (Los Olivos) todavía alcanza: ¿pueden pasar primero por ahí?',
     interval '33 minutes', true),
    (3, 'T3', 'trafico@cargaexpressnorte.example', 'CARRIER',
     'El conductor dice que sí, pero la hoja de ruta lo manda primero a Carabayllo. ¿Nos cambian el orden en el sistema?',
     interval '29 minutes', true),
    (4, 'T3', 'trafico@cargaexpressnorte.example', 'CARRIER',
     'Seguimos parados. Avisamos apenas libere la vía.', interval '6 minutes', false),
    (5, 'T1', 'conductor.rimac@transportesrimac.example', 'CARRIER',
     'En la segunda parada pidieron descargar por la puerta lateral; ya quedó entregado y firmado.',
     interval '14 minutes', true),
    (6, 'T1', 'torre@vallenorte.example', 'OFFICE', 'Gracias. Registra la ubicación de esa puerta con «Corregir ubicación».',
     interval '12 minutes', true)
) AS m(n, trip_key, email, side, body, ago, read) ON m.trip_key = tt.trip_key
JOIN tms.app_user u ON u.email = m.email
ON CONFLICT (company_id, author_app_user_id, idempotency_key) DO NOTHING;

-- 3. Verificación de carga con diferencias en el viaje de Logística Andina (V82) ---------------------------
--
-- Faltaron cajas de una línea: la verificación abre una incidencia LOAD_DISCREPANCY (como lo hace el
-- portal), que queda ABIERTA para la torre.
INSERT INTO tms.trip_exception (company_id, trip_id, exception_type, status, reported_at, reported_by, notes)
SELECT tt.company_id, tt.trip_id, 'LOAD_DISCREPANCY', 'OPEN', coalesce(tt.actual_departure_at, now()) - interval '1 minute',
       u.id, 'Verificación de carga con diferencias: faltan 2 cajas de un pedido (ver la verificación).'
FROM vn_today tt
JOIN tms.app_user u ON u.email = 'despacho@logisticaandina.example'
WHERE tt.trip_key = 'T2'
  AND NOT EXISTS (SELECT 1 FROM tms.trip_exception e WHERE e.trip_id = tt.trip_id AND e.exception_type = 'LOAD_DISCREPANCY');

INSERT INTO tms.trip_load_check (company_id, trip_id, checked_by_app_user_id, outcome, notes, checked_at,
                                 trip_exception_id, idempotency_key)
SELECT tt.company_id, tt.trip_id, u.id, 'WITH_DISCREPANCIES',
       'Cargado en muelle 1. Faltan 2 cajas; el resto conforme y precintado.',
       coalesce(tt.actual_departure_at, now()) - interval '1 minute', e.id, 'vn-seed-load-' || :'anchor'
FROM vn_today tt
JOIN tms.app_user u ON u.email = 'despacho@logisticaandina.example'
JOIN tms.trip_exception e ON e.trip_id = tt.trip_id AND e.exception_type = 'LOAD_DISCREPANCY'
WHERE tt.trip_key = 'T2'
ON CONFLICT DO NOTHING;

INSERT INTO tms.trip_load_check_line (company_id, load_check_id, order_id, order_line_id, kind, quantity, reason)
SELECT lc.company_id, lc.id, o.id, l.id, 'MISSING', 2, 'No estaban en el muelle al cargar: ' || l.material_description
FROM tms.trip_load_check lc
JOIN vn_today tt ON tt.trip_id = lc.trip_id AND tt.trip_key = 'T2'
JOIN tms.transport_order o ON o.company_id = lc.company_id
 AND o.external_reference = 'PV-' || to_char(:'anchor'::date, 'YYYYMMDD') || '-EST-04'
JOIN tms.transport_order_line l ON l.order_id = o.id AND l.line_number = 1
WHERE NOT EXISTS (SELECT 1 FROM tms.trip_load_check_line x WHERE x.load_check_id = lc.id);

-- 4. Propuesta de ubicación del conductor, pendiente (V82) -------------------------------------------------
--
-- En la segunda parada de Rímac (ya servida) el conductor marcó dónde está de verdad la puerta de carga:
-- unos 80 m del punto del maestro. La oficina la aprueba o la rechaza en un mapa.
INSERT INTO tms.location_position_proposal (company_id, location_id, trip_id, trip_stop_id, proposed_by_app_user_id,
                                            latitude, longitude, accuracy_m, previous_latitude, previous_longitude,
                                            note, captured_at, idempotency_key)
SELECT tt.company_id, l.id, tt.trip_id, s.id, u.id, l.latitude + 0.000650, l.longitude - 0.000420, 8.0,
       l.latitude, l.longitude, 'La puerta de carga está por la calle lateral, no por la avenida.',
       coalesce(s.actual_departure_at, now()) - interval '2 minutes', 'vn-seed-proposal-' || :'anchor'
FROM vn_today tt
JOIN tms.trip_stop s ON s.trip_id = tt.trip_id AND s.sequence = 2 AND s.execution_status = 'COMPLETED'
JOIN tms.location l ON l.id = s.destination_id
JOIN tms.app_user u ON u.email = 'conductor.rimac@transportesrimac.example'
WHERE tt.trip_key = 'T1'
ON CONFLICT (company_id, proposed_by_app_user_id, idempotency_key) DO NOTHING;

-- 5. Eventos de ejemplo del conector Shopify (V87) ----------------------------------------------------------
--
-- El conector está APAGADO (no tiene la clave de la tienda): estos eventos cuentan cómo se ve el historial
-- de una tienda real. Uno FALLIDO con su carga (se puede «Reintentar»), uno RETENIDO y uno OMITIDO.
-- La carga es la de docs/demo/valle-norte-samples/shopify-order.json, ficticia.
INSERT INTO tms.order_connector_event (company_id, connector_id, topic, external_id, external_number, payload_hash,
                                       payload, source_updated_at, status, detail, attempts, received_at, processed_at)
SELECT oc.company_id, oc.id, e.topic, e.external_id, e.external_number,
       encode(sha256(convert_to(coalesce(e.payload, e.topic || e.external_id || e.status), 'UTF8')), 'hex'),
       e.payload, now() - e.ago, e.status, e.detail, e.attempts, now() - e.ago, now() - e.ago + interval '2 seconds'
FROM tms.order_connector oc
JOIN tms.company c ON c.id = oc.company_id AND c.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('orders/create', '820001001', '#VN1001', 'SKIPPED', NULL::text,
     'financial_status=pending: no está entre los estados aceptados (paid). Se procesará cuando se pague.',
     interval '5 hours', 1),
    ('orders/paid', '820001001', '#VN1001', 'FAILED',
     '{"id":820001001,"name":"#VN1001","financial_status":"paid","note":"FICTICIO - demo Grupo Valle Norte","shipping_address":{"name":"Bodega La Económica (demo)","address1":"Av. Los Próceres 1234","city":"Lima","province":"","country_code":"PE","phone":"+51 900 000 090"},"line_items":[{"sku":"VN-ACE-1L","title":"Aceite vegetal 1 L x 12 (caja)","quantity":4,"grams":11500},{"sku":"VN-LEC-400","title":"Leche evaporada 400 g x 48 (caja)","quantity":2,"grams":20200}]}',
     'La dirección de envío no trae distrito: completar el distrito en la tienda o en TMS y reintentar.',
     interval '4 hours', 1),
    ('orders/paid', '820001002', '#VN1002', 'HELD', NULL,
     'Cliente nuevo sin coordenadas: el pedido quedó retenido hasta ubicarlo en el mapa.', interval '3 hours', 1),
    ('orders/cancelled', '820001003', '#VN1003', 'SKIPPED', NULL,
     'El pedido nunca llegó a crearse en TMS: no hay nada que anular.', interval '2 hours', 1)
) AS e(topic, external_id, external_number, status, payload, detail, ago, attempts)
WHERE oc.connector_type = 'SHOPIFY'
ON CONFLICT (connector_id, topic, external_id, payload_hash) DO NOTHING;

COMMIT;

-- Comprobación (sólo lectura):
--   SELECT t.shipment_number, count(p.*) AS posiciones, max(p.occurred_at) AS ultima
--   FROM tms.trip t JOIN tms.tracking_position p ON p.trip_id = t.id
--   WHERE t.status = 'IN_TRANSIT' GROUP BY 1 ORDER BY 1;
