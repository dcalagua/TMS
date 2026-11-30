# Plan de la app Android del conductor · alinearla con el portal web

> En castellano: lo usa el desarrollador de la app y el equipo. Escrito el 2026-11-30 sobre la rama
> `feature/tms-vs-drivin`. **No se revisó el código de la app Android** (está en otro repositorio): este
> plan sale del contrato `docs/integrations/CARRIER_APP_API_V1.md` y de lo que el portal web ya hace.
> El primer paso (F0) es contrastarlo con lo que la app ya tiene y tachar lo hecho.

## 0 · Principio

El backend es uno solo. La app Android **no necesita endpoints propios**: consume la misma API del
portal del transportista (ADR-018, ADR-019, V70, V81, V82, V83). Toda escritura lleva
`Idempotency-Key`, así que la app puede trabajar sin señal y reintentar sin duplicar. El portal web
sigue existiendo como respaldo (cualquier celular con navegador).

Lo que la app nativa hace **mejor** que la web y justifica su existencia:

1. **GPS en segundo plano** (servicio en primer plano de Android con notificación persistente): la web
   solo comparte ubicación con la pantalla abierta.
2. **Cámara y archivos** más fiables para fotos de POD, carga y cargos.
3. **Notificaciones push** (FCM) para mensajes de la oficina — requiere un endpoint nuevo, ver F5.
4. **Almacenamiento local robusto** (Room) para la cola sin señal.

## 1 · Fases

Esfuerzo: **S** ≤ 2 días · **M** ≤ 1 semana · **L** > 1 semana (estimación sin ver el código).

| Fase | Qué | Endpoints | Esf. | Criterio de aceptación |
|---|---|---|---|---|
| **F0** | Inventario: qué pantallas y endpoints ya usa la app; tachar lo hecho de este plan | — | S | Lista de brechas confirmada con el dev Android |
| **F1** | **Base sólida sin señal**: login Supabase, `X-Company-Id`, lista y detalle de viajes, cola local (Room) con `Idempotency-Key` por acción, reintento con backoff, manejo de `problem+json` (409/423/429) | `GET /portal/trips`, `GET /portal/trips/{id}` | M | Modo avión: registrar llegada y entrega, volver a la señal y ver todo en la oficina sin duplicados |
| **F2** | **Ejecución de paradas y POD**: llegué (con posición), en servicio, completar, no atendida, incidencias; entrega por pedido con fotos y firma; rechazo por producto | §2 y §3 del contrato | M | Una entrega con 2 fotos y firma aparece en «Constancia de entrega» de la oficina |
| **F3** | **GPS en segundo plano** (ADR-033): servicio en primer plano solo con viaje `IN_TRANSIT`; muestreo ≥ 60 s o ≥ 150 m, latido cada 5 min detenido; lotes de hasta 200 puntos; `source: ANDROID_APP`; corta al salir el viaje de ruta | `POST /portal/trips/{id}/positions` (§7) | M | El camión se mueve en «Mapa en vivo» con la app en segundo plano; una hora sin señal llega completa al recuperarla |
| **F4** | **Paridad V82**: confirmación de carga (respetar `REQUIRED`: bloquear paradas hasta confirmar), chat con la oficina (texto + foto, sin señal), «Corregir ubicación del cliente» | §4, §5, §6 | M | Los tres flujos del guion de demo funcionan igual que en el portal web |
| **F5** | **Push de mensajes** (FCM). Hoy el chat se consulta cada 15 s. Necesita en el backend un registro de token de dispositivo y un despachador — **trabajo de backend nuevo, con ADR** | **hecho en backend (V89, ADR-039)**: `POST /portal/devices`, `DELETE /portal/devices/{id}` — ver `CARRIER_APP_API_V1.md` §11 | M (backend) + S (app) | Un mensaje de la oficina llega como notificación con la app cerrada |
| **F6** | **Asistente por voz** (IA-6): dictado con `SpeechRecognizer` de Android (es-PE), sugerencia del motivo; deshabilitado sin señal; nunca bloquea el reporte | `POST /portal/trips/{id}/assist/classify-problem` (§7b) | S | «llegué y estaba cerrado» → «Cliente cerrado», confirmado y enviado por la cola |
| **F7** | **Entrega de documentos (cargos)** con fotos y firma | `POST /portal/trips/{id}/documents/{docId}/report` | S | Un cargo reportado aparece en «Entrega de documentos» |
| **F8** | **Calidad y publicación**: pruebas instrumentadas de la cola y del GPS, consumo de batería medido, Play Store (canal interno → cerrado), MDM si el cliente lo usa | — | M | Una jornada completa de un conductor piloto sin pérdida de datos y con < 10 % de batería por GPS |

**Orden recomendado:** F0 → F1 → F2 → F3 (es lo que diferencia a la app de la web) → F4 → F6/F7 → F5 → F8.
F5 es el único que toca backend nuevo.

## 2 · Reglas que la app no debe romper

- **Una posición nunca mueve un ciclo de vida** (ADR-007, ADR-033): la app no marca «Llegué» sola por
  geocerca. La llegada la registra la persona.
- **Cada escritura con su `Idempotency-Key`**, generado al crear la acción y guardado con ella; el
  reintento reusa la misma clave.
- **El asistente IA no se encola** (§7b): sin señal, el botón se deshabilita y el reporte se hace a mano.
- **Ninguna clave de IA, de proveedor ni `service_role` en la app.** Todo pasa por el backend.
- **Aislamiento por transportista**: la app nunca envía `carrierId`; lo resuelve el backend desde la
  membresía (404 ante un viaje ajeno).

## 3 · Para arrancar

1. Pasar a esta sesión la ruta o el enlace del repositorio Android para hacer F0 contra el código real.
2. Acordar con el dev Android si F5 (push) entra en el primer piloto o espera.
3. Ambiente: QAS con Flyway en V83 y un transportista de prueba con rol `CARRIER_OPERATOR`.
