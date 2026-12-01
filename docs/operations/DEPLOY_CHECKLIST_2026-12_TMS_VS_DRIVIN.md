# Checklist de despliegue · rama `feature/tms-vs-drivin` (V77–V93)

> Para el equipo de despliegue. En castellano. Escrito el 2026-11-30. Nada de esto se ejecutó: el
> desarrollo no tocó ningún ambiente remoto. Cada paso dice **quién** (Dev / Ops / Negocio) y si es
> **obligatorio** para que la funcionalidad responda o **opcional** (todo lo nuevo viene apagado y la
> aplicación funciona igual sin configurarlo).

## 0 · Ingeniería de releases (E4, rama `ops/release-engineering`, 2026-11-30)

Esta rama se integra **antes** o **junto con** `feature/tms-vs-drivin`: cambia el pipeline, la
dependencia de Spring Boot y la configuración de actuator. Lo que trae y lo que exige:

| # | Cambio | Qué hacer al desplegar | Quién | Oblig. |
|---|---|---|---|---|
| E1 | **Spring Boot 4.0.7 → 4.0.10** (Trivy: CVE críticas/altas corregibles en Tomcat, Spring MVC, Jackson y pgjdbc) | Nada: viaja en la imagen. Suite completa pasada sobre 4.0.10 (§0.1) | Dev | Sí |
| E2 | **CI**: `ci.yml` con migraciones, ops, backend, frontend, e2e, seguridad y un check agregado `CI`; `codeql.yml` aparte | Activar *branch protection* en `dev`, `qas` y `main` con el check **`CI`** obligatorio | Ops (GitHub admin) | Sí |
| E3 | **Readiness incluye la base** (`db`); liveness solo `livenessState` | Nada. Si readiness oscila con carga: `TMS_READINESS_GROUP=readinessState,tenantRuntimeRole` (`OBSERVABILITY.md` §1) | Ops | — |
| E4 | `/actuator/prometheus` con token propio | `TMS_METRICS_SCRAPE_TOKEN` (≥ 32 caracteres, distinto por ambiente). Sin él el endpoint es 404 y nada más cambia | Ops | Para monitorear |
| E5 | Etiqueta de ambiente y logs JSON | `TMS_ENVIRONMENT=qas` (o `prd`), `TMS_LOG_FORMAT=ecs` | Ops | Recomendado |
| E6 | Flyway vuelve a escribir sus líneas en el log de `prod` (`org.flywaydb: INFO`) | Nada: ahora el log del despliegue dice qué migró | — | — |
| E7 | **Hallazgo — conexión en modo sesión**: `TenantScopedDataSource` fija `SET ROLE tms_app` y la empresa a nivel de sesión; con el pooler de Supabase en modo transacción (**puerto 6543**) esa sesión se mezcla entre clientes | **Revisar el puerto de `TMS_DB_URL` en el servicio de QAS.** Si es 6543 → cambiar a **5432** del host del pooler (modo sesión). Detalle: `docs/environments/PRD.md` §3.4 | Ops | **Sí** |
| E8 | PRD documentado como código: `render.yaml` (servicio `tms-api-prd`, `checksPass`), Amplify por rama con `TMS_EXPECTED_*`, `docs/environments/PRD.md` | Seguir `PRD.md` cuando se decida crear PRD (H0-7) | Ops + Dennis | Antes de PRD |
| E9 | Respaldos: `scripts/ops/backup-db.sh`, `verify-restore.sh` (ahora verificado), `rehearse-restore.sh`; RPO/RTO propuestos | Aprobar RPO ≤ 5 min / RTO ≤ 2 h (`BACKUP_AND_RESTORE.md` §11); activar PITR en PRD | Dennis | Antes de PRD |
| E10 | Rollback e interruptores: `ROLLBACK.md`, `scripts/ops/rollback-render.sh`, `new-migration.sh`, `FEATURE_FLAGS.md` | Ensayar un rollback en QAS (H0-9) | Ops | Antes de PRD |

### 0.1 Lo que se ejecutó en local

`scripts/ci/local-ci.sh --base dev` replica `ci.yml` paso a paso. Corrida completa del 2026-11-30 sobre
el commit `8d217ee2` (Mac Apple Silicon, Docker Desktop), **todo verde**:

| Etapa | Resultado | Tiempo |
|---|---|---|
| migrations (convenciones e inmutabilidad contra `dev`) | ok — V1..V90 contiguas, ninguna aplicada modificada | 1 s |
| ops: shellcheck + promtool (27 reglas, 6 pruebas unitarias) + consultas del dashboard | ok | 5 s |
| frontend: `npm ci`, typecheck, lint, vitest | ok — 139 ficheros, **874 pruebas** | ~3 min |
| frontend: puerta `VITE_*` (rechaza vacío), build, `release.json`, aserción del bundle | ok | 10 s |
| e2e Playwright sobre el bundle | ok — **38 pasan**, 27 omitidas (autenticadas y capturas, sin credenciales) | 40 s |
| security: `npm audit --omit=dev` (high+), Trivy pom.xml y package-lock (high+, corregibles) | ok — 0 hallazgos (tras E1) | 2 s |
| backend: `./mvnw -B -ntp verify` con Testcontainers PostGIS 17 | ok — **3433 pruebas, 0 fallos, 0 errores, 3 omitidas** | 18 min |
| backend: las pruebas de integración llegaron a PostgreSQL | ok | — |

`actionlint` sobre `ci.yml` y `codeql.yml`: sin observaciones. Ensayo de restauración:
`BACKUP_AND_RESTORE.md` §12. Lo que **no** se ejecutó: el workflow en GitHub (no se hace push desde
aquí), CodeQL, nada contra Render, Amplify ni un Supabase remoto.

## 1 · Git

1. `feature/tms-vs-drivin` ya contiene `origin/dev` hasta `e4c3f2c` (trabajo de Daniel del 23-11).
   Abrir PR `feature/tms-vs-drivin` → `dev`. **La rama local `dev` está atrasada respecto de
   `origin/dev`**: no integrar contra la local.
2. Promoción a QAS según `docs/operations/PROMOTION.md` (`dev` → `qas`; Render despliega desde `qas`).
3. Se retiraron de la raíz 40 informes `TMS_*.md` (ver `docs/README.md`).

## 2 · Base de datos (Supabase `tms-by-ebim` = QAS)

| # | Paso | Quién | Oblig. |
|---|---|---|---|
| D1 | Flyway aplica **V77–V93** solo al arrancar el backend (QAS hoy en V76). No ejecutar SQL a mano. | Ops | Sí |
| D2 | V89 endurece PostGIS (`spatial_ref_sys` con RLS, `st_estimatedextent` sin EXECUTE para `anon`/`authenticated`). Si el usuario de Flyway no es dueño, deja un `NOTICE` y sigue: revisar el log y, si apareció, aplicarlo como dueño. | Ops | Sí |
| D2b | La revisión de seguridad (L-01…) advierte que el `REVOKE` de V89 puede ser un no-op silencioso en Supabase hosted (las funciones de PostGIS pertenecen a `supabase_admin`). Tras desplegar, volver a mirar Advisors › Security; si sigue el aviso, revocar desde el SQL editor como dueño. Detalle: `docs/security/REVIEW_2026-11-30_NEW_SURFACES.md`. | Ops | Sí |
| D3 | Panel de Supabase › Auth › **activar "Leaked password protection"** (aviso de seguridad). | Ops | Sí |
| D4 | Auth › URL Configuration: `<web-qas>/reset-password` en Redirect URLs (correo de recuperación, ADR-031). | Ops | Sí |
| D5 | Storage › bucket `tms-evidence` (privado): tipos permitidos `image/*`, `application/pdf`, `video/mp4`, `video/webm`, `video/quicktime`; tamaño máximo ≥ **30 MB** (video, ADR-020). | Ops | Si hay video |
| D6 | Mover PostGIS fuera de `public` (aviso 0014): decisión de operaciones, no se hizo. | Ops + Dev | No |
| D7 | **Producción no existe**: crearla según `docs/environments/PRD.md` (proyecto y organización Supabase propios, PITR, restricciones de red, Auth, bucket, secretos, checklist de salida en vivo); RPO/RTO en `BACKUP_AND_RESTORE.md` §11 (roadmap H0-7, H0-13). | Ops + Dennis | Antes de PRD |
| D8 | **Modo sesión** en `TMS_DB_URL` (puerto 5432 del pooler, nunca 6543) — ver §0 E7. | Ops | **Sí** |

## 3 · Backend (Render) — variables

