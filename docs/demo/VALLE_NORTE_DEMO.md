# Demo «Grupo Valle Norte» · datos para TMS by EBIM frente a Drivin

> En castellano porque lo usa el equipo comercial. Acompaña al guion `docs/demo/DEMO_VS_DRIVIN.md`:
> aquel dice **qué** mostrar; este, **con qué datos** y **qué abrir** en cada escena.

## 0 · Qué es (y qué no es)

**Grupo Valle Norte no existe.** Es un prospecto inventado: distribuidor peruano de consumo masivo, sede en
Lima, dos centros de distribución (CD Lurín y CD Callao), tres transportistas tercerizados, hoy con Drivin.
**Todos los datos son ficticios**:

| Dato | Cómo es ficticio |
|---|---|
| Correos | dominios reservados `.example` (RFC 2606): `@vallenorte.example`, `@transportesrimac.example`, `@logisticaandina.example`, `@cargaexpressnorte.example`, `@clientes.vallenorte.example` |
| Teléfonos | rango evidentemente falso `+51 900 000 nnn` (clientes) y `+51 900 100 nnn` (empresa, conductores) |
| RUC | `2099900xxxx`: pasan el dígito verificador de SUNAT pero el prefijo 2099 no está asignado. Empresa `20999000101`, Rímac `20999000208`, Andina `20999000305`, Carga Express `20999000402` |
| Placas | `VN1-xxx` (Rímac), `VN2-xxx` (Andina), `VN3-xxx` (Carga Express): no siguen el formato peruano |
| Personas | nombres de función («Torre de control Valle Norte»); conductores con apellido «Demo» |
| Clientes | 84 bodegas, minimarkets, autoservicios, supermercados y distribuidoras con nombres genéricos y coordenadas aproximadas a su distrito, desplazadas unos cientos de metros |

Tenant: organización y empresa **`QAS-VALLE-NORTE`** («Grupo Valle Norte»), país fiscal **PE**, moneda **PEN**,
zona horaria **America/Lima**. No toca ningún otro tenant.

## 1 · Cómo levantarlo (sólo en local)

Requisitos: Docker Desktop encendido, Supabase CLI, `psql` (libpq), Java 21, Node 20+, Python 3.

```sh
# La mañana de la demo: base limpia, todo arriba, todo sembrado. ~3 min.
VN_DEMO_AT=10:00 scripts/demo/valle-norte-up.sh reset

# Sin borrar nada (re-ejecutable): arranca lo que falte y vuelve a sembrar lo que falte.
scripts/demo/valle-norte-up.sh

scripts/demo/valle-norte-up.sh stop          # baja backend y frontend (Supabase sigue)
```

El script:

1. levanta Supabase local (`supabase start`);
2. arranca el backend con los perfiles `local,demo`, **el simulador de posiciones encendido** y almacenamiento
   de evidencias local (fotos del chat, de la carga y de las entregas);
3. arranca el frontend en `http://localhost:5173`;
4. corre `scripts/demo/valle_norte_demo.py`, que crea las cuentas, carga el SQL, hace pasar el día por la API e
   imprime la **lista de control** con el número exacto de cada viaje, plan, pedido y factura.

Variables útiles: `VN_ANCHOR` (el día de la demo, por defecto hoy en Lima), `VN_DEMO_AT` (la hora a la que
empieza la demo: el viaje atrasado se calcula para estar atrasado **a esa hora**), `TMS_API_PORT`,
`VN_FRONTEND_PORT`, `SUPABASE_WORKDIR` (si los puertos 54321/54322 ya los usa otro proyecto: una copia de
`supabase/config.toml` con otros puertos y otro `project_id`), `ANTHROPIC_API_KEY` (si está en tu shell, se
enciende la IA). Logs y secretos locales en `~/.cache/tms-valle-norte/`.

