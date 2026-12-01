# Entorno PRD (producción)

> **Estado al 2026-11-30: PRD no existe.** Nada de lo que describe este documento se ha creado: ni el
> proyecto Supabase, ni el servicio de Render, ni la rama de Amplify. Este documento es el guion para
> crearlo (roadmap H0-7, H0-12, H0-13) y la lista de lo que tiene que ser verdad antes de abrirlo a un
> cliente. Quien lo ejecute marca cada paso con fecha y nombre en el acta de salida en vivo (§9).

Complementa a [`QAS.md`](QAS.md). Todo lo que QAS hace por costumbre, PRD lo hace por escrito.

## 1 · Qué es PRD

| Pieza | Valor en PRD | Diferencia con QAS |
|---|---|---|
| Rama Git | `main` | QAS: `qas` |
| Backend | Render, servicio **`tms-api-prd`** (`render.yaml`), plan `standard`, región `virginia` | QAS: `tms-api`, `starter`, `oregon` |
| Despliegue | Automático **solo cuando el check `CI` del commit está verde** (`autoDeployTrigger: checksPass`) | QAS: cada push |
| Frontend | AWS Amplify, misma app, rama **`main`**, con sus propias `VITE_*` | QAS: rama `qas` |
| Base de datos y Auth | **Proyecto Supabase propio**, en una **organización propia**, región `us-east-1` | Nunca el proyecto de QAS |
| Esquema | Flyway, solo Flyway, `V1 … Vn` al arrancar | Igual |
| Datos | **De clientes.** Nunca semillas de demo; nunca datos copiados de QAS | QAS: desechables |
| Respaldos | PITR 7 días + respaldo lógico diario + ensayo de restauración mensual (§7) | QAS: no confirmados |
| Observabilidad | Prometheus/Grafana con `TMS_METRICS_SCRAPE_TOKEN` propio y alertas de `ops/monitoring/alerts.yml` | Igual, token distinto |

**Región.** Render y Supabase en la misma región o cada consulta paga un viaje entre regiones (~60 ms
oregon↔us-east-1). `virginia` + `us-east-1` es la pareja más cercana a Lima y Quito. *Hallazgo*: QAS
corre hoy con Render en `oregon` y Supabase en `us-east-1`; no es urgente en QAS, pero no copiarlo.

## 2 · Lo que no se negocia

1. **Un proyecto Supabase separado en una organización separada.** Una organización propia permite
   que los miembros de PRD sean pocos y con MFA, sin heredar a todo el que trabaja en QAS.
2. **Ninguna credencial compartida con QAS.** Ni la contraseña de la base, ni la `service_role`, ni
   `TMS_WEBHOOK_SECRET_KEY`, ni el token de métricas (§5).
3. **Nada se crea a mano dentro de `tms`.** El esquema lo crea el backend al arrancar (Flyway). En el
   editor SQL de PRD solo se ejecuta lo que este documento dice, como el propietario, y queda en el acta.
4. **Conexión en modo sesión, nunca en modo transacción** (§3.4). Es un requisito de seguridad, no de
   rendimiento.

## 3 · Supabase PRD, paso a paso

### 3.1 Organización y proyecto

1. Supabase → *New organization* → nombre `EBIM TMS Producción`, plan **Pro** (PITR y respaldos
   retenidos lo requieren).
2. *Organization settings → Members*: solo quienes operan PRD (propuesta: Dennis como owner, una
   persona de TMS como administrador). **Require MFA** para la organización.
3. *New project* → nombre `tms-prd`, región **East US (North Virginia) — us-east-1**, contraseña de la
   base generada por el gestor de contraseñas (≥ 32 caracteres), guardada solo allí.
4. *Compute size*: **Small** como mínimo para la salida en vivo (Micro se queda corto de conexiones y
   memoria para PostGIS con 10.000 pedidos/día). Revisar con `PERFORMANCE_BASELINE.md` al mes.

### 3.2 Respaldos y PITR

1. *Database → Backups*: confirmar los respaldos diarios del plan Pro (retención 7 días).
2. *Add-ons → Point in Time Recovery* → **7 días**. Requiere Small o superior. Con PITR el RPO es de
   minutos (archivo continuo de WAL); sin él, hasta 24 h (§7).
3. Anotar en el acta: fecha de activación, retención, y quién puede restaurar (solo owners).

### 3.3 Red y SSL

