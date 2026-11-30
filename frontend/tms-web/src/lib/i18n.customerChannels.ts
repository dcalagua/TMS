// ── Canales de aviso al cliente y widget de seguimiento (V86, addendum de ADR-032 y addendum 2 de ADR-029) ──
// El correo como canal, varios canales por aviso, el paquete de plantillas de WhatsApp y el buscador de
// pedidos para la web del embarcador. Su propio mapa, fundido en `i18n.ts`. La clave es el texto en español.
export const EN_CUSTOMER_CHANNELS: Record<string, string> = {
  // Canales y proveedores
  "Correo": "Email",
  "Canales": "Channels",
  "Canales: el aviso sale por cada uno que marques.": "Channels: the notice goes out through each one you tick.",
  "Contacto del pedido; si falta, el del destino": "Order contact; if missing, the destination's",
  "Contacto del pedido": "Order contact",
  "Sin teléfono ni correo de destinatario": "No recipient phone or email",
  "Correo no válido": "Invalid email",
  "El aviso se apagó antes de enviarse": "The notice was switched off before it was sent",
  "Correo en modo demostración: se registra sin enviarse": "Email in demo mode: recorded, never sent",
  "Correo por EBIM MailHub": "Email through EBIM MailHub",
  "MailHub no está configurado: los avisos por correo quedarán fallidos.":
    "MailHub is not configured: email notices will fail.",
  "Mensajes automáticos por WhatsApp, SMS o correo cuando el pedido sale, se acerca, llega y se entrega.":
    "Automatic WhatsApp, SMS or email messages when the order leaves, gets close, arrives and is delivered.",
  "Plantilla del paquete de TMS: sus variables y el botón de seguimiento los pone el sistema.":
    "A TMS pack template: its variables and the tracking button are filled in by the system.",
  "Usar la plantilla del paquete: {{name}}": "Use the pack template: {{name}}",
  "Esta plantilla lleva el botón «Seguir mi pedido»: activa el enlace de seguimiento para poder guardarla.":
    "This template carries the “Track my order” button: turn the tracking link on to save it.",
  "Por correo sale la plantilla «{{key}}» de MailHub, con este texto como mensaje y el enlace como botón.":
    "By email, MailHub's “{{key}}” template goes out, with this text as the message and the link as a button.",
  // Contacto del pedido y del destino
  "Correo para avisos": "Email for notices",
  "No parece un correo válido.": "That does not look like a valid email.",
  "Si lo dejas vacío se usa el del destino: {{email}}": "Left empty, the destination's is used: {{email}}",
  "El destino no tiene correo de contacto.": "The destination has no contact email.",
  "Correo para avisos al cliente": "Email for customer notices",
  "Opcional. A esta dirección llegan los avisos por correo si el pedido no tiene uno propio.":
    "Optional. Email notices go to this address when the order has none of its own.",
  // Configuración › Widget de seguimiento
  "Widget de seguimiento": "Tracking widget",
  "Sin acceso al widget de seguimiento": "No access to the tracking widget",
  "Tus clientes buscan su pedido desde tu propia web, con el número y los 4 últimos dígitos del teléfono.":
    "Your customers look their order up on your own website, with its number and the last 4 digits of the phone.",
  "Cargando el widget...": "Loading the widget...",
  "Widget de seguimiento guardado": "Tracking widget saved",
  "Clave nueva generada": "New key generated",
  "Actualiza el fragmento en tu web: el anterior ya no funciona.":
    "Update the snippet on your website: the previous one no longer works.",
  "No se pudo cambiar la clave": "The key could not be changed",
  "¿Generar una clave nueva?": "Generate a new key?",
  "El fragmento que ya está pegado en tu web dejará de funcionar hasta que pegues el nuevo.":
    "The snippet already on your website will stop working until you paste the new one.",
  "Generar clave nueva": "Generate new key",
  "Fragmento copiado": "Snippet copied",
  "No se pudo copiar": "Could not copy",
  "Selecciona el texto y cópialo a mano.": "Select the text and copy it by hand.",
  "Puedes ver el widget, pero no cambiarlo.": "You can see the widget, but not change it.",
  "Activo: tus clientes pueden buscar pedidos": "On: your customers can look orders up",
  "Apagado: el widget no encuentra nada": "Off: the widget finds nothing",
  "Sitios donde puede mostrarse": "Sites it may appear on",
  "La dirección de tu web, p. ej. https://www.mitienda.pe. Sin ruta. Si no agregas ninguna, el widget solo funciona como página propia.":
    "Your website's address, e.g. https://www.myshop.com. No path. If you add none, the widget only works as a page of its own.",
  "Sitios permitidos": "Allowed sites",
  "Ningún sitio todavía.": "No site yet.",
  "Agregar sitio": "Add site",
  "Usa https://dominio (http solo para localhost), sin ruta ni *.":
    "Use https://domain (http only for localhost), no path and no *.",
  "Color del widget": "Widget colour",
  "Formato #RRGGBB, p. ej. #1565C0.": "Format #RRGGBB, e.g. #1565C0.",
  "Elegir color": "Pick colour",
  "Crear widget": "Create widget",
  "Fragmento para tu web": "Snippet for your website",
  "Apagado": "Off",
  "Guarda el widget una vez para obtener su clave y el fragmento.":
    "Save the widget once to get its key and the snippet.",
  "Pégalo en la página de tu web donde quieras el buscador. Muestra estado, hora estimada y entrega; nunca precios, direcciones ni datos del conductor.":
    "Paste it on the page of your website where you want the search box. It shows status, estimated time and delivery; never prices, addresses or driver details.",
  "Copiar fragmento": "Copy snippet",
  "Probar el widget": "Try the widget",
  "Si alguien usa tu clave en otro sitio, genera una nueva.": "If someone uses your key on another site, generate a new one.",
  "Clave pública del widget: {{key}}. No es una contraseña: va a la vista en tu web.":
    "Public widget key: {{key}}. It is not a password: it is visible on your website.",
  // El widget, dentro de la web del embarcador
  "¿Dónde está mi pedido?": "Where is my order?",
  "Escribe tu número de pedido y los 4 últimos dígitos del teléfono de quien recibe.":
    "Type your order number and the last 4 digits of the receiver's phone.",
  "Número de pedido": "Order number",
  "Últimos 4 dígitos del teléfono": "Last 4 digits of the phone",
  "Buscando...": "Searching...",
  "Buscar otro pedido": "Look up another order",
  "No encontramos un pedido con esos datos. Revisa el número y los 4 últimos dígitos del teléfono de quien recibe.":
    "We found no order with those details. Check the number and the last 4 digits of the receiver's phone.",
  "Demasiados intentos seguidos. Espera unos minutos y vuelve a intentarlo.":
    "Too many attempts in a row. Wait a few minutes and try again.",
  "No pudimos buscar tu pedido. Revisa tu conexión y vuelve a intentarlo.":
    "We could not look your order up. Check your connection and try again.",
};
