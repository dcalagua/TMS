# Plan de mejora · Planificación con mapa, cobranza en ruta y app del transportista

> En castellano: lo usan el negocio, el equipo TMS y el desarrollador de la app Android. Escrito el
> 2026-12-02 sobre `dev` (Flyway V94). Sale de una revisión del código de punta a punta
> (UI → API → servicio → base de datos → pruebas) de los tres frentes pedidos. Las referencias
> `archivo:línea` son de esa fecha.
>
> **Regla para la app móvil:** la app Android copia lo que hace el portal web y consume la misma API
> (`docs/integrations/CARRIER_APP_API_V1.md`). Por eso la **Fase 0** (corregir errores y cerrar el
> contrato) va antes que cualquier función nueva: lo que hoy está mal en el portal, la app lo copiaría.

## 0 · Estado verificado hoy

| Verificación | Resultado |
|---|---|
| Backend (`./mvnw test`, Testcontainers) | **3.575 pruebas, 0 fallas**, 6 omitidas |
| Frontend (`vitest`) | **1.046 pruebas, 0 fallas** (165 archivos) |
| Typecheck frontend (`tsc -b`) | Limpio |
| Ojo | Tras jalar `dev` hay que correr `npm ci`: entraron `@zxing/browser` y `country-flag-icons`. Sin eso fallan 5 archivos de prueba y el typecheck (Amplify sí hace `npm ci`, QAS no se afecta) |

Las pruebas pasan, pero **no cubren** los errores de la sección 2: casi todos están en caminos que solo
se prueban con mocks o que no se prueban.

## 1 · Evaluación por frente

### 1.1 Planificación

**Lo que está bien**
- Auto-plan con VRP (jsprit) y comparación de motores, sobre una corrida en `DRAFT`.
- **Mover un pedido de un viaje a otro en una sola petición atómica.** Bloquea los dos viajes en orden,
  valida la capacidad del destino y mueve las divisiones como divisiones (`TripService.java:502-559`).
- Agregar o quitar pedidos, asignación parcial (`SplitAssignDrawer`) e inserción urgente con posición
  óptima (ADR-037).
- Reordenar con arrastrar y soltar y vista previa de km, minutos y ventanas (`ManualRouteEditorDrawer`).
- Capacidad por peso, volumen, pallets, piso y altura (ADR-022).

**Lo que falta para el flujo pedido** («me sugiere 10 viajes de 20 pedidos y quiero moverlos»)
1. **La propuesta es todo o nada.** Solo se puede «Aplicar» o «Cancelar» (`AutoPlanDrawer.tsx:94-101`).
   No se puede editar antes de aplicar.
2. **Los mapas de planificación son solo para mirar.** No se puede hacer clic para asignar, ni
   seleccionar con lazo, ni arrastrar entre rutas. Las líneas son rectas («no siguen las calles»,
   `AutoPlanDrawer.tsx:313`). No agrupa marcadores, y con 200 o más puntos se vuelve ilegible.
   La pizarra de planificación (`PlanningBoardPage`) no tiene mapa.
3. **Se mueve de a un pedido**, desde dentro del detalle del viaje. No hay selección múltiple, no se puede
   arrastrar entre tarjetas de viaje y no hay «mover estos 5».
4. **Armar a mano es lento.** Hay 10 pedidos por página. Los filtros son solo número de pedido y destino;
   faltan zona, ventana, cliente, prioridad y ruta. Se asigna de a un pedido, y el selector de viaje no
   muestra la capacidad que queda (`EligibleOrdersPanel.tsx:27,128-146,288`).
5. **No se puede importar un plan.** La importación de pedidos crea pedidos, pero no viajes, vehículos
   ni secuencia. El comparador Drivin lee una exportación de rutas, pero no escribe nada.
6. **Las ediciones manuales no se validan contra el turno.** El turno solo lo usan el motor y el
   resecuenciado. No hay deshacer. Un pedido movido queda **al final** del viaje destino
   (`Trip.java:729-760`), y luego hay que reordenar a mano.
7. **Un viaje confirmado ya no se puede editar.** Después de `CONFIRMED` no se puede quitar ni mover
   pedidos, ni cambiar el vehículo; solo cancelar y replanificar.
8. No se pueden **unir** ni **dividir** viajes.

### 1.2 Cobranza en ruta (contra entrega)

**Lo que está bien**
- Condiciones de cobro por pedido, puestas por la oficina o por el ERP.
- Cobro con la entrega o por separado, con foto del voucher y funcionamiento **sin señal**.
- Tope de sobrecobro.
- `Idempotency-Key` en cada escritura.
- Ajustes con motivo.
- Rendición por viaje con **cuatro ojos** (en el servicio y en la base de datos).
- Reporte y exportación a Excel.
- Variables `{{cobro}}` y `{{monto_cobrado}}` en el mensaje al cliente y en la constancia PDF.

