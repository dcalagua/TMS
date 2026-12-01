# Demo «Grupo Valle Norte» en QAS · modo remoto del runner

> Para la persona que carga la demo en QAS. **Todos los datos son ficticios** (ver `VALLE_NORTE_DEMO.md` §0).
> Escenas: `DEMO_VS_DRIVIN.md`. Qué abrir en cada una: `VALLE_NORTE_DEMO.md` §4.

**Sólo con autorización escrita del responsable de QAS.** El runner escribe en un entorno compartido; por eso
exige la bandera `--i-understand-this-writes-to-a-shared-environment`. Los secretos los pones **tú, en tu
Terminal**: nunca en un archivo, nunca en un chat (tampoco en el de Claude), nunca en el repositorio.

## 0 · Qué hace y qué no

| Hace (sólo para `QAS-VALLE-NORTE`) | No hace |
|---|---|
| Crea las 9 cuentas demo en Supabase Auth (correo confirmado) con la API admin | No lista ni toca cuentas de otros (las busca por correo) |
| Carga `valle_norte_demo_seed.sql`, `…_history.sql` y `…_live.sql` **pasando antes la guardia de tenant** | No ejecuta DDL, ni TRUNCATE, ni toca `flyway_schema_history` |
| Hace pasar el día por la API de QAS (pedidos ERP, planes, despacho EWM, entregas, facturas…) | No imprime, ni guarda, ni pasa por la línea de comandos ningún secreto |
| Enciende la IA de la empresa, ajusta el modelo de riesgo, deja avisos al cliente sólo si el proveedor es `LOG`, widget de seguimiento, supuestos de «Valor generado» | No cambia variables del despliegue (Render) |
| Imprime la lista de control de escenas con los números exactos | No borra nada |

**La guardia** (`scripts/demo/valle_norte/sql_guard.py`) tiene dos capas y falla cerrada:

1. **Antes de ejecutar**, lee cada sentencia (también dentro de los bloques `DO`) y rechaza: cualquier DDL
   (salvo función en `pg_temp` y tabla `TEMP`, que mueren con la sesión), `UPDATE`/`DELETE` sin el predicado de
   Valle Norte, `INSERT` en tablas de tenant sin ancla `QAS-VALLE-NORTE`, catálogos globales sin
   `ON CONFLICT … DO NOTHING`, escrituras en `flyway_schema_history` o fuera del esquema `tms`, SQL dinámico,
   `\!`, `\i`, `\set`… Si rechaza, **no se ejecuta nada de ese archivo** y dice la línea y el motivo.
2. **Dentro de la transacción**, justo antes de cada `COMMIT`, revisa todas las filas que escribió esa
   transacción: si una sola es de otra empresa u organización, o es un usuario que no es de la demo, aborta y
   **no se confirma nada**.

## 1 · Antes de empezar (una vez)

- QAS en **V93** o superior y las variables de `DEMO_VS_DRIVIN.md` §3 puestas en el backend de QAS
  (simulador de posiciones, IA, `TMS_PUBLIC_BASE_URL`, `TMS_WEBHOOK_SECRET_KEY`). El `--dry-run` muestra la
  versión del esquema.
- En tu Mac: `psql` (`brew install libpq && brew link --force libpq`), `python3` y el repositorio en la rama
  con este runner.
- Ten a mano: la URL del backend de QAS (p. ej. `https://<tu-api-qas>.onrender.com`), la URL del proyecto
  Supabase de QAS (`https://<ref>.supabase.co`) y la URL del frontend de QAS.

## 2 · Exportar los tres secretos (Terminal de macOS)

Abre **Terminal** (⌘ + espacio → «Terminal»), entra al repositorio y pega **línea por línea**. `read -s` no
muestra lo que pegas y no lo deja en el historial:

