// ── Monitor de integraciones («Configuración › Integraciones › Estado») ──
// Fichero propio: la clave sigue siendo el texto en español.
export const EN_INTEGRATION_MONITOR: Record<string, string> = {
  "Estado": "Status", "Entrada por API": "API intake", "Tiendas y ERP": "Stores and ERP",
  "Avisos a otros sistemas": "Notices to other systems",
  "Los sistemas conectados a TMS: lo que entra (pedidos y datos), lo que sale (avisos) y si todo está funcionando.":
    "The systems connected to TMS: what comes in (orders and data), what goes out (notices) and whether everything works.",
  "Requiere atención": "Needs attention", "Revisar": "Review", "Funcionando": "Working", "Apagado": "Off",
  "{{n}} integración(es) con problemas": "{{n}} integration(s) with problems",
  "Todo funciona, con {{n}} aviso(s) para revisar": "Everything works, with {{n}} warning(s) to review",
  "Todo funcionando": "Everything working", "No hay integraciones activas": "No active integrations",
  "Revisando integraciones...": "Checking integrations...",
  "Qué entra a TMS, qué sale y los GPS conectados. Se actualiza solo cada minuto.":
    "What comes into TMS, what goes out and the connected GPS. Refreshes every minute.",
  "Actualizar ahora": "Refresh now",
  "Lo que entra a TMS": "What comes into TMS",
  "Pedidos y datos que envían tu ERP, WMS, tiendas en línea u otros sistemas.":
    "Orders and data sent by your ERP, WMS, online stores or other systems.",
  "Ver credenciales API": "View API credentials", "Ver tiendas y ERP": "View stores and ERP",
  "Lo que sale de TMS": "What goes out of TMS",
  "Avisos automáticos a tus otros sistemas cuando algo cambia: un despacho, una entrega...":
    "Automatic notices to your other systems when something changes: a dispatch, a delivery...",
  "Ver avisos enviados": "View sent notices",
  "GPS de los camiones": "Truck GPS",
  "Proveedores de GPS que envían la posición de tus vehículos al mapa en vivo.":
    "GPS providers that send your vehicles' position to the live map.",
  "No hay proveedores de GPS conectados. Los camiones sin GPS comparten su ubicación desde el celular del conductor.":
    "No GPS provider connected. Trucks without GPS share their location from the driver's phone.",
  "Ver proveedores GPS": "View GPS providers", "Nada configurado todavía.": "Nothing configured yet.",
  "nunca": "never", "hace un momento": "a moment ago", "hace {{n}} min": "{{n}} min ago", "hace {{n}} h": "{{n}} h ago",
  "hace {{n}} días": "{{n}} days ago",
  "Pedidos y datos por API (ERP, WMS, otros sistemas)": "Orders and data by API (ERP, WMS, other systems)",
  "No hay credenciales activas: ningún sistema envía datos por API.": "No active credentials: no system sends data by API.",
  "Último envío recibido {{when}}.": "Last submission received {{when}}.",
  "Aún no se recibió ningún envío.": "No submission received yet.",
  "{{n}} credenciales activas.": "{{n}} active credentials.",
  "{{n}} envíos no se pudieron procesar ({{since}}).": "{{n}} submissions could not be processed ({{since}}).",
  "Es un problema de TMS, no del sistema que envía: avisa a soporte.": "This is a TMS problem, not the sender's: tell support.",
  "{{n}} envíos rechazados o incompletos por datos inválidos ({{since}}).":
    "{{n}} submissions rejected or incomplete because of invalid data ({{since}}).",
  "Revisa el motivo en «Entrada por API» y corrígelo con quien los envió.":
    "Check the reason in “API intake” and fix it with whoever sent them.",
  "{{n}} envíos recibidos sin errores ({{since}}).": "{{n}} submissions received without errors ({{since}}).",
  "Apagado: no recibe pedidos.": "Off: receives no orders.",
  "No se pudo leer el sistema {{when}}: {{error}}": "The system could not be read {{when}}: {{error}}",
  "Revisa la URL y las credenciales del conector y pulsa «Probar conexión».":
    "Check the connector's URL and credentials and press “Test connection”.",
  "{{n}} pedidos llegaron pero no se pudieron crear.": "{{n}} orders arrived but could not be created.",
  "Ábrelos en «Tiendas y ERP» y pulsa «Reintentar» tras corregir el dato.":
    "Open them in “Stores and ERP” and press “Retry” after fixing the data.",
  "Funcionando. Último pedido recibido {{when}}.": "Working. Last order received {{when}}.",
  "Funcionando. Aún no llegó ningún pedido.": "Working. No order received yet.",
  "Avisos de TMS a tus otros sistemas (webhooks)": "TMS notices to your other systems (webhooks)",
  "No hay destinos configurados: TMS no avisa a ningún sistema.": "No destinations configured: TMS notifies no system.",
  "TMS apagó {{n}} destino(s) por fallos seguidos: {{names}}.": "TMS switched off {{n}} destination(s) after repeated failures: {{names}}.",
  "Comprueba que el sistema destino esté en línea y vuelve a activarlo en «Avisos a otros sistemas».":
    "Check the destination system is online and switch it back on in “Notices to other systems”.",
  "{{n}} avisos agotaron sus reintentos y no se enviarán solos.": "{{n}} notices ran out of retries and will not be sent on their own.",
  "Ábrelos en «Avisos a otros sistemas» y pulsa «Reintentar» cuando el destino responda.":
    "Open them in “Notices to other systems” and press “Retry” once the destination answers.",
  "{{n}} avisos esperando; el más antiguo desde {{when}}.": "{{n}} notices waiting; the oldest since {{when}}.",
  "Si sigue creciendo, el destino no está respondiendo.": "If it keeps growing, the destination is not answering.",
  "{{n}} destino(s) desactivados siguen acumulando avisos.": "{{n}} switched-off destination(s) keep piling up notices.",
  "Actívalos de nuevo o elimínalos si ya no se usan.": "Switch them back on or delete them if no longer used.",
  "{{n}} destino(s) activos.": "{{n}} active destination(s).",
  "Último aviso entregado {{when}}.": "Last notice delivered {{when}}.", "Aún no se entregó ningún aviso.": "No notice delivered yet.",
  "Apagado: no recibe posiciones.": "Off: receives no positions.",
  "El proveedor rechazó el usuario o la clave.": "The provider rejected the user or the password.",
  "No se pudo consultar al proveedor ({{n}} fallos seguidos).": "The provider could not be queried ({{n}} failures in a row).",
  "Revisa las credenciales en «Proveedores GPS» y pulsa «Probar».": "Check the credentials in “GPS providers” and press “Test”.",
  "Conectado, pero ningún equipo GPS está asociado a un vehículo.": "Connected, but no GPS device is linked to a vehicle.",
  "Asocia los equipos a las placas en «Proveedores GPS» › «Equipos».": "Link the devices to plates in “GPS providers” › “Devices”.",
  "Sin posiciones nuevas desde {{when}}.": "No new positions since {{when}}.",
  "Normal si no hay camiones en ruta; si los hay, revisa el proveedor.": "Normal if no truck is on the road; if there are, check the provider.",
  "{{n}} equipos asociados. Última posición {{when}}.": "{{n}} linked devices. Last position {{when}}.",
  "{{n}} equipos asociados. Aún no llegó ninguna posición.": "{{n}} linked devices. No position received yet.",
};
