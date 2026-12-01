// ── Centro de IA y Valor generado (ADR-035, adenda «AI hub») ──
// Su propio mapa, como los demás módulos recientes; `i18n.ts` solo lo funde. La clave es el español.
export const EN_AI_HUB: Record<string, string> = {
  // Interruptores del operador por función (adenda «Evals e interruptores»)
  "Interruptores por función": "Per-feature switches",
  "Todas activas": "All on",
  "{{n}} apagadas": "{{n}} off",
  "El operador de la instalación puede apagar una sola función de IA sin apagar las demás. Se cambia en la configuración del servidor, no en esta pantalla.":
    "The installation's operator can switch off a single AI feature without turning off the others. It is changed in the server configuration, not on this screen.",
  "Apagadas por el operador: {{names}}.": "Switched off by the operator: {{names}}.",
  "Desactivada por el operador de la instalación para todas las empresas ({{property}}).":
    "Switched off by the installation's operator for every company ({{property}}).",
  "El asistente está desactivado temporalmente por el operador de la instalación.":
    "The assistant is temporarily switched off by the installation's operator.",
  "El operador desactivó esta función de IA para toda la instalación.":
    "The operator switched this AI feature off for the whole installation.",

  // Navegación y cabecera
  "Centro de IA": "AI Hub",
  "Cargando el Centro de IA…": "Loading the AI Hub…",
  "IA activa": "AI on",
  "IA generativa desactivada": "Generative AI off",
  "IA que lee, explica, predice y propone — usted decide": "AI that reads, explains, predicts and proposes — you decide",
  "Las reglas deciden, la IA lo explica y una persona actúa: ninguna función de IA cambia un pedido, un viaje o una factura por su cuenta. Las predicciones y la optimización funcionan aunque la IA generativa esté apagada.":
    "Rules decide, AI explains and a person acts: no AI feature changes an order, a trip or an invoice on its own. Predictions and optimisation work even with generative AI off.",
  "Preguntar a la IA": "Ask the AI",
  "La IA generativa está desactivada para esta empresa: un administrador puede activarla en Configuración de la empresa.":
    "Generative AI is off for this company: an administrator can turn it on in Company settings.",
  "La IA generativa está activada pero falta configurar el proveedor.": "Generative AI is on but the provider is not configured.",
  "La IA generativa no está activada en esta instalación.": "Generative AI is not enabled in this installation.",
  "Lee": "Reads", "Explica": "Explains", "Predice": "Predicts", "Propone": "Proposes",

  // Capacidades
  "Copiloto de la torre de control": "Control tower copilot",
  "Ordena los problemas del turno por gravedad y explica por qué importan y qué hacer.":
    "Ranks the shift's problems by severity and explains why they matter and what to do.",
  "Responde preguntas en lenguaje natural leyendo sus datos. Solo consulta: no cambia nada.":
    "Answers plain-language questions by reading your data. Read-only: it changes nothing.",
  "Icono ✨ de la barra superior": "✨ icon in the top bar",
  "Riesgo de retraso predictivo": "Predictive delay risk",
  "Predice qué paradas llegarán tarde, con la probabilidad y los motivos, aprendido de su propia historia.":
    "Predicts which stops will be late, with the probability and the reasons, learned from your own history.",
  "Mapa en vivo y viajes": "Live map and trips",
  "Explicar discrepancias de facturas": "Explain invoice discrepancies",
  "Explica por qué una factura difiere de lo esperado y recomienda aprobar, rechazar o pedir nota de crédito.":
    "Explains why an invoice differs from what was expected and recommends approving, rejecting or requesting a credit note.",
  "Auditoría de flete": "Freight audit",
  "Lector de documentos": "Document reader",
  "Lee fotos o PDF de facturas, guías y cargos, y valida RUC, totales y números antes de registrar.":
    "Reads photos or PDFs of invoices, delivery notes and signed copies, and checks tax ids, totals and numbers before you register them.",
  "Auditoría de flete y entrega de documentos": "Freight audit and document delivery",
  "Crear pedidos desde texto": "Orders from text",
  "Convierte un correo, un WhatsApp o una hoja desordenada en borradores de pedido para revisar.":
    "Turns an email, a WhatsApp message or a messy sheet into order drafts to review.",
  "Normalización de direcciones": "Address normalisation",
  "Ordena direcciones escritas a mano para que el geocodificador encuentre el punto correcto.":
    "Tidies hand-typed addresses so the geocoder finds the right point.",
  "Asistente de secuencia de rutas": "Route sequence assistant",
  "Propone el orden de paradas de una ruta maestra; usted lo aplica o lo descarta.":
    "Proposes the stop order of a master route; you apply or discard it.",
  "Optimización de secuencia de viajes": "Trip sequence optimisation",
  "Reordena las paradas de un viaje para recorrer menos kilómetros; el ahorro queda registrado.":
    "Reorders a trip's stops to drive fewer kilometres; the saving is recorded.",
  "Asistente de voz del conductor": "Driver voice assistant",
  "El conductor cuenta el problema hablando y la IA propone el tipo de incidencia del formulario.":
    "The driver describes the problem by voice and the AI proposes the incident type on the form.",
  "Portal del conductor": "Driver portal",
  "Alertas proactivas": "Proactive alerts",
  "Avisa en la campana cuando un viaje en ruta tiene riesgo alto de retraso o el copiloto ve algo crítico.":
    "Rings the bell when a trip on the road is at high risk of delay or the copilot sees something critical.",
  "Campana de notificaciones": "Notification bell",
  "La IA no está activada en esta instalación.": "AI is not enabled in this installation.",
  "Falta configurar el proveedor de IA en el servidor.": "The AI provider is not configured on the server.",
  "Un administrador puede activarla en Configuración de la empresa.": "An administrator can turn it on in Company settings.",
  "Activa para esta empresa.": "On for this company.",
  "Siempre activa: es un algoritmo, no consume tokens.": "Always on: it is an algorithm and spends no tokens.",
  "Aprendida de {{n}} paradas de su historia.": "Learned from {{n}} stops of your history.",
  "Aún sin historia suficiente: decide la regla del ETA (no consume tokens).":
    "Not enough history yet: the ETA rule decides (no tokens spent).",
  "Activas: se revisa cada {{n}} min.": "On: checked every {{n}} min.",
  "Activas: se revisan al pulsar «Revisar ahora».": "On: checked when you press “Check now”.",
  "Desactivadas para esta empresa.": "Off for this company.",
  "ON": "ON", "OFF": "OFF",
  "Último uso": "Last used", "nunca": "never",
  "Llamadas este mes": "Calls this month", "Viajes este mes": "Trips this month",
  "Abrir": "Open", "Sin permiso": "No permission",

  // Avisos del día
  "Avisos de hoy": "Today's insights",
  "Recuperable: {{amount}}": "Recoverable: {{amount}}",
  "Buscando qué mirar hoy…": "Looking for what needs attention today…",
  "Nada urgente": "Nothing urgent",
  "No hay avisos para hoy en lo que usted puede ver.": "No insights today in what you can see.",
  "Algunas fuentes no se muestran porque su usuario no tiene permiso para verlas.":
    "Some sources are not shown because your user may not see them.",
  "Riesgo de retraso": "Delay risk",
  "Factura con diferencia": "Invoice discrepancy",
  "Documento vencido": "Expired document",
  "Documento por vencer": "Document expiring",
  "Ubicación sin coordenadas": "Location without coordinates",
  "Ubicación imprecisa": "Imprecise location",
  "Mensaje del conductor sin leer": "Unread driver message",
  "Crítico": "Critical", "Alto": "High", "Medio": "Medium", "Bajo": "Low",
  "Ver": "View",
  "Viaje {{ref}}: {{p}} % de probabilidad de llegar tarde a la parada {{stop}}.":
    "Trip {{ref}}: {{p}} % chance of arriving late at stop {{stop}}.",
  "Factura {{ref}} de {{carrier}}: diferencia de {{amount}} sobre lo esperado.":
    "Invoice {{ref}} from {{carrier}}: {{amount}} over what was expected.",
  "{{ref}}: documento vencido hace {{n}} días.": "{{ref}}: document expired {{n}} days ago.",
  "{{ref}}: documento vence en {{n}} días.": "{{ref}}: document expires in {{n}} days.",
  "{{ref}} ({{name}}) no tiene coordenadas: no se puede ordenar en una ruta.":
    "{{ref}} ({{name}}) has no coordinates: it cannot be sequenced on a route.",
  "{{ref}} ({{name}}) solo está ubicada a nivel de distrito o región.":
    "{{ref}} ({{name}}) is only located at district or region level.",
  "Viaje {{ref}}: {{n}} mensajes del conductor sin leer.": "Trip {{ref}}: {{n}} unread driver messages.",
  "Viaje {{ref}}: 1 mensaje del conductor sin leer.": "Trip {{ref}}: 1 unread driver message.",
  "¿Por qué el viaje {{ref}} tiene riesgo de retraso y qué puedo hacer ahora?":
    "Why is trip {{ref}} at risk of delay and what can I do now?",
  "¿Qué facturas tienen diferencias abiertas y cuál es la de {{ref}}?":
    "Which invoices have open discrepancies, and what is the one on {{ref}}?",
  "¿Qué documentos de flota vencen esta semana y cuáles bloquean viajes?":
    "Which fleet documents expire this week and which ones block trips?",
  "¿Qué viajes de hoy van a ubicaciones sin coordenadas precisas?":
    "Which of today's trips go to locations without precise coordinates?",
  "¿Cómo va el viaje {{ref}} y tiene incidencias abiertas?": "How is trip {{ref}} doing and does it have open incidents?",
  "¿Qué debería revisar primero hoy?": "What should I look at first today?",

  // Uso y cupo
  "Uso y cupo": "Usage and budget",
  "Tokens hoy": "Tokens today",
  "{{used}} de {{budget}} ({{pct}})": "{{used}} of {{budget}} ({{pct}})",
  "{{used}} (sin tope)": "{{used}} (no ceiling)",
  "El cupo diario se renueva a las 00:00 UTC.": "The daily budget resets at 00:00 UTC.",
  "Este mes": "This month",
  "{{tokens}} tokens en {{calls}} llamadas": "{{tokens}} tokens in {{calls}} calls",
  "Costo estimado": "Estimated cost",
  "configure el precio por millón de tokens en los supuestos": "set the price per million tokens in the assumptions",
  "{{today}} hoy · {{month}} este mes": "{{today}} today · {{month}} this month",
  "Uso por función este mes": "Usage by feature this month",
  "Función": "Feature", "Llamadas": "Calls", "Tokens": "Tokens",
  "Ninguna función de IA generativa se usó este mes.": "No generative AI feature was used this month.",

  // Alertas proactivas
  "Alertas proactivas activadas": "Proactive alerts on",
  "Alertas proactivas desactivadas": "Proactive alerts off",
  "Revisado: {{risks}} viajes con riesgo alto y {{critical}} con hallazgos críticos. Cada viaje avisa una vez al día.":
    "Checked: {{risks}} trips at high risk and {{critical}} with critical findings. Each trip rings once a day.",
  "Las alertas proactivas están desactivadas para esta empresa.": "Proactive alerts are off for this company.",
  "No se pudo revisar": "The check failed",
  "No se pudo guardar": "Could not save",
  "La campana avisa cuando un viaje en ruta tiene riesgo alto de retraso o el copiloto encuentra algo crítico. Solo a la oficina, nunca al cliente, y una vez por viaje y día.":
    "The bell rings when a trip on the road is at high risk of delay or the copilot finds something critical. Office only, never the customer, and once per trip and day.",
  "Revisión automática cada {{n}} min.": "Automatic check every {{n}} min.",
  "La revisión automática no está activada en esta instalación: use «Revisar ahora».":
    "The automatic check is not enabled in this installation: use “Check now”.",
  "Activadas para esta empresa": "On for this company",
  "Revisar ahora": "Check now",
  "IA: riesgo alto de retraso": "AI: high delay risk",
  "La IA predice {{probability}} % de probabilidad de que el viaje {{trip}} llegue tarde.":
    "The AI predicts a {{probability}} % chance that trip {{trip}} arrives late.",
  "IA: hallazgo crítico": "AI: critical finding",
  "El copiloto detectó un problema crítico en el viaje {{trip}}.": "The copilot found a critical problem on trip {{trip}}.",

  // Valor generado
  "Valor generado": "Value generated",
  "Lo que TMS y su IA ahorraron, calculado con sus propios datos. Pase el ratón por «¿Cómo se calcula?».":
    "What TMS and its AI saved, computed from your own data. Hover “How is it calculated?”.",
  "Supuestos": "Assumptions",
  "Exportar a Excel": "Export to Excel",
  "Calculando el valor generado…": "Computing the value generated…",
  "Ahorro estimado del periodo": "Estimated savings for the period",
  "Suma de las cifras en {{currency}} que se pueden valorizar. Más {{hours}} h de trabajo de oficina ahorradas (estimación).":
    "Sum of the figures in {{currency}} that can be priced. Plus {{hours}} h of office work saved (estimate).",
  "Recuperado en otras monedas (no se suma): {{list}}": "Recovered in other currencies (not added): {{list}}",
  "Ahorro por semana": "Savings per week",
  "Ahorro por mes": "Savings per month",
  "En {{currency}}. Las horas solo se valorizan si hay un costo por hora en los supuestos.":
    "In {{currency}}. Hours are priced only when the assumptions set an hourly cost.",
  "Lo que no medimos": "What we do not measure",
  "las entregas tardías evitadas. Nadie observa el retraso que no ocurrió, y el modelo de riesgo predice: no registra lo que una persona hizo con la predicción. Preferimos no mostrar una cifra que no podemos defender.":
    "late deliveries avoided. Nobody observes the delay that did not happen, and the risk model predicts: it does not record what a person did with the prediction. We would rather not show a number we cannot defend.",
  "¿Cómo se calcula?": "How is it calculated?",
  "Suposiciones": "Assumptions",
  "Valorizado en {{amount}}": "Worth {{amount}}",
  "Incluye una suposición": "Includes an assumption",
  "Medido": "Measured",
  "Ahorro por rutas optimizadas": "Savings from optimised routes",
  "Dinero recuperado en facturas": "Money recovered on invoices",
  "Kilómetros ahorrados": "Kilometres saved",
  "CO₂ evitado": "CO₂ avoided",
  "Horas de planificación ahorradas": "Planning hours saved",
  "Documentos leídos por IA": "Documents read by AI",
  "Pedidos leídos desde texto": "Orders read from text",
  "Satisfacción de clientes": "Customer satisfaction",
  "Sin permiso para ver la fuente de esta cifra.": "No permission to see this figure's source.",
  "Configure el costo por km (o perfiles de costo de flota propia) para valorizar los km.":
    "Set a cost per km (or own-fleet cost profiles) to price the km.",
  "Ningún tipo de vehículo tiene factor de emisión: configúrelo o defina un factor por defecto.":
    "No vehicle type has an emission factor: set one or define a default factor.",
  "Ningún cliente calificó una entrega en el periodo.": "No customer rated a delivery in the period.",
  "Σ (km antes − km después) de {{n}} viajes cuya secuencia aplicó el optimizador: {{before}} − {{after}}.":
    "Σ (km before − km after) over {{n}} trips whose sequence the optimiser set: {{before}} − {{after}}.",
  "Viajes: kilómetros antes y después de optimizar (registro de cada viaje). Viajes cancelados o reordenados a mano no cuentan.":
    "Trips: kilometres before and after optimising (recorded on each trip). Cancelled trips and trips reordered by hand do not count.",
  "{{km}} ahorrados × {{cost}} por km.": "{{km}} saved × {{cost}} per km.",
  "Costo por km definido por la empresa.": "Cost per km set by the company.",
  "Costo por km: promedio de combustible + mantenimiento + depreciación por km de {{n}} perfiles de costo de flota propia.":
    "Cost per km: average of fuel + maintenance + depreciation per km over {{n}} own-fleet cost profiles.",
  "Sin costo por km configurado.": "No cost per km configured.",
  "Costo por km: {{cost}}": "Cost per km: {{cost}}",
  "Σ km ahorrados × factor de emisión del tipo de vehículo. {{with}} con factor propio, {{fallback}} con factor por defecto, {{without}} sin factor (no cuentan).":
    "Σ km saved × the vehicle type's emission factor. {{with}} with their own factor, {{fallback}} with the default factor, {{without}} without a factor (not counted).",
  "Factor de emisión (kg CO₂e/km) de cada tipo de vehículo.": "Emission factor (kg CO₂e/km) of each vehicle type.",
  "Factor por defecto: {{f}} kg CO₂e/km": "Default factor: {{f}} kg CO₂e/km",
  "{{n}} viajes optimizados × {{m}} min ÷ 60 × {{cost}} por hora.": "{{n}} optimised trips × {{m}} min ÷ 60 × {{cost}} per hour.",
  "{{n}} viajes optimizados × {{m}} min ÷ 60.": "{{n}} optimised trips × {{m}} min ÷ 60.",
  "Viajes optimizados del periodo.": "Optimised trips of the period.",
  "Minutos de planificación ahorrados por viaje: {{m}}": "Planning minutes saved per trip: {{m}}",
  "Costo de una hora de oficina: {{cost}}": "Cost of an office hour: {{cost}}",
  "Σ diferencias por encima de lo esperado (fuera de tolerancia) que se rechazaron, por fecha de factura. Observado: {{observed}}; {{n}} facturas con diferencia.":
    "Σ differences over what was expected (outside tolerance) that were rejected, by invoice date. Observed: {{observed}}; {{n}} invoices with a discrepancy.",
  "En otras monedas (no se suman): {{list}}.": "In other currencies (not added): {{list}}.",
  "Auditoría de flete: diferencias rechazadas o facturas rechazadas.": "Freight audit: rejected differences or rejected invoices.",
  "{{n}} lecturas correctas × {{m}} min ÷ 60 = {{h}} h × {{cost}} por hora.":
    "{{n}} successful readings × {{m}} min ÷ 60 = {{h}} h × {{cost}} per hour.",
  "{{n}} lecturas correctas × {{m}} min ÷ 60 = {{h}} h.": "{{n}} successful readings × {{m}} min ÷ 60 = {{h}} h.",
  "Registro de uso de IA: llamadas con resultado correcto.": "AI usage ledger: calls with a successful outcome.",
  "Minutos de digitación ahorrados por lectura: {{m}}": "Typing minutes saved per reading: {{m}}",
  "Promedio de {{n}} calificaciones (1 a 5). Primer tramo {{first}}, último tramo {{last}}; índice tipo NPS {{score}}.":
    "Average of {{n}} ratings (1 to 5). First bucket {{first}}, last bucket {{last}}; NPS-like score {{score}}.",
  "Encuestas de entrega del enlace de seguimiento.": "Delivery surveys from the tracking link.",
  "Total en {{currency}}": "Total in {{currency}}",
  "Horas ahorradas (estimación)": "Hours saved (estimate)",
  "Cifra": "Figure", "Valor": "Value", "Dinero": "Money", "Suposición": "Assumption", "Fórmula": "Formula",
  "Fuente": "Source", "Km ahorrados": "Km saved", "Ahorro rutas": "Route savings", "Recuperado": "Recovered",
  "Valor de horas": "Value of hours", "CO₂ (kg)": "CO₂ (kg)", "Satisfacción": "Satisfaction",
  "Unidad": "Unit", "Moneda": "Currency", "Desde": "From", "Hasta": "To", "Horas": "Hours", "Sí": "Yes", "No": "No",
  "Rutas optimizadas": "Optimised routes",
  "Facturas recuperadas": "Recovered invoices",
  "Horas valorizadas": "Priced hours",
  "Ahorro por tramo": "Savings per bucket",
  "No hay tramos en el periodo elegido.": "No buckets in the chosen period.",

  // Supuestos
  "Supuestos del valor generado": "Value assumptions",
  "Se muestran como suposiciones junto a cada cifra que los usa. Las mediciones (km, diferencias rechazadas, calificaciones) nunca salen de aquí.":
    "Shown as assumptions next to every figure that uses them. Measurements (km, rejected differences, ratings) never come from here.",
  "Solo un administrador de IA puede cambiar los supuestos.": "Only an AI administrator can change the assumptions.",
  "Moneda del informe": "Report currency",
  "Código ISO de 3 letras (PEN, USD...).": "Three-letter ISO code (PEN, USD...).",
  "Costo por km": "Cost per km",
  "Vacío: se usa el promedio de los perfiles de costo de flota propia.": "Empty: the average of the own-fleet cost profiles is used.",
  "Minutos de planificación ahorrados por viaje optimizado": "Planning minutes saved per optimised trip",
  "Tiempo que el planificador no dedica a ordenar paradas a mano.": "Time the planner does not spend ordering stops by hand.",
  "Minutos ahorrados por documento leído por IA": "Minutes saved per document read by AI",
  "Tiempo de digitar una factura, guía o cargo.": "Time to type an invoice, delivery note or signed copy.",
  "Minutos ahorrados por lectura de pedidos desde texto": "Minutes saved per order reading from text",
  "Tiempo de pasar un correo o WhatsApp a pedidos.": "Time to turn an email or WhatsApp into orders.",
  "Costo de una hora de oficina": "Cost of an office hour",
  "Vacío: las horas se muestran sin valorizar.": "Empty: hours are shown without a price.",
  "Factor de emisión por defecto": "Default emission factor",
  "Para tipos de vehículo sin factor propio. Vacío: esos km no cuentan en el CO₂.":
    "For vehicle types without their own factor. Empty: those km do not count towards CO₂.",
  "Precio por millón de tokens": "Price per million tokens",
  "Para estimar el costo de la IA generativa en el Centro de IA.": "To estimate the cost of generative AI in the AI Hub.",
  "Moneda del precio de tokens": "Token price currency",
  "Código ISO de 3 letras.": "Three-letter ISO code.",
  "Supuestos guardados": "Assumptions saved",
  "No se pudieron guardar los supuestos": "The assumptions could not be saved",

  // Tarjeta resumen
  "Valor generado · últimos {{n}} días": "Value generated · last {{n}} days",
  "Ahorro estimado": "Estimated savings",
  "Horas ahorradas": "Hours saved",
  "Ver cómo se calcula": "See how it is calculated",
};
