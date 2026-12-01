-- TMS by EBIM - SEED DEL TENANT DE DEMOSTRACIÓN «GRUPO VALLE NORTE». NO ES UNA MIGRACIÓN.
--
-- ===========================================================================================
--  DATOS FICTICIOS. SOLO PARA UN STACK LOCAL DESECHABLE (o QAS con autorización humana expresa).
--  Grupo Valle Norte no existe: es un prospecto inventado para la demo comercial frente a Drivin.
--  Ninguna persona, RUC, placa, teléfono o correo es real:
--    * correos en dominios reservados `.example` (RFC 2606): @vallenorte.example y los de cada
--      transportista (@transportesrimac.example, @logisticaandina.example, @cargaexpressnorte.example);
--    * teléfonos en el rango evidentemente falso +51 900 000 nnn / +51 900 100 nnn;
--    * RUCs 2099900xxxx: pasan el dígito verificador de SUNAT (PeruRuc) pero el prefijo 2099 no está
--      asignado a nadie;
--    * placas VN1-xxx / VN2-xxx / VN3-xxx, que no siguen el formato real de una placa peruana.
-- ===========================================================================================
--
-- QUÉ ES. Primer fichero (de tres) del tenant `QAS-VALLE-NORTE` («Grupo Valle Norte», distribuidor
-- de consumo masivo, sede en Lima, país fiscal PE, moneda PEN, America/Lima). Guion de la demo:
-- `docs/demo/DEMO_VS_DRIVIN.md`; qué escena usa qué dato: `docs/demo/VALLE_NORTE_DEMO.md`.
--
--   1. valle_norte_demo_seed.sql     (este)  tenencia, personas, configuración y maestros.
--   2. valle_norte_demo_history.sql          90 días de viajes completados (riesgo de retraso).
--   3. scripts/demo/valle_norte_demo.py      el día de HOY por la API real (pedidos, plan, despacho,
--                                            entregas, facturas, guías...).
--   4. valle_norte_demo_live.sql             lo que la API no expone o no admite con fecha: posiciones,
--                                            chat, verificación de carga, propuesta de ubicación,
--                                            avisos y encuestas históricos, eventos de Shopify.
--
-- Mismas reglas que `qas_seed.sql` y `plapasa_demo_seed.sql` (docs/environments/QAS.md):
--   * prefijo `QAS-` en organización y empresa; nada fuera de este tenant se toca;
--   * SIN contraseñas: las personas se enlazan con Supabase Auth BUSCÁNDOLAS POR CORREO;
--   * re-ejecutable: cada sentencia está guardada (ON CONFLICT / NOT EXISTS); la configuración de la
--     empresa se REAFIRMA, los maestros no se pisan;
--   * fechas relativas a UN solo ancla, la variable psql `anchor` (el día de la demo). Por defecto es
--     la fecha de hoy en Lima. Para fijarla:
--
--         psql "$DB" -v ON_ERROR_STOP=1 -v anchor=2026-12-01 -f supabase/seeds/valle_norte_demo_seed.sql
--
-- Lo que este fichero NO crea, a propósito:
--   * pedidos de hoy, planes, viajes en curso, facturas: van por la API (el runner), para que todo el
--     estado derivado (geometría, elegibilidad, estado del pedido, conciliación) sea el del producto;
--   * credenciales de integración, conexión GPS «Sitrack» y el conector Shopify: llevan secreto, se
--     crean por la API (el secreto se genera en el servidor y no se imprime);
--   * cuentas de Supabase Auth: las crea el runner contra el stack LOCAL (o una persona en Studio).

\if :{?anchor}
\else
SELECT to_char((now() AT TIME ZONE 'America/Lima')::date, 'YYYY-MM-DD') AS anchor \gset
\endif
\echo 'Grupo Valle Norte - ancla de la demo:' :anchor

BEGIN;

-- 1. Tenencia (la misma forma que PlatformTenantProvisioner) -------------------------------------

INSERT INTO tms.organization (code, name)
VALUES ('QAS-VALLE-NORTE', 'Grupo Valle Norte')
ON CONFLICT (code) DO NOTHING;

-- RUC 20999000101: 2·5+0·4+9·3+9·2+9·7+0·6+0·5+0·4+1·3+0·2 = 121 -> 121 mod 11 = 0 -> 11 -> 1.
INSERT INTO tms.company (organization_id, code, name, tax_identifier, time_zone)
SELECT o.id, 'QAS-VALLE-NORTE', 'Grupo Valle Norte', '20999000101', 'America/Lima'
FROM tms.organization o
WHERE o.code = 'QAS-VALLE-NORTE'
ON CONFLICT (organization_id, code) DO NOTHING;

-- Configuración de la empresa. Se REAFIRMA en cada corrida.
--   PE / PE            país y régimen fiscal de Perú (ADR-027): IGV 18 %, detracción 4 % sobre
--                      S/ 400, moneda PEN. Las tasas son las del despliegue (tms.finance.tax.pe.*).
--   VN- / VNV-         «pedido Valle Norte» y «viaje Valle Norte». El histórico usa VNH-/VNV-H para
--                      no chocar nunca con la numeración que genera el producto.
--   HYBRID             el despacho del almacén (SLS) despacha el viaje y la oficina también puede
--                      (ADR-013): es lo que hace visibles los viajes en el portal del transportista.
--   WEIGHT             el costo del viaje se reparte por peso (ADR-026): consumo masivo, carga densa.
--   ai_enabled         la empresa quiere IA; además hace falta el interruptor de la instalación
--                      (TMS_AI_ENABLED + ANTHROPIC_API_KEY). Sin él, las pantallas de IA lo dicen.
INSERT INTO tms.company_settings (company_id, default_country, fiscal_country, order_number_prefix,
                                  shipment_number_prefix, dispatch_confirmation_mode, reference_load_height_m,
                                  load_floor_fill_factor, cost_allocation_basis, default_payment_terms_days,
                                  tracking_plate_display, ai_enabled, load_check_mode, accrual_trigger)
SELECT c.id, 'PE', 'PE', 'VN-', 'VNV-', 'HYBRID', 2.40, 0.85, 'WEIGHT', 30, 'MASKED', true, 'OPTIONAL', 'DISPATCHED'
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id) DO UPDATE SET
    default_country            = EXCLUDED.default_country,
    fiscal_country             = EXCLUDED.fiscal_country,
    order_number_prefix        = EXCLUDED.order_number_prefix,
    shipment_number_prefix     = EXCLUDED.shipment_number_prefix,
    dispatch_confirmation_mode = EXCLUDED.dispatch_confirmation_mode,
    reference_load_height_m    = EXCLUDED.reference_load_height_m,
    load_floor_fill_factor     = EXCLUDED.load_floor_fill_factor,
    cost_allocation_basis      = EXCLUDED.cost_allocation_basis,
    default_payment_terms_days = EXCLUDED.default_payment_terms_days,
    tracking_plate_display     = EXCLUDED.tracking_plate_display,
    ai_enabled                 = EXCLUDED.ai_enabled,
    load_check_mode            = EXCLUDED.load_check_mode,
    accrual_trigger            = EXCLUDED.accrual_trigger;

-- 2. Personas de Grupo Valle Norte -----------------------------------------------------------------
--
-- Nombres de función, no de personas. Las cuentas de Auth las crea el runner (stack local) y el
-- enlace es por correo: si la cuenta no existe todavía, auth_user_id queda nulo y esa persona no entra.

INSERT INTO tms.app_user (email, full_name)
VALUES
    ('admin@vallenorte.example',         'Administración Valle Norte'),
    ('planificacion@vallenorte.example', 'Planificación de transporte Valle Norte'),
    ('torre@vallenorte.example',         'Torre de control Valle Norte'),
    ('finanzas@vallenorte.example',      'Finanzas Valle Norte'),
    ('gerencia@vallenorte.example',      'Gerencia de operaciones Valle Norte'),
    ('operaciones@transportesrimac.example',     'Operaciones Transportes Rímac'),
    ('conductor.rimac@transportesrimac.example', 'Conductor Transportes Rímac (celular)'),
    ('despacho@logisticaandina.example',         'Despacho Logística Andina'),
    ('trafico@cargaexpressnorte.example',        'Tráfico Carga Express del Norte')
ON CONFLICT (email) DO NOTHING;

UPDATE tms.app_user u
SET auth_user_id = a.id
FROM auth.users a
WHERE lower(a.email) = u.email
  AND u.email IN ('admin@vallenorte.example', 'planificacion@vallenorte.example', 'torre@vallenorte.example',
                  'finanzas@vallenorte.example', 'gerencia@vallenorte.example',
                  'operaciones@transportesrimac.example', 'conductor.rimac@transportesrimac.example',
                  'despacho@logisticaandina.example', 'trafico@cargaexpressnorte.example')
  AND u.auth_user_id IS DISTINCT FROM a.id;

-- Administración: de toda la organización, como la deja MasterAdmin.
INSERT INTO tms.membership (app_user_id, organization_id, company_id)
SELECT u.id, o.id, NULL
FROM tms.app_user u
CROSS JOIN tms.organization o
WHERE u.email = 'admin@vallenorte.example' AND o.code = 'QAS-VALLE-NORTE'
ON CONFLICT DO NOTHING;