**Lo que falta**
- **Se cobra por pedido, no por parada.** Una parada con 6 pedidos son 6 cobros. Un pago mixto
  («50 en efectivo y 30 por Yape») son dos registros.
- El número de operación de Yape, Plin o transferencia es **opcional**. No hay datos estructurados del
  cheque (banco, fecha, diferido) ni registro del vuelto.
- **El conductor no tiene un «Mi caja».** No ve cuánto cobró ni cuánto debe rendir, por moneda y medio
  de pago, y no participa de la rendición.
- La rendición es **por viaje**: no existe un cierre de caja del conductor por día.
- No hay alertas de diferencias ni webhook o API hacia el ERP; solo CSV.
- No se puede cobrar cuando la entrega falló, ni cobrar una deuda anterior sin entrega.

### 1.3 Transportista / operario (base de la app móvil)

**Lo que está bien:** el portal cubre lo siguiente, todo con `Idempotency-Key` y cola sin señal con fotos:
- llegada con posición, servicio, completar y no atendida;
- entrega por pedido con hasta 5 fotos, firma, video y rechazo por línea;
- incidencias con video;
- entrega de documentos (cargos);
- confirmación de carga;
- chat;
- corrección de la ubicación del cliente;
- posiciones GPS;
- cobro;
- asistente IA para clasificar el problema;
- buscador y escáner para encontrar una parada;
- banner de cambio de ruta;
- push (backend para Android, ADR-039).

**Lo que falta frente a Drivin, SimpliRoute o Beetrack**

| Capacidad | Estado |
|---|---|
| **Identidad de conductor** (el conductor ve solo sus viajes) | **FALTA.** Todo usuario del transportista ve todos sus viajes, recibe todos los push y ve sus facturas |
| Ver los viajes antes del despacho (los de mañana) | FALTA. Solo aparecen después del despacho del almacén |
| Iniciar y finalizar jornada; checklist del vehículo antes de salir | FALTA |
| Odómetro, combustible y gastos (peajes, estacionamiento) | FALTA |
| ETA, ventana y hora planificada de cada parada **para el conductor** | FALTA (la ETA solo la ve la oficina) |
| Mapa de la ruta dentro de la app | FALTA (solo enlace externo) |
| Navegación con Waze | FALTA (solo Google Maps) |
| WhatsApp al cliente | FALTA (solo llamada) |
| Cliente ausente: temporizador de espera, pedir reprogramación | PARCIAL |
| Motivos de rechazo por línea en catálogo | PARCIAL (texto libre) |
| Escaneo por bulto al cargar y al entregar | PARCIAL (el escáner solo busca la parada) |
| Recojos y devoluciones (logística inversa, envases) | FALTA |
| Ver la evidencia que el propio conductor registró | FALTA (no hay endpoint) |
| GPS en segundo plano | Backend listo; lo hará la app Android |

## 2 · Errores encontrados (se corrigen primero)

Severidad: 🔴 pierde datos o bloquea una operación · 🟠 dato incorrecto · 🟡 inconsistencia.