1. *Database → Settings → SSL Configuration*: **Enforce SSL on incoming connections**: activado. La URL
   JDBC lleva `sslmode=require` (§3.4).
2. *Database → Settings → Network Restrictions*: permitir solo
   - las **IP de salida de Render** de la región `virginia` (Render → servicio → *Connect* → *Outbound*;
     Render publica los rangos por región),
   - las IP fijas de quien opera (oficina / VPN), para respaldos lógicos y el editor externo.
   El *dashboard* y el editor SQL de Supabase no pasan por esta restricción.
3. No exponer `tms` por la Data API: *Settings → API → Data API → Exposed schemas* debe quedarse en
   `public, graphql_public` (ADR-004). TMS no usa la Data API desde el navegador (solo Auth); se puede
   **desactivar la Data API** del todo.

### 3.4 Cadena de conexión del backend — modo sesión

`TenantScopedDataSource` fija **a nivel de sesión** `SET ROLE tms_app` y el `tms.company_id` de la
petición al tomar una conexión, y los limpia al devolverla. Con el pooler en **modo transacción**
(puerto **6543**) cada sentencia puede ir a una conexión de servidor distinta: las consultas correrían
sin el rol (como propietario, **sin RLS**) y una conexión de servidor quedaría con el rol y la empresa
de otra petición para el siguiente cliente. Por eso:

    TMS_DB_URL = jdbc:postgresql://aws-0-us-east-1.pooler.supabase.com:5432/postgres?sslmode=require
    TMS_DB_USERNAME = postgres.<project-ref>

- Pooler (Supavisor) en **modo sesión: puerto 5432 del host del pooler**. O la conexión directa
  `db.<ref>.supabase.co:5432` si se contrata el add-on IPv4 (Render no sale por IPv6).
- **Nunca el puerto 6543.** *Hallazgo*: el `render.yaml` anterior recomendaba 6543 para QAS. Revisar
  ya qué puerto usa `TMS_DB_URL` en el servicio de QAS; si es 6543, cambiarlo a 5432.
- *Database → Settings → Connection pooling → Pool size* ≥ `TMS_DB_POOL_MAX` × instancias + 5. El
  blueprint fija `TMS_DB_POOL_MAX=10` para la salida en vivo.

### 3.5 PostGIS y roles

1. *Database → Extensions*: `postgis` puede quedar sin crear: V1 la crea en `public` con
   `IF NOT EXISTS`. Si se crea a mano, que sea en `public`.
2. El rol `tms_app` y su `GRANT ... WITH SET TRUE` los crea V13 en el primer arranque, sobre el rol
   con que conecta el backend (`postgres`). Nada que hacer a mano.
3. Tras el primer arranque, *Advisors → Security*: si sigue el aviso de V89 sobre
   `st_estimatedextent`, revocar desde el editor SQL como propietario
   (`docs/security/REVIEW_2026-11-30_NEW_SURFACES.md`, checklist D2b).

### 3.6 Auth

*Authentication → Sign In / Providers*:

| Ajuste | Valor PRD | Por qué |
|---|---|---|
| Allow new users to sign up | **Desactivado** | Los usuarios los invita la empresa (ADR-031); nadie se registra solo |
| Email provider | Activado; *Confirm email* activado | |
| Minimum password length | **12**; *Password requirements*: letras, dígitos y símbolos | |
| **Leaked password protection** (HaveIBeenPwned) | **Activado** | Aviso del Security Advisor (checklist D3) |
| Email OTP expiration | **3600 s** | Debe decir lo mismo que `TMS_INVITATION_LINK_VALIDITY` / `TMS_PASSWORD_RESET_LINK_VALIDITY` («1 hora») |
| MFA | TOTP habilitado (opcional para usuarios) | |
| JWT signing keys | **Claves asimétricas (ES256)** activas | El backend verifica contra el JWKS; no hay secreto JWT que custodiar |

*Authentication → URL Configuration*:

- **Site URL**: `https://<prd-web-host>`
- **Redirect URLs**: `https://<prd-web-host>/reset-password` y `https://<prd-web-host>/**`. Ninguna de
  QAS, ninguna `localhost`.

Los correos de invitación y de recuperación los envía TMS por MailHub (ADR-031), no el SMTP de
Supabase: no hace falta configurar SMTP propio en Auth, pero sí *Rate limits → emails* razonables.