### Obligatorias o casi
| Variable | Para qué | Nota |
|---|---|---|
| `TMS_EVIDENCE_STORAGE_MODE=SUPABASE`, `TMS_EVIDENCE_SUPABASE_URL`, `TMS_EVIDENCE_SUPABASE_SERVICE_KEY`, `TMS_EVIDENCE_SUPABASE_BUCKET=tms-evidence` | Fotos, firmas, video, chat, carga, lector de documentos | **El bucket de QAS tiene 0 archivos**: probablemente no está configurado. En Render el disco es efímero: no usar `LOCAL`. |
| `TMS_PUBLIC_BASE_URL=<web-qas>` | Enlaces de seguimiento en avisos, widget y Odoo | Por defecto apunta a `http://localhost:5173` → enlaces rotos |
| `TMS_WEBHOOK_SECRET_KEY` (≥ 32 caracteres aleatorios) | Cifra secretos de webhooks, proveedores GPS y conectores | Sin ella, crear una conexión GPS o un conector responde 503 |
| `TMS_CORS_ALLOWED_ORIGINS` | Ya existe; incluir `<web-qas>` | El widget agrega por sí mismo los orígenes de cada empresa |
| `TMS_ENVIRONMENT=qas`, `TMS_LOG_FORMAT=ecs`, `TMS_METRICS_SCRAPE_TOKEN` | Etiqueta de métricas, logs JSON, raspado de Prometheus (§0 E4–E5) | Todos los interruptores y sus valores por ambiente: `docs/operations/FEATURE_FLAGS.md` |

### IA (ADR-030, ADR-035, ADR-036)
| Variable | Valor sugerido |
|---|---|
| `ANTHROPIC_API_KEY` | clave de Anthropic (una sola para todo) |
| `TMS_AI_ENABLED` | `true` — **ahora también lo exige «Optimizar paradas» de Maestros › Rutas** |
| `TMS_AI_DAILY_TOKEN_BUDGET` | `2000000` (una pregunta a «Pregúntale al TMS» usa varios turnos) |
| `TMS_AI_REQUEST_TIMEOUT` | `120s` |
| `TMS_DELAY_RISK_FIT_ENABLED` | `true` si se quiere el reajuste nocturno del riesgo predictivo (03:30) |
| Luego, en la app | Configuración de la empresa › «Asistencia IA» encendido; «Riesgo de retraso» › «Recalcular ahora» |

### Avisos al cliente (ADR-032)
| Variable | Nota |
|---|---|
| `TMS_CUSTOMER_NOTIFICATIONS_PROVIDER` | `LOG` (no envía) · `WHATSAPP_CLOUD` · `TWILIO` |
| `WHATSAPP_CLOUD_TOKEN`, `WHATSAPP_CLOUD_PHONE_NUMBER_ID` | Ver §5 Meta |
| `TWILIO_*` | Alternativa a WhatsApp Cloud / SMS |
| `TMS_CUSTOMER_NOTIFICATIONS_EMAIL_PROVIDER=MAILHUB` + `MAILHUB_TOKEN` | Correo; plantillas en §5 MailHub |

### Ruteo, geocodificación, GPS, conectores, push
| Variable | Nota |
|---|---|
| `TMS_ROUTING_PROVIDER=OSRM`, `TMS_ROUTING_OSRM_BASE_URL`, `TMS_ROUTING_OSRM_MAX_TABLE_LOCATIONS=200` | Servidor en §5 OSRM |
| `TMS_GEOCODING_PROVIDER=NOMINATIM`, `TMS_GEOCODING_NOMINATIM_COUNTRY_CODES=pe,ec` (opcional `..._BASE_URL` propio) | Público: 1 consulta/s, solo pilotos |
| `TMS_GPS_POLLING_ENABLED=true` | Solo si una empresa conecta Geotab/Wialon |
| `TMS_CONNECTORS_PUBLIC_API_BASE_URL=<api-qas>`, `TMS_CONNECTORS_ODOO_POLLING_ENABLED=true` | Conectores de pedidos |
| `TMS_CONNECTORS_TIENDANUBE_USER_AGENT="<app> (<contacto>)"`, `TMS_CONNECTORS_SAPB1_POLLING_ENABLED=true`; `TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK=true` solo si SAP B1 se alcanza por VPN | Conectores V92 (Tiendanube, SAP B1) |
| `TMS_PUSH_PROVIDER=FCM`, `TMS_PUSH_FCM_SERVICE_ACCOUNT_JSON` (o `..._PROJECT_ID`/`..._CLIENT_EMAIL`/`..._PRIVATE_KEY`) | Push a la app Android |
| `TMS_EVIDENCE_MAX_VIDEO_SIZE=30MB`, `TMS_MULTIPART_MAX_FILE_SIZE=32MB`, `TMS_MULTIPART_MAX_REQUEST_SIZE=64MB` | Defaults ya correctos |

