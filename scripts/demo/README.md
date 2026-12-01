# Demo del portal de transportistas: Lima y Arequipa

Solo para entornos desechables (stack local o proyecto demo/QA). **Nunca en producción.**

## Cómo está modelado

En la demo, Lima y Arequipa son **dos empresas** (`DEMO-LIMA`, `DEMO-AREQUIPA`) de la organización
`DEMO`. La empresa es el tenant operativo (ADR-003): cada maestro lleva `company_id` y RLS por
empresa (ADR-005). Entre empresas no se comparte nada operativo.

| Dato | Ámbito | ¿Compartido entre Lima y Arequipa? |
|---|---|---|
| Ubicaciones (CD, clientes/destinos), zonas, rutas, frecuencias | empresa | No |
| Transportistas, tipos de vehículo, vehículos, conductores | empresa | No |
| Tarifas, liquidación de fletes, costo de flota propia | empresa | No |
| Pedidos, planes, viajes, documentos, despachos del almacén | empresa | No |
| Credenciales de integración (ERP, EWM, GPS), webhooks | empresa | No (una por empresa) |
| Configuración (`company_settings`, modo de despacho) | empresa | No |
| Membresías y roles | por empresa, o de toda la organización | Un admin de organización llega a ambas |
| Usuario (`app_user`), catálogo de roles y permisos | global | Sí |
| Organización y entitlements comerciales | organización | Sí |

Consecuencia para el portal: una membresía de transportista es de **una empresa y un
transportista de esa empresa**. Si la misma empresa de transporte (TRSA) atiende Lima y Arequipa,
se registra una vez en cada empresa (mismo RUC, dos filas) y su usuario tiene una membresía en
cada una; en el portal cambia de empresa desde el menú de usuario.

La alternativa es **una sola empresa con dos orígenes** (`CD-LIMA` y `CD-AREQUIPA`, cada uno con
su código de almacén `CD01`/`CD02`): comparten transportistas, flota, conductores, clientes y
tarifas; los planes se hacen por origen y el despacho del almacén se valida contra el origen del
viaje. Esta demo usa dos empresas.

## Orden de ejecución

```sh
DB="postgresql://postgres:postgres@localhost:54322/postgres"
psql "$DB" -f supabase/seeds/local_dev_seed.sql                       # organización, 2 empresas, admin
psql "$DB" -f supabase/seeds/carrier_portal_demo_seed.sql             # Lima
psql "$DB" -f supabase/seeds/carrier_portal_demo_seed_arequipa.sql    # Arequipa
psql "$DB" -v demo_password='<contraseña>' -f supabase/seeds/demo_auth_users.sql

# con el backend levantado y con almacén de evidencias:
DEMO_PASSWORD='<contraseña>' SUPABASE_ANON_KEY='<anon key>' python3 scripts/demo/carrier_portal_demo.py --all
#   o solo una:  TMS_COMPANY_CODE=DEMO-LIMA (por defecto) | DEMO-AREQUIPA
```

Los archivos SQL se pueden volver a ejecutar. El script crea viajes nuevos en cada ejecución.

## Usuarios

| Usuario | Empresa | Rol |
|---|---|---|
| admin@demo.local | toda la organización (Lima y Arequipa) | ORGANIZATION_ADMIN |
| planner.lima@demo.local | DEMO-LIMA | PLANNER |
| viewer@demo.local | DEMO-LIMA | VIEWER |
| planner.arequipa@demo.local | DEMO-AREQUIPA | PLANNER |
| transportista.trsa@demo.local | DEMO-LIMA (TRSA) y DEMO-AREQUIPA (TRSA) | CARRIER_OPERATOR |
| transportista.trsb@demo.local | DEMO-LIMA (TRSB) | CARRIER_OPERATOR |
| transportista.traq@demo.local | DEMO-AREQUIPA (TRAQ) | CARRIER_OPERATOR |

---

# Demo PLAPASA (Ecuador): `QAS-PLAPASA`

Otro tenant, aparte de Lima y Arequipa: la organización y la empresa `QAS-PLAPASA` («PLAPASA (demo)»,
país EC, USD, America/Guayaquil), con los mismos códigos que el EWM de la demo de PLAPASA (GYE-CD,
CLI-*, TRLIT, CAM-01/02). Guion: `docs/demo/PLAPASA_TMS_DEMO.md`. Carga en QAS paso a paso:
`docs/demo/PLAPASA_TMS_RUNBOOK.md`.

```sh
psql "$DB" -v ON_ERROR_STOP=1 -f supabase/seeds/plapasa_demo_seed.sql                       # tenant, maestros, flota, tarifa
# perfiles de material: los manda el EWM («Reenviar perfiles al TMS»); SÓLO si ese enlace no está:
psql "$DB" -v ON_ERROR_STOP=1 -f supabase/seeds/plapasa_demo_material_profiles_fallback.sql
python3 scripts/demo/plapasa_tms_demo.py check     # sólo lectura: ¿están los perfiles?
python3 scripts/demo/plapasa_tms_demo.py orders    # los pedidos del ERP (scripts/demo/plapasa/orders.json)
python3 scripts/demo/plapasa_tms_demo.py guide     # opcional: la guía de remisión SRI 06 de SO-2026-10040
```

El seed no crea pedidos a propósito: entran por `POST /integration/v1/orders/batch`, que es donde se les
copia el perfil y se les calcula la huella. Lo valida `PlapasaDemoSeedIntegrationTest`.

| Usuario | Empresa | Rol |
|---|---|---|
| admin@plapasa.demo | toda la organización QAS-PLAPASA | ORGANIZATION_ADMIN |
| planner@plapasa.demo | QAS-PLAPASA | PLANNER |
| finanzas@plapasa.demo | QAS-PLAPASA | COMPANY_ADMIN (aprueba facturas: cuatro ojos) |
| transportista.trlit@plapasa.demo | QAS-PLAPASA (TRLIT) | CARRIER_OPERATOR |

---

# Demo «Grupo Valle Norte» (Perú, prospecto FICTICIO): `QAS-VALLE-NORTE`

Datos para la demo comercial frente a Drivin (`docs/demo/DEMO_VS_DRIVIN.md`). Todo ficticio (dominios
`.example`, teléfonos `+51 900…`, RUC `2099900xxxx`). Qué escena usa qué dato, usuarios y cómo aplicarlo en QAS
(sólo con autorización): `docs/demo/VALLE_NORTE_DEMO.md`. **Sólo local**:

```sh
VN_DEMO_AT=10:00 scripts/demo/valle-norte-up.sh reset   # Supabase + backend (local,demo, simulador) + frontend + seed
scripts/demo/valle-norte-up.sh stop
python3 scripts/demo/valle_norte_demo.py checklist      # qué abrir en cada escena (necesita DEMO_PASSWORD sólo para `today`)
```

| Paso | Qué |
|---|---|
| `supabase/seeds/valle_norte_demo_seed.sql` | tenant, personas, maestros, flota, tarifas, avisos, widget |
| `supabase/seeds/valle_norte_demo_history.sql` | 90 días de viajes completados (riesgo de retraso, KPI, encuestas) |
| `scripts/demo/valle_norte_demo.py` | cuentas locales, el SQL y el día por la API real; imprime la lista de control |
| `supabase/seeds/valle_norte_demo_live.sql` | posiciones, chat, verificación de carga, propuesta de ubicación, eventos Shopify |