-- El resto, de la empresa. Finanzas es COMPANY_ADMIN: aprueba facturas que registró otra persona
-- (cuatro ojos, SettlementService). Gerencia sólo mira.
INSERT INTO tms.membership (app_user_id, organization_id, company_id)
SELECT u.id, c.organization_id, c.id
FROM tms.app_user u
JOIN tms.company c ON c.code = 'QAS-VALLE-NORTE'
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
WHERE u.email IN ('planificacion@vallenorte.example', 'torre@vallenorte.example', 'finanzas@vallenorte.example',
                  'gerencia@vallenorte.example')
ON CONFLICT DO NOTHING;

INSERT INTO tms.membership_role (membership_id, role_id)
SELECT m.id, r.id
FROM tms.membership m
JOIN tms.app_user u ON u.id = m.app_user_id
JOIN tms.organization o ON o.id = m.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.role r ON r.code = CASE u.email
        WHEN 'admin@vallenorte.example'         THEN 'ORGANIZATION_ADMIN'
        WHEN 'planificacion@vallenorte.example' THEN 'PLANNER'
        WHEN 'torre@vallenorte.example'         THEN 'PLANNER'
        WHEN 'finanzas@vallenorte.example'      THEN 'COMPANY_ADMIN'
        WHEN 'gerencia@vallenorte.example'      THEN 'VIEWER'
    END
WHERE u.email IN ('admin@vallenorte.example', 'planificacion@vallenorte.example', 'torre@vallenorte.example',
                  'finanzas@vallenorte.example', 'gerencia@vallenorte.example')
  AND m.carrier_id IS NULL
ON CONFLICT DO NOTHING;

-- 3. Zonas, orígenes, destinos, frecuencias y rutas -------------------------------------------------

INSERT INTO tms.zone (company_id, code, name, description)
SELECT c.id, v.code, v.name, v.description
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('LIMA-NORTE',  'Lima Norte',  'Independencia, Los Olivos, San Martín de Porres, Comas, Puente Piedra, Carabayllo'),
    ('LIMA-SUR',    'Lima Sur',    'San Juan de Miraflores, Villa María del Triunfo, Villa El Salvador, Chorrillos, Lurín, Pachacámac'),
    ('LIMA-ESTE',   'Lima Este',   'Ate, Santa Anita, La Molina, El Agustino, San Juan de Lurigancho'),
    ('LIMA-CENTRO', 'Lima Centro', 'Cercado, La Victoria, Breña, Rímac, Lince y Lima Moderna'),
    ('CALLAO',      'Callao',      'Callao, Bellavista, La Perla, Carmen de la Legua, Ventanilla')
) AS v(code, name, description)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- Los dos centros de distribución. `external_reference` = el código de almacén del EWM: es el
-- `warehouseCode` con el que llega el despacho del almacén (ADR-013).
INSERT INTO tms.location (company_id, code, name, location_type, address, address_reference, district, province,
                          department, country, latitude, longitude, time_zone, service_time_minutes,
                          external_system, external_reference, contact_name, contact_phone, contact_email,
                          delivery_instructions, geo_source, geofence_radius_m)