### Red y proxies (revisión de seguridad NS-02)
- `server.forward-headers-strategy` pasó a `native` en `prod`: confía solo en proxies de rangos privados.
  Si Render/Cloudflare llega desde fuera de esos rangos, fijar `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES`
  con sus rangos; si no, todos los anónimos comparten **un solo** cupo de rate limit (seguimiento,
  encuesta, widget, recuperar contraseña). Verificar tras el despliegue con dos IPs distintas.

### Solo para la demo — **quitar después**
`SPRING_PROFILES_ACTIVE=prod,demo`, `TMS_DEMO_POSITION_SIMULATOR_ENABLED=true`,
`TMS_DEMO_POSITION_SIMULATOR_ALLOW_ON_PRODUCTION_PROFILE=true` (camiones que se mueven en el mapa).

## 4 · Frontend (Amplify)

- No hay variables `VITE_*` nuevas.
- `public/widget.js` se publica con el build; la ruta `/w/:widgetKey` la sirve la SPA (revisar que el
  rewrite de Amplify a `index.html` cubra `/w/*` y `/t/*`).
- Limitación aceptada (ADR-029 adenda 2): Amplify no puede poner `frame-ancestors` por clave de widget;
  la protección está en el servidor (origen permitido).

## 5 · Servicios externos

| Servicio | Paso | Quién |
|---|---|---|
| **Anthropic** | Crear la clave de la organización; probar con la clave real **antes de la demo** (ninguna prueba llamó a la API real) | Ops |
| **Meta WhatsApp Cloud** | Crear WABA y número; enviar las 7 plantillas con `docs/integrations/whatsapp-templates/submit-templates.sh`; esperar aprobación (UTILITY) | Negocio + Ops |
| **MailHub** | Crear las plantillas `tms-aviso-despachado`, `-eta`, `-cerca`, `-llegada`, `-entregado`, `-entrega-parcial`, `-no-entregado` (variables en `EmailTemplateKeys` / ADR-032) | Ops |
| **OSRM** | **Solo Lima + Callao (recomendado para empezar):** Render Private Service Starter desde `ops/osrm/Dockerfile`, paso a paso en `docs/operations/OSRM_LIMA_RENDER.md` (`TMS_ROUTING_OSRM_MAX_TABLE_LOCATIONS=300`). **Perú + Ecuador:** host con ≥ 8 GB RAM; `scripts/ops/osrm/prepare.sh /srv/osrm-data peru ecuador`, `docker compose -f scripts/ops/osrm/docker-compose.yml up -d`, `scripts/ops/osrm/smoke-test.sh`. Red privada (sin autenticación) | Ops |
| **Firebase (FCM)** | Proyecto, cuenta de servicio con rol de envío; la app Android usa el mismo proyecto | Ops + dev Android |
| **GPS** | Por cliente: credenciales Geotab/Wialon o entregar URL + secreto del webhook (proveedores sin firma necesitan un intermediario) | Implementación |
| **Shopify / WooCommerce / Odoo** | Por cliente, según `docs/integrations/ORDER_CONNECTORS_V1.md` | Implementación |

## 6 · Verificación después del despliegue

1. `/actuator/health/readiness` y `/actuator/health/liveness` UP; `tms.flyway_schema_history` en **93**
   sin fallas (el log ahora muestra las líneas de Flyway); revisar `NOTICE` de V89.
2. Login de oficina y de transportista; abrir Torre de control (copiloto), Mapa en vivo, Optimizar
   secuencia de un viaje en borrador.
3. Subir una foto de POD y verificar que aparece un objeto en `tms-evidence`.
4. Con IA encendida: «Pregúntale al TMS» responde y `tms.ai_usage` registra filas.
5. Un aviso de prueba en «Avisos enviados» (modo LOG) con enlace que abre `<web-qas>/t/...`.
6. `bash scripts/ops/verify-deployment.sh --api <api-qas> --web <web-qas> --commit <sha>`.
7. Con `TMS_METRICS_SCRAPE_TOKEN` puesto: `curl -H "Authorization: Bearer $TOKEN" <api-qas>/actuator/prometheus | grep tms_outbox_pending`
   responde; sin el encabezado, 404.
8. Si algo sale mal: `docs/operations/ROLLBACK.md` (el servicio se revierte; el esquema no).
