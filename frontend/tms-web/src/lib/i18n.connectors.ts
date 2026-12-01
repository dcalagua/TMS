// ── Conectores de pedidos (ADR-038, V87/V92): Shopify, WooCommerce, Jumpseller, Tiendanube, Odoo y SAP B1 ──
// La pestaña de Integraciones, el asistente de alta, el registro de eventos y el origen en el pedido.
// Su propio mapa, fundido en `i18n.ts`. La clave sigue siendo el texto en español.
export const EN_CONNECTORS: Record<string, string> = {
  // Pestaña y lista
  "Conectores de pedidos": "Order connectors",
  "Nuevo conector": "New connector",
  "Conector": "Connector",
  "Sin clave": "No key",
  "Error de lectura": "Read error",
  "Último evento": "Last event",
  "Leído {{when}}": "Read {{when}}",
  "Registro de eventos": "Event log",
  "Configurar": "Configure",
  "Probar conexión": "Test connection",
  "TMS deja de leer {{platform}} hasta que lo vuelvas a activar. Lo que cambie mientras tanto se lee después.":
    "TMS stops reading {{platform}} until you enable it again. Whatever changes meanwhile is read afterwards.",
  "TMS rechaza los webhooks de la tienda mientras esté desactivado; la tienda los reintenta durante unas horas.":
    "TMS refuses the shop's webhooks while it is disabled; the shop retries them for a few hours.",
  "Conector desactivado": "Connector disabled",
  "Conector activado": "Connector enabled",
  "Conexión correcta": "Connection OK",
  "La prueba no pasó": "The test did not pass",
  "No se pudo probar el conector": "The connector could not be tested",
  "Entregas pendientes: {{n}}.": "Pending deliveries: {{n}}.",
  "La sincronización falló": "The sync failed",
  "Sincronización terminada": "Sync finished",
  "Leídas {{read}}: {{created}} creadas, {{updated}} actualizadas, {{held}} retenidas, {{failed}} fallidas.":
    "Read {{read}}: {{created}} created, {{updated}} updated, {{held}} held, {{failed}} failed.",
  "Los pedidos de Shopify, WooCommerce, Jumpseller, Tiendanube, Odoo o SAP Business One entran solos, con las mismas reglas que un pedido cargado a mano. Una cancelación en la tienda o el ERP nunca anula: retiene el pedido para que un planificador decida.":
    "Orders from Shopify, WooCommerce, Jumpseller, Tiendanube, Odoo or SAP Business One arrive on their own, under the same rules as an order entered by hand. A cancellation in the shop or the ERP never cancels: it holds the order for a planner to decide.",
  "Sin conectores": "No connectors",
  "Conecta una tienda (Shopify, WooCommerce, Jumpseller, Tiendanube) o un ERP (Odoo, SAP Business One) para que sus pedidos lleguen solos.":
    "Connect a shop (Shopify, WooCommerce, Jumpseller, Tiendanube) or an ERP (Odoo, SAP Business One) so its orders arrive on their own.",
  // Registro de eventos
  "Pedido en la plataforma": "Platform order",
  "Pedido TMS": "TMS order",
  "Reintentar evento {{n}}": "Retry event {{n}}",
  "Sigue fallando": "Still failing",
  "Evento reprocesado": "Event reprocessed",
  "No se pudo reintentar": "Could not retry",
  "Todavía no llegó nada de este conector.": "Nothing has arrived from this connector yet.",
  "Pedido creado": "Order created",
  "Pedido actualizado": "Order updated",
  "Sin cambios": "Unchanged",
  "Retenido": "Held",
  // Asistente
  "Editar conector": "Edit connector",
  "Nuevo conector de pedidos": "New order connector",
  "Pedidos de una tienda o de Odoo, creados solos en TMS.": "Orders from a shop or from Odoo, created in TMS on their own.",
  "Crear conector": "Create connector",
  "Conector guardado": "Connector saved",
  "Conector creado": "Connector created",
  "Elige la plataforma.": "Choose the platform.",
  "El nombre y el origen son obligatorios.": "The name and the origin are required.",
  "La clave debe tener al menos 8 caracteres.": "The key must be at least 8 characters long.",
  "1. Plataforma": "1. Platform",
  "De dónde llegan los pedidos.": "Where the orders come from.",
  "La tienda envía cada pedido a TMS por webhook firmado.": "The shop sends each order to TMS by signed webhook.",
  "WordPress + WooCommerce envía cada pedido por webhook firmado.": "WordPress + WooCommerce sends each order by signed webhook.",
  "TMS lee de Odoo las entregas salientes (stock.picking) con una clave API.":
    "TMS reads outgoing deliveries (stock.picking) from Odoo with an API key.",
  "Cómo se configura": "How to set it up",
  "2. Cómo se configura": "2. How to set it up",
  "Pasos para quien administra {{platform}}.": "Steps for whoever administers {{platform}}.",
  "URL del webhook": "Webhook URL",
  "Copiar URL del webhook": "Copy webhook URL",
  "La URL del webhook aparece al crear el conector.": "The webhook URL appears once the connector is created.",
  "3. Conexión": "3. Connection",
  "Dónde está Odoo y con qué usuario se lee.": "Where Odoo is and which user reads it.",
  "La clave con la que la tienda firma cada webhook.": "The key the shop signs each webhook with.",
  "Nombre del conector": "Connector name",
  "Plataforma de venta": "Sales platform",
  "Usuario de Odoo": "Odoo user",
  "URL de Odoo": "Odoo URL",
  "Base de datos": "Database",
  "Clave API de Odoo": "Odoo API key",
  "Clave de firma": "Signing key",
  "Guardada (termina en {{hint}}). Déjala vacía para conservarla.": "Saved (ends in {{hint}}). Leave it empty to keep it.",
  "Se guarda cifrada y nunca se vuelve a mostrar.": "Stored encrypted and never shown again.",
  "Generar": "Generate",
  "Clave generada y copiada": "Key generated and copied",
  "Pégala en el campo «Secreto» del webhook.": "Paste it into the webhook's «Secret» field.",
  "Cómo se traducen los pedidos": "How orders are mapped",
  "4. Cómo se traducen los pedidos": "4. How orders are mapped",
  "Lo que TMS completa porque la plataforma no lo sabe.": "What TMS fills in because the platform does not know it.",
  "Origen (desde dónde se despacha)": "Origin (where it ships from)",
  "Días hasta la fecha de servicio": "Days to the service date",
  "Se suman a la fecha del pedido si no trae fecha de entrega.": "Added to the order date when it carries no delivery date.",
  "Para direcciones sin país (ISO, dos letras).": "For addresses without a country (ISO, two letters).",
  "Estados que crean pedidos": "Statuses that create orders",
  "Valores de {{field}} separados por comas.": "{{field}} values, comma separated.",
  "Estados que retienen el pedido": "Statuses that hold the order",
  "Una cancelación nunca anula: retiene el pedido para que un planificador decida.":
    "A cancellation never cancels: it holds the order for a planner to decide.",
  "Liberar para planificar al llegar (si cumple las reglas)": "Release for planning on arrival (if it passes the rules)",
  "Geocodificar destinos nuevos sin coordenadas": "Geocode new destinations without coordinates",
  "Dejar una nota en Odoo con el número de TMS, el enlace de seguimiento y la entrega":
    "Leave a note in Odoo with the TMS number, the tracking link and the delivery",
  "Conector activo": "Connector enabled",
  // Pasos por plataforma
  "En el admin de Shopify entra a Configuración › Notificaciones › Webhooks.":
    "In the Shopify admin go to Settings › Notifications › Webhooks.",
  "Crea tres webhooks en formato JSON con la URL de abajo: «Creación de pedido», «Actualización de pedido» y «Cancelación de pedido».":
    "Create three JSON webhooks with the URL below: «Order creation», «Order update» and «Order cancellation».",
  "Copia la clave que Shopify muestra al pie de esa sección («Tus webhooks se firmarán con…») y pégala aquí como clave del conector. Si los webhooks los crea una app propia, la clave es la «Clave secreta de la API» de esa app.":
    "Copy the key Shopify shows at the bottom of that section («Your webhooks will be signed with…») and paste it here as the connector key. If a custom app creates the webhooks, the key is that app's «API secret key».",
  "Guarda y activa el conector, y haz un pedido de prueba: en el registro de eventos debe aparecer «Pedido creado».":
    "Save and enable the connector and place a test order: the event log must show «Order created».",
  "En WordPress entra a WooCommerce › Ajustes › Avanzado › Webhooks y pulsa «Añadir webhook».":
    "In WordPress go to WooCommerce › Settings › Advanced › Webhooks and click «Add webhook».",
  "Estado «Activo», tema «Pedido creado», versión de la API «WP REST API v3» y como URL de entrega la de abajo.":
    "Status «Active», topic «Order created», API version «WP REST API v3» and the URL below as delivery URL.",
  "En «Secreto» pega la misma clave que guardas aquí (puedes generarla con el botón). Guarda.":
    "In «Secret» paste the same key you save here (you can generate it with the button). Save.",
  "Repite para «Pedido actualizado» y «Pedido eliminado».": "Repeat for «Order updated» and «Order deleted».",
  "WooCommerce envía un ping al guardar: TMS lo acepta. Haz un pedido de prueba y revisa el registro de eventos.":
    "WooCommerce sends a ping on save: TMS accepts it. Place a test order and check the event log.",
  "En Odoo crea (o elige) un usuario con acceso de lectura a Inventario y a Contactos.":
    "In Odoo create (or pick) a user with read access to Inventory and Contacts.",
  "En Preferencias del usuario › Seguridad de la cuenta pulsa «Nueva clave API» y pégala aquí como clave del conector.":
    "In the user's Preferences › Account Security click «New API Key» and paste it here as the connector key.",
  "Escribe la URL de la instancia (https://miempresa.odoo.com), el nombre de la base de datos y el usuario (su correo de acceso).":
    "Enter the instance URL (https://mycompany.odoo.com), the database name and the user (their login email).",
  "Pulsa «Probar conexión»: debe decir cuántas entregas salientes hay en los estados elegidos.":
    "Click «Test connection»: it must say how many outgoing deliveries are in the chosen states.",
  "Activa el conector y pulsa «Sincronizar ahora». La sincronización programada la activa el equipo de despliegue (tms.connectors.odoo.polling.enabled).":
    "Enable the connector and click «Sync now». Scheduled sync is switched on by the deployment team (tms.connectors.odoo.polling.enabled).",
  // V92: Jumpseller, Tiendanube y SAP Business One
  "La tienda envía cada pedido por webhook firmado con su Hooks Token.":
    "The shop sends each order by a webhook signed with its Hooks Token.",
  "Tiendanube / Nuvemshop avisa por webhook firmado y TMS lee el pedido con el token de la tienda.":
    "Tiendanube / Nuvemshop notifies by signed webhook and TMS reads the order with the store's token.",
  "TMS lee del Service Layer los pedidos de cliente (o entregas) abiertos.":
    "TMS reads open sales orders (or deliveries) from the Service Layer.",
  "Hooks Token de Jumpseller": "Jumpseller Hooks Token",
  "Client secret de la app": "App client secret",
  "Contraseña de SAP Business One": "SAP Business One password",
  "La tienda, el token con que TMS lee sus pedidos y la clave con que la app firma los webhooks.":
    "The store, the token TMS reads its orders with and the key the app signs the webhooks with.",
  "Dónde está el Service Layer, con qué compañía y usuario se lee.":
    "Where the Service Layer is, and which company and user it is read with.",
  "Pedidos de cliente abiertos (Orders)": "Open sales orders (Orders)",
  "Entregas abiertas (DeliveryNotes)": "Open deliveries (DeliveryNotes)",
  "El número de tienda de Tiendanube son solo dígitos.": "The Tiendanube store number is digits only.",
  "Pega el token de acceso de Tiendanube.": "Paste the Tiendanube access token.",
  "La huella del certificado son 64 caracteres hexadecimales (SHA-256).":
    "The certificate fingerprint is 64 hexadecimal characters (SHA-256).",
  "El campo de usuario de SAP B1 empieza con U_ (vacío = Comentarios).":
    "The SAP B1 user-defined field starts with U_ (empty = Remarks).",
  "URL del Service Layer": "Service Layer URL",
  "Sin /b1s/v1: TMS lo agrega. Debe ser https y alcanzable desde TMS.":
    "Without /b1s/v1: TMS adds it. It must be https and reachable from TMS.",
  "Base de datos de la compañía (CompanyDB)": "Company database (CompanyDB)",
  "Usuario de SAP B1": "SAP B1 user",
  "Documentos que se leen": "Documents read",
  "Huella SHA-256 del certificado (opcional)": "Certificate SHA-256 fingerprint (optional)",
  "Solo si el Service Layer usa un certificado autofirmado: TMS confiará únicamente en ese certificado.":
    "Only if the Service Layer uses a self-signed certificate: TMS will trust that certificate and no other.",
  "Número de tienda": "Store number",
  "El user_id que Tiendanube entrega al instalar la app.": "The user_id Tiendanube returns when the app is installed.",
  "Token de acceso de Tiendanube": "Tiendanube access token",
  "Guardado (termina en {{hint}}). Déjalo vacío para conservarlo.": "Saved (ends in {{hint}}). Leave it empty to keep it.",
  "Se guarda cifrado y nunca se vuelve a mostrar.": "Stored encrypted and never shown again.",
  "Escribir en SAP B1 el enlace de seguimiento del cliente": "Write the customer tracking link into SAP B1",
  "Campo de usuario (opcional)": "User-defined field (optional)",
  "Vacío: se agrega a Comentarios sin borrar lo escrito (máx. 254 caracteres). Un campo U_ es solo de TMS.":
    "Empty: appended to Remarks without erasing what is there (max. 254 characters). A U_ field belongs to TMS only.",
  "En el admin de Jumpseller entra a Cuenta › API y copia el «Hooks Token» de la tienda: pégalo aquí como clave del conector.":
    "In the Jumpseller admin go to Account › API and copy the store's «Hooks Token»: paste it here as the connector key.",
  "Entra a Configuración › Notificaciones › Webhooks y crea un webhook por evento con la URL de abajo: «Pedido creado», «Pedido actualizado», «Pedido pagado» y «Pedido cancelado».":
    "Go to Settings › Notifications › Webhooks and create one webhook per event with the URL below: «Order created», «Order updated», «Order paid» and «Order canceled».",
  "Jumpseller firma cada aviso con ese token (cabecera Jumpseller-Hmac-Sha256); si regeneras el token, actualízalo aquí.":
    "Jumpseller signs every notification with that token (Jumpseller-Hmac-Sha256 header); if you regenerate the token, update it here.",
  "Guarda y activa el conector, y haz un pedido de prueba pagado: en el registro de eventos debe aparecer «Pedido creado».":
    "Save and enable the connector and place a paid test order: the event log must show «Order created».",
  "Instala en la tienda la app de Tiendanube de tu integrador (Portal de socios › Apps): al instalarla entrega el número de tienda (user_id) y un token de acceso con permiso read_orders.":
    "Install your integrator's Tiendanube app in the store (Partners portal › Apps): installing it returns the store number (user_id) and an access token with the read_orders scope.",
  "Pega aquí el número de tienda, el token de acceso y, como clave de firma, la «Client secret» de la app.":
    "Paste the store number, the access token and, as signing key, the app's «Client secret» here.",
  "Registra los webhooks order/created, order/updated y order/cancelled apuntando a la URL de abajo (POST /v1/{tienda}/webhooks con el token). «Probar conexión» confirma que los tres apuntan aquí.":
    "Register the order/created, order/updated and order/cancelled webhooks pointing at the URL below (POST /v1/{store}/webhooks with the token). «Test connection» confirms all three point here.",
  "Los avisos solo traen números: TMS lee el pedido completo desde la API de Tiendanube con el token.":
    "The notifications carry only numbers: TMS reads the full order from the Tiendanube API with the token.",
  "Activa el conector y haz un pedido de prueba pagado: en el registro de eventos debe aparecer «Pedido creado».":
    "Enable the connector and place a paid test order: the event log must show «Order created».",
  "En SAP Business One crea (o elige) un usuario con lectura de Pedidos de cliente (o Entregas) y de Interlocutores comerciales.":
    "In SAP Business One create (or pick) a user with read access to Sales Orders (or Deliveries) and Business Partners.",
  "Escribe la URL del Service Layer (https://servidor:50000), la base de datos de la compañía (CompanyDB), el usuario y su contraseña.":
    "Enter the Service Layer URL (https://server:50000), the company database (CompanyDB), the user and their password.",
  "Si el Service Layer usa un certificado autofirmado, pega aquí su huella SHA-256: TMS confiará solo en ese certificado, sin apagar la verificación TLS.":
    "If the Service Layer uses a self-signed certificate, paste its SHA-256 fingerprint here: TMS will trust only that certificate, without switching TLS verification off.",
  "El Service Layer debe ser alcanzable desde TMS por https. Si está en la red de la empresa, se necesita una VPN y que el equipo de despliegue habilite TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK.":
    "The Service Layer must be reachable from TMS over https. If it is on the company network, a VPN is needed and the deployment team must enable TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK.",
  "Pulsa «Probar conexión» (debe contar los documentos abiertos), activa el conector y pulsa «Sincronizar ahora». La sincronización programada la activa el equipo de despliegue (tms.connectors.sapb1.polling.enabled).":
    "Click «Test connection» (it must count the open documents), enable the connector and click «Sync now». Scheduled sync is switched on by the deployment team (tms.connectors.sapb1.polling.enabled).",
  // Pedido
  "Llegó por conector": "Arrived through a connector",
  "Pedido {{number}} en la plataforma": "Order {{number}} on the platform",
  "Último evento {{when}}": "Last event {{when}}",
};