> **Córrelo poco antes de la demo.** Los camiones «en ruta» salen a la hora en que corre el script (el despacho
> lo fecha el reloj del servidor) y el simulador los mueve desde ahí. Las ventanas del viaje atrasado se
> calculan con `VN_DEMO_AT` (por defecto, una hora después de correrlo).

> **Zona horaria del backend.** `valle-norte-up.sh` arranca la JVM con `-Duser.timezone=UTC`. Sin eso, en una
> máquina en hora de Lima, las ventanas horarias de los pedidos se guardan corridas 5 h (ver §7, hallazgo).

## 2 · Usuarios (sólo locales)

La contraseña **no está en el repositorio**: la genera `valle-norte-up.sh` la primera vez y la guarda en
`~/.cache/tms-valle-norte/demo-password` (o usa `DEMO_PASSWORD` si la exportas). Es la misma para todas las
cuentas y sólo existe en tu Supabase local.

| Cuenta | Rol | Para qué escena |
|---|---|---|
| `admin@vallenorte.example` | ORGANIZATION_ADMIN | Configuración, integraciones, IA, riesgo de retraso |
| `planificacion@vallenorte.example` | PLANNER | Pedidos, planificación automática, optimizar secuencia |
| `torre@vallenorte.example` | PLANNER | Torre de control, mapa en vivo, re-optimizar, urgente, chat |
| `finanzas@vallenorte.example` | COMPANY_ADMIN | Liquidación: aprobar (cuatro ojos), pagos, costo por servir |
| `gerencia@vallenorte.example` | VIEWER | Reportes, sólo lectura |
| `conductor.rimac@transportesrimac.example` | CARRIER_OPERATOR (Rímac) | **El celular del conductor** |
| `operaciones@transportesrimac.example` | CARRIER_OPERATOR (Rímac) | Portal del transportista |
| `despacho@logisticaandina.example` | CARRIER_OPERATOR (Andina) | Portal: verificación de carga |
| `trafico@cargaexpressnorte.example` | CARRIER_OPERATOR (Carga Express) | Portal: chat del viaje atrasado, facturas |

## 3 · Qué hay en la base

| Capa | Dónde | Contenido |
|---|---|---|
| Maestros | `supabase/seeds/valle_norte_demo_seed.sql` | 2 CD con muelles (4 + 2), 5 zonas, 6 rutas con frecuencia diaria, 80 clientes con contacto, ventana e indicaciones + 4 clientes nuevos **sin coordenadas y con dirección desordenada** (`NUE-01..04`), 13 materiales con perfil físico (apilables y anidables), 3 transportistas con tarifa en PEN (base, km, parada, combustible), 3 tipos de vehículo con factor de emisión, 11 vehículos, 9 conductores, documentos de flota (3 por vencer o vencidos), tolerancia S/ 5 o 1 %, plan de cuentas, avisos al cliente ENCENDIDOS (salió, llegó, entregado · WhatsApp + correo), widget de seguimiento, `ai_enabled = true` |
| Historia | `supabase/seeds/valle_norte_demo_history.sql` | 90 días × 5 viajes × 4 paradas = **1.800 paradas servidas**. Carga Express del Norte llega tarde en Lima Norte el **45 %** de las veces; el resto, ~8 %. 95 encuestas (promedio ~4,5), avisos de los dos últimos días |
| El día | `scripts/demo/valle_norte_demo.py` (API real) | 65 pedidos del ERP, 5 viajes en ruta, 1 viaje en zigzag en borrador, 1 plan vacío para la planificación automática, 1 pedido urgente, guías recibidas, enlace de seguimiento, GPS «Sitrack», conector Shopify (apagado), modelo de riesgo ajustado, costos, provisiones, costo por servir, 3 facturas y 1 reclamo |
| En vivo | `supabase/seeds/valle_norte_demo_live.sql` | Recorrido de los camiones, chat conductor ⇄ torre, verificación de carga con diferencias, propuesta de ubicación pendiente, eventos de Shopify |

Los viajes de hoy salen con numeración del producto (`VNV-0000000n`), así que **el número exacto lo imprime la
lista de control** al final del script. En una base recién creada son:

| Clave | Viaje | Transportista | Ruta | Estado |
|---|---|---|---|---|
| T1 | `VNV-00000001` | Transportes Rímac (VN1-102) | Lima Sur desde CD Lurín | en ruta, 2 de 5 paradas |
| T2 | `VNV-00000002` | Logística Andina (VN2-202) | Lima Este | en ruta, 1 de 5, **carga con diferencias** |
| T5 | `VNV-00000003` | Transportes Rímac (VN1-101) | Cercado / La Victoria / Rímac | recién salido, 0 de 4 |
| T3 | `VNV-00000004` | **Carga Express del Norte** (VN3-302) | Lima Norte desde CD Callao | **atrasado**, incidencia abierta, 3 de 5, dos pendientes en zigzag |
| T4 | `VNV-00000005` | Logística Andina (VN2-201) | Callao | en ruta, 1 de 4 |
| ZZ | `VNV-00000006` | Carga Express del Norte (VN3-301) | Callao, **borrador en zigzag** | DRAFT |

## 4 · Escena por escena (guion `DEMO_VS_DRIVIN.md` §2)

1. **Pedidos y liberación** — *planificacion@*. Pedidos, fecha de hoy: 36 en `READY_FOR_PLANNING` (35 del pool
   + el urgente), entrados por el ERP (`ERP_VN`, referencias `PV-<fecha>-<cliente>`). Abrir uno de Lima Moderna
   (`LMA-xx`): geometría de carga calculada por el perfil del material (las jabas vacías se anidan).
2. **Optimización** — *planificacion@*. Planificación › plan **«Plan del día - CD Lurín (planificación
   automática)»** (borrador vacío) › «Planificación automática» › **«Comparación de motores»**. Medido en local:
   HEURISTIC_V1 **419,7 km** vs OPTIMIZED_VRP_V1 **111,6 km (−73,4 %)**. Por qué: la ruta maestra heredada
   `RUTA-LIMA-MODERNA` intercala dos grupos de clientes (San Borja/Surquillo/Surco y Jesús María/Pueblo
   Libre/Magdalena/San Miguel); la heurística llena camiones siguiendo esa secuencia y zigzaguea, el VRP los
   separa. Aplicar. Luego abrir el viaje **ZZ** › «Optimizar secuencia»: **151,0 → 39,4 km (−74 %)** › mapa antes y
   después › «Aplicar». «Editar ruta» y arrastrar una parada.
3. **Licitación y despacho** — los cinco viajes en ruta los despachó el almacén (`SLS-VN-<fecha>-Tn`, conciliado
   `MATCHED`): Viaje › «Almacén». Para la cascada de licitación, usar uno de los viajes que crea el paso 2.
4. **Mapa en vivo** — *torre@*. Torre de control › «Flota en ruta» › «Mapa en vivo»: 5 camiones moviéndose
   (simulador). Filtrar **«Atrasado»**: T3, Carga Express del Norte, próxima parada «Supermercados El Progreso»
   (Carabayllo) con la ventana ya cerrada, incidencia de tráfico abierta. **«Reoptimizar en ruta»** desde la
   posición del camión: primero «Bodega La Canasta» (Los Olivos), después Carabayllo (en local: −41 % de km). T2
   aparece «En riesgo» por la incidencia de carga. **«Insertar como urgente»**: pedido urgente a «Market La
   Fortuna» (Callao, `CAL-10`), candidatos T4 y ZZ. «Compartir seguimiento».
5. **El conductor** — en el celular, *conductor.rimac@*: ve T1 y T5 (Rímac). En T5: «Llegué», entrega con fotos y
   firma (`cargo-firmado-…png` como foto). En T1, segunda parada: hay una **propuesta de ubicación pendiente** →
   en la oficina, «Ubicaciones propuestas» (menú de Maestros) › aprobar en el mapa. Chat: T3 tiene la conversación con la
   torre (el último mensaje sin leer); escribir en modo avión y ver que se envía al volver la señal. Verificación
   de carga con diferencias: T2 (2 cajas faltantes → incidencia abierta).