```sh
cd ~/ruta/al/repositorio/TMS

# Supabase › tu proyecto QAS › Project Settings › API › Project API keys › service_role › «Reveal» › copiar
read -rs "VN_SUPABASE_SERVICE_ROLE_KEY?service_role de QAS (no se verá): " && export VN_SUPABASE_SERVICE_ROLE_KEY && echo

# Misma pantalla › anon public › copiar
read -rs "VN_SUPABASE_ANON_KEY?anon de QAS (no se verá): " && export VN_SUPABASE_ANON_KEY && echo

# Supabase › Project Settings › Database (o el botón «Connect») › Connection string › URI › «Session pooler»
# (puerto 5432). Reemplaza [YOUR-PASSWORD] por la contraseña de la base ANTES de pegar.
read -rs "VN_DB_URL?postgresql://… de QAS, session pooler 5432 (no se verá): " && export VN_DB_URL && echo

# Comprobar SIN mostrar nada: debe decir 3
env | grep -c -E '^VN_(SUPABASE_SERVICE_ROLE_KEY|SUPABASE_ANON_KEY|DB_URL)='
```

> Si usas **bash** en vez de zsh (el de macOS por defecto), la forma es `read -rsp "texto: " VN_DB_URL`.
> Los secretos viven sólo en esa ventana: al cerrarla desaparecen. **No** los pegues en un chat ni en un archivo.

Y las URLs (no son secretas):

```sh
export QAS_API=https://<tu-api-qas>          # backend TMS de QAS, sin /api/v1
export QAS_SUPABASE=https://<ref>.supabase.co
export QAS_WEB=https://<tu-frontend-qas>      # para los enlaces que imprime la lista de control
```

## 3 · Ensayo sin escribir (`--dry-run`)

```sh
python3 scripts/demo/valle_norte_demo.py --target remote \
  --api-base "$QAS_API" --supabase-url "$QAS_SUPABASE" --web "$QAS_WEB" \
  --i-understand-this-writes-to-a-shared-environment --dry-run
```

Debe mostrar: los tres secretos «presente (no se muestra)», `guardia … ACEPTADO` en los tres archivos con
cada escritura y su ancla, el esquema en `V93` o más, si `QAS-VALLE-NORTE` ya existe, y
`/actuator/health -> 200`. Si algo dice `REFUSED` o `FALTA`, **no sigas**.

## 4 · La carga (unos 3-5 minutos)

```sh
python3 scripts/demo/valle_norte_demo.py --target remote \
  --api-base "$QAS_API" --supabase-url "$QAS_SUPABASE" --web "$QAS_WEB" \
  --i-understand-this-writes-to-a-shared-environment 2>&1 | tee ~/valle-norte-qas.log
```

- El día de la demo es hoy (hora de Lima) y la demo «empieza» a las **11:30**: el viaje atrasado (T3) se calcula
  para estar atrasado a esa hora. Para otro día u hora: `export VN_ANCHOR=2026-12-02 VN_DEMO_AT=10:30` antes.
- Es **re-ejecutable**: si se corta, vuelve a correr el mismo comando; no duplica pedidos, viajes, facturas,
  cuentas ni historia. (Cada corrida crea un par de credenciales de integración nuevo y **revoca** el anterior;
  las revocadas quedan listadas como revocadas.)
- Al final imprime la **lista de control** (escena → número de viaje/plan/pedido/factura). Guárdala: está en
  `~/valle-norte-qas.log` (no contiene secretos ni la contraseña).

## 5 · La mañana de la demo (~10:00): `--refresh-day`

Los camiones «en ruta» salen a la hora en que corre el runner y el simulador los mueve desde ahí. Si cargaste
la víspera, reancla el día por la mañana (con los secretos exportados de nuevo, §2):

```sh
VN_DEMO_AT=11:30 python3 scripts/demo/valle_norte_demo.py --target remote \
  --api-base "$QAS_API" --supabase-url "$QAS_SUPABASE" --web "$QAS_WEB" \
  --i-understand-this-writes-to-a-shared-environment --refresh-day 2>&1 | tee ~/valle-norte-qas-hoy.log
```