| # | Error | Dónde | Sev. |
|---|---|---|---|
| E1 | **Aplicar el auto-plan cuando otro planificador tomó un pedido.** `apply` es `@Transactional` y atrapa la excepción de `TripService.assignOrder`, que también es `@Transactional` y está en otro bean. Spring marca la transacción como rollback-only, así que en lugar de una «aplicación parcial» **falla todo** con `UnexpectedRollbackException`. Solo hay pruebas con mocks (`AutoPlanningServiceTest:410-445`); verificado leyendo el código, no ejecutándolo | `AutoPlanningService.java:183-193` | 🔴 |
| E2 | **Lo que se aplica no es lo que se vio.** `apply` vuelve a correr el motor. El VRP cortado por tiempo depende de la velocidad de la máquina, así que la propuesta aplicada puede diferir de la mostrada | `AutoPlanningService.java:162-163` | 🟠 |
| E3 | El auto-plan crea viajes **sin hora de salida y sin ruta maestra**, y por eso el botón «Recalcular ETA» no aparece | `AutoPlanningService.java:176-177` | 🟠 |
| E4 | **Cola sin señal:** si una acción es rechazada (por ejemplo, una entrega con foto demasiado grande), las acciones posteriores de la misma parada se siguen enviando, y la parada puede quedar completada sin su entrega | `outboxEngine.ts:129,161-164` | 🔴 |
| E5 | El envío directo solo mira la cola de «ejecución». Si hay una confirmación de carga en cola, «Llegué» se envía directo y recibe 409 en lugar de esperar | `PortalOfflineProvider.tsx:205-207` | 🟠 |
| E6 | **Reloj del celular adelantado:** el contrato dice que el servidor «ajusta» las horas futuras, pero responde **400** y el reporte queda fallido para siempre | `TripStopExecutionService.java:282-284`, `DocumentReportService.java:212` | 🔴 |
| E7 | 423 (empresa suspendida) y 429 (límite) se reintentan **sin fin**. 429 no respeta `Retry-After` | `network.ts:39-44` | 🟡 |
| E8 | El `409 idempotency-key-reused` se usa también para «se está registrando, reintenta», y el cliente no puede distinguir los dos casos | `PortalExecutionService.java:283` | 🟠 |
| E9 | `Idempotency-Key` está declarado `required=false`, así que un cliente Android generado desde OpenAPI lo trataría como opcional | todos los controladores del portal | 🟠 |
| E10 | Límites distintos: el cliente acepta fotos de 6 MB y el servidor de 5 MB. El contrato dice 32 MB por petición y la configuración dice 64 MB | `lib/images.ts:16`, `application.yml:69,432` | 🟡 |
| E11 | **Cobranza:** un cobro hecho **después** de confirmar la rendición del viaje queda sin forma de rendirse | `CodCollectionService.java:419-426`, V93:237 | 🔴 |
| E12 | **Cobranza:** la política RLS del transportista oculta los cobros hechos en el viaje de **otro** transportista. El tope de sobrecobro no los ve y permite cobrar dos veces. Deducido de las políticas, sin prueba | V93:173-176 | 🔴 |
| E13 | **Cobranza:** el bloqueo es por viaje, no por pedido, y dos cobros del mismo pedido en dos viajes pasan el tope | `CodCollectionService` | 🟠 |
| E14 | **Cobranza:** si cambia la moneda de las condiciones después de cobrar, se suman montos de monedas distintas. Una entrega parcial no reduce lo que se debe cobrar, y un pedido entregado en dos viajes se cuenta dos veces como monto a cobrar | `CodCollectionService.java:396-399`, `CodCollectionStore.java:287-300` | 🟠 |
| E15 | **Cobranza:** si la entrega cambia de ENTREGADO a FALLIDO, los cobros quedan registrados sin ninguna marca | `TripDeliveryService.java:50,109` | 🟠 |
| E16 | Si el ERP cambia solo las condiciones de cobro, la respuesta dice `UNCHANGED` | `OrderIntakeService.java:95-101` | 🟡 |
| E17 | El portal pide la foto de la confirmación de carga por la ruta de **oficina** | `driverAppApi.ts:192` | 🟠 |
| E18 | Hay dos formas de reordenar paradas que no coinciden. `PUT /stops` no tiene versión ni auditoría, y asignar, quitar o mover tampoco llevan versión del cliente, así que un planificador con pantalla vieja pisa el trabajo de otro | `TripService.java:595-616` | 🟠 |
| E19 | Diferencias entre el contrato y el código: faltan `/portal/invoices` y `portal.document:report`; aparece el código `invalid-request`, que no existe; dice «1 a 50 posiciones» donde el límite es 200 | `CARRIER_APP_API_V1.md` | 🟡 |

## 3 · Plan por fases

Esfuerzo: **S** ≤ 2 días · **M** ≤ 1 semana · **L** > 1 semana.

### Fase 0 · Corregir y cerrar el contrato (≈ 1 semana) — **bloquea a la app móvil**

| # | Qué | Esf. |
|---|---|---|
| 0.1 | E1 y E2: `apply` escribe **exactamente la propuesta mostrada**. El cliente devuelve la propuesta con una huella y el servidor la revalida y la escribe. Las asignaciones rechazadas se validan antes de escribir, sin excepciones dentro de la transacción. Agregar una prueba de integración en PostgreSQL de la aplicación parcial | M |
| 0.2 | E3: los viajes del auto-plan nacen con hora de salida (turno o ventana del origen) y con su ruta maestra | S |
| 0.3 | E4, E5, E7, E8: un rechazo **bloquea** lo que viene después en la misma parada hasta que la persona lo resuelva. El envío directo mira toda la cola del viaje. 423 pausa la cola con un aviso. 429 respeta `Retry-After`. Código nuevo `idempotency-in-progress` (se puede reintentar) | M |
| 0.4 | E6: el servidor **ajusta** la hora del celular cuando el desfase es razonable (guarda la hora del dispositivo aparte) y solo rechaza lo absurdo. Se documenta | S |
| 0.5 | E11 a E16: rendición complementaria para cobros tardíos; tope de sobrecobro calculado con una consulta de dueño, no limitada por RLS del transportista, y bloqueo **por pedido**; la moneda no se puede cambiar si ya hay cobros; se marcan los cobros de entregas que cambiaron a fallidas; el monto a cobrar se ajusta en entregas parciales; el ERP recibe `UPDATED` | M |
| 0.6 | E9, E10, E17, E19: `Idempotency-Key` obligatorio en OpenAPI; límites unificados; ruta del portal para la foto de carga; contrato corregido | S |
| 0.7 | E18: una sola forma de reordenar (versionada y auditada); versión del viaje en asignar, quitar y mover | S |
| 0.8 | **Prueba de contrato:** una prueba que compare `CARRIER_APP_API_V1.md` con los controladores reales y falle si hay diferencias. Contrato congelado como **v1.1** | S |

