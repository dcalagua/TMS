# OSRM Lima + Callao en Render (distancias por carretera)

**Para:** la persona que administra Render. **Duración:** ~20 minutos (más ~15 de build).
**Costo:** un Private Service plan **Starter** (~US$7/mes). **Referencia técnica:**
`docs/architecture/ADR-010-routing-provider-port.md` (adenda OSRM).

## Qué es y por qué

Hoy TMS calcula distancias en **línea recta × factor** («Estimación en línea recta»). Con OSRM
(motor de rutas open source sobre el mapa de OpenStreetMap) las distancias y tiempos salen **por
calles reales** («Distancia por carretera»). No hay API key, no hay costo por consulta y ninguna
coordenada de clientes sale de nuestra infraestructura.

La imagen `ops/osrm/Dockerfile` es autosuficiente: al construirse **descarga el mapa de Perú de
Geofabrik, recorta solo Lima Metropolitana + Callao** (de Ancón/Santa Rosa a Pucusana, de La Punta
a Chosica/Cieneguilla, incluye Lurín y Pachacámac), prepara el grafo y queda lista para servir.
Render no necesita ningún paso extra.

Medido en local (2026-12-01, Apple Silicon, ver la sección «Medidas»): la imagen sirve con
**muy por debajo de 512 MB** de RAM, así que entra en el plan Starter.

> **OSRM no tiene autenticación.** Por eso es un **Private Service**: solo lo ven los servicios de
> la misma cuenta y región en Render. Nunca lo cree como *Web Service* público.

## 1. Crear el Private Service

Requisito: el repositorio ya tiene `ops/osrm/Dockerfile` en la rama `dev` (lo fusiona el
integrador). Si aún no está en `dev`, espere a esa fusión.

1. Entre a <https://dashboard.render.com> con la cuenta donde vive el servicio `TMS`.
2. Arriba a la derecha: **New +** → **Private Service**.
3. **Source Code** → **Git Provider** → elija el repositorio **`dcalagua/TMS`** → **Connect**.
4. Complete el formulario:

   | Campo | Valor |
   |---|---|
   | **Name** | `tms-osrm-lima` |
   | **Project / Environment** | el mismo del servicio `TMS` (opcional, solo orden) |
   | **Language** | `Docker` |
   | **Branch** | `dev` |
   | **Region** | **Virginia (US East)** - *la misma que el servicio `TMS`* (la red privada no cruza regiones) |
   | **Root Directory** | `ops/osrm` |
   | **Instance Type** | **Starter** (512 MB, 0.5 CPU) |

5. Abra **Advanced** y revise:

   | Campo | Valor |
   |---|---|
   | **Dockerfile Path** | `./Dockerfile` (relativo al Root Directory, es decir `ops/osrm/Dockerfile`) |
   | **Docker Build Context Directory** | `.` (es decir `ops/osrm`) |
   | **Docker Command** | vacío (usa el `CMD` de la imagen) |
   | **Environment Variables** | ninguna |
   | **Disk** | ninguno (el mapa va dentro de la imagen) |
   | **Auto-Deploy** | **Off** (se reconstruye a mano una vez al mes, ver §5) |

   > Si su pantalla no tiene «Root Directory», deje Root Directory vacío y ponga
   > **Dockerfile Path** = `ops/osrm/Dockerfile` y **Docker Build Context Directory** = `ops/osrm`.
   > Es equivalente. Con Root Directory = `ops/osrm` además Render no reconstruye OSRM cuando cambia
   > el backend o el frontend.

6. **Create Private Service**.
7. Vaya a **Logs**. El build descarga ~250 MB (Perú) y prepara el grafo; tarda en total unos
   **10-20 minutos**. Termina bien cuando el log del servicio muestra:

   ```
   [info] starting up engines, v6.0.0
   [info] Threads: ...
   [info] IP address: 0.0.0.0
   [info] IP port: 5000
   [info] running and waiting for requests
   ```

   Render detecta el puerto 5000 solo. (Render no usa el `HEALTHCHECK` del Dockerfile en un
   Private Service; esa línea sirve para `docker run` local.)