6. **El cliente final** — «Avisos enviados»: los de los dos últimos días + los de hoy (salió / llegó / entregado,
   por WhatsApp y correo, proveedor LOG). El **enlace de seguimiento** lo imprime el script (`/t/<token>`): abrirlo
   en un celular y calificar → Reportes › «Satisfacción» (95 encuestas previas, ~4,5 ★). Widget: clave
   `wk_VallenorteDemo2026Widget`, origen permitido `https://www.vallenorte.example`; la búsqueda pide el número de
   pedido y los 4 últimos dígitos del teléfono del cliente.
7. **Finanzas** — *finanzas@*. Liquidación › facturas: **F002-981** (Rímac) `SCHEDULED` (conciliada, aprobada,
   exportada, pago a 7 días); **F001-122** (Carga Express) `DISCREPANCY`: recargo de combustible facturado al
   15 % cuando la tarifa dice 8 %; **E001-457** (Andina) `DISCREPANCY`: cobra 2 paradas que el viaje no tuvo.
   Provisiones (155), costo por servir por cliente/destino/ruta, huella de carbono, reclamo `RC-…` por daño
   (Carga Express, viaje `VNV-H004-1`), guías recibidas y entregas de documentos pendientes.
8. **IA** — necesita `ANTHROPIC_API_KEY` en el backend y `TMS_AI_ENABLED=true` (la empresa ya tiene
   `ai_enabled`).
   - Copiloto y «Pregúntale al TMS»: «¿Qué transportista tuvo peor puntualidad este mes?» → Carga Express del
     Norte en Lima Norte (la historia lo garantiza).
   - **Riesgo de retraso**: ya ajustado con 1.800 paradas; T3 sale ALTO con los factores «incidencias abiertas»
     y «Carga Express del Norte × Lima Norte (45 %)».
   - Pedidos › «Crear pedidos con IA»: pegar `pedido-correo.txt` (3 pedidos, «Bodgea Snata Rosa» con error de
     tipeo) o `pedidos-whatsapp.txt`.
   - Liquidación › «Registrar factura» › «Leer con IA» con `factura-F001-000123.png` → se registra y concilia en
     `DISCREPANCY` por el combustible; luego «Explicar con IA» en esa diferencia o en la de F001-122.
   - Viaje T3 › Documentos › «Verificar guía con IA» con `guia-remision-T001-00004587-placa-distinta.png`: la guía
     dice **VN3-309** y el camión es **VN3-302** → alerta de placa. (T3 ya tiene además una guía recibida por la
     integración con esa misma placa equivocada.)
   - Maestros › Ubicaciones: `NUE-01..04` sin coordenadas → «Dirección normalizada por IA» + «Geocodificar sin
     coordenadas» (necesita `TMS_GEOCODING_PROVIDER=NOMINATIM`).

## 5 · Muestras (`docs/demo/valle-norte-samples/`)

Todas dicen **FICTICIO** en su propio contenido.

| Archivo | Para |
|---|---|
| `factura-F001-000123.png` | «Leer con IA». Carga Express del Norte → Grupo Valle Norte, viajes `VNV-H002-1` y `VNV-H008-1`: base, km y paradas iguales a la tarifa; **combustible al 15 %** (S/ 35,39 y S/ 38,71 contra S/ 18,88 y S/ 20,64 esperados). Op. gravada 568,11 · IGV 102,26 · total 670,37 · detracción 4 % S/ 26,81 |
| `guia-remision-T001-00004587-placa-distinta.png` | «Verificar guía con IA» en T3: placa VN3-309 (el viaje va en VN3-302) |
| `cargo-firmado-T001-00004587.png` | Foto del cargo firmado y sellado (entrega de documentos / POD) |
| `pedido-correo.txt` | «Crear pedidos con IA»: 3 pedidos, uno con el nombre de la tienda mal escrito |
| `pedidos-whatsapp.txt` | Lo mismo desde un chat de WhatsApp |
| `shopify-order.json` | El pedido de la tienda online (el evento FALLIDO del conector, al que le falta el distrito) |