### Fase 1 · Planificación con mapa dinámico (≈ 3 semanas)

| # | Qué | Esf. |
|---|---|---|
| 1.1 | **Pantalla «Planificador en mapa»**, partida entre lista y mapa. Muestra todos los viajes de la corrida, cada uno con su color, y los pedidos sin asignar en gris. Agrupa marcadores (`leaflet.markercluster`) y tiene leyenda. Rutas por calle cuando OSRM esté activo, que ya tiene plan propio | L |
| 1.2 | **Seleccionar en el mapa:** clic en un pedido, **lazo o rectángulo** para varios, y menú «Asignar a viaje…», «Quitar del viaje», «Nuevo viaje con estos» | M |
| 1.3 | **Arrastrar y soltar** pedidos entre las tarjetas de viaje en la lista, con selección múltiple (`dnd-kit`) | M |
| 1.4 | **Backend en lote:** `POST /planning/runs/{id}/assignments:batch` con movimientos `{orderId, toTripId \| null}` y las versiones de los viajes. Todo o nada; valida capacidad, **turno** y ventanas; **inserta en la mejor posición** (reutiliza la inserción de ADR-037) en lugar de al final; devuelve todos los viajes afectados con sus indicadores | M |
| 1.5 | **«¿Qué pasa si…?»** sin guardar: `POST …/assignments:preview` devuelve km, horas frente al turno, % de capacidad y ventanas incumplidas por viaje, **en vivo** mientras se arrastra. **Deshacer y rehacer** en el cliente, aplicando el lote inverso | M |
| 1.6 | **La propuesta del auto-plan se edita en el mapa.** Al aplicar quedan viajes `DRAFT`, y esa pantalla es la mesa de edición. No hace falta guardar la propuesta en una tabla nueva | S |
| 1.7 | **Armar a mano más rápido:** filtros por zona, ventana, cliente, prioridad y ruta; 50 o 100 por página; selección múltiple; «Crear viaje con seleccionados»; capacidad que queda en el selector de viaje; km y horas en la tarjeta | M |
| 1.8 | **Importar y exportar el plan en Excel.** Plantilla: fecha, viaje (código libre), placa, conductor, secuencia, número de pedido y hora de salida. Vista previa con validación fila por fila (pedido no elegible, placa inexistente, capacidad o turno excedidos) y luego aplicar como viajes `DRAFT` con `sequence_source = IMPORTED`. Permite el **ciclo completo**: exportar, editar en Excel y volver a importar. Reutiliza SmartImport y el lector de rutas de Drivin, más el número de pedido | L |
| 1.9 | **Unir y dividir viajes** | M |
| 1.10 | **Editar después de confirmar** (quitar o mover pedidos en `CONFIRMED` antes de `READY_FOR_DISPATCH`), con versión y aviso `SHIPMENT_CHANGED` al almacén. **Necesita una adenda a ADR-013 §9** | M |

### Fase 2 · Cobranza por parada (≈ 2 semanas)

| # | Qué | Esf. |
|---|---|---|
| 2.1 | **Cobro por parada:** una pantalla con todos los pedidos con cobro de la parada y el total a cobrar. **Un solo cobro con varios medios** (líneas: efectivo 50 + Yape 30) que se reparte entre los pedidos automáticamente, con opción de repartirlo a mano. `POST /portal/trips/{t}/stops/{s}/collections` con `lines[]` y `allocations[]`. El cobro por pedido de hoy se mantiene por compatibilidad | M |
| 2.2 | **Reglas por empresa:** número de operación obligatorio para Yape, Plin y transferencia; foto del voucher obligatoria por medio de pago; cheque con banco, número, fecha y si es diferido; **vuelto** registrado (monto recibido y vuelto, informativo) | S |
| 2.3 | **«Mi caja» del conductor** en el portal y la app: lo cobrado por moneda y medio, por parada, y lo que falta cobrar | S |
| 2.4 | **Cierre de caja del conductor por día**, que abarca varios viajes. El conductor **declara** lo que entrega (opcionalmente por denominación) y la oficina cuenta y confirma, con cuatro ojos. Las rendiciones complementarias cubren los cobros tardíos (E11) | M |
| 2.5 | **Alertas y ERP:** aviso a la oficina cuando hay diferencias; webhooks `cod.collection.recorded` y `cod.handover.confirmed` (`WEBHOOKS_V1`) y `GET` paginado para conciliar | M |
| 2.6 | **Decisión de negocio:** ¿se permite cobrar cuando la entrega falló, o una deuda anterior sin entrega? Si la respuesta es sí, se crea un tipo de cobro «sin entrega» con su propio permiso | S |