Valores para el backend: `TMS_SUPABASE_JWT_ISSUER_URI=https://<ref>.supabase.co/auth/v1` y
`TMS_SUPABASE_JWKS_URI=https://<ref>.supabase.co/auth/v1/.well-known/jwks.json`.

### 3.7 Storage: bucket `tms-evidence`

*Storage → New bucket*:

| Ajuste | Valor |
|---|---|
| Nombre | `tms-evidence` |
| Público | **No** (privado). Sin políticas: solo el backend, con la `service_role`, lee y escribe (ADR-020) |
| File size limit | **30 MB** (video de entrega/incidencia, ADR-020 adenda; coincide con `TMS_EVIDENCE_MAX_VIDEO_SIZE`) |
| Allowed MIME types | `image/jpeg`, `image/png`, `image/webp`, `application/pdf`, `video/mp4`, `video/webm`, `video/quicktime` |

*Storage → Settings → Upload file size limit* (global del proyecto) ≥ 30 MB. Comprobar tras el primer
despliegue subiendo una foto de POD y viendo el objeto en el bucket (checklist §6.3).

## 4 · Render PRD

1. Render → *New → Blueprint* → este repositorio → aplicar **solo el bloque `tms-api-prd`** (ver la
   cabecera de `render.yaml`: QAS es un servicio hecho a mano y no se adopta).
2. Render pide cada variable `sync: false`: llenarlas desde §5. Las opcionales se dejan vacías.
3. *Settings*: confirmar *Branch* `main`, *Auto-Deploy* «After CI checks pass», *Health Check Path*
   `/actuator/health/readiness`, región `virginia`.
4. *Custom Domains*: `api.<dominio-prd>`. Actualizar `TMS_CORS_ALLOWED_ORIGINS` y el
   `VITE_API_BASE_URL` de Amplify con el dominio definitivo.
5. *Settings → Notifications*: avisos de despliegue fallido al canal de operaciones.
6. Proteger `main` en GitHub: *Settings → Branches → main*: PR obligatorio, check **`CI`** obligatorio,
   sin push directo, sin force push. Sin esto, `checksPass` es lo único que separa un push de PRD.

## 5 · Inventario de secretos y variables

Fuente de verdad del valor: el **gestor de contraseñas de EBIM** (bóveda «TMS PRD», distinta de «TMS
QAS»). Render y Amplify tienen copias. Nada de esto entra al repositorio, ni a un ticket, ni a un chat.

**Dueño** = quien responde de que exista, esté vigente y se rote. **Rotación** = periodicidad mínima;
toda credencial se rota además **de inmediato** si una persona con acceso deja el equipo o si aparece
en un log, una captura o un commit.

### 5.1 Backend (Render `tms-api-prd`)

