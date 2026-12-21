/**
 * Textos de la robustez del frontend (E3): límites de error, estados de red y datos, diagnóstico.
 * La clave es el texto español, como en el resto del diccionario.
 */
export const EN_ROBUSTNESS: Record<string, string> = {
  // Límite de pantalla
  "Algo salió mal en esta pantalla": "Something went wrong on this screen",
  "El resto de eTMS sigue funcionando. Puedes reintentar o volver al inicio; si vuelve a pasar, comparte el código de referencia con soporte.":
    "The rest of eTMS keeps working. You can retry or go back home; if it happens again, share the reference code with support.",
  "Hay una versión nueva de eTMS": "A new version of eTMS is available",
  "Esta pantalla no se pudo descargar, normalmente porque se publicó una actualización. Recarga la página para continuar.":
    "This screen could not be downloaded, usually because an update was published. Reload the page to continue.",
  "Recargar página": "Reload page",
  "Código de referencia": "Reference code",
  // Límite de bloque
  "No se pudo mostrar {{what}}.": "{{what}} could not be displayed.",
  "No se pudo mostrar este bloque.": "This block could not be displayed.",
  "El resto de la pantalla sigue funcionando.": "The rest of the screen keeps working.",
  "el mapa": "The map",
  "el gráfico": "The chart",
  "el panel de IA": "The AI panel",
  "el asistente de IA": "The AI assistant",
  "el lector de documentos con IA": "The AI document reader",
  "la respuesta de la IA": "The AI answer",
  // Estados de datos y red
  "No se pudo actualizar. Mostrando los datos de las {{time}}.": "Could not refresh. Showing the data from {{time}}.",
  "No se pudo actualizar. Mostrando los últimos datos cargados.": "Could not refresh. Showing the last data loaded.",
  "Mostrando los últimos datos cargados.": "Showing the last data loaded.",
  "No se pudo actualizar el mapa. Las posiciones son de hace {{age}}.": "Could not refresh the map. Positions are {{age}} old.",
  "Reintentar ahora": "Retry now",
  "No se puede contactar con el servidor de eTMS. Lo que ves son los últimos datos cargados; seguimos reintentando.":
    "The eTMS server cannot be reached. What you see is the last data loaded; we keep retrying.",
  "Sin conexión a internet. Lo que ves son los últimos datos cargados; se actualizará solo al volver la conexión.":
    "No internet connection. What you see is the last data loaded; it will refresh by itself when the connection returns.",
  "No se pudo contactar con el servidor. Revisa tu conexión y vuelve a intentarlo.":
    "The server could not be reached. Check your connection and try again.",
  "El servidor no está disponible en este momento. Vuelve a intentarlo en unos minutos.":
    "The server is not available right now. Try again in a few minutes.",
  "Se agotó el presupuesto diario de IA de tu empresa. Se renueva cada día a las 00:00 UTC; el resto de eTMS funciona con normalidad.":
    "Your company's daily AI budget is spent. It renews every day at 00:00 UTC; the rest of eTMS works as usual.",
  "Alguien cambió esto mientras lo tenías abierto. Recarga para ver la versión actual y vuelve a intentarlo.":
    "Someone changed this while you had it open. Reload to see the current version and try again.",
  "Este envío ya se registró con otros datos. Recarga para ver lo que quedó guardado.":
    "This submission was already recorded with different data. Reload to see what was saved.",
  "El fichero es demasiado grande. Prueba con uno más pequeño o comprímelo.": "The file is too large. Try a smaller one or compress it.",
  "El almacenamiento de fotos y evidencias no está configurado en esta instalación. Un administrador debe habilitarlo.":
    "Photo and evidence storage is not configured in this installation. An administrator must enable it.",
  "La identificación tributaria del emisor no coincide con la del transportista. Revisa si el documento es de otro transportista o si sus datos están mal.":
    "The issuer's tax id does not match the carrier's. Check whether the document belongs to another carrier or the carrier's data is wrong.",
  "El pago supera el saldo pendiente de la factura. Revisa el monto, o si falta registrar una nota de crédito o débito.":
    "The payment exceeds the invoice's open balance. Check the amount, or whether a credit or debit note is still to be recorded.",
  "El pago está en otra moneda que la factura. TMS no convierte monedas: regístralo en la moneda de la factura.":
    "The payment is in another currency than the invoice. TMS converts no currency: record it in the invoice's currency.",
  // Títulos de error
  "Sin conexión con el servidor": "No connection to the server",
  "Tu sesión expiró": "Your session expired",
  "Cuenta suspendida": "Account suspended",
  "Suscripción inactiva": "Subscription inactive",
  "Sin permiso": "No permission",
  "No encontrado": "Not found",
  "Alguien cambió esto": "Someone changed this",
  "Presupuesto de IA agotado": "AI budget spent",
  "Demasiadas solicitudes": "Too many requests",
  "Tu sesión expiró. Vuelve a entrar y te llevamos a la pantalla donde estabas.":
    "Your session expired. Sign in again and we will take you back to the screen you were on.",
  // Diagnóstico
  "Diagnóstico": "Diagnostics",
  "Los últimos errores de este navegador. No se envían a ningún sitio: copia el informe y pégalo en el ticket de soporte.":
    "The latest errors in this browser. They are not sent anywhere: copy the report and paste it into the support ticket.",
  "Servidor sin respuesta": "Server not responding",
  "En línea": "Online",
  "{{n}} registrados": "{{n}} recorded",
  "Copiar informe": "Copy report",
  "Vaciar": "Clear",
  "Sin errores registrados en esta sesión.": "No errors recorded in this session.",
  "Errores registrados": "Recorded errors",
  "Detalle técnico": "Technical detail",
  "Informe copiado al portapapeles": "Report copied to the clipboard",
  "No se pudo copiar el informe": "The report could not be copied",
  "Pantalla": "Screen", "Bloque": "Block", "Sin capturar": "Uncaught", "Promesa": "Promise",
  "Descarga": "Download", "Red": "Network", "Consulta": "Query",
};