Se mantiene D-01: TMS **registra**, no mueve dinero. Un depósito bancario sería solo un registro con su voucher.

### Fase 3 · Transportista y operario al 100 % (≈ 3–4 semanas)

| # | Qué | Esf. |
|---|---|---|
| 3.1 | **Identidad de conductor** (adenda a ADR-018). Vincula al usuario de la app con el conductor de la flota. Rol nuevo **`CARRIER_DRIVER`**: solo sus viajes (`trip.driver_id`), solo sus push, sin facturas. `CARRIER_OPERATOR` sigue siendo el despachador del transportista y ve todo. En Java y en RLS | M |
| 3.2 | **Próximos viajes** en solo lectura, antes del despacho, para que el conductor se prepare. Las acciones siguen disponibles solo con el viaje en ruta | S |
| 3.3 | **Jornada:** «Iniciar jornada» con odómetro y **checklist del vehículo** configurable por empresa (ítems, foto obligatoria, ítems que bloquean la salida); «Finalizar jornada» con odómetro y cierre de caja (2.4) | L |
| 3.4 | **Gastos de ruta:** peajes, combustible y estacionamiento con foto del comprobante. Alimenta el costo real del viaje (`ActualCostDrawer` ya existe) | M |
| 3.5 | **Parada completa para el conductor:** ETA, ventana y hora planificada; mapa de la ruta dentro de la app con su posición; navegación con **Waze** y Google Maps; botón de **WhatsApp** al cliente | M |
| 3.6 | **Cliente ausente:** temporizador de espera configurable, intento de llamada y WhatsApp registrados, y «pedir reprogramación», que crea una cola en la oficina | M |
| 3.7 | **Catálogo de motivos** de rechazo por línea y de no entrega, por empresa | S |
| 3.8 | **El conductor ve su propia evidencia** (fotos, firma, video) y **reenvía la constancia** al cliente por WhatsApp | S |
| 3.9 | **Cola sin señal robusta:** versión del viaje en cada lectura, para detectar cambios de la oficina mientras no había señal; un solo envío aunque haya varias pestañas abiertas (Web Locks); subida de fotos más tolerante | M |
| 3.10 | **Decisión:** ¿el conductor puede cambiar el orden de las paradas? Las opciones son «libre», «solicita y la oficina aprueba» o «no», configurable por empresa. Respeta ADR-034 y ADR-037 | S |

### Fase 4 · Después (necesitan una dependencia o una decisión)

- **Escaneo por bulto** al cargar y al entregar. Necesita que el almacén envíe los bultos o etiquetas en
  el contrato `WAREHOUSE_EXECUTION_V1` (dependencia del EWM).
- **Recojos y devoluciones:** paradas de recojo, devolución de mercadería y retorno de envases (consumo
  masivo). **Necesita un ADR.**
- **Factor de tráfico aprendido de los GPS propios** (ver el plan de OSRM).

## 4 · Calidad: «que todo funcione OK»

- **E2E con Playwright** de los tres flujos:
  - planificador: aplicar el auto-plan, mover 5 pedidos con el lazo, deshacer, confirmar;
  - conductor: una jornada completa en modo avión con entrega, cobro mixto en una parada con 3 pedidos,
    cargo y rendición;
  - oficina: rendición con cuatro ojos.
- **Pruebas de integración en PostgreSQL** de lo que hoy solo se prueba con mocks: aplicación parcial
  del auto-plan, cobros concurrentes, cobros en dos viajes o dos transportistas, rendición complementaria.
- **Prueba de contrato** entre el documento y el código (0.8). Cada cambio en el portal debe actualizar
  `CARRIER_APP_API_V1.md`.
- **Piloto:** un día real con un transportista y 2 conductores antes de vender la app.

## 5 · Para el desarrollador Android

1. **Ahora:** construir sobre lo que ya existe (fases F1–F4 de `2026-12-ANDROID_DRIVER_APP_PLAN.md`).
   Estas fases no cambian.
2. **Esperar la Fase 0 (contrato v1.1)** antes de cerrar estos temas: la cola sin señal (reglas de
   bloqueo y de reintento, 0.3), la hora del dispositivo (0.4) y el cobro.
3. **Fases 2 y 3** salen como contrato **v1.2**. Se agregan: cobro por parada, Mi caja, jornada y
   checklist, gastos, ETA, motivos, evidencia propia y rol `CARRIER_DRIVER`. Todo es aditivo: lo de v1.1
   sigue funcionando.
4. La app **sí** debe hacer, desde el inicio: GPS en segundo plano, push (FCM), cámara y escáner nativos,
   y almacenamiento local robusto con la clave de idempotencia guardada junto a cada acción.