Las imágenes se redibujan con `scripts/demo/valle_norte/make_samples.py` (necesita Pillow en un entorno
virtual aparte; el repositorio no depende de Pillow).

## 6 · Re-ejecutar, mover de día, limpiar

- Todo es re-ejecutable: el SQL está guardado sentencia por sentencia y el runner comprueba antes de crear
  (pedidos ya planificados no se reenvían, planes y viajes se reconocen por sus pedidos, facturas por número).
  Cada corrida crea credenciales de integración nuevas y revoca las anteriores de la demo.
- La historia y los documentos de flota son relativos al **ancla con que se escribieron**. Para cambiar de día:
  `scripts/demo/valle-norte-up.sh reset` (borra el esquema `tms` **de la base local** y Flyway lo reconstruye).
- Para bajar todo: `scripts/demo/valle-norte-up.sh stop` y `supabase stop`.

## 7 · Hallazgo: ventanas horarias corridas si la JVM no está en UTC

`application.yml` fija `hibernate.jdbc.time_zone: UTC`. Con la JVM en otra zona (una laptop en Lima),
Hibernate convierte los `LocalTime` al escribirlos: una ventana 07:00–20:00 se guarda 12:00–01:00 y la base la
rechaza (`ck_transport_order_window_order`); una 08:00–12:00 se guarda 13:00–17:00 **sin error**. En Render el
proceso corre en UTC y no pasa. No se cambió código de la aplicación antes de la demo: `valle-norte-up.sh`
arranca la JVM con `-Duser.timezone=UTC`. Queda para el equipo decidir el arreglo (p. ej. fijar la zona del
proceso o mapear `LocalTime` sin conversión).

## 8 · Aplicar en QAS (sólo con autorización humana expresa)

**Nada de esto se hace sin que una persona responsable de QAS lo autorice por escrito.** Por defecto el runner
se niega a correr contra algo que no sea local. **El procedimiento vigente es `docs/demo/VALLE_NORTE_QAS.md`**:
el modo remoto del runner (`--target remote … --i-understand-this-writes-to-a-shared-environment`, con
`--dry-run` y `--refresh-day`), con los secretos sólo en variables de entorno de la Terminal de la persona y la
guardia de tenant sobre cada seed. Lo que sigue es el procedimiento manual anterior, por si el runner no se puede
usar:

1. Confirmar que QAS está en **V89** (`docs/operations/DEPLOY_CHECKLIST_2026-12_TMS_VS_DRIVIN.md`) y que las
   variables de `DEMO_VS_DRIVIN.md` §3 están puestas (simulador, IA, `TMS_PUBLIC_BASE_URL`,
   `TMS_WEBHOOK_SECRET_KEY` para el GPS).
2. Crear en Supabase Studio de QAS las cuentas de §2 (sin pegar contraseñas en ningún archivo).
3. Con la cadena de conexión de QAS (del gestor de secretos, nunca de un `.env` del repositorio):
   `psql "$QAS_DB_URL" -v ON_ERROR_STOP=1 -v anchor=<día> -f supabase/seeds/valle_norte_demo_seed.sql` y luego
   `valle_norte_demo_history.sql`. El seed enlaza las cuentas por correo.
4. El día (`today`) y `valle_norte_demo_live.sql` dependen de la API: o se hacen a mano desde la aplicación
   siguiendo §3, o se habilita el runner para un destino remoto con un cambio revisado (un indicador explícito,
   nunca por defecto). `valle_norte_demo_live.sql` sólo después de `today`.
5. Al terminar: quitar las variables del simulador (`DEMO_VS_DRIVIN.md` §3) y revocar las credenciales de
   integración «Valle Norte demo …» en Configuración › Integraciones.