| Variable | Secreto | Dueño | Rotación | Cómo se rota | Nota |
|---|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | no | TMS | — | — | `prod` (grupo `tms-common`) |
| `TMS_ENVIRONMENT` | no | TMS | — | — | `prd`: etiqueta de métricas y `/actuator/info` |
| `TMS_DB_URL` | no* | TMS | — | — | Pooler modo **sesión** :5432, `sslmode=require` (§3.4). *Revela el ref del proyecto |
| `TMS_DB_USERNAME` | no* | TMS | — | — | `postgres.<ref>` |
| `TMS_DB_PASSWORD` | **sí** | Dennis (owner Supabase) | 6 meses | Supabase → Database → *Reset password* → Render → redeploy. Corte de segundos: hacerlo fuera de horario | |
| `TMS_DB_POOL_MAX` / `_MIN` | no | TMS | — | — | 10 / 5 (§3.4) |
| `TMS_SUPABASE_JWT_ISSUER_URI` | no | TMS | — | — | `https://<ref>.supabase.co/auth/v1` |
| `TMS_SUPABASE_JWKS_URI` | no | TMS | — | — | La rotación de claves JWT se hace en Supabase (*JWT Keys → Rotate*); el backend lee el JWKS nuevo solo |
| `TMS_CORS_ALLOWED_ORIGINS` | no | TMS | — | — | `https://<prd-web-host>` (y nada más) |
| `TMS_PUBLIC_BASE_URL` | no | TMS | — | — | `https://<prd-web-host>`: enlaces de seguimiento, widget |
| `TMS_PASSWORD_RESET_REDIRECT_URL` | no | TMS | — | — | `https://<prd-web-host>/reset-password` |
| `TMS_INVITATION_ACCESS_URL` | no | TMS | — | — | `https://<prd-web-host>`; vacío apaga invitaciones |
| `TMS_WEBHOOK_SECRET_KEY` | **sí, crítico** | Dennis + TMS | **No se rota rutinariamente** | Cifra los secretos de webhooks, GPS y conectores guardados en la base: cambiarla los vuelve ilegibles. Si se compromete: generar una nueva y **volver a introducir** cada secreto de integración. Copia escrow en la bóveda | ≥ 32 caracteres aleatorios (`openssl rand -base64 48`) |
| `TMS_METRICS_SCRAPE_TOKEN` | sí | TMS | 12 meses | Generar nuevo → Render → redeploy → actualizar el fichero de credenciales de Prometheus | ≥ 32 caracteres. Distinto del de QAS |
| `TMS_EVIDENCE_STORAGE_MODE` | no | TMS | — | — | `SUPABASE` |
| `TMS_EVIDENCE_SUPABASE_URL` | no | TMS | — | — | `https://<ref>.supabase.co` |
| `TMS_EVIDENCE_SUPABASE_SERVICE_KEY` | **sí, crítico** | Dennis | 12 meses o ante sospecha | Supabase → *API Keys* → nueva *secret key* → Render → redeploy → revocar la anterior | Salta RLS en todo el proyecto: solo en Render |
| `TMS_EVIDENCE_SUPABASE_BUCKET` | no | TMS | — | — | `tms-evidence` |
| `MAILHUB_TOKEN` | sí | Ops EBIM | 12 meses | Panel de MailHub → Render | Correos de invitación/recuperación |
| `ANTHROPIC_API_KEY` | sí | Dennis | 12 meses | Consola de Anthropic → clave nueva → Render → revocar la anterior | Solo si `TMS_AI_ENABLED=true` |
| `WHATSAPP_CLOUD_TOKEN`, `WHATSAPP_CLOUD_PHONE_NUMBER_ID` | sí / no | Negocio + Ops | Token de sistema: sin caducidad, revisar 12 meses | Meta Business → usuario de sistema → token nuevo | Solo con el proveedor `WHATSAPP_CLOUD` |
| `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` | no / sí | Ops | 12 meses | Twilio → *Auth tokens* → secundario → promover | Alternativa a WhatsApp Cloud |
| `TMS_PUSH_FCM_SERVICE_ACCOUNT_JSON` | sí | TMS + dev Android | 12 meses | Firebase → cuenta de servicio → clave nueva → Render → borrar la anterior | Solo con `TMS_PUSH_PROVIDER=FCM` |
| `TMS_PLATFORM_M2M_PUBLIC_KEY` | no (pública) | MasterAdmin | con MasterAdmin | MasterAdmin publica la nueva; se cambia aquí en la misma ventana | Solo con `TMS_PLATFORM_M2M_ENABLED=true` |
| `TMS_LOG_FORMAT` | no | TMS | — | — | `ecs` |
| `TMS_RELEASE_COMMIT` | no | — | — | — | No se fija: Render inyecta `RENDER_GIT_COMMIT` |

Las demás variables (proveedores, interruptores) están en `docs/operations/FEATURE_FLAGS.md` con su
valor de salida en vivo. **Para la salida en vivo, todo interruptor no listado arriba se queda en su
valor por defecto.**

### 5.2 Frontend (Amplify, rama `main`)

| Variable | Secreto | Dueño | Valor PRD |
|---|---|---|---|
| `VITE_API_BASE_URL` | no | TMS | `https://<prd-api-host>/api/v1` |
| `VITE_SUPABASE_URL` | no | TMS | `https://<ref-prd>.supabase.co` |
| `VITE_SUPABASE_ANON_KEY` | no (pública, va en el bundle) | TMS | la clave **anon/publishable** de PRD — **nunca** la `service_role` (`check-frontend-env.sh` la rechaza) |
| `VITE_GOOGLE_MAPS_API_KEY` | pública, **restringida por referrer** | Ops | Clave con restricción HTTP referrer `https://<prd-web-host>/*` |
| `TMS_EXPECTED_API_BASE_URL` | no | TMS | igual a `VITE_API_BASE_URL` (§6) |
| `TMS_EXPECTED_SUPABASE_URL` | no | TMS | igual a `VITE_SUPABASE_URL` (§6) |

### 5.3 Fuera de la aplicación