## 6 · Decisiones que necesita el negocio

| # | Pregunta | Afecta |
|---|---|---|
| D1 | ¿Se pueden mover o quitar pedidos de un viaje **ya confirmado** (avisando al almacén)? | 1.10, adenda ADR-013 |
| D2 | ¿Se puede **cobrar sin entrega** (entrega fallida o deuda anterior)? | 2.6 |
| D3 | ¿El conductor puede **cambiar el orden** de sus paradas? | 3.10 |
| D4 | ¿Un **conductor** ve solo sus viajes y el despachador del transportista ve todos? (recomendado: sí) | 3.1, adenda ADR-018 |
| D5 | Cuando no hay almacén integrado (despacho `MANUAL`), ¿el **conductor puede iniciar el viaje** él mismo al terminar el checklist? | 3.3, ADR-013 |

## 6b · Decisiones tomadas el 2026-12-02 y su diseño

### D1 · Mover, reprogramar y reeditar pedidos

**Cómo funciona hoy (verificado en el código)**

| Momento | Qué se puede hacer hoy | Problema |
|---|---|---|
| Antes de generar viajes | Todo: el pedido está en el pool | — |
| Viaje `DRAFT` | Quitar o mover entre viajes (`TripService`) | — |
| Viaje `CONFIRMED` / `READY_FOR_DISPATCH`, sin despacho | **Nada**: quitar y mover solo funcionan en `DRAFT` (`TripService.java:737-742`); solo queda cancelar el viaje entero | Falta «reprogramar» |
| Entrega fallida o parcial | «Reabrir» el **mismo** pedido: vuelve a `READY_FOR_PLANNING` (`OrderService.reopenForPlanning`, ADR-009) | Ver los 6 problemas de abajo |

**Los 6 problemas de reabrir el mismo pedido**
1. **La fecha no cambia.** Una corrida solo toma pedidos cuya `service_date` es igual a su fecha
   (ADR-014 §2; `PlanningRunService.java:335` rechaza confirmar si no coincide). Un pedido reabierto
   conserva la fecha de ayer, así que no entra en ninguna corrida hasta que alguien lo edite. Editarlo
   lo devuelve a `NOT_READY` y hay que liberarlo otra vez.
2. **Una entrega parcial se vuelve a planificar completa.** Si se entregaron 70 de 100, el pedido
   reabierto pesa 100 en la planificación (limitación L1 de `docs/domain/SPLIT_ORDER_EXECUTION.md`).
   Se ocupa capacidad del camión que no hace falta.
3. **Mismo número de pedido para dos despachos físicos.** El WMS o el ERP ya cerraron ese documento: la
   guía de remisión se emitió y la salida de almacén se registró. Un segundo despacho necesita un
   documento nuevo, y el TMS no le avisa a nadie.
4. **El historial de intentos se mezcla** en un solo pedido. No se puede medir con limpieza la
   «entrega al primer intento» ni cuánto cuesta un reintento.
5. **El cobro contra entrega** arrastra las condiciones completas; el saldo pendiente no queda explícito.
6. **No hay motivo estructurado** del reintento, solo una nota en la auditoría.

**Diseño (ADR-043)**

1. **Reprogramar** (viaje generado pero sin despacho ni «GO»). Acción «Reprogramar» sobre el pedido,
   individual o en lote, con **nueva fecha**, **motivo** de catálogo y nota.
   - Si el pedido está en un viaje `DRAFT`, `CONFIRMED` o `READY_FOR_DISPATCH` sin despacho, se lo
     **saca del viaje** en la misma transacción. Se libera la asignación, se quita la parada si queda
     vacía y se avisa al almacén con `SHIPMENT_CHANGED` si el plan ya se le había enviado.
   - El pedido queda `READY_FOR_PLANNING` **con la fecha nueva**, así que solo lo toma la corrida de esa
     fecha. Reprogramar no cuenta como edición de contenido y no lo devuelve a `NOT_READY`.
   - Cada reprogramación queda registrada en una tabla de historial (fecha anterior y nueva, motivo,
     viaje del que salió, quién) y en la auditoría.
   - El «estado» **Reprogramado (n)** es una etiqueta derivada que se ve y se filtra en las listas. **No
     es un `OrderStatus` nuevo**, por el principio de ADR-009 y ADR-014.
   - Un viaje ya en ruta **no** se reprograma: lo que pasa en la calle se registra como resultado de la
     entrega (punto 2).