SELECT c.id, v.code, v.name, 'DISTRIBUTION_CENTER', v.address, v.reference, v.district, v.province, v.department,
       'PE', v.lat, v.lon, 'America/Lima', 45, 'EWM', v.code, v.contact, v.phone, v.email, v.instructions,
       'MANUAL', 300
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('CD-LURIN',  'CD Lurín',  'Antigua Panamericana Sur km 33,5, Mz. C Lt. 4', 'Parque logístico (ficticio), puerta 2',
     'Lurín', 'Lima', 'Lima', -12.246500, -76.892500, 'Jefatura de almacén CD Lurín', '+51 900 100 001',
     'cd.lurin@vallenorte.example', 'Muelles 1 a 4. Ingreso de transportistas por la puerta 2 con guía impresa.'),
    ('CD-CALLAO', 'CD Callao', 'Av. Néstor Gambetta 5200 (ficticio)', 'Frente al grifo, portón azul',
     'Callao', 'Callao', 'Callao', -12.027000, -77.119000, 'Jefatura de almacén CD Callao', '+51 900 100 002',
     'cd.callao@vallenorte.example', 'Muelles 1 y 2. Atención a transportistas de 06:00 a 20:00.')
) AS v(code, name, address, reference, district, province, department, lat, lon, contact, phone, email, instructions)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- 80 clientes (bodegas, minimarkets, autoservicios, supermercados y distribuidoras) repartidos por
-- distritos de Lima y Callao, con coordenadas aproximadas al distrito y desplazadas unos cientos de
-- metros: plausibles en el mapa, y de nadie. La ventana de atención («Recibe de 08:00 a 12:00») va
-- en las indicaciones de entrega porque en el modelo la ventana es del PEDIDO, no del cliente: los
-- pedidos de hoy la copian (runner) y el histórico la usa.
--
-- LMA-xx (San Borja / Surquillo / Surco) y LMB-xx (Jesús María / Pueblo Libre / Magdalena / San
-- Miguel) son los DOS GRUPOS INTERCALADOS de la escena de optimización: los 32 están en una sola
-- ruta maestra, RUTA-LIMA-MODERNA, cuya secuencia los alterna (A1, B1, A2, B2...), como una ruta
-- heredada de otro sistema. La heurística V1 llena camiones siguiendo esa secuencia y zigzaguea entre
-- los dos grupos; el optimizador VRP los separa.
WITH v(code, name, location_type, address, district, province, department, lat, lon, service_minutes, zone_code,
       contact, phone, email, instructions, route_code, route_sequence) AS (VALUES
    ('NOR-01', 'Market Las Lomas', 'STORE', 'Av. Túpac Amaru 1534', 'Independencia', 'Lima', 'Lima', -11.991161, -77.056277, 15, 'LIMA-NORTE', 'Gloria (recepción)', '+51 900 000 001', 'recepcion.nor01@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-NORTE', 1),
    ('NOR-02', 'Supermercados San Martín', 'STORE', 'Calle Los Olivos 342', 'Los Olivos', 'Lima', 'Lima', -11.967439, -77.069992, 30, 'LIMA-NORTE', 'Víctor (recepción)', '+51 900 000 002', 'recepcion.nor02@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-NORTE', 2),
    ('NOR-03', 'Bodega La Unión', 'STORE', 'Jr. Huáscar 2257', 'San Martín de Porres', 'Lima', 'Lima', -11.983848, -77.089904, 10, 'LIMA-NORTE', 'Rosa (recepción)', '+51 900 000 003', 'recepcion.nor03@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-NORTE', 3),
    ('NOR-04', 'Minimarket Doña Carmen', 'STORE', 'Av. Túpac Amaru 605', 'Comas', 'Lima', 'Lima', -11.943186, -77.052836, 15, 'LIMA-NORTE', 'Teresa (recepción)', '+51 900 000 004', 'recepcion.nor04@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-NORTE', 4),
    ('NOR-05', 'Bodega El Faro', 'STORE', 'Av. Canadá 124', 'Los Olivos', 'Lima', 'Lima', -11.954292, -77.080198, 10, 'LIMA-NORTE', 'Ana (recepción)', '+51 900 000 005', 'recepcion.nor05@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-NORTE', 5),
    ('NOR-06', 'Bodega El Sol', 'STORE', 'Jr. Huáscar 922', 'Comas', 'Lima', 'Lima', -11.930078, -77.044488, 10, 'LIMA-NORTE', 'María (recepción)', '+51 900 000 006', 'recepcion.nor06@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-NORTE', 6),
    ('NOR-07', 'Minimarket El Paisa', 'STORE', 'Av. Universitaria 2274', 'Puente Piedra', 'Lima', 'Lima', -11.867122, -77.072715, 15, 'LIMA-NORTE', 'María (recepción)', '+51 900 000 007', 'recepcion.nor07@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-NORTE', 7),
    ('NOR-08', 'Bodega Central', 'STORE', 'Jr. Junín 1780', 'Carabayllo', 'Lima', 'Lima', -11.889249, -77.029278, 10, 'LIMA-NORTE', 'Pedro (recepción)', '+51 900 000 008', 'recepcion.nor08@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-NORTE', 8),
    ('NOR-09', 'Supermercados El Carmen', 'STORE', 'Av. Grau 1828', 'Puente Piedra', 'Lima', 'Lima', -11.849434, -77.083080, 30, 'LIMA-NORTE', 'Raúl (recepción)', '+51 900 000 009', 'recepcion.nor09@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-NORTE', 9),
    ('NOR-10', 'Bodega Los Pinos', 'STORE', 'Av. Naranjal 1659', 'San Martín de Porres', 'Lima', 'Lima', -12.002758, -77.076731, 10, 'LIMA-NORTE', 'Jorge (recepción)', '+51 900 000 010', 'recepcion.nor10@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-NORTE', 10),
    ('NOR-11', 'Bodega El Carmen', 'STORE', 'Calle Lima 2212', 'Independencia', 'Lima', 'Lima', -12.002665, -77.047199, 10, 'LIMA-NORTE', 'Rosa (recepción)', '+51 900 000 011', 'recepcion.nor11@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-NORTE', 11),
    ('NOR-12', 'Bodega La Estrella', 'STORE', 'Av. Primavera 174', 'Comas', 'Lima', 'Lima', -11.919172, -77.063530, 10, 'LIMA-NORTE', 'Luis (recepción)', '+51 900 000 012', 'recepcion.nor12@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-NORTE', 12),
    ('NOR-13', 'Supermercados El Progreso', 'STORE', 'Av. Canadá 1148', 'Carabayllo', 'Lima', 'Lima', -11.875909, -77.026724, 30, 'LIMA-NORTE', 'Elena (recepción)', '+51 900 000 013', 'recepcion.nor13@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-NORTE', 13),
    ('NOR-14', 'Bodega La Canasta', 'STORE', 'Jr. Los Pinos 213', 'Los Olivos', 'Lima', 'Lima', -11.977028, -77.066963, 10, 'LIMA-NORTE', 'Gloria (recepción)', '+51 900 000 014', 'recepcion.nor14@clientes.vallenorte.example', 'Recibe de 14:00 a 18:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-NORTE', 14),
    ('SUR-01', 'Supermercados Los Pinos', 'STORE', 'Calle Los Olivos 676', 'San Juan de Miraflores', 'Lima', 'Lima', -12.160299, -76.971042, 30, 'LIMA-SUR', 'Teresa (recepción)', '+51 900 000 015', 'recepcion.sur01@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-SUR', 1),
    ('SUR-02', 'Market El Buen Precio', 'STORE', 'Av. Naranjal 2477', 'Villa María del Triunfo', 'Lima', 'Lima', -12.164109, -76.942542, 15, 'LIMA-SUR', 'Luis (recepción)', '+51 900 000 016', 'recepcion.sur02@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-SUR', 2),
    ('SUR-03', 'Bodega Mi Barrio', 'STORE', 'Av. Grau 1627', 'Villa El Salvador', 'Lima', 'Lima', -12.209364, -76.936329, 10, 'LIMA-SUR', 'Víctor (recepción)', '+51 900 000 017', 'recepcion.sur03@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-SUR', 3),
    ('SUR-04', 'Bodega El Buen Precio', 'STORE', 'Av. El Sol 2406', 'Chorrillos', 'Lima', 'Lima', -12.176996, -77.014981, 10, 'LIMA-SUR', 'Raúl (recepción)', '+51 900 000 018', 'recepcion.sur04@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-SUR', 4),
    ('SUR-05', 'Bodega Las Lomas', 'STORE', 'Calle San Martín 442', 'Villa El Salvador', 'Lima', 'Lima', -12.231206, -76.927538, 10, 'LIMA-SUR', 'María (recepción)', '+51 900 000 019', 'recepcion.sur05@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-SUR', 5),
    ('SUR-06', 'Minimarket La Económica', 'STORE', 'Av. Túpac Amaru 1846', 'Lurín', 'Lima', 'Lima', -12.270519, -76.870497, 15, 'LIMA-SUR', 'Rosa (recepción)', '+51 900 000 020', 'recepcion.sur06@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-SUR', 6),
    ('SUR-07', 'Market San Judas', 'STORE', 'Av. Canadá 957', 'Pachacámac', 'Lima', 'Lima', -12.226757, -76.858893, 15, 'LIMA-SUR', 'Teresa (recepción)', '+51 900 000 021', 'recepcion.sur07@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-SUR', 7),
    ('SUR-08', 'Bodega Los Andes', 'STORE', 'Calle Las Begonias 1215', 'San Juan de Miraflores', 'Lima', 'Lima', -12.150995, -76.978064, 10, 'LIMA-SUR', 'Hugo (recepción)', '+51 900 000 022', 'recepcion.sur08@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-SUR', 8),
    ('SUR-09', 'Autoservicio La Estrella', 'STORE', 'Calle Lima 850', 'Chorrillos', 'Lima', 'Lima', -12.183367, -77.007633, 20, 'LIMA-SUR', 'Jorge (recepción)', '+51 900 000 023', 'recepcion.sur09@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-SUR', 9),
    ('EST-01', 'Supermercados San Judas', 'STORE', 'Calle Lima 2135', 'Ate', 'Lima', 'Lima', -12.024317, -76.924813, 30, 'LIMA-ESTE', 'Ana (recepción)', '+51 900 000 024', 'recepcion.est01@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-ESTE', 1),
    ('EST-02', 'Distribuidora La Unión', 'CUSTOMER', 'Av. El Sol 162', 'Santa Anita', 'Lima', 'Lima', -12.042632, -76.966123, 30, 'LIMA-ESTE', 'María (recepción)', '+51 900 000 025', 'recepcion.est02@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-ESTE', 2),
    ('EST-03', 'Minimarket San Judas', 'STORE', 'Av. El Sol 1291', 'La Molina', 'Lima', 'Lima', -12.085317, -76.941159, 15, 'LIMA-ESTE', 'Rosa (recepción)', '+51 900 000 026', 'recepcion.est03@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-ESTE', 3),
    ('EST-04', 'Autoservicio San Pedro', 'STORE', 'Jr. Ayacucho 420', 'El Agustino', 'Lima', 'Lima', -12.048663, -76.998932, 20, 'LIMA-ESTE', 'María (recepción)', '+51 900 000 027', 'recepcion.est04@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-ESTE', 4),
    ('EST-05', 'Distribuidora El Progreso', 'CUSTOMER', 'Calle Los Olivos 1951', 'San Juan de Lurigancho', 'Lima', 'Lima', -11.981409, -77.007420, 30, 'LIMA-ESTE', 'Julia (recepción)', '+51 900 000 028', 'recepcion.est05@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-ESTE', 5),
    ('EST-06', 'Supermercados El Rápido', 'STORE', 'Jr. Los Pinos 577', 'Ate', 'Lima', 'Lima', -12.035368, -76.898186, 30, 'LIMA-ESTE', 'Gloria (recepción)', '+51 900 000 029', 'recepcion.est06@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-ESTE', 6),
    ('EST-07', 'Bodega La Fortuna', 'STORE', 'Av. Túpac Amaru 1797', 'San Juan de Lurigancho', 'Lima', 'Lima', -11.971657, -76.991289, 10, 'LIMA-ESTE', 'Gloria (recepción)', '+51 900 000 030', 'recepcion.est07@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-ESTE', 7),
    ('CTR-01', 'Bodega Santa Rosa', 'STORE', 'Calle Las Begonias 842', 'Cercado de Lima', 'Lima', 'Lima', -12.049900, -77.037239, 10, 'LIMA-CENTRO', 'Julia (recepción)', '+51 900 000 031', 'recepcion.ctr01@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-CENTRO', 1),
    ('CTR-02', 'Bodega Don Beto', 'STORE', 'Av. Primavera 1731', 'La Victoria', 'Lima', 'Lima', -12.069343, -77.020014, 10, 'LIMA-CENTRO', 'Raúl (recepción)', '+51 900 000 032', 'recepcion.ctr02@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-CENTRO', 2),
    ('CTR-03', 'Bodega El Puente', 'STORE', 'Jr. Huáscar 202', 'Breña', 'Lima', 'Lima', -12.055660, -77.048615, 10, 'LIMA-CENTRO', 'Luis (recepción)', '+51 900 000 033', 'recepcion.ctr03@clientes.vallenorte.example', 'Recibe de 14:00 a 18:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-CENTRO', 3),
    ('CTR-04', 'Bodega La Palmera', 'STORE', 'Calle Los Olivos 2164', 'Rímac', 'Lima', 'Lima', -12.028968, -77.035898, 10, 'LIMA-CENTRO', 'Carlos (recepción)', '+51 900 000 034', 'recepcion.ctr04@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-CENTRO', 4),
    ('CTR-05', 'Distribuidora La Palmera', 'CUSTOMER', 'Calle Las Begonias 229', 'Lince', 'Lima', 'Lima', -12.087386, -77.033799, 30, 'LIMA-CENTRO', 'Carlos (recepción)', '+51 900 000 035', 'recepcion.ctr05@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-CENTRO', 5),
    ('CTR-06', 'Distribuidora Nueva Esperanza', 'CUSTOMER', 'Av. Primavera 1609', 'La Victoria', 'Lima', 'Lima', -12.076961, -77.005027, 30, 'LIMA-CENTRO', 'Carlos (recepción)', '+51 900 000 036', 'recepcion.ctr06@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-CENTRO', 6),
    ('CAL-01', 'Distribuidora Las Flores', 'CUSTOMER', 'Jr. Huáscar 1427', 'Bellavista', 'Callao', 'Callao', -12.064403, -77.103357, 30, 'CALLAO', 'Víctor (recepción)', '+51 900 000 037', 'recepcion.cal01@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-CALLAO', 1),
    ('CAL-02', 'Distribuidora Santa Clara', 'CUSTOMER', 'Jr. Los Pinos 199', 'Callao', 'Callao', 'Callao', -12.052152, -77.133153, 30, 'CALLAO', 'Pedro (recepción)', '+51 900 000 038', 'recepcion.cal02@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-CALLAO', 2),
    ('CAL-03', 'Autoservicio Mi Tiendita', 'STORE', 'Av. Canadá 165', 'La Perla', 'Callao', 'Callao', -12.071764, -77.118717, 20, 'CALLAO', 'Elena (recepción)', '+51 900 000 039', 'recepcion.cal03@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-CALLAO', 3),
    ('CAL-04', 'Market El Sol', 'STORE', 'Jr. Los Pinos 758', 'Carmen de la Legua', 'Callao', 'Callao', -12.041666, -77.094578, 15, 'CALLAO', 'Hugo (recepción)', '+51 900 000 040', 'recepcion.cal04@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-CALLAO', 4),
    ('CAL-05', 'Minimarket Los Pinos', 'STORE', 'Av. Grau 399', 'Ventanilla', 'Callao', 'Callao', -11.873334, -77.125831, 15, 'CALLAO', 'María (recepción)', '+51 900 000 041', 'recepcion.cal05@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-CALLAO', 5),
    ('CAL-06', 'Minimarket La Familia', 'STORE', 'Jr. Los Pinos 1048', 'Callao', 'Callao', 'Callao', -12.049859, -77.120574, 15, 'CALLAO', 'Julia (recepción)', '+51 900 000 042', 'recepcion.cal06@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-CALLAO', 6),
    ('CAL-07', 'Minimarket Los Andes', 'STORE', 'Av. Naranjal 759', 'Bellavista', 'Callao', 'Callao', -12.059967, -77.099547, 15, 'CALLAO', 'Hugo (recepción)', '+51 900 000 043', 'recepcion.cal07@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-CALLAO', 7),
    ('CAL-08', 'Bodega Mi Tiendita', 'STORE', 'Calle Los Olivos 2493', 'Ventanilla', 'Callao', 'Callao', -11.892449, -77.118832, 10, 'CALLAO', 'Elena (recepción)', '+51 900 000 044', 'recepcion.cal08@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-CALLAO', 8),
    ('CAL-09', 'Minimarket La Bendición', 'STORE', 'Av. Primavera 880', 'La Perla', 'Callao', 'Callao', -12.075792, -77.111999, 15, 'CALLAO', 'Raúl (recepción)', '+51 900 000 045', 'recepcion.cal09@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-CALLAO', 9),
    ('CAL-10', 'Market La Fortuna', 'STORE', 'Calle Los Olivos 258', 'Callao', 'Callao', 'Callao', -12.031989, -77.121707, 15, 'CALLAO', 'Elena (recepción)', '+51 900 000 046', 'recepcion.cal10@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-CALLAO', 10),
    ('CAL-11', 'Distribuidora Central', 'CUSTOMER', 'Av. Túpac Amaru 584', 'Carmen de la Legua', 'Callao', 'Callao', -12.041461, -77.086330, 30, 'CALLAO', 'Teresa (recepción)', '+51 900 000 047', 'recepcion.cal11@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-CALLAO', 11),
    ('CAL-12', 'Minimarket La Canasta', 'STORE', 'Jr. Ayacucho 1082', 'Ventanilla', 'Callao', 'Callao', -11.864621, -77.137680, 15, 'CALLAO', 'María (recepción)', '+51 900 000 048', 'recepcion.cal12@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-CALLAO', 12),
    ('LMA-01', 'Bodega Santa Clara', 'STORE', 'Av. Primavera 1504', 'San Borja', 'Lima', 'Lima', -12.102240, -76.996361, 10, 'LIMA-CENTRO', 'Carmen (recepción)', '+51 900 000 049', 'recepcion.lma01@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-LIMA-MODERNA', 1),
    ('LMB-01', 'Bodega San Antonio', 'STORE', 'Av. El Sol 1530', 'Jesús María', 'Lima', 'Lima', -12.073913, -77.055643, 10, 'LIMA-CENTRO', 'Raúl (recepción)', '+51 900 000 050', 'recepcion.lmb01@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 2),
    ('LMA-02', 'Minimarket La Unión', 'STORE', 'Jr. Huáscar 720', 'Surquillo', 'Lima', 'Lima', -12.112519, -77.010849, 15, 'LIMA-CENTRO', 'Julia (recepción)', '+51 900 000 051', 'recepcion.lma02@clientes.vallenorte.example', 'Recibe de 14:00 a 18:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 3),
    ('LMB-02', 'Minimarket El Sol', 'STORE', 'Av. Naranjal 887', 'Pueblo Libre', 'Lima', 'Lima', -12.071185, -77.064139, 15, 'LIMA-CENTRO', 'Pedro (recepción)', '+51 900 000 052', 'recepcion.lmb02@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 4),
    ('LMA-03', 'Bodega El Rápido', 'STORE', 'Av. Universitaria 1090', 'Santiago de Surco', 'Lima', 'Lima', -12.118861, -76.998599, 10, 'LIMA-CENTRO', 'Gloria (recepción)', '+51 900 000 053', 'recepcion.lma03@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 5),
    ('LMB-03', 'Supermercados Don Beto', 'STORE', 'Calle Lima 2191', 'Magdalena del Mar', 'Lima', 'Lima', -12.100140, -77.065271, 30, 'LIMA-CENTRO', 'Teresa (recepción)', '+51 900 000 054', 'recepcion.lmb03@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 6),
    ('LMA-04', 'Minimarket El Trébol', 'STORE', 'Jr. Junín 2067', 'San Borja', 'Lima', 'Lima', -12.103206, -76.992022, 15, 'LIMA-CENTRO', 'Teresa (recepción)', '+51 900 000 055', 'recepcion.lma04@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-LIMA-MODERNA', 7),
    ('LMB-04', 'Bodega La Familia', 'STORE', 'Calle San Martín 470', 'San Miguel', 'Lima', 'Lima', -12.078610, -77.078606, 10, 'LIMA-CENTRO', 'María (recepción)', '+51 900 000 056', 'recepcion.lmb04@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-LIMA-MODERNA', 8),
    ('LMA-05', 'Bodega Doña Juana', 'STORE', 'Jr. Junín 1674', 'Surquillo', 'Lima', 'Lima', -12.111679, -77.009835, 10, 'LIMA-CENTRO', 'Hugo (recepción)', '+51 900 000 057', 'recepcion.lma05@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-LIMA-MODERNA', 9),
    ('LMB-05', 'Supermercados El Faro', 'STORE', 'Jr. Ayacucho 1344', 'Jesús María', 'Lima', 'Lima', -12.078275, -77.045486, 30, 'LIMA-CENTRO', 'Luis (recepción)', '+51 900 000 058', 'recepcion.lmb05@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 10),
    ('LMA-06', 'Autoservicio Los Pinos', 'STORE', 'Jr. Huáscar 1027', 'Santiago de Surco', 'Lima', 'Lima', -12.126391, -77.001480, 20, 'LIMA-CENTRO', 'Rosa (recepción)', '+51 900 000 059', 'recepcion.lma06@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-LIMA-MODERNA', 11),
    ('LMB-06', 'Bodega El Paisa', 'STORE', 'Av. El Sol 1308', 'Pueblo Libre', 'Lima', 'Lima', -12.076631, -77.064424, 10, 'LIMA-CENTRO', 'Hugo (recepción)', '+51 900 000 060', 'recepcion.lmb06@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 12),
    ('LMA-07', 'Bodega La Económica', 'STORE', 'Calle Los Olivos 1618', 'San Borja', 'Lima', 'Lima', -12.093268, -76.993632, 10, 'LIMA-CENTRO', 'Miguel (recepción)', '+51 900 000 061', 'recepcion.lma07@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 13),
    ('LMB-07', 'Autoservicio La Bendición', 'STORE', 'Jr. Los Pinos 1688', 'Magdalena del Mar', 'Lima', 'Lima', -12.090088, -77.066501, 20, 'LIMA-CENTRO', 'Carmen (recepción)', '+51 900 000 062', 'recepcion.lmb07@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-LIMA-MODERNA', 14),
    ('LMA-08', 'Bodega Don Lucho', 'STORE', 'Av. Grau 1982', 'Surquillo', 'Lima', 'Lima', -12.109562, -77.020067, 10, 'LIMA-CENTRO', 'Carmen (recepción)', '+51 900 000 063', 'recepcion.lma08@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-LIMA-MODERNA', 15),
    ('LMB-08', 'Bodega Doña Carmen', 'STORE', 'Av. Primavera 2278', 'San Miguel', 'Lima', 'Lima', -12.081201, -77.076956, 10, 'LIMA-CENTRO', 'Julia (recepción)', '+51 900 000 064', 'recepcion.lmb08@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-LIMA-MODERNA', 16),
    ('LMA-09', 'Bodega San Pedro', 'STORE', 'Jr. Junín 1485', 'Santiago de Surco', 'Lima', 'Lima', -12.121380, -76.988338, 10, 'LIMA-CENTRO', 'Elena (recepción)', '+51 900 000 065', 'recepcion.lma09@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 17),
    ('LMB-09', 'Bodega La Esquina', 'STORE', 'Av. Universitaria 1409', 'Jesús María', 'Lima', 'Lima', -12.084719, -77.040975, 10, 'LIMA-CENTRO', 'Jorge (recepción)', '+51 900 000 066', 'recepcion.lmb09@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 18),
    ('LMA-10', 'Minimarket Don Lucho', 'STORE', 'Av. Túpac Amaru 445', 'San Borja', 'Lima', 'Lima', -12.104186, -76.997487, 15, 'LIMA-CENTRO', 'Rosa (recepción)', '+51 900 000 067', 'recepcion.lma10@clientes.vallenorte.example', 'Recibe de 09:00 a 13:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-LIMA-MODERNA', 19),
    ('LMB-10', 'Minimarket Mi Barrio', 'STORE', 'Av. El Sol 1262', 'Pueblo Libre', 'Lima', 'Lima', -12.073683, -77.066927, 15, 'LIMA-CENTRO', 'Teresa (recepción)', '+51 900 000 068', 'recepcion.lmb10@clientes.vallenorte.example', 'Recibe de 14:00 a 18:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-LIMA-MODERNA', 20),
    ('LMA-11', 'Market Central', 'STORE', 'Av. Canadá 733', 'Surquillo', 'Lima', 'Lima', -12.110669, -77.009795, 15, 'LIMA-CENTRO', 'Miguel (recepción)', '+51 900 000 069', 'recepcion.lma11@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Ingreso por el almacén posterior; rampa disponible.', 'RUTA-LIMA-MODERNA', 21),
    ('LMB-11', 'Minimarket Virgen de Fátima', 'STORE', 'Calle Las Begonias 1414', 'Magdalena del Mar', 'Lima', 'Lima', -12.085032, -77.071736, 15, 'LIMA-CENTRO', 'Gloria (recepción)', '+51 900 000 070', 'recepcion.lmb11@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-LIMA-MODERNA', 22),
    ('LMA-12', 'Bodega San Judas', 'STORE', 'Av. Universitaria 2400', 'Santiago de Surco', 'Lima', 'Lima', -12.122627, -76.994229, 10, 'LIMA-CENTRO', 'Carlos (recepción)', '+51 900 000 071', 'recepcion.lma12@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-LIMA-MODERNA', 23),
    ('LMB-12', 'Bodega Sol de Oro', 'STORE', 'Calle San Martín 2302', 'San Miguel', 'Lima', 'Lima', -12.084521, -77.076364, 10, 'LIMA-CENTRO', 'Teresa (recepción)', '+51 900 000 072', 'recepcion.lmb12@clientes.vallenorte.example', 'Recibe de 10:00 a 14:00. Coordinar por WhatsApp 15 min antes de llegar.', 'RUTA-LIMA-MODERNA', 24),
    ('LMA-13', 'Supermercados La Económica', 'STORE', 'Av. Los Próceres 2077', 'San Borja', 'Lima', 'Lima', -12.090580, -76.993300, 30, 'LIMA-CENTRO', 'Carmen (recepción)', '+51 900 000 073', 'recepcion.lma13@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 25),
    ('LMB-13', 'Bodega Brisas', 'STORE', 'Jr. Junín 1417', 'Jesús María', 'Lima', 'Lima', -12.070774, -77.051595, 10, 'LIMA-CENTRO', 'Gloria (recepción)', '+51 900 000 074', 'recepcion.lmb13@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 26),
    ('LMA-14', 'Minimarket Don Beto', 'STORE', 'Av. Naranjal 1062', 'Surquillo', 'Lima', 'Lima', -12.113571, -77.023384, 15, 'LIMA-CENTRO', 'Teresa (recepción)', '+51 900 000 075', 'recepcion.lma14@clientes.vallenorte.example', 'Recibe de 07:00 a 11:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-LIMA-MODERNA', 27),
    ('LMB-14', 'Distribuidora San Pedro', 'CUSTOMER', 'Calle Los Olivos 2066', 'Pueblo Libre', 'Lima', 'Lima', -12.076905, -77.060195, 30, 'LIMA-CENTRO', 'Jorge (recepción)', '+51 900 000 076', 'recepcion.lmb14@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Zona de carga y descarga sólo hasta las 11:00.', 'RUTA-LIMA-MODERNA', 28),
    ('LMA-15', 'Bodega La Bendición', 'STORE', 'Av. Primavera 2166', 'Santiago de Surco', 'Lima', 'Lima', -12.117967, -76.990444, 10, 'LIMA-CENTRO', 'Raúl (recepción)', '+51 900 000 077', 'recepcion.lma15@clientes.vallenorte.example', 'Recibe de 08:00 a 17:00. Pedir a la encargada que firme la guía y el cargo.', 'RUTA-LIMA-MODERNA', 29),
    ('LMB-15', 'Autoservicio Sol de Oro', 'STORE', 'Calle Los Olivos 918', 'Magdalena del Mar', 'Lima', 'Lima', -12.092521, -77.068690, 20, 'LIMA-CENTRO', 'Rosa (recepción)', '+51 900 000 078', 'recepcion.lmb15@clientes.vallenorte.example', 'Recibe de 14:00 a 18:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 30),
    ('LMA-16', 'Minimarket Las Flores', 'STORE', 'Jr. Los Pinos 2285', 'San Borja', 'Lima', 'Lima', -12.091607, -76.995797, 15, 'LIMA-CENTRO', 'Elena (recepción)', '+51 900 000 079', 'recepcion.lma16@clientes.vallenorte.example', 'Recibe de 08:00 a 12:00. Estacionar en la calle lateral; no hay cochera.', 'RUTA-LIMA-MODERNA', 31),
    ('LMB-16', 'Distribuidora Las Lomas', 'CUSTOMER', 'Av. Primavera 1248', 'San Miguel', 'Lima', 'Lima', -12.076589, -77.082225, 30, 'LIMA-CENTRO', 'Carmen (recepción)', '+51 900 000 080', 'recepcion.lmb16@clientes.vallenorte.example', 'Recibe de 06:00 a 10:00. Tocar timbre; descargar por la puerta lateral.', 'RUTA-LIMA-MODERNA', 32)
)
INSERT INTO tms.location (company_id, code, name, location_type, address, district, province, department, country,
                          latitude, longitude, time_zone, service_time_minutes, zone_id, contact_name, contact_phone,
                          contact_email, delivery_instructions, geo_source, geofence_radius_m)
SELECT c.id, v.code, v.name, v.location_type, v.address, v.district, v.province, v.department, 'PE', v.lat, v.lon,
       'America/Lima', v.service_minutes, z.id, v.contact, v.phone, v.email, v.instructions, 'MANUAL', 150
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN v
JOIN tms.zone z ON z.company_id = c.id AND z.code = v.zone_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- Cuatro clientes NUEVOS con la dirección tal como la dictó el vendedor: desordenada, en mayúsculas o
-- minúsculas, con referencias, y SIN coordenadas. Son los de la escena «Dirección normalizada por IA»
-- + «Geocodificar sin coordenadas». No están en ninguna ruta todavía: un cliente sin ubicar no se rutea.
INSERT INTO tms.location (company_id, code, name, location_type, address, address_reference, district, province,
                          department, country, time_zone, service_time_minutes, zone_id, contact_name, contact_phone,
                          contact_email, delivery_instructions)
SELECT c.id, v.code, v.name, 'STORE', v.address, v.reference, v.district, 'Lima', 'Lima', 'PE', 'America/Lima',
       v.minutes, z.id, v.contact, v.phone, v.email, v.instructions
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('NUE-01', 'Bodega Los Geranios', 'jr. los geranios 345 urb el trebol 2da etapa LOS OLIVOS - lima',
     'frente al parque, al costado de la botica', NULL, 'LIMA-NORTE', 10, 'Nelly (recepción)', '+51 900 000 081',
     'recepcion.nue01@clientes.vallenorte.example', 'Cliente nuevo: confirmar ubicación en la primera visita.'),
    ('NUE-02', 'Minimarket El Cruce', 'AV. TUPAC AMARU KM 22 MZ B LT 14 - CARABAYLLO (ALT. PARADERO EL CRUCE)',
     NULL, NULL, 'LIMA-NORTE', 15, 'Wilmer (recepción)', '+51 900 000 082',
     'recepcion.nue02@clientes.vallenorte.example', 'Cliente nuevo: confirmar ubicación en la primera visita.'),
    ('NUE-03', 'Bodega Manchay Alto', 'calle 5 mz.k lt.8 asoc. viv. los jardines de manchay pachacamac',
     'subiendo por la av victor malasquez, 2 cuadras arriba del colegio', 'Pachacámac', 'LIMA-SUR', 10,
     'Yolanda (recepción)', '+51 900 000 083', 'recepcion.nue03@clientes.vallenorte.example',
     'Cliente nuevo: calle de tierra, entrar con camión chico.'),
    ('NUE-04', 'Autoservicio Gran Chimú', 'av. gran chimu 1240 zarate sjl alt. paradero 12', NULL,
     'San Juan de Lurigancho', 'LIMA-ESTE', 20, 'Rubén (recepción)', '+51 900 000 084',
     'recepcion.nue04@clientes.vallenorte.example', 'Cliente nuevo: confirmar ubicación en la primera visita.')
) AS v(code, name, address, reference, district, zone_code, minutes, contact, phone, email, instructions)
JOIN tms.zone z ON z.company_id = c.id AND z.code = v.zone_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

INSERT INTO tms.location_role (location_id, role)
SELECT l.id, CASE WHEN l.code IN ('CD-LURIN', 'CD-CALLAO') THEN 'ORIGIN' ELSE 'DESTINATION' END
FROM tms.location l
JOIN tms.company c ON c.id = l.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
ON CONFLICT DO NOTHING;

-- Una frecuencia diaria, sin corte ni anticipación (ADR-014): la demo no pelea con un corte que
-- dependa de la hora a la que alguien corrió el runner, y funciona cualquier día de la semana.
INSERT INTO tms.frequency (company_id, code, name, description)
SELECT c.id, v.code, v.name, v.description
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('FRQ-DIARIA',  'Diaria',            'Reparto todos los días'),
    ('FRQ-LUN-SAB', 'Lunes a sábado',    'Reparto de lunes a sábado (clientes que no reciben domingo)')
) AS v(code, name, description)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

INSERT INTO tms.frequency_weekly_rule (frequency_id, day_of_week, enabled)
SELECT f.id, d.day, true
FROM tms.frequency f
JOIN tms.company c ON c.id = f.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN generate_series(1, 7) AS d(day)
WHERE f.code = 'FRQ-DIARIA' OR (f.code = 'FRQ-LUN-SAB' AND d.day <= 6)
ON CONFLICT DO NOTHING;

-- Seis rutas maestras; cada cliente en UNA sola (en dos, su pedido quedaría BLOQUEADO por
-- ROUTE_AMBIGUOUS). Norte y Callao salen del CD Callao; el resto, del CD Lurín.
INSERT INTO tms.route (company_id, code, name, origin_id, zone_id, frequency_id, reference_distance_km,
                       reference_duration_minutes)
SELECT c.id, v.code, v.name, l.id, z.id, f.id, v.km, v.minutes
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.frequency f ON f.company_id = c.id AND f.code = 'FRQ-DIARIA'
CROSS JOIN (VALUES
    ('RUTA-NORTE',        'CD Callao -> Lima Norte',                    'CD-CALLAO', 'LIMA-NORTE',  42, 300),
    ('RUTA-CALLAO',       'CD Callao -> Callao y Ventanilla',           'CD-CALLAO', 'CALLAO',      38, 280),
    ('RUTA-SUR',          'CD Lurín -> Lima Sur',                       'CD-LURIN',  'LIMA-SUR',    48, 320),
    ('RUTA-ESTE',         'CD Lurín -> Lima Este',                      'CD-LURIN',  'LIMA-ESTE',   70, 360),
    ('RUTA-CENTRO',       'CD Lurín -> Cercado, La Victoria y Rímac',   'CD-LURIN',  'LIMA-CENTRO', 66, 330),
    ('RUTA-LIMA-MODERNA', 'CD Lurín -> Lima Moderna (ruta heredada)',   'CD-LURIN',  'LIMA-CENTRO', 95, 480)
) AS v(code, name, origin_code, zone_code, km, minutes)
JOIN tms.location l ON l.company_id = c.id AND l.code = v.origin_code
JOIN tms.zone z ON z.company_id = c.id AND z.code = v.zone_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- Las paradas de cada ruta, con la secuencia de la lista de destinos de arriba.
-- NOT EXISTS y no ON CONFLICT: `uq_route_stop_route_sequence` es DEFERRABLE (ver qas_seed.sql).
INSERT INTO tms.route_stop (route_id, company_id, destination_id, sequence)
SELECT r.id, r.company_id, l.id,
       CASE WHEN l.code LIKE 'LMA-%' THEN 2 * substr(l.code, 5)::int - 1
            WHEN l.code LIKE 'LMB-%' THEN 2 * substr(l.code, 5)::int
            ELSE substr(l.code, 5)::int END
FROM tms.route r
JOIN tms.company c ON c.id = r.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.location l ON l.company_id = r.company_id
 AND l.code ~ CASE r.code
        WHEN 'RUTA-NORTE'        THEN '^NOR-[0-9]{2}$'
        WHEN 'RUTA-CALLAO'       THEN '^CAL-[0-9]{2}$'
        WHEN 'RUTA-SUR'          THEN '^SUR-[0-9]{2}$'
        WHEN 'RUTA-ESTE'         THEN '^EST-[0-9]{2}$'
        WHEN 'RUTA-CENTRO'       THEN '^CTR-[0-9]{2}$'
        WHEN 'RUTA-LIMA-MODERNA' THEN '^LM[AB]-[0-9]{2}$'
    END
WHERE NOT EXISTS (SELECT 1 FROM tms.route_stop rs WHERE rs.route_id = r.id AND rs.destination_id = l.id);

-- 3b. Muelles (citas de muelle, V41): cuatro en Lurín, dos en Callao; lunes a sábado 06:00-20:00
-- en hora local (minutos desde la medianoche, como los escribe la API). El domingo no tiene fila:
-- con horario, el día que falta se lee como cerrado.
INSERT INTO tms.location_resource (company_id, location_id, code, name, resource_type, default_slot_minutes)
SELECT c.id, l.id, v.code, v.name, 'DOCK', v.slot
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('CD-LURIN',  'MUELLE-01', 'Muelle 1 · despacho Lima Sur y Este',   45),
    ('CD-LURIN',  'MUELLE-02', 'Muelle 2 · despacho Lima Centro',       45),
    ('CD-LURIN',  'MUELLE-03', 'Muelle 3 · despacho Lima Moderna',      45),
    ('CD-LURIN',  'MUELLE-04', 'Muelle 4 · recepción de proveedores',   60),
    ('CD-CALLAO', 'MUELLE-01', 'Muelle 1 · despacho Lima Norte',        45),
    ('CD-CALLAO', 'MUELLE-02', 'Muelle 2 · despacho Callao',            45)
) AS v(location_code, code, name, slot)
JOIN tms.location l ON l.company_id = c.id AND l.code = v.location_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (location_id, code) DO NOTHING;

INSERT INTO tms.resource_calendar (company_id, resource_id, day_of_week, opens_at_minutes, closes_at_minutes)
SELECT r.company_id, r.id, d.day, 360, 1200
FROM tms.location_resource r
JOIN tms.company c ON c.id = r.company_id AND c.code = 'QAS-VALLE-NORTE'
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN generate_series(1, 6) AS d(day)
ON CONFLICT (resource_id, day_of_week) DO NOTHING;

-- 4. Materiales con perfil físico (ADR-022) --------------------------------------------------------
--
-- En producción los escribe el almacén por la API de integración; aquí, como en el respaldo de
-- PLAPASA, por SQL y con source_system 'EWM'. Medidas de la unidad de despacho (caja, fardo, saco).
-- Las cajas se APILAN (stack_max_quantity = cuántas por columna); las jabas y baldes vacíos se
-- ANIDAN (nest_increment_m = cuánto sube la pila por cada unidad encajada).
INSERT INTO tms.material_profile (company_id, material_code, description, source_system, source_updated_at,
                                  length_m, width_m, height_m, unit_weight_kg, unit_volume_m3, stack_mode,
                                  stack_max_quantity, nest_increment_m, max_top_load_kg, orientation_locked)
SELECT c.id, v.code, v.description, 'EWM', (:'anchor'::date - 30)::timestamp AT TIME ZONE 'America/Lima',
       v.l, v.w, v.h, v.kg, round(v.l * v.w * v.h, 4), v.mode, v.max_qty, v.nest, v.top, v.locked
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('VN-ACE-1L',   'Aceite vegetal 1 L x 12 (caja)',              0.320, 0.240, 0.280, 11.500, 'STACKABLE', 6,  NULL::numeric, 80.0,  true),
    ('VN-LEC-400',  'Leche evaporada 400 g x 48 (caja)',           0.400, 0.270, 0.210, 20.200, 'STACKABLE', 7,  NULL, 140.0, true),
    ('VN-ARZ-5K',   'Arroz extra 5 kg x 5 (fardo)',                0.550, 0.380, 0.180, 25.300, 'STACKABLE', 8,  NULL, 200.0, false),
    ('VN-AZU-1K',   'Azúcar rubia 1 kg x 10 (fardo)',              0.400, 0.280, 0.150, 10.100, 'STACKABLE', 10, NULL, 120.0, false),
    ('VN-FID-500',  'Fideos spaghetti 500 g x 20 (fardo)',         0.450, 0.300, 0.200, 10.300, 'STACKABLE', 8,  NULL, 60.0,  false),
    ('VN-DET-2K',   'Detergente en polvo 2 kg x 6 (caja)',         0.420, 0.300, 0.300, 12.400, 'STACKABLE', 6,  NULL, 90.0,  true),
    ('VN-PHG-24',   'Papel higiénico 24 rollos (paquete)',         0.450, 0.350, 0.400, 3.200,  'STACKABLE', 5,  NULL, 15.0,  false),
    ('VN-AGU-625',  'Agua de mesa 625 ml x 15 (paquete)',          0.330, 0.200, 0.250, 9.700,  'STACKABLE', 6,  NULL, 60.0,  true),
    ('VN-GAS-500',  'Gaseosa 500 ml x 12 (paquete)',               0.270, 0.200, 0.230, 6.500,  'STACKABLE', 6,  NULL, 45.0,  true),
    ('VN-GAL-24',   'Galletas surtidas x 24 (caja)',               0.380, 0.250, 0.200, 4.100,  'STACKABLE', 8,  NULL, 20.0,  true),
    ('VN-BID-20L',  'Agua de mesa bidón 20 L (retornable)',        0.300, 0.300, 0.500, 20.800, 'STACKABLE', 4,  NULL, 70.0,  true),
    ('VN-JAB-VAC',  'Jaba plástica vacía retornable',              0.600, 0.400, 0.300, 1.800,  'NESTABLE',  20, 0.045, 300.0, true),
    ('VN-BAL-10L',  'Balde plástico 10 L con tapa (promocional)',  0.300, 0.300, 0.280, 0.600,  'NESTABLE',  25, 0.030, 40.0,  true)
) AS v(code, description, l, w, h, kg, mode, max_qty, nest, top, locked)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, material_code) DO NOTHING;

-- 5. Transportistas, flota y conductores -------------------------------------------------------------
--
-- RUCs (dígito verificador de SUNAT, prefijo 2099 no asignado):
--   RIMAC  20999000208 · ANDINA 20999000305 · CEN 20999000402
INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type, tax_id_value, contact_name, phone, email,
                         payment_terms_days, external_reference)
SELECT c.id, v.code, v.name, 'RUC', v.ruc, v.contact, v.phone, v.email, v.terms, v.code
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('RIMAC',  'Transportes Rímac SAC',     '20999000208', 'Operaciones Rímac',  '+51 900 100 011', 'operaciones@transportesrimac.example', 30),
    ('ANDINA', 'Logística Andina EIRL',     '20999000305', 'Despacho Andina',    '+51 900 100 012', 'despacho@logisticaandina.example',     30),
    ('CEN',    'Carga Express del Norte',   '20999000402', 'Tráfico CEN',        '+51 900 100 013', 'trafico@cargaexpressnorte.example',    15)
) AS v(code, name, ruc, contact, phone, email, terms)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- Tipos de vehículo con medidas interiores útiles y factor de emisión (kg CO2e/km, diésel; valores
-- de DEMOSTRACIÓN del orden de los factores públicos por tamaño de camión).
INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg, max_volume_m3, max_pallets, length_m, width_m,
                              height_m, body_type, axles, load_floor_fill_factor, fuel_type,
                              emission_factor_kg_co2e_per_km)
SELECT c.id, v.code, v.name, v.kg, v.m3, v.pallets, v.l, v.w, v.h, 'DRY_VAN', 2, 0.85, 'DIESEL', v.factor
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('FURGON-3T', 'Furgón 3 t (caja 4,2 x 2,0 x 1,9 m)',   3000, 15.96, 6,  4.20, 2.00, 1.90, 0.3200),
    ('CAMION-5T', 'Camión 5 t (caja 5,6 x 2,3 x 2,1 m)',   5000, 27.05, 10, 5.60, 2.30, 2.10, 0.5200),
    ('CAMION-8T', 'Camión 8 t (caja 6,8 x 2,4 x 2,3 m)',   8000, 37.54, 14, 6.80, 2.40, 2.30, 0.7500)
) AS v(code, name, kg, m3, pallets, l, w, h, factor)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

INSERT INTO tms.vehicle (company_id, code, license_plate, vehicle_type_id, carrier_id, external_reference)
SELECT c.id, v.code, v.plate, vt.id, ca.id, v.plate
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('RIM-01', 'VN1-101', 'FURGON-3T', 'RIMAC'),
    ('RIM-02', 'VN1-102', 'CAMION-5T', 'RIMAC'),
    ('RIM-03', 'VN1-103', 'CAMION-5T', 'RIMAC'),
    ('RIM-04', 'VN1-104', 'CAMION-8T', 'RIMAC'),
    ('AND-01', 'VN2-201', 'FURGON-3T', 'ANDINA'),
    ('AND-02', 'VN2-202', 'CAMION-5T', 'ANDINA'),
    ('AND-03', 'VN2-203', 'CAMION-8T', 'ANDINA'),
    ('CEN-01', 'VN3-301', 'FURGON-3T', 'CEN'),
    ('CEN-02', 'VN3-302', 'CAMION-5T', 'CEN'),
    ('CEN-03', 'VN3-303', 'CAMION-8T', 'CEN'),
    ('CEN-04', 'VN3-304', 'CAMION-8T', 'CEN')
) AS v(code, plate, type_code, carrier_code)
JOIN tms.vehicle_type vt ON vt.company_id = c.id AND vt.code = v.type_code
JOIN tms.carrier ca ON ca.company_id = c.id AND ca.code = v.carrier_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- Conductores: DNI de 8 dígitos en un rango ficticio (49 99x xxx) y licencia peruana = letra Q + DNI.
-- Categorías A-IIb (hasta 5 t) y A-IIIb (camión pesado). Nombres inventados.
INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type, document_number, phone,
                        license_number, license_category, license_expires_on, carrier_id)
SELECT c.id, v.code, v.first_name, v.last_name, 'DNI', v.dni, v.phone, 'Q' || v.dni, v.category,
       :'anchor'::date + v.expires_in_days, ca.id
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('COND-RIM-01', 'Julio',   'Quispe Demo',   '49990101', '+51 900 100 101', 'A-IIB',  'RIMAC',  420),
    ('COND-RIM-02', 'Marco',   'Huamán Demo',   '49990102', '+51 900 100 102', 'A-IIIB', 'RIMAC',  610),
    ('COND-RIM-03', 'Renzo',   'Salazar Demo',  '49990103', '+51 900 100 103', 'A-IIIB', 'RIMAC',  5),
    ('COND-AND-01', 'Wilber',  'Condori Demo',  '49990201', '+51 900 100 201', 'A-IIB',  'ANDINA', 300),
    ('COND-AND-02', 'Edwin',   'Ramos Demo',    '49990202', '+51 900 100 202', 'A-IIIB', 'ANDINA', 540),
    ('COND-AND-03', 'Fredy',   'Mamani Demo',   '49990203', '+51 900 100 203', 'A-IIIB', 'ANDINA', 700),
    ('COND-CEN-01', 'Henry',   'Torres Demo',   '49990301', '+51 900 100 301', 'A-IIB',  'CEN',    365),
    ('COND-CEN-02', 'Óscar',   'Vilca Demo',    '49990302', '+51 900 100 302', 'A-IIIB', 'CEN',    480),
    ('COND-CEN-03', 'Percy',   'Ccama Demo',    '49990303', '+51 900 100 303', 'A-IIIB', 'CEN',    200)
) AS v(code, first_name, last_name, dni, phone, category, carrier_code, expires_in_days)
JOIN tms.carrier ca ON ca.company_id = c.id AND ca.code = v.carrier_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- 5b. Documentos de flota (V72): política, ventana de alerta y papeles -----------------------------
--
-- Tarjeta de propiedad, revisión técnica y SOAT bloquean vencidos; permiso MTC y póliza de carga avisan.
INSERT INTO tms.fleet_document_policy (company_id, document_type, mandatory, enforcement)
SELECT c.id, v.document_type, v.mandatory, v.enforcement
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('REGISTRATION',         true,  'BLOCK'),
    ('TECHNICAL_INSPECTION', true,  'BLOCK'),
    ('MANDATORY_INSURANCE',  true,  'BLOCK'),
    ('OPERATING_PERMIT',     true,  'WARN'),
    ('CARGO_INSURANCE',      false, 'WARN')
) AS v(document_type, mandatory, enforcement)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, document_type) DO UPDATE
    SET mandatory = EXCLUDED.mandatory, enforcement = EXCLUDED.enforcement;

