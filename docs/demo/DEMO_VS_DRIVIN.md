# Demo · TMS by EBIM frente a Drivin (2026-12-01)

> En castellano porque lo usa el equipo comercial. Escrito el 2026-11-30 sobre la rama
> `feature/tms-vs-drivin` (V77–V93 + lo de `origin/dev` del 23-11). Lo que dice **VIVO** existe y se
> muestra; lo que dice **CONFIG** necesita una variable de entorno en QAS; lo que dice **NO PROMETER**
> no existe todavía.

## 0 · El mensaje en una frase

**Drivin optimiza la ruta. EBIM gobierna el transporte completo — del almacén a la factura del
transportista — y pone IA en cada paso.**

Drivin (hoy parte de Descartes) cobra un arriendo mensual por vehículo y su IA es de optimización de
rutas y detección de anomalías. Nosotros igualamos su núcleo (ruteo, mapa en vivo, avisos al cliente,
app del conductor) y ganamos en lo que Drivin no tiene: finanzas del flete, documentos, almacén
integrado y una IA que lee, explica y redacta.

## 1 · Tabla de batalla

| Tema | Drivin (según driv.in) | TMS by EBIM | Estado |
|---|---|---|---|
| Optimización de rutas (secuencia, ventanas, capacidad) | Su núcleo, "con IA" | Optimizador VRP (jsprit) por viaje y por día, con comparación de motores y % de ahorro visible | VIVO |
| Editor de rutas post-optimización | Sí | Arrastrar paradas con km/horas/ventanas recalculados al instante | VIVO |
| Distancias por carretera | Sí | OSRM propio; si cae, estimación en línea recta marcada como tal | CONFIG (OSRM) |
| Geocodificación de direcciones | Maestro de direcciones | «Ubicar en el mapa» + lote «Geocodificar sin coordenadas» | CONFIG (Nominatim) |
| Torre de control en vivo | Sí, con GPS de terceros | Mapa en vivo: estado (a tiempo/en riesgo/atrasado/sin señal), ETA desde la última posición, ruta y recorrido | VIVO (+ simulador para demo) |
| GPS | Sitrack, Geotab, Wisetrack… | Celular del conductor (portal y app Android), contrato abierto para proveedores | VIVO (sin adaptador de proveedor) |
| Avisos al cliente final | WhatsApp/SMS con ETA | Políticas por evento, plantillas editables con vista previa, historial, reintentos | VIVO en modo LOG · CONFIG para enviar de verdad |
| Encuesta de servicio | Sí | 5 estrellas + comentario en el enlace de seguimiento, reporte de satisfacción | VIVO |
| App del conductor | App nativa | Portal web que funciona **sin señal** + app Android en construcción sobre la misma API | VIVO |
| Chat conductor ⇄ oficina | Sí | Sí, también sin señal | VIVO |
| Confirmación de carga | Sí | Sí, con diferencias que abren una incidencia | VIVO |
| Georreferenciar cliente en campo | Sí | Propuesta del conductor que la oficina aprueba en un mapa | VIVO |
| POD: fotos, firma, PDF | Sí | Sí + «Constancia de entrega» imprimible | VIVO |
| Licitación / subasta de rutas | "Subasta de rutas" | Licitación en cascada con ranking y avance automático | VIVO |
| **Finanzas del flete** | "Liquidación" como reporte | Conciliación de factura con tolerancias, provisiones contables, estado de pago, IGV/detracción/retención (PE/EC) | **VIVO — Drivin no lo tiene** |
| **Costo por servir** | — | Costo del viaje repartido por cliente, destino y ruta | **VIVO** |
| **Documentos logísticos** | "Gestión documental" | Guías de remisión recibidas (clave SRI), entrega de cargos con foto, inconsistencias | **VIVO** |
| **Almacén integrado (EWM)** | Logo "WMS conectado" | Despacho del almacén, plan al almacén, anulaciones en dos sentidos | **VIVO** |
| **Carga apilable/anidable, metros lineales** | Capacidad | Geometría de carga y tarifa por metro lineal | **VIVO** |
| Reclamos, documentos de flota, huella de carbono, citas de muelle | — | Sí | **VIVO** |
| **IA: copiloto de la torre** | Sentinel (sin detalle público) | Resumen del turno, riesgos y qué hacer primero; reglas deciden, IA explica | VIVO · CONFIG (clave) |
| **IA: explicar una factura** | — | Causas probables y recomendación; la decisión es de la persona | VIVO · CONFIG (clave) |
| **IA: optimizar paradas de una ruta maestra** | — | «Optimizar paradas» en Maestros › Rutas (ADR-030) | VIVO · CONFIG (clave) |
| **IA: «Pregúntale al TMS»** | — | Preguntas en lenguaje natural sobre los datos propios, solo lectura, con «Herramientas consultadas» y enlaces a la fuente | VIVO · CONFIG (clave) |
| **IA: lector de documentos con visión** | — | Foto de factura, guía o cargo → campos llenados + validaciones en Java (RUC, clave SRI mód. 11, placa del viaje) | VIVO · CONFIG (clave) |
| **IA: pedidos desde correo/WhatsApp/Excel** | — | Borradores resueltos contra los maestros; se crean solo al confirmar | VIVO · CONFIG (clave) |
| **IA: asistente del conductor por voz** | "Asistente del conductor" (sin detalle) | Dicta el problema, la IA sugiere el motivo del catálogo | VIVO · CONFIG (clave) |
| **IA: normalizar direcciones** | — | «Dirección normalizada por IA» antes de geocodificar | VIVO · CONFIG (clave + Nominatim) |
| **IA: riesgo de retraso predictivo** | Sentinel (sin detalle público) | Aprende del historial propio, explica los factores y publica su calibración | VIVO · recalcular en Configuración |
| Re-optimizar en ruta / pedido urgente | Asignación del mismo día por ubicación | Reordena lo pendiente desde la posición del camión; mejor viaje para un urgente | VIVO |
| GPS de terceros | Sitrack, Geotab, Wisetrack… | Geotab, Wialon y webhook firmado para cualquier otro | VIVO · CONFIG por cliente |
| Widget de seguimiento en la web del cliente | Sí | Fragmento para pegar; búsqueda por pedido + 4 dígitos del teléfono | VIVO |
| Avisos por correo | — | Correo por MailHub además de WhatsApp/SMS | VIVO · CONFIG (plantillas MailHub) |
| E-commerce y ERP | Shopify, WooCommerce, Jumpseller, Tiendanube, SAP B1, Dynamics, Odoo | Shopify, WooCommerce y Odoo | VIVO · CONFIG por cliente |
| Push al conductor y video en POD | Sí | FCM para la app Android; video en entrega e incidencias | VIVO · CONFIG (FCM, bucket) |
| Certificación ISO 27001 / SOC 1 | Sí | No | NO PROMETER |
| Conectores Jumpseller, Tiendanube, SAP B1, Dynamics | Sí | No construidos | NO PROMETER |