| Credencial | Dónde | Dueño | Rotación |
|---|---|---|---|
| Owners de la organización Supabase PRD (con MFA) | Supabase | Dennis | revisión trimestral de miembros |
| API key de Render (rollback por script) | bóveda, nunca en Render | TMS | 12 meses |
| Cuenta AWS de Amplify (IAM con MFA) | AWS | Ops | revisión trimestral |
| Clave de cifrado de los respaldos lógicos (§7) | bóveda | Dennis | con el proveedor de almacenamiento |
| Token de lectura de Prometheus/Grafana Cloud | proveedor de monitoreo | TMS | 12 meses |

## 6 · Amplify PRD (rama `main`)

1. Amplify → la app → *Hosting → Add branch* → `main`. Mismo `amplify.yml`.
2. *Environment variables → Manage variables*: para **la rama `main`** (no a nivel de app) las seis
   variables de §5.2. Con `TMS_EXPECTED_*` puestas, `check-frontend-env.sh` rechaza un build de `main`
   con valores de QAS, y rechaza **cualquier** build de `main` que no las declare.
3. *Rewrites and redirects*: la regla SPA de `PROMOTION.md` §4.1 es de toda la app y ya cubre `main`;
   comprobar que incluye `/t/*` y `/w/*` (siguen el patrón general).
4. *Custom domains*: `<prd-web-host>` → rama `main`.
5. *Build settings → Auto build*: activado para `main`. La protección de rama de §4.6 es lo que hace
   que solo llegue a `main` lo que pasó CI.

## 7 · Respaldos, RPO y RTO

Objetivos propuestos para la salida en vivo — **a aprobar por Dennis** (roadmap H0-13):

| | Objetivo | Cómo se cumple |
|---|---|---|
| **RPO** (cuánto dato se puede perder) | **≤ 5 minutos** | PITR de Supabase (WAL continuo, 7 días). Respaldo lógico diario como segunda línea (RPO 24 h si PITR fallara) |
| **RTO** (cuánto tarda en volver) | **≤ 2 horas** para restaurar la base; **≤ 15 minutos** para volver a un build anterior | Restauración PITR en el mismo proyecto (Supabase la estima en minutos a horas según tamaño) + arranque del backend (≈ 1 min medido, §BACKUP_AND_RESTORE 12). Rollback de Render: 1–3 min (`ROLLBACK.md`) |
| Ensayo | **Mensual** en local (`scripts/ops/rehearse-restore.sh`) y **trimestral** sobre la plataforma: restaurar un respaldo de PRD en un proyecto Supabase desechable y pasar `verify-restore.sh` | Acta con tiempos |

Procedimiento, alcance y lo que cubre cada mecanismo: `docs/operations/BACKUP_AND_RESTORE.md` §11–§12.

Respaldo lógico diario: `scripts/ops/backup-db.sh --out <dir> -- -h aws-0-us-east-1.pooler.supabase.com
-p 5432 -U postgres.<ref> -d postgres` desde una máquina de operaciones (IP permitida en §3.3), con
`pg_dump` 17, a un almacenamiento **cifrado** fuera de Supabase (p. ej. un bucket S3 con SSE-KMS y
bloqueo de objetos, retención 30 días). El respaldo lógico **no** incluye usuarios de Auth ni archivos
de Storage: el bucket `tms-evidence` se respalda aparte (sincronización diaria a ese mismo bucket S3).

## 8 · Observabilidad PRD

1. Generar `TMS_METRICS_SCRAPE_TOKEN` de PRD (§5.1) y ponerlo en Render.
2. En el Prometheus / Grafana Cloud de EBIM: el job `tms-api-prd` de `ops/monitoring/prometheus.yml`
   con el token en un fichero; el blackbox de readiness; las reglas de `alerts.yml`.
3. Importar `ops/monitoring/grafana-dashboard-tms.json`; variable `environment = prd`.
4. Alertmanager: `severity=page` de `environment=prd` al teléfono de guardia; `ticket` y todo QAS al
   canal de operaciones.
5. Logs: Render → *Log Streams* → el proveedor de logs (los logs son JSON ECS con `TMS_LOG_FORMAT=ecs`).
6. **Provocar una alerta** (p. ej. bajar `TMS_CUSTOMER_NOTIFICATIONS_DISPATCH_ENABLED` en QAS con
   mensajes en cola hasta que salte `TmsOutboxLagging`) y comprobar que llega a quien atiende
   (criterio de aceptación de H0-10).