INSERT INTO tms.fleet_compliance_settings (company_id, expiry_alert_days)
SELECT c.id, 30
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id) DO UPDATE SET expiry_alert_days = EXCLUDED.expiry_alert_days;

-- Todos los vehículos con sus cuatro papeles al día (vencen entre 4 y 11 meses después del ancla),
-- y CUATRO casos a la vista para «Documentos de flota», ninguno que bloquee la demo:
--   VN1-103 revisión técnica vence en 3 días   VN3-302 SOAT vence en 5 días
--   VN2-202 póliza de carga venció hace 6 días (sólo avisa)
--   COND-RIM-03 licencia vence en 5 días (en la ficha del conductor)
INSERT INTO tms.fleet_document (company_id, subject_type, vehicle_id, document_type, document_number, issuer,
                                issued_on, expires_on)
SELECT c.id, 'VEHICLE', ve.id, d.document_type,
       d.prefix || '-' || replace(ve.license_plate, '-', '') || '-' || to_char(:'anchor'::date, 'YYYY'),
       d.issuer,
       :'anchor'::date + coalesce(x.expires_in, d.base_days + (abs(hashtext(ve.code || d.document_type)) % 210)) - 365,
       :'anchor'::date + coalesce(x.expires_in, d.base_days + (abs(hashtext(ve.code || d.document_type)) % 210))
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.vehicle ve ON ve.company_id = c.id
CROSS JOIN (VALUES
    ('REGISTRATION',         'TIVE', 'SUNARP (demo)',                     120),
    ('TECHNICAL_INSPECTION', 'CITV', 'Centro de inspección técnica (demo)', 120),
    ('MANDATORY_INSURANCE',  'SOAT', 'Aseguradora demo S.A.',             120),
    ('OPERATING_PERMIT',     'MTC',  'MTC (demo)',                        120),
    ('CARGO_INSURANCE',      'POL',  'Aseguradora demo S.A.',             120)
) AS d(document_type, prefix, issuer, base_days)
LEFT JOIN (VALUES
    ('VN1-103', 'TECHNICAL_INSPECTION', 3),
    ('VN3-302', 'MANDATORY_INSURANCE',  5),
    ('VN2-202', 'CARGO_INSURANCE',     -6)
) AS x(plate, document_type, expires_in) ON x.plate = ve.license_plate AND x.document_type = d.document_type
WHERE c.code = 'QAS-VALLE-NORTE'
  AND NOT EXISTS (
    SELECT 1 FROM tms.fleet_document f
    WHERE f.vehicle_id = ve.id AND f.document_type = d.document_type);

