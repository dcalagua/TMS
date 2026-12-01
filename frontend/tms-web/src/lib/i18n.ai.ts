// ── Asistencia IA (V77, ADR-035): copiloto de la torre, explicación de diferencias, ajustes ──
// Su propio mapa, como los demás módulos recientes; `i18n.ts` solo lo funde. La clave es el español.
// Las siguientes funciones de IA añaden aquí sus textos.
export const EN_AI: Record<string, string> = {
  // Tarjeta común
  "IA": "AI",
  "Regenerar": "Regenerate",
  "Generado por IA": "AI-generated",
  "Generado por IA · verifique antes de actuar": "AI-generated · verify before acting",
  "en caché": "cached",

  // Copiloto de la torre (IA-1)
  "Copiloto IA · resumen del turno": "AI copilot · shift summary",
  "Calculado a las {{time}}": "Computed at {{time}}",
  "Sin hallazgos: la operación del día está bajo control.": "No findings: today's operation is under control.",
  "Qué hacer": "What to do",
  "Ir": "Go",
  "y {{count}} más": "and {{count}} more",
  // "Alta" y "Baja" ya están en i18n.ts.
  "Crítica": "Critical",
  "Media": "Medium",
  "Hallazgo de la operación": "Operational finding",
  "Revise el detalle en la pantalla correspondiente.": "Review the details on the relevant screen.",
  "{{m}} fuera de ventana": "{{m}} past the window",
  "vencido hace {{count}} día": "expired {{count}} day ago",
  "vencido hace {{count}} días": "expired {{count}} days ago",
  "vence en {{count}} día": "expires in {{count}} day",
  "vence en {{count}} días": "expires in {{count}} days",
  "Contacte al transportista y al cliente; reprograme la entrega o registre la incidencia.":
    "Contact the carrier and the customer; reschedule the delivery or log the incident.",
  "Riesgo de retraso": "Delay risk",
  "Avise al cliente o reordene la ruta antes de que la ventana se cierre.":
    "Warn the customer or resequence the route before the window closes.",
  "Envíos que debieron salir": "Shipments that should have departed",
  "Confirme con el transportista la salida o reprograme el envío.":
    "Confirm the departure with the carrier or reschedule the shipment.",
  "Envíos que salieron tarde": "Shipments that departed late",
  "Revise si las paradas del envío siguen llegando a tiempo.": "Check whether the shipment's stops are still on time.",
  "Asigne un responsable a cada incidencia y ciérrela cuando se resuelva.":
    "Assign an owner to each incident and close it once resolved.",
  "Envíos bloqueados para despacho": "Shipments blocked from dispatch",
  "Asigne un vehículo o conductor disponible, o pídalo al transportista.":
    "Assign an available vehicle or driver, or request one from the carrier.",
  "Despachos del almacén pendientes o que no cuadran": "Warehouse dispatches pending or not matching",
  "Verifique con el almacén el despacho del envío.": "Check the shipment's dispatch with the warehouse.",
  "Pedidos retenidos en envíos comprometidos": "Held orders on committed shipments",
  "Libere la retención o retire el pedido del envío antes de despachar.":
    "Release the hold or remove the order from the shipment before dispatch.",
  "Diferencias de facturación abiertas": "Open invoice discrepancies",
  "Revise la factura en Liquidaciones y acepte o rechace cada diferencia.":
    "Review the invoice in Settlement and accept or reject each discrepancy.",
  "Documentos de flota vencidos": "Expired fleet documents",
  "Renueve el documento o retire el vehículo o conductor de la operación.":
    "Renew the document or take the vehicle or driver out of operation.",
  "Documentos de flota por vencer": "Fleet documents expiring soon",
  "Programe la renovación antes de la fecha de vencimiento.": "Schedule the renewal before the expiry date.",
  "Pedidos liberados sin planificar": "Released orders not yet planned",
  "Inclúyalos en una planificación o revise sus retenciones.": "Add them to a plan or review their holds.",
  "Envíos en borrador": "Draft shipments",
  "Confirme o descarte los envíos en borrador del día.": "Confirm or discard today's draft shipments.",
  "La asistencia IA no está activada en esta instalación. Se muestran los hallazgos calculados por reglas.":
    "AI assistance is not enabled on this installation. Rule-based findings are shown.",
  "La asistencia IA está activada pero falta configurar el proveedor. Se muestran los hallazgos calculados por reglas.":
    "AI assistance is enabled but the provider is not configured. Rule-based findings are shown.",
  "La asistencia IA está desactivada para esta empresa (Configuración de la empresa). Se muestran los hallazgos calculados por reglas.":
    "AI assistance is turned off for this company (Company settings). Rule-based findings are shown.",
  "Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC. Los hallazgos siguen disponibles.":
    "The company's daily AI budget is spent; it resets at 00:00 UTC. The findings remain available.",
  "El modelo no quiso redactar este resumen. Los hallazgos siguen disponibles.":
    "The model declined to write this summary. The findings remain available.",
  "La IA no respondió a tiempo o con un formato válido. Los hallazgos siguen disponibles; pruebe a regenerar.":
    "The AI did not answer in time or in a valid format. The findings remain available; try regenerating.",
  "La IA no está disponible en este momento.": "AI is not available right now.",

  // Explicación de diferencias (IA-3)
  "Explicar con IA": "Explain with AI",
  "Explicación IA": "AI explanation",
  "Causas probables": "Likely causes",
  "Sugerencia IA": "AI suggestion",
  "Por reglas": "By rules",
  "confianza {{level}}": "{{level}} confidence",
  "baja": "low",
  "media": "medium",
  "alta": "high",
  "Aceptar la diferencia": "Accept the difference",
  "Pedir nota de crédito": "Request a credit note",
  "Investigar antes de decidir": "Investigate before deciding",
  "El transportista facturó por encima de lo esperado.": "The carrier billed above what was expected.",
  "El transportista facturó por debajo de lo esperado.": "The carrier billed below what was expected.",
  "La factura parece duplicada.": "The invoice looks like a duplicate.",
  "La moneda de la factura no coincide con la esperada.": "The invoice currency does not match the expected one.",
  "La línea no coincide con ningún envío.": "The line matches no shipment.",
  "El envío no tiene costo esperado (sin tarifa).": "The shipment has no expected cost (not rated).",
  "Hay una penalidad que revisar.": "There is a penalty to review.",
  "No hay diferencia de importe que explicar.": "There is no amount difference to explain.",
  "La diferencia ya fue resuelta.": "The discrepancy is already resolved.",
  "Es una recomendación: la decisión la toma usted con los botones Aceptar o Rechazar.":
    "This is a recommendation: you decide with the Accept or Reject buttons.",
  "Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.":
    "The company's daily AI budget is spent; it resets at 00:00 UTC.",

  // Ajustes de la empresa
  "Asistencia IA": "AI assistance",
  "Copiloto de la torre de control y explicación de diferencias de factura. Las reglas deciden los hallazgos; la IA solo los redacta y recomienda, y una persona confirma cualquier acción.":
    "Control tower copilot and invoice discrepancy explanations. Rules decide the findings; AI only words them and recommends, and a person confirms any action.",
  "Usar asistencia IA en esta empresa": "Use AI assistance in this company",
  "Activa para esta empresa.": "On for this company.",
  "Desactivada para esta empresa.": "Off for this company.",
  "La IA está apagada en este servidor. Puede dejarla preparada para esta empresa: se usará cuando se active.":
    "AI is switched off on this server. You can leave it ready for this company: it will be used once switched on.",
  "La instalación tiene la IA activada pero falta la clave del proveedor.":
    "AI is enabled on this installation but the provider key is missing.",
  "¿Activar la asistencia IA?": "Turn on AI assistance?",
  "Los hallazgos de la operación (sin nombres, teléfonos ni direcciones) se enviarán al proveedor de IA para redactar resúmenes y explicaciones. La IA solo recomienda: ninguna acción se ejecuta sin una persona.":
    "Operational findings (no names, phones or addresses) will be sent to the AI provider to write summaries and explanations. AI only recommends: no action runs without a person.",
  "Asistencia IA activada": "AI assistance turned on",
  "Asistencia IA desactivada": "AI assistance turned off",
  "Modelo": "Model",
  "Tokens usados hoy": "Tokens used today",
  "Cupo diario": "Daily budget",
};