2. **Reeditar** (no entregado o entregado en parte). Botón «Reeditar» sobre un pedido
   `DELIVERY_FAILED` o `PARTIALLY_DELIVERED`. Crea un **pedido nuevo vinculado** con número
   **`<original>-R1`** (luego `-R2`…) que lleva:
   - **solo lo pendiente**, por línea: lo pedido menos lo entregado. Resuelve la L1 sin un libro de
     consumo nuevo;
   - el mismo cliente, destino, contacto, ventanas, prioridad y tipo;
   - la **fecha nueva**, el **motivo**, y el origen (por defecto el original, porque la mercadería vuelve
     al almacén);
   - el **saldo** del cobro contra entrega: condiciones menos lo cobrado.
   - **El pedido original** conserva su resultado real (`DELIVERY_FAILED` o `PARTIALLY_DELIVERED`, que
     es lo que pasó), queda marcado como **«Reeditado en …-R1»** y ya no se puede reabrir ni cuenta como
     pendiente.
   - **El pedido nuevo** nace liberado (`READY_FOR_PLANNING`) y se planifica como cualquier otro.
   - Se avisa al ERP y al WMS con un evento `order.redelivery_created` que incluye el pedido original y
     las líneas pendientes, para que emitan sus documentos nuevos (picking, guía).
   - **Configurable por empresa:** `redelivery_mode = REOPEN` (lo de hoy, valor por defecto para no
     cambiar a nadie sin avisar) o `REDELIVERY_ORDER` (reeditado).
   - La entrega al primer intento se mide por el pedido raíz; los reintentos se ven como cadena.

### D2 · Cobro sin entrega: configurable por empresa

- `cod_collect_on_failed_delivery` (por defecto apagado). Permite registrar el cobro en una entrega
  fallida, por ejemplo cuando el cliente paga aunque rechace la mercadería. Con reeditado activo, lo
  cobrado **reduce el saldo** que pasa al pedido `-R1`.
- **Cobro de deuda anterior sin pedido** (una factura pendiente del cliente): se modela como una
  **tarea de cobro** en la parada, que la oficina o el ERP cargan con número de documento, monto y
  moneda. Va en una segunda entrega porque necesita su propio contrato de integración. El interruptor
  `cod_collect_without_delivery` queda previsto desde ahora.

### D3 · El conductor reordena sus paradas

- Ajuste por empresa `driver_stop_reorder` con tres valores: `FREE` (lo decidido; valor por defecto),
  `APPROVAL` (el conductor propone y la oficina aprueba) o `DISABLED`.
- Solo se mueven las paradas **pendientes**; las ya resueltas quedan fijas.
- Antes de guardar, el conductor ve la **comparación de km y minutos y las ventanas que incumpliría**.
- Se guarda con versión del viaje e `Idempotency-Key`, con `sequence_source = DRIVER` y auditoría.
- La oficina ve el cambio (mensaje en el chat del viaje y en la torre de control). Las ETAs se
  recalculan, y si alguna se mueve más del umbral se avisa al cliente con el mismo disparador de hoy.
- **Mapa para el conductor.** Endpoint `GET /portal/trips/{id}/route` con las paradas (coordenadas,
  secuencia, ventana, ETA), la posición del camión y la **geometría por calles cuando haya proveedor**.
  - En la web se dibuja con Leaflet; las teselas ya son configurables (`VITE_MAP_TILE_URL`).
  - En Android, con el SDK de Google Maps para Android, que hasta donde sé no cobra por mostrar mapas;
    hay que confirmarlo en la cotización.
  - La navegación vuelta a vuelta se abre en **Google Maps o Waze** (gratis).
- **¿Hace falta OSRM? No para reordenar.** Para ver las paradas, su orden y comparar km alcanzan las
  coordenadas y la estimación de hoy, y la navegación la hace Google Maps o Waze. OSRM agrega la línea
  **por calles** y km reales: es la opción recomendada por costo (gratis, ya está en `ops/osrm`, primero
  Lima y luego Perú). Google Directions también sirve, pero cobra por consulta y acepta como máximo
  25 puntos por consulta. Sin proveedor, el endpoint devuelve la geometría vacía y la app dibuja
  líneas rectas.
- Modifica ADR-034 y ADR-037: además de la oficina, ahora también reordena el conductor, que es una
  persona.

### D4 · Identidad de conductor: aprobado

- Rol nuevo `CARRIER_DRIVER`, vinculado a un conductor de la flota (`driver.app_user_id`).
- Ve solo sus viajes (`trip.driver_id`), recibe solo sus push y no ve facturas.
- `CARRIER_OPERATOR` sigue siendo el despachador del transportista y ve todo.
- Se aplica en Java y en RLS (adenda a ADR-018).

### D5 · El conductor inicia el viaje cuando no hay WMS

**Hallazgo:** hoy el portal **solo muestra viajes con despacho confirmado por el almacén**
(`DocumentDeliveryQueries.VISIBLE_TRIP` exige una fila en `tms.external_dispatch`). En una empresa sin
WMS la oficina despacha, y **el conductor nunca ve el viaje**. Es un bloqueo real para cualquier
cliente sin almacén integrado.