INSERT INTO tms.fleet_document (company_id, subject_type, driver_id, document_type, document_number, issuer,
                                issued_on, expires_on)
SELECT c.id, 'DRIVER', dr.id, 'MEDICAL_CERTIFICATE', 'CM-' || dr.document_number, 'Centro médico ocupacional (demo)',
       :'anchor'::date - 200, :'anchor'::date + 165 + (abs(hashtext(dr.code)) % 120)
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.driver dr ON dr.company_id = c.id
WHERE c.code = 'QAS-VALLE-NORTE'
  AND NOT EXISTS (
    SELECT 1 FROM tms.fleet_document f WHERE f.driver_id = dr.id AND f.document_type = 'MEDICAL_CERTIFICATE');

-- 5c. Usuarios del portal del transportista (ADR-018): membresía de la empresa atada al transportista,
-- sólo con CARRIER_OPERATOR. Ven los viajes de su transportista cuando llega el despacho del almacén.
INSERT INTO tms.membership (app_user_id, organization_id, company_id, carrier_id)
SELECT u.id, c.organization_id, c.id, ca.id
FROM (VALUES
    ('operaciones@transportesrimac.example',     'RIMAC'),
    ('conductor.rimac@transportesrimac.example', 'RIMAC'),
    ('despacho@logisticaandina.example',         'ANDINA'),
    ('trafico@cargaexpressnorte.example',        'CEN')
) AS v(email, carrier_code)
JOIN tms.app_user u ON u.email = v.email
JOIN tms.company c ON c.code = 'QAS-VALLE-NORTE'
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.carrier ca ON ca.company_id = c.id AND ca.code = v.carrier_code
ON CONFLICT DO NOTHING;

