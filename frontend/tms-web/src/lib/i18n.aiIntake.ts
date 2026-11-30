// ── IA-4 «Crear pedidos con IA» e IA-6 «Contar el problema» (ADR-035, addendum) ──
// Su propio mapa, como los demás módulos; `i18n.ts` solo lo funde. La clave es el español.
// Los textos genéricos (Origen, Destino, Cantidad, Sin señal...) ya están en i18n.ts.
export const EN_AI_INTAKE: Record<string, string> = {
  // Pedidos desde texto libre (IA-4)
  "Crear pedidos con IA": "Create orders with AI",
  "Pegue un correo, un WhatsApp o filas de Excel. La IA propone; usted revisa y crea.":
    "Paste an email, a WhatsApp message or Excel rows. AI proposes; you review and create.",
  "Correo": "Email",
  "Hoja de cálculo": "Spreadsheet",
  "Texto": "Text",
  "Origen del texto": "Where the text comes from",
  "Texto del pedido": "Order text",
  "Ej.: «Para mañana: Tottus Megaplaza 120 cajas SKU-100 de 8 a 12. Plaza Vea Callao 30 bolsas...»":
    "E.g. “For tomorrow: Tottus Megaplaza 120 cases SKU-100 from 8 to 12. Plaza Vea Callao 30 bags...”",
  "Subir archivo (.txt, .eml, .csv, .xlsx)": "Upload file (.txt, .eml, .csv, .xlsx)",
  "Solo se envía el texto al modelo; los maestros se buscan aquí, en su empresa.":
    "Only the text is sent to the model; master data is looked up here, in your company.",
  "Leer con IA": "Read with AI",
  "Leyendo...": "Reading...",
  "Volver al texto": "Back to the text",
  "La IA leyó {{n}} pedido(s). Revise lo marcado en rojo; nada se crea hasta que confirme.":
    "AI read {{n}} order(s). Review what is marked in red; nothing is created until you confirm.",
  "La IA no encontró pedidos en el texto.": "AI found no orders in the text.",
  "{{ready}} de {{total}} listos para crear": "{{ready}} of {{total}} ready to create",
  "Crear 1 pedido": "Create 1 order",
  "Crear {{n}} pedidos": "Create {{n}} orders",
  "¿Crear 1 pedido?": "Create 1 order?",
  "¿Crear {{n}} pedidos?": "Create {{n}} orders?",
  "Se crearán como «No listo», con las mismas validaciones que un pedido hecho a mano. Los que fallen quedan aquí para corregirlos.":
    "They are created as “Not ready”, with the same checks as an order made by hand. Any that fail stay here to be fixed.",
  "1 pedido creado": "1 order created",
  "{{n}} pedidos creados": "{{n}} orders created",
  "Pedido {{n}}": "Order {{n}}",
  "Creado {{number}}": "Created {{number}}",
  "1 dato por revisar": "1 field to review",
  "{{n}} datos por revisar": "{{n}} fields to review",
  "Referencia del cliente (OC)": "Customer reference (PO)",
  "Ventana desde": "Window from",
  "Ventana hasta": "Window to",
  "Sin líneas.": "No lines.",
  "No se creó: {{reason}}": "Not created: {{reason}}",
  "IA: confianza baja, verifique": "AI: low confidence, verify",
  "IA: deducido del texto": "AI: inferred from the text",
  "Por código": "By code",
  "Único origen": "Only origin",
  "Por nombre · {{score}}%": "By name · {{score}}%",
  "Varios posibles": "Several possible",
  "No encontrado": "Not found",
  "Varios posibles: elija uno": "Several possible: pick one",
  "No encontrado: busque en el maestro": "Not found: search the master data",
  "Elegido a mano": "Picked by hand",
  "Escriba para buscar": "Type to search",
  "No está en el maestro": "Not in the master data",
  "Elige el origen.": "Pick the origin.",
  "Elige el destino.": "Pick the destination.",
  "Indica la fecha de servicio.": "Enter the service date.",
  "La ventana necesita inicio y fin.": "The window needs a start and an end.",
  "El inicio de la ventana debe ser anterior al fin.": "The window must start before it ends.",
  "Línea {{n}}: falta el código de material.": "Line {{n}}: the material code is missing.",
  "Línea {{n}}: la cantidad debe ser mayor que cero.": "Line {{n}}: the quantity must be greater than zero.",
  "Línea {{n}}: falta la unidad.": "Line {{n}}: the unit is missing.",
  "La fecha de servicio ya pasó ({{date}}).": "The service date has passed ({{date}}).",
  "El material {{code}} no está en el maestro de materiales; se creará igual con ese código.":
    "Material {{code}} is not in the material master; it will be created with that code anyway.",
  "El material {{code}} se parece a varios del maestro; revisa el código.":
    "Material {{code}} resembles several in the master; check the code.",
  "La prioridad «{{value}}» no se reconoció; queda Normal.": "Priority “{{value}}” was not recognised; it stays Normal.",
  "El pedido no tiene líneas ni totales declarados.": "The order has no lines and no declared totals.",
  "Revisa este campo.": "Check this field.",
  "La asistencia IA no está activada en esta instalación. Use «Importar» con la plantilla.":
    "AI assistance is not enabled in this installation. Use “Import” with the template.",
  "La asistencia IA está desactivada para esta empresa (Configuración de la empresa).":
    "AI assistance is turned off for this company (Company settings).",
  "Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.":
    "The company's daily AI budget is spent; it resets at 00:00 UTC.",
  "El modelo no quiso leer este texto.": "The model declined to read this text.",
  "La IA no respondió a tiempo o con un formato válido. Pruebe de nuevo.":
    "AI did not answer in time or in a valid format. Try again.",

  // Asistente del conductor (IA-6)
  "Contar el problema": "Tell what happened",
  "Ej.: «llegué y el local estaba cerrado, nadie contesta»": "E.g. “I arrived and the store was closed, nobody answers”",
  "Qué pasó, con tus palabras": "What happened, in your own words",
  "Dictar con el micrófono": "Dictate with the microphone",
  "Dejar de escuchar": "Stop listening",
  "Escuchando... hable ahora": "Listening... speak now",
  "Sugerir qué elegir": "Suggest what to choose",
  "Pensando...": "Thinking...",
  "Usar sugerencia": "Use suggestion",
  "Generado por IA · verifique antes de enviar": "AI-generated · verify before sending",
  "Importante": "Important",
  "Informativo": "Informational",
  "El asistente no está disponible ahora. Elija la opción a mano.":
    "The assistant is not available right now. Pick the option by hand.",
  "Se agotó el cupo del asistente por hoy. Elija la opción a mano.":
    "The assistant's budget is spent for today. Pick the option by hand.",
  "El navegador no dio permiso para usar el micrófono.": "The browser did not allow the microphone.",
  "No se entendió. Pruebe otra vez o escríbalo.": "It was not understood. Try again or type it.",
};