**Diseño (ADR-044)**
- **Visibilidad.**
  - El viaje aparece en el portal y la app en cuanto está `CONFIRMED` y asignado al transportista y al
    conductor: en la sección «Próximos», en solo lectura.
  - Pasa a «En ruta» con el despacho, venga del almacén, del ERP, de la oficina o del conductor.
- **Inicio por el conductor:** `POST /portal/trips/{id}/start` con hora, posición y odómetro opcional,
  más `Idempotency-Key`.
  - Se permite en modo de despacho `MANUAL` o `HYBRID` si la empresa lo habilita
    (`driver_can_start_trip`, activo por defecto en `MANUAL`).
  - Exige la confirmación de carga cuando es `REQUIRED`, y más adelante el checklist del vehículo.
  - Origen del despacho nuevo: `DRIVER`.
  - Dispara lo mismo que el despacho de la oficina: eventos al almacén y al ERP, y aviso «despachado» al
    cliente.
- **Confirmación por el ERP:** ya existe. `POST /integration/v1/…/dispatch-confirmations` lo puede
  llamar **cualquier** credencial de integración con `integration.dispatch:write`, no solo un WMS. Se
  documenta en el contrato como «WMS o ERP». En `EXTERNAL_REQUIRED` el conductor no puede iniciar el
  viaje y espera esa confirmación. En `HYBRID` gana el primero que llegue.

### Paquetes de trabajo

| Paquete | Contenido | Migración |
|---|---|---|
| WP-A | D1: reprogramar y reeditar (ADR-043) | V95 |
| WP-B | D4 + D5: identidad de conductor, visibilidad sin WMS, inicio por el conductor (ADR-044) | V96 |
| WP-C | D3: ruta del conductor, mapa y reordenamiento (adenda ADR-034/037) | V97 |
| WP-D | D2: cobro configurable en entrega fallida y saldo al reeditado (adenda ADR-041) | V98 |
| WP-E | Fase 0 (errores E1–E19) | según haga falta |

### Estado al 2026-12-02 (noche)

WP-A, WP-B, WP-C, WP-D y la fase 1 de «Retroalimentación de viajes» están **implementados e integrados**
en la rama local `feature/replanning-and-driver`, sin commit ni push. Suites completas sobre el conjunto:
**backend 3.630 pruebas, 0 fallas** (414 clases) y **frontend 1.149 pruebas, 0 fallas**, con typecheck limpio.
ADRs: 043 (reprogramar y reeditar), 044 (conductor e inicio del viaje), 045 (orden y mapa del conductor),
046 (tareas de cobro y cobro configurable) y 047 (retroalimentación de viajes, fase 1: paradas largas,
congestión, espera en cliente, salida tardía, fuera de orden, llegada no marcada, ubicación errada).
Migraciones V95–V99. La fase 2 (desvío de ruta, km extra, ruta por calles en mapas de oficina) requiere OSRM.

| Ítem | Estado |
|---|---|
| D1 reprogramar (pedido individual y en lote desde el tablero de programación) | Hecho. El lote no está en la lista de pedidos, porque esa lista no tiene selección múltiple |
| D1 reeditar `-R<n>` con lo pendiente y el saldo del cobro | Hecho. Modo por defecto `REOPEN` |
| D2 cobro en entrega fallida y tareas de cobro (oficina, ERP, portal) | Hecho |
| D3 mapa y orden del conductor (`FREE` / `APPROVAL` / `DISABLED`) | Hecho |
| D4 `CARRIER_DRIVER` | Hecho |
| D5 viajes visibles sin WMS e «Iniciar viaje» | Hecho |
| E11–E16 (cobranza) | **Corregidos** en WP-D |
| E1–E10, E17–E19 | **Pendientes** (WP-E) |
| 2.1 cobro por parada con varios medios, 2.2 reglas por medio, 2.4 cierre diario, 2.5 webhooks de cobranza | Pendientes. «Mi caja» (2.3) está hecho |
| Fase 1: planificador en mapa e importación de plan | Pendiente |
| 3.3–3.9: jornada, checklist, gastos, cliente ausente, motivos, evidencia propia | Pendientes |

## 7 · Orden y tiempos

```
Semana 1        Fase 0  errores + contrato v1.1   ──► desbloquea Android
Semanas 2-4     Fase 1  planificador en mapa + importación de plan
Semanas 5-6     Fase 2  cobranza por parada + Mi caja + cierre diario
Semanas 6-9     Fase 3  conductor: identidad, jornada, checklist, gastos, ETA, ausente
Después         Fase 4  bultos (con EWM), recojos y devoluciones, tráfico aprendido
```

Las fases 2 y 3 pueden ir en paralelo si hay dos personas. La Fase 1 es la que más se ve en una demo.