INSERT INTO tms.membership_role (membership_id, role_id)
SELECT m.id, r.id
FROM tms.membership m
JOIN tms.organization o ON o.id = m.organization_id AND o.code = 'QAS-VALLE-NORTE'
JOIN tms.role r ON r.code = 'CARRIER_OPERATOR'
WHERE m.carrier_id IS NOT NULL
ON CONFLICT DO NOTHING;

-- 6. Comercial: tarifas, tolerancias y cuentas contables --------------------------------------------
--
-- Tarifas en soles por transportista: cargo fijo, por km, por parada y recargo por combustible. Es lo
-- que la conciliación compara componente por componente con la factura (ADR-024, V64).
INSERT INTO tms.rate_card (company_id, code, name, carrier_id, scope, currency, valid_from, base_amount, amount_per_km,
                           amount_per_stop, fuel_surcharge_percent, minimum_amount)
SELECT c.id, v.code, v.name, ca.id, 'CARRIER', 'PEN', date_trunc('year', :'anchor'::date)::date - 365,
       v.base, v.per_km, v.per_stop, v.fuel, v.minimum
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('RIMAC-PEN',  'Transportes Rímac · Lima y Callao (PEN)',      'RIMAC',  180.00, 2.1000, 12.0000, 6.0000, 250.00),
    ('ANDINA-PEN', 'Logística Andina · Lima y Callao (PEN)',       'ANDINA', 160.00, 2.3000, 10.0000, 5.0000, 230.00),
    ('CEN-PEN',    'Carga Express del Norte · Lima y Callao (PEN)', 'CEN',    150.00, 2.0000, 15.0000, 8.0000, 220.00)
) AS v(code, name, carrier_code, base, per_km, per_stop, fuel, minimum)
JOIN tms.carrier ca ON ca.company_id = c.id AND ca.code = v.carrier_code
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, code) DO NOTHING;