## 2 · Guion (≈ 20 min)

1. **Pedidos y liberación (2 min).** Pedidos del ERP, programación con elegibilidad (frecuencias,
   corte, retenciones). Mensaje: lo que llega a planificar ya está listo para planificar.
   **1b. Comparador Drivin (3 min) — el gancho.** Planificación › «Comparador Drivin» (o Ctrl+K ›
   «Comparar con Drivin»). Arrastrar `docs/demo/valle-norte-samples/drivin-export-rutas.xlsx` (80 paradas
   de Grupo Valle Norte, ficticio, en 7 rutas de Drivin desde el CD Callao) → «Comparar con EBIM». Con
   distancias estimadas (sin OSRM) sale «EBIM recorre 33 % menos km con 2 camiones menos»: 388 → 262 km,
   7 → 5 camiones, 1 → 0 paradas tarde, uso de capacidad 31 % → 43 %; a S/ 3,50 por km, ≈ S/ 443 menos
   por día. Mostrar los dos mapas, la barra por camión y la nota «Misma regla de medición para ambos
   planes». Dos paradas sin coordenadas quedan fuera de ambos planes (se dice). «Exportar a Excel». No se
   crea ningún pedido ni viaje. Con OSRM las cifras cambian algo: ensayar antes con la configuración de QAS.
2. **Optimización (4 min).** Planificación › plan del día › «Planificación automática» → «Comparación
   de motores»: HEURISTIC_V1 vs OPTIMIZED_VRP_V1 sobre los mismos pedidos (en pruebas: 135,3 → 31,6 km,
   −76,6 %). Aplicar. Abrir un viaje → «Optimizar secuencia» (58,9 → 23,5 km en zig-zag) → mapa antes y
   después → «Aplicar». «Editar ruta» y arrastrar una parada.
3. **Licitación y despacho (2 min).** Cascada de transportistas; el almacén confirma el despacho.
4. **Mapa en vivo (3 min).** Torre de control › «Flota en ruta» → «Mapa en vivo». Filtrar «Atrasado»,
   abrir un camión: próxima parada, ETA desde la última posición, ruta y recorrido. «Compartir
   seguimiento».