## 2. Encontrar la dirección interna

1. En el servicio `tms-osrm-lima`, arriba, botón **Connect** → pestaña **Internal**.
2. Copie el valor que aparece, con la forma **`tms-osrm-lima:5000`** (a veces Render agrega un
   sufijo, p. ej. `tms-osrm-lima-xxxx:5000`; use **exactamente** lo que muestre).
3. La URL que usará TMS es: `http://<lo-copiado>` → por ejemplo `http://tms-osrm-lima:5000`.
   Es **http** (no https): el tráfico va por la red privada de Render.

## 3. Configurar el backend `TMS`

1. Abra el servicio **`TMS`** (el backend Spring Boot) → **Environment**.
2. **Add Environment Variable** tres veces:

   | Key | Value |
   |---|---|
   | `TMS_ROUTING_PROVIDER` | `OSRM` |
   | `TMS_ROUTING_OSRM_BASE_URL` | `http://tms-osrm-lima:5000` *(la dirección del paso 2)* |
   | `TMS_ROUTING_OSRM_MAX_TABLE_LOCATIONS` | `300` |

   `300` debe coincidir con `--max-table-size 300` del Dockerfile. Si alguien cambia uno, cambie
   el otro.
3. **Save, rebuild, and deploy** (o **Save and deploy**). El backend se reinicia (~2-3 min).

Nada más: no hay migración, no hay cambio de base de datos.

## 4. Verificar

1. **Desde el backend (opcional, si su plan tiene Shell):** servicio `TMS` → **Shell**:

   ```sh
   wget -qO- "http://tms-osrm-lima:5000/route/v1/driving/-77.0300,-12.1210;-77.0365,-12.0970?overview=false"
   ```

   Debe responder un JSON con `"code":"Ok"` y una `distance` de unos 3 500 m
   (Miraflores → San Isidro; en local dio 3 469 m). La imagen del backend es Alpine y trae `wget`.
2. **Desde la aplicación:** abra un **viaje** con paradas en Lima → tarjeta de **ruta**. Debe decir
   **«Distancia por carretera»** (en verde) en lugar de «Estimación en línea recta».
   - Un viaje ya calculado antes del cambio puede seguir mostrando la estimación hasta que se
     recalcule: las distancias viejas están guardadas con el proveedor anterior y TMS no las
     mezcla. Pruebe con un viaje nuevo o vuelva a planificar.
   - Si **algún** tramo sale de Lima (p. ej. un destino en Huacho o Ica), ese tramo sigue en línea
     recta y la tarjeta lo indica: es el comportamiento esperado con este mapa recortado (§6).
3. **Logs del backend:** no deben aparecer advertencias repetidas de OSRM (timeouts o «circuit
   open»). Si OSRM se cae, TMS **no falla**: vuelve a línea recta y lo marca así.

## 5. Volver atrás (rollback)

En el servicio `TMS` → **Environment**: cambie `TMS_ROUTING_PROVIDER` a **`GEODESIC`** (o borre la
variable) → **Save and deploy**. TMS vuelve a línea recta en el siguiente arranque. Las demás dos
variables pueden quedarse; se ignoran. Luego puede **Suspend** (no borrar) `tms-osrm-lima` para no
pagarlo mientras tanto.

## 6. Mantenimiento

### Reconstrucción mensual (mapa fresco)

Las calles cambian. Una vez al mes:

1. Servicio `tms-osrm-lima` → **Manual Deploy** → **Clear build cache & deploy**.
   - **Importante: «Clear build cache»**. Con un deploy normal Render reutiliza la capa en caché de
     la descarga y el mapa **no** se actualiza.
2. Mientras se reconstruye, la versión anterior sigue atendiendo; Render cambia cuando la nueva está
   arriba. TMS no necesita nada: los tramos guardados se refrescan solos en 30 días
   (`tms.routing.cache-ttl`).

### Ampliar a todo Perú (más adelante)

El recorte por Lima existe para entrar en 512 MB. Para todo el país:

1. En `ops/osrm/Dockerfile`, el recorte se controla con el argumento `BBOX`. Para Perú completo,
   quitar el `osmium extract` (o poner un `BBOX` que cubra el país) y renombrar el resultado.
2. Necesidades aproximadas (ADR-010): **4-6 GB de RAM para preparar** y **~1.5 GB para servir**.
   - Servir: plan **Standard (2 GB)** como mínimo; **Pro (4 GB)** si se usan tablas grandes.
   - Preparar: el builder de Render puede quedarse corto para Perú entero. Si el build falla por
     memoria, preparar el grafo en otra máquina (`scripts/ops/osrm/prepare.sh`) y publicar una
     imagen ya preparada en un registro privado (Render → **Existing Image**).
3. Ecuador u otro país: mismo procedimiento con su extracto de Geofabrik; un servicio por país o
   un grafo combinado (`osmium merge`, ver `scripts/ops/osrm/prepare.sh`).

## Medidas (local, 2026-12-01)

Imagen construida y probada en una Mac Apple Silicon (arm64 nativo; la imagen base
`ghcr.io/project-osrm/osrm-backend:v6.0.0` es multi-arquitectura, Render la construye en amd64),
contenedor limitado a `--memory 512m`.

| Qué | Resultado |
|---|---|
| Build completo (`--no-cache`) | **12 min 45 s**, de los cuales ~12 min son la descarga de Perú (246 MB a ~330 KB/s desde la red local); recorte + `osrm-extract/partition/customize` ≈ **6 s** |
| Recorte Lima + Callao | 26 MB `.osm.pbf` (2,64 M nodos, 483 k vías) |
| RAM pico al preparar | 625 MB (`osrm-extract`) |
| Tamaño de la imagen | **448 MB** (descomprimida; 130 MB de contenido) |
| Arranque de `osrm-routed` | < 0,1 s; `HEALTHCHECK` = `healthy` |
| RAM en servicio | 170 MiB en reposo; **pico 256 MiB** (VmHWM) tras tres tablas 300 × 300 → cabe en 512 MB con margen |
| Miraflores (-77.0300,-12.1210) → San Isidro (-77.0365,-12.0970) | **3,469 km, 6,9 min**, 5 ms (vuelta: 3,346 km, 6,5 min) |
| CD Lurín (-76.8700,-12.2600) → Callao (-77.1450,-12.0500) | **44,3 km, 54,7 min**, 5 ms |
| Ancón → Pucusana (bordes del recorte) | 110,2 km, 105,5 min |
| Tabla 10 × 10 (Lima, Callao, Surco, Ate, Los Olivos, Lurín, ...) | 0 celdas vacías; **18 ms** en frío, **10-12 ms** en caliente |
| Tabla 300 × 300 (el máximo configurado) | 0 celdas vacías; **~0,31 s**, 1,4 MB de respuesta |
| Tabla de 301 puntos | rechazada con `TooBig` (límite `--max-table-size 300` efectivo) |
| Adaptador Java contra el OSRM real | `OsrmRoutingProviderLiveTest` (2 pruebas) en verde: tramo `PROVIDER`/`OSRM_DRIVING`, tabla 10 × 10 con los 90 tramos por carretera |

Para repetir la prueba en local:

```sh
docker build -t tms-osrm-lima ops/osrm
docker run -d --name osrm-lima --memory 512m -p 127.0.0.1:5055:5000 tms-osrm-lima
curl "http://127.0.0.1:5055/route/v1/driving/-77.0300,-12.1210;-77.0365,-12.0970?overview=false"
cd backend/tms-api && TMS_OSRM_LIVE_URL=http://127.0.0.1:5055 ./mvnw -Dtest=OsrmRoutingProviderLiveTest test
docker rm -f osrm-lima
```

(En macOS el puerto 5000 suele estar ocupado por AirPlay; por eso 5055.) En Render la CPU es
menor (0,5 vCPU en Starter): espere tiempos algo mayores que estos, siempre muy por debajo de los
timeouts del adaptador (5 s tramo / 20 s tabla).