Cierra por la API los viajes de días anteriores que seguían en ruta (y sus incidencias abiertas), hace pasar el
día nuevo (pedidos, planes, despacho, entregas, guías, enlace de seguimiento), recarga lo «en vivo»
(posiciones, chat, verificación de carga, propuesta de ubicación), reafirma la configuración y vuelve a imprimir
la lista de control. **No** toca cuentas, maestros, historia, facturas ni el reclamo. La historia (90 días) queda
anclada al día de la primera carga: un día de corrimiento no se nota en la demo.

## 6 · Entrar

- Frontend de QAS (`$QAS_WEB`), con cualquiera de las cuentas de `VALLE_NORTE_DEMO.md` §2
  (`admin@`, `planificacion@`, `torre@`, `finanzas@`, `gerencia@vallenorte.example`; transportistas
  `conductor.rimac@transportesrimac.example`, `operaciones@…`, `despacho@logisticaandina.example`,
  `trafico@cargaexpressnorte.example`).
- **Contraseña** (la misma para todas): la generó el runner y está en
  `~/.cache/tms-valle-norte-remote/demo-password` (sólo tu usuario puede leerla, `chmod 600`). Para verla:
  `cat ~/.cache/tms-valle-norte-remote/demo-password`. No se imprime en ningún log. Si se pierde, borra ese
  archivo y vuelve a correr la carga completa (§4): genera otra y se la aplica sólo a esas 9 cuentas.

## 7 · Escena → entidad

Los números exactos los imprime la lista de control. En un QAS sin Valle Norte previo son:

| Escena (guion) | Cuenta | Qué abrir |
|---|---|---|
| 1 Pedidos y liberación | planificacion@ | Pedidos del día: 36 `READY_FOR_PLANNING` (35 del pool + el urgente), referencias `PV-<fecha>-<cliente>` |
| 2 Optimización | planificacion@ | Plan «Plan del día - CD Lurín (planificación automática)» (borrador vacío) › Comparación de motores; viaje **ZZ** `VNV-00000006` › Optimizar secuencia |
| 3 Despacho | torre@ | Viajes `VNV-00000001…05`, despachados por el almacén `SLS-VN-<fecha>-Tn` (conciliados) |
| 4 Mapa en vivo | torre@ | Torre de control › Mapa en vivo; **T3** `VNV-00000004` atrasado con incidencia; urgente `CAL-10` |
| 5 El conductor | conductor.rimac@ | T1 `VNV-00000001` y T5 `VNV-00000003`; chat en T3; carga con diferencias en T2 `VNV-00000002`; 1 ubicación propuesta |
| 6 Cliente final | torre@ | Avisos enviados (proveedor LOG); enlace `/t/<token>` impreso en la primera carga del día; widget `wk_VallenorteDemo2026Widget` |
| 7 Finanzas | finanzas@ | F002-000981 `SCHEDULED`, F001-000122 y E001-000457 `DISCREPANCY`; provisiones; costo por servir; reclamo |
| 8 IA | admin@ | IA encendida en la empresa; riesgo de retraso ajustado (~1.800 paradas); muestras en `docs/demo/valle-norte-samples/` |

> Si QAS ya tenía otros viajes con prefijo `VNV-` de una carga anterior de Valle Norte, la numeración sigue:
> manda la lista de control.

> **Avisos al cliente.** Si el despliegue de QAS tiene un proveedor real (WhatsApp/Twilio/MailHub) en vez de
> `LOG`, el runner **apaga** las políticas de aviso de Valle Norte (los teléfonos son ficticios, pero un
> proveedor real intentaría enviar) y lo dice. Los avisos «históricos» del seed siguen visibles.

## 8 · Quitar el tenant después

No hay borrado automático a propósito (un `DELETE` masivo en un entorno compartido merece revisión humana).
Lo mínimo, sin borrar datos, desde la aplicación o la API como `admin@vallenorte.example`:

1. Configuración › Integraciones: revocar las credenciales «Valle Norte demo …».
2. Supabase de QAS › Authentication › Users: eliminar las 9 cuentas `@*.example` de la demo (sin cuenta, nadie
   entra al tenant).
3. Quitar del backend las variables de demostración (`DEMO_VS_DRIVIN.md` §3: simulador, etc.).

Para retirar el tenant entero: pedirle a EBIM MasterAdmin que lo **suspenda** (ADR-021, `lifecycle.v1`; no toca
datos) o, si hay que borrarlo, un script SQL revisado por una segunda persona, en una transacción, filtrado por
`company_id = (SELECT id FROM tms.company WHERE code = 'QAS-VALLE-NORTE')` y con respaldo previo de QAS.

## 9 · Si algo falla

| Mensaje | Qué hacer |
|---|---|
| `REFUSED: export in YOUR terminal …` | Falta un secreto: repetir §2 en **esa** ventana |
| `REFUSED by the tenant guard - … line N: …` | Alguien cambió un seed con algo que podría tocar otro tenant: no correr, avisar al equipo |
| `VN-GUARD: … not Grupo Valle Norte's` | La verificación en la transacción lo frenó; no se confirmó nada de ese archivo. Avisar al equipo |
| `psql failed: … connection` | Revisar `VN_DB_URL` (session pooler, puerto 5432, contraseña reemplazada) |
| `Sign-in as … failed (400)` | Correr la carga completa (§4) antes de `--refresh-day` |
| `AVISO …` en una pieza (GPS, guías, provisiones) | El resto sigue; la pieza depende de una variable del despliegue (p. ej. `TMS_WEBHOOK_SECRET_KEY`) |

## Paso de enriquecimiento (`valle_norte_enrich.py`)

Se corre **después** de `valle_norte_demo.py`, con los mismos tres secretos exportados en tu Terminal y las
mismas banderas (`--target remote --api-base … --supabase-url … --i-understand-this-writes-to-a-shared-environment`).
Primero con `--dry-run`. Es idempotente: una segunda corrida no agrega nada. `--only paso1,paso2` corre solo
esos pasos.

| Paso | Qué agrega (solo QAS-VALLE-NORTE) | Pantalla |
|---|---|---|
| `value` | ~40 % de los viajes del historial de 90 días con la optimización aplicada (V78: km antes y después), por SQL con la guardia de tenant | Valor generado |
| `recovered` | 3 facturas pasadas que cobraban de más (F001-98 CEN, E001-431 Andina, F002-955 Rímac) con sus diferencias **rechazadas** por finanzas@ | Auditoría de flete, Valor generado |
| `paid` | F002-940 (Rímac) aprobada, exportada y **pagada** (registra admin@, confirma finanzas@) | Cuentas por pagar |
| `evidence` | Foto de entrega + firma (imágenes generadas, sin personas) en 14 entregas recientes como máximo | Viaje › parada, Constancia |
| `cod` | Cobro contra entrega en 12 pedidos de hoy, cobros en los entregados y una rendición confirmada con cuatro ojos | Cobranza en ruta |
| `docks` | 8 citas de muelle hoy y mañana en CD Callao / CD Lurín | Citas de muelle |
| `workdays` | Días de trabajo de hoy (vehículo + conductor + viajes) | Días de trabajo |
| `ownfleet` | Un perfil de costo de flota propia por tipo de vehículo | Costo de flota propia |
| `holds` | Una retención comercial que avisa y no bloquea | Programación y Liberación |

No toca las escenas de la demo: no resuelve incidencias, no aplica borradores, no cambia F001-122,
E001-457 ni F002-981 ni el pedido urgente. Después del `--refresh-day` de la mañana, vuelve a correrlo para que
los cobros, citas y días de trabajo queden en el día nuevo.
