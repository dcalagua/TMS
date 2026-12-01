// ── Optimización de secuencia y editor de ruta (ADR-034) ──
// «Optimizar secuencia», «Editar ruta» y la comparación de motores del auto-plan.
// Su propio mapa, fundido en `i18n.ts`. La clave sigue siendo el texto en español.
export const EN_ROUTE_OPTIMIZATION: Record<string, string> = {
  // Acciones
  "Optimizar secuencia": "Optimise sequence",
  "Editar ruta": "Edit route",
  // Comparación antes / después
  "El viaje no tiene salida planificada: se calculó desde el inicio de jornada por defecto. Las horas son orientativas.":
    "The trip has no planned departure: it was computed from the default shift start. Times are indicative.",
  "Salida supuesta {{time}}": "Assumed departure {{time}}",
  "{{count}} parada(s) sin coordenadas quedan al final": "{{count}} stop(s) without coordinates stay at the end",
  "Horas de ruta": "Route hours",
  "Ventanas incumplidas": "Missed windows",
  "Distancias por carretera{{provider}}": "Road distances{{provider}}",
  "Sin proveedor de rutas configurado: las distancias se estiman a partir de las coordenadas. Con un proveedor, el optimizador mejora solo.":
    "No routing provider configured: distances are estimated from coordinates. With a provider, the optimiser improves on its own.",
  "Sin distancias medibles": "No measurable distances",
  "antes {{value}}": "before {{value}}",
  "Ahorro": "Savings",
  "menos": "less",
  "más": "more",
  "Llega {{time}}": "Arrives {{time}}",
  "Sin ETA": "No ETA",
  "ventana {{from}}–{{to}}": "window {{from}}–{{to}}",
  "espera {{m}}": "waits {{m}}",
  "Fuera de ventana": "Outside window",
  "Recorrido actual": "Current route",
  "Recorrido propuesto": "Proposed route",
  "Mapa de recorrido actual y propuesto": "Map of the current and proposed route",
  "El mapa no está disponible. Las cifras de la comparación siguen siendo válidas.":
    "The map is not available. The comparison figures are still valid.",
  // Drawer del optimizador
  "Secuencia optimizada aplicada": "Optimised sequence applied",
  "{{shipment}}: {{before}} → {{after}} ({{pct}} % menos).": "{{shipment}}: {{before}} → {{after}} ({{pct}} % less).",
  "No se pudo aplicar la secuencia": "The sequence could not be applied",
  "¿Aplicar la secuencia optimizada?": "Apply the optimised sequence?",
  "El envío {{shipment}} pasará de {{before}} a {{after}} y se recalcularán sus ETA. Puedes volver a reordenarlo a mano después.":
    "Shipment {{shipment}} will go from {{before}} to {{after}} and its ETAs will be recomputed. You can reorder it by hand afterwards.",
  "Envío {{shipment}} · propuesta del optimizador, nada se cambia hasta aplicar.":
    "Shipment {{shipment}} · optimiser proposal, nothing changes until you apply it.",
  "Este envío ya no admite cambios de secuencia: solo se muestra la comparación.":
    "This shipment no longer accepts sequence changes: only the comparison is shown.",
  "La secuencia actual ya es la mejor que encontró el optimizador.":
    "The current sequence is already the best the optimiser found.",
  "El optimizador ahorra {{km}} ({{pct}} %) respetando ventanas horarias y tiempos de servicio.":
    "The optimiser saves {{km}} ({{pct}} %) while respecting time windows and service times.",
  "Secuencia propuesta": "Proposed sequence",
  "Secuencia actual": "Current sequence",
  // Editor manual
  "No se pudo optimizar": "Could not optimise",
  "Ruta guardada": "Route saved",
  "No se pudo guardar la ruta": "The route could not be saved",
  "Se guardó el nuevo orden de paradas y se recalcularon las ETA.": "The new stop order was saved and the ETAs recomputed.",
  "¿Guardar el nuevo orden de paradas?": "Save the new stop order?",
  "La ruta pasará de {{before}} a {{after}}.": "The route will go from {{before}} to {{after}}.",
  "Arrastra las paradas o usa las flechas. Las cifras se recalculan al momento.":
    "Drag the stops or use the arrows. The figures are recomputed immediately.",
  "Deshacer cambios": "Undo changes",
  "Optimizando...": "Optimising...",
  "Partir de la propuesta": "Start from the proposal",
  "Orden de visita": "Visiting order",
  "Subir {{stop}}": "Move {{stop}} up",
  "Bajar {{stop}}": "Move {{stop}} down",
  "Recalculando": "Recomputing",
  "Tu secuencia": "Your sequence",
  // Comparación de motores
  "Comparando motores": "Comparing engines",
  "Comparando motores sobre los pedidos de este día...": "Comparing engines on this day's orders...",
  "Comparación de motores": "Engine comparison",
  "Motor": "Engine",
  "Uso peso": "Weight use",
  "Horas": "Hours",
  "Con retraso": "Late",
  "Sin asignar": "Unassigned",
  "Menos km": "Fewest km",
  "Distancias estimadas por coordenadas. Todas las filas usan la misma regla, así que la comparación es válida.":
    "Distances estimated from coordinates. Every row uses the same rule, so the comparison holds.",
  "Optimiza a la vez qué unidad lleva cada pedido y en qué orden, con ventanas horarias, capacidad y jornada. Menos kilómetros.":
    "Optimises which vehicle carries each order and in what order at once, with time windows, capacity and shift. Fewer kilometres.",
  "Rápido por corredor": "Fast, by corridor",
  "Por cercanía": "By proximity",
  "Optimizado": "Optimised",
  "{{engine}} · recomendado": "{{engine}} · recommended",
  "Generado con el motor «{{engine}}». La misma entrada produce siempre la misma propuesta.": "Generated with the «{{engine}}» engine. The same input always produces the same proposal.",
  // Mapa de la propuesta (planificación automática)
  "Mapa de la propuesta": "Proposal map",
  "Origen": "Origin",
  "Mapa de los viajes propuestos": "Map of the proposed trips",
  "Mostrando solo {{vehicle}}. Pulsa de nuevo su fila para ver todos los viajes.": "Showing {{vehicle}} only. Click its row again to see every trip.",
  "Un color por unidad, en el orden de visita. Pulsa un viaje de la tabla para verlo solo.": "One colour per vehicle, in visiting order. Click a trip in the table to see it alone.",
  "Las líneas unen las paradas en orden; no siguen las calles.": "Lines join the stops in order; they do not follow the streets.",
  "{{n}} parada(s) sin coordenadas no aparecen en el mapa.": "{{n}} stop(s) without coordinates are not on the map.",
  "{{n}} paradas en este punto": "{{n}} stops at this point",
  "Comparar los tres motores": "Compare the three engines",
  "Con {{n}} pedidos, comparar vuelve a planificar el día con cada motor y puede tardar unos minutos.": "With {{n}} orders, comparing plans the day again with each engine and can take a few minutes.",
  "Planificando": "Planning",
  "Planificando con «{{engine}}»... {{s}} s": "Planning with «{{engine}}»... {{s}} s",
  "Asigna los pedidos a las unidades y ordena las paradas. Con cientos de pedidos puede tardar uno o dos minutos; no cierres el panel.": "Assigning orders to vehicles and ordering the stops. With hundreds of orders this can take a minute or two; keep the panel open.",
};