-- Tolerancia de la empresa: S/ 5,00 o 1 %. Una factura que difiere en céntimos concilia; un recargo
-- de combustible inflado, no.
INSERT INTO tms.tolerance_policy (company_id, absolute_amount, percentage, currency)
SELECT c.id, 5.00, 1.000, 'PEN'
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
WHERE c.code = 'QAS-VALLE-NORTE'
  AND NOT EXISTS (SELECT 1 FROM tms.tolerance_policy t WHERE t.company_id = c.id AND t.carrier_id IS NULL AND t.active);

-- Plan de cuentas (PCGE peruano, cuentas de ejemplo) para las provisiones y el asiento del pago.
INSERT INTO tms.gl_account_mapping (company_id, concept, withholding_kind, account_code, cost_center_code)
SELECT c.id, v.concept, v.kind, v.account, v.cost_center
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('FREIGHT_EXPENSE',     NULL,           '6311101', 'CC-DIST-LIMA'),
    ('FREIGHT_ACCRUAL',     NULL,           '4699101', NULL),
    ('VAT_CREDIT',          NULL,           '4011101', NULL),
    ('CARRIER_PAYABLE',     NULL,           '4212101', NULL),
    ('WITHHOLDING_PAYABLE', 'PE_DETRACTION', '4011501', NULL)
) AS v(concept, kind, account, cost_center)
WHERE c.code = 'QAS-VALLE-NORTE'
  AND NOT EXISTS (
    SELECT 1 FROM tms.gl_account_mapping g
    WHERE g.company_id = c.id AND g.concept = v.concept AND g.scope_type = 'COMPANY' AND g.active
      AND coalesce(g.withholding_kind, '') = coalesce(v.kind, ''));