5. **El conductor (3 min).** En el celular: confirmar carga (con una diferencia → incidencia en la
   oficina), chat en modo avión que se envía solo al volver la señal, «Llegué», entrega con fotos y
   firma, «Corregir ubicación del cliente». En la oficina: aprobar la ubicación, imprimir la constancia.
6. **El cliente final (2 min).** «Avisos enviados»: «Tu pedido salió», «El conductor llegó»,
   «Entregado». Abrir el enlace en un celular y calificar con 5 estrellas → Reportes › «Satisfacción».
7. **Finanzas (2 min).** Factura del transportista conciliada con impuestos; costo por cliente; huella.
8. **IA (5 min) — el diferenciador.**
   - Torre de control › «Copiloto IA» → «Regenerar»: resumen del turno y qué hacer primero.
   - ✨ «Pregúntale al TMS»: «¿Qué viajes están atrasados hoy y por qué?», «¿Qué transportista tuvo peor
     puntualidad este mes?», «¿Cuánto nos costó atender a cada cliente?». Abrir «Herramientas consultadas».
   - Pedidos › «Crear pedidos con IA»: pegar un correo con dos pedidos (uno con error de tipeo) y crearlos.
   - Liquidación › «Registrar factura» › «Leer con IA» con la foto de una factura; luego «Explicar con IA»
     en una diferencia.
   - Viaje › Documentos › «Verificar guía con IA» con otra placa → alerta de placa.
   - En el celular: «Contar el problema» con el micrófono → «Cliente cerrado».
   - Cierre: la IA lee, explica y propone; la persona decide. Todo medido por empresa y con tope diario.

## 3 · Configuración para QAS (lo decide y aplica una persona)

Nada de esto está encendido por defecto. Variables del backend en Render:

| Para | Variables |
|---|---|
| IA (todas las funciones) | `ANTHROPIC_API_KEY`, `TMS_AI_ENABLED=true`, `TMS_AI_DAILY_TOKEN_BUDGET=2000000` (una pregunta usa varios turnos), `TMS_AI_REQUEST_TIMEOUT=120s`; luego, en la app, Configuración de la empresa › «Asistencia IA». **Probar con la clave real antes de la demo: ninguna prueba llamó a la API real.** |
| Camiones que se mueven en el mapa | `SPRING_PROFILES_ACTIVE=prod,demo`, `TMS_DEMO_POSITION_SIMULATOR_ENABLED=true`, `TMS_DEMO_POSITION_SIMULATOR_ALLOW_ON_PRODUCTION_PROFILE=true` — **quitarlas después de la demo** |
| Enlaces de los avisos | `TMS_PUBLIC_BASE_URL=<web-qas>` |
| Distancias por carretera (opcional) | `TMS_ROUTING_PROVIDER=OSRM`, `TMS_ROUTING_OSRM_BASE_URL=<osrm>` (ver adenda de ADR-010) |
| Geocodificación (opcional) | `TMS_GEOCODING_PROVIDER=NOMINATIM`, `TMS_GEOCODING_NOMINATIM_COUNTRY_CODES=pe,ec` |
| Fotos del chat y de la carga | `tms.storage.evidence.mode` en `LOCAL` o `SUPABASE` (ADR-020) |

Flyway debe llegar a **V93** en QAS. Checklist completo: `docs/operations/DEPLOY_CHECKLIST_2026-12_TMS_VS_DRIVIN.md`.

## 4 · Qué NO decir

- GPS: hay adaptador Geotab y Wialon; Sitrack/Wisetrack entran por el webhook firmado (puede requerir un intermediario).
- No dar los % de ahorro como garantía: salen de escenarios de prueba con distancias estimadas.
- No decir que la app Android está lista: la API sí; la app la construye otro equipo.
- No decir que emitimos comprobantes: el TMS **recibe** guías y facturas, nunca las emite (ADR-028).
- No mostrar ISO 27001/SOC 1 ni prometer Jumpseller, Tiendanube, SAP B1 o Dynamics.
- El micrófono del conductor necesita HTTPS y Chrome/Edge/Safari.

## 5 · Preguntas para el cliente (discovery)

1. ¿Cuántos vehículos y paradas por día? (define cuánto pesa la optimización)
2. ¿Qué GPS usan hoy y con qué proveedor?
3. ¿Qué avisos reciben hoy sus clientes y por qué canal?
4. ¿Cuánto pagan a Drivin por vehículo al mes?
5. ¿Cómo concilian hoy las facturas de transportistas, las guías y los cargos? (nuestro terreno)
6. ¿Usan WMS? ¿Cuál?
7. ¿Estarían abiertos a convivir 1–2 meses (Drivin rutea, EBIM el resto) antes de migrar?
