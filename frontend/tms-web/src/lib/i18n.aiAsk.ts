// ── «Pregúntale al TMS» (ADR-035, adenda): el asistente de solo lectura de la barra superior ──
// Su propio mapa, como los demás módulos recientes; `i18n.ts` solo lo funde. La clave es el español.
export const EN_AI_ASK: Record<string, string> = {
  // Entrada y panel
  "Pregúntale al TMS": "Ask TMS",
  "Pregunte en lenguaje natural por su operación. Solo consulta: no cambia nada.":
    "Ask about your operation in plain language. Read-only: it changes nothing.",
  "Nueva conversación": "New conversation",
  "¿Borrar la conversación?": "Clear the conversation?",
  "Las preguntas y respuestas de este panel se perderán. No se guardan en ningún sitio.":
    "The questions and answers in this panel will be lost. They are not stored anywhere.",
  "Borrar": "Clear",
  "Escriba su pregunta…": "Type your question…",
  "Enviar pregunta": "Send question",
  "Pruebe con una de estas preguntas:": "Try one of these questions:",
  "Consultando los datos…": "Looking up the data…",
  "Usted": "You",
  "Generado por IA · verifique los datos": "AI-generated · verify the data",
  "Ver datos": "View data",
  "Herramientas consultadas ({{count}})": "Tools consulted ({{count}})",
  "{{count}} fila": "{{count}} row",
  "{{count}} filas": "{{count}} rows",
  "sin acceso o con error": "no access or error",
  "Intro para enviar · Mayús+Intro para salto de línea": "Enter to send · Shift+Enter for a new line",

  // Preguntas sugeridas
  "¿Qué viajes están atrasados hoy y por qué?": "Which trips are late today and why?",
  "¿Cuál transportista tuvo peor puntualidad este mes?": "Which carrier had the worst punctuality this month?",
  "¿Cuánto nos costó atender a cada cliente el mes pasado?": "How much did it cost to serve each customer last month?",
  "¿Qué facturas tienen diferencias abiertas?": "Which invoices have open discrepancies?",
  "¿Cuántos pedidos entregamos ayer vs. el mismo día de la semana pasada?":
    "How many orders did we deliver yesterday vs. the same day last week?",
  "¿Qué documentos de flota vencen esta semana?": "Which fleet documents expire this week?",
  "¿Cuál es la satisfacción promedio de los clientes?": "What is the average customer satisfaction?",

  // Herramientas (panel de transparencia)
  "Viajes del día y atrasos": "Trips of the day and delays",
  "Ranking de transportistas": "Carrier scorecard",
  "Costo por servir": "Cost to serve",
  "Facturas con diferencias": "Invoices with discrepancies",
  "Indicadores de entregas": "Delivery KPIs",
  "Vencimientos de documentos de flota": "Fleet document expiries",
  "Satisfacción de clientes": "Customer satisfaction",
  "Búsqueda de pedidos": "Order lookup",

  // Enlaces "Ver datos" (vienen del servidor con estas etiquetas; "Torre de control", "Pedidos" y
  // "Documentos de flota" ya están traducidos en otros mapas)
  "Mapa de flota en vivo": "Live fleet map",
  "Liquidación de fletes": "Freight settlement",
  "Reportes de operación": "Operations reports",

  // Estados sin respuesta
  "La asistencia IA no está activada en esta instalación.": "AI assistance is not enabled on this installation.",
  "La asistencia IA está activada pero falta configurar el proveedor.":
    "AI assistance is enabled but the provider is not configured.",
  "La asistencia IA está desactivada para esta empresa. Un administrador puede activarla en Configuración de la empresa.":
    "AI assistance is turned off for this company. An administrator can turn it on in Company settings.",
  "Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.":
    "The company's daily AI budget is spent; it resets at 00:00 UTC.",
  "El modelo no quiso responder esta pregunta. Pruebe a formularla de otra manera.":
    "The model declined to answer this question. Try phrasing it differently.",
  "La pregunta necesitó demasiadas consultas. Pruebe con una pregunta más concreta o un periodo más corto.":
    "The question needed too many lookups. Try a more specific question or a shorter period.",
  "La IA no respondió a tiempo. Pruebe de nuevo.": "The AI did not answer in time. Please try again.",
  "La IA no está disponible en este momento.": "AI is not available right now.",
};