-- 7. Cliente final: avisos, widget de seguimiento ----------------------------------------------------
--
-- Avisos ENCENDIDOS para «salió», «llegó» y «entregado», por WhatsApp y correo. Con el proveedor LOG
-- (el valor por defecto del despliegue) cada aviso queda registrado como enviado y nada sale del
-- sistema. Textos: los por defecto del producto (CustomerMessageTemplates). Se REAFIRMAN.
INSERT INTO tms.customer_notification_policy (company_id, event_type, enabled, channel, channels, recipient_rule,
                                              template_body, include_tracking_link)
SELECT c.id, v.event_type, true, 'WHATSAPP', ARRAY['WHATSAPP', 'EMAIL'], 'ORDER_THEN_DESTINATION', v.body, v.link
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
CROSS JOIN (VALUES
    ('TRIP_DISPATCHED', 'Hola {{cliente}} 👋 Tu pedido {{pedido}} de {{empresa}} ya salió y va en camino. '
                        || 'Llegada estimada: {{eta}}. Síguelo aquí: {{enlace}}', true),
    ('DRIVER_ARRIVED',  'Hola {{cliente}}, el vehículo {{placa}} de {{transportista}} llegó a {{destino}} con tu '
                        || 'pedido {{pedido}}.', false),
    ('DELIVERED',       '¡Listo, {{cliente}}! Tu pedido {{pedido}} fue entregado ✅ ¿Cómo lo hicimos? '
                        || 'Califícanos en 10 segundos: {{enlace}}', true)
) AS v(event_type, body, link)
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id, event_type) DO UPDATE SET
    enabled = EXCLUDED.enabled, channel = EXCLUDED.channel, channels = EXCLUDED.channels,
    recipient_rule = EXCLUDED.recipient_rule;

-- El widget para la web del cliente. La clave es PÚBLICA por diseño (va pegada en el HTML de la web):
-- no es un secreto. Origen permitido: el dominio ficticio del prospecto.
INSERT INTO tms.tracking_widget (company_id, widget_key, enabled, allowed_origins, theme_color)
SELECT c.id, 'wk_VallenorteDemo2026Widget', true, ARRAY['https://www.vallenorte.example'], '#0B6E4F'
FROM tms.company c
JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
WHERE c.code = 'QAS-VALLE-NORTE'
ON CONFLICT (company_id) DO UPDATE SET enabled = true, allowed_origins = EXCLUDED.allowed_origins;

COMMIT;

-- Comprobación rápida (sólo lectura):
--   SELECT c.code, s.default_country, s.fiscal_country, c.time_zone, s.ai_enabled,
--          (SELECT count(*) FROM tms.location l WHERE l.company_id = c.id) AS ubicaciones,
--          (SELECT count(*) FROM tms.vehicle v WHERE v.company_id = c.id)  AS vehiculos
--   FROM tms.company c JOIN tms.company_settings s ON s.company_id = c.id
--   WHERE c.code = 'QAS-VALLE-NORTE';