## 9 · Checklist de salida en vivo

Cada línea: **quién**, **fecha**, **evidencia** (captura, salida de comando o enlace) en el acta.

### T-7 días — el entorno existe y está vacío

- [ ] Organización y proyecto Supabase PRD creados (§3.1), MFA obligatorio.
- [ ] PITR 7 días activo; respaldos diarios visibles (§3.2).
- [ ] SSL obligatorio; restricciones de red con las IP de salida de Render (§3.3); Data API sin `tms`.
- [ ] Auth configurado según §3.6: registro cerrado, *leaked password protection*, redirect URLs de PRD.
- [ ] Bucket `tms-evidence` privado, 30 MB, tipos MIME de §3.7.
- [ ] Secretos generados en la bóveda «TMS PRD», **ninguno igual a QAS** (§5).
- [ ] `main` protegida en GitHub con el check `CI` obligatorio (§4.6); CI verde en el commit a desplegar.
- [ ] Decisiones del roadmap cerradas: D-01, D-06 (impuestos confirmados por escrito), D-04.

### T-3 días — primer despliegue (sin clientes)

- [ ] `tms-api-prd` creado desde el blueprint, variables de §5.1 cargadas (§4).
- [ ] Primer arranque: `tms.flyway_schema_history` en la última versión, 0 fallidas; en el log
      `'tms_app' can be entered`; `NOTICE` de V89 revisado (D2/D2b).
- [ ] `TMS_DB_URL` en modo sesión (:5432) — **verificado en Render, no supuesto** (§3.4).
- [ ] Amplify rama `main` con sus `VITE_*` y `TMS_EXPECTED_*`; dominio propio (§6).
- [ ] `scripts/ops/verify-deployment.sh --api https://<prd-api-host> --web https://<prd-web-host> --commit <sha>` sale 0.
- [ ] Security Advisor y Performance Advisor de Supabase revisados; avisos aceptados por escrito o resueltos.
- [ ] Prometheus raspa PRD, el dashboard muestra datos, una alerta provocada llegó (§8).
- [ ] Respaldo lógico manual tomado con `backup-db.sh` y **restaurado** en local con
      `verify-restore.sh --baseline` (§7).
- [ ] Un **rollback ensayado** en QAS (`ROLLBACK.md` §1) con acta (roadmap H0-9).

### T-1 día — datos del cliente

- [ ] Tenant creado por MasterAdmin (ADR-012) o por el procedimiento acordado; administrador invitado.
- [ ] Maestros cargados por la importación (no por SQL); conteos validados con el cliente.
- [ ] Interruptores en el valor de salida en vivo de `FEATURE_FLAGS.md` §1; ninguno de demo.
- [ ] Los 7 E2E autenticados ejecutados contra PRD con un usuario de prueba del tenant de EBIM
      (`E2E_USER_EMAIL`/`E2E_USER_PASSWORD` desde la bóveda, nunca en el repositorio).

### T-0 — apertura

- [ ] Ventana anunciada; persona de guardia nombrada con acceso a Render, Supabase y la bóveda.
- [ ] `verify-deployment.sh` de nuevo; `/api/v1/system/info` → `commit` = el promovido.
- [ ] Primer usuario real inicia sesión; primer pedido creado; primera foto de POD aparece en el bucket.

### T+1 día y T+7 días

- [ ] Dashboard revisado: 5xx, p95, pool de conexiones, rezago de outboxes.
- [ ] Respaldo lógico diario corriendo y con su verificación (`manifest.txt`, sha256).
- [ ] Umbrales de alertas revisados con datos reales (`alerts.yml`).

## 10 · Qué no está verificado

- Nada de este documento se ejecutó contra Supabase, Render ni Amplify: no hay credenciales en este
  repositorio y no deben crearse recursos desde aquí.
- Los nombres de menús de las consolas son los de noviembre de 2026 y cambian; el **qué** de cada paso
  es lo que manda.
- Los tamaños (compute Small, pool 10, plan `standard`) son estimaciones previas a tráfico real.
- Lo que sí se verificó en local (2026-11-30): el respaldo y la restauración con `backup-db.sh` /
  `verify-restore.sh` / `rehearse-restore.sh`, el arranque del backend `prod` sobre la base restaurada,
  readiness que cae con la base caída y liveness que no, y el `render.yaml` contra el esquema JSON
  oficial de Render.
