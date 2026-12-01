// ── «Importación inteligente» (ADR-035, adenda del importador) ──
// Su propio mapa, como los demás módulos; `i18n.ts` solo lo funde. La clave es el español.
// Los textos genéricos (Fila, Estado, Código, Cancelar, Importar...) ya están en i18n.ts.
export const EN_SMART_IMPORT: Record<string, string> = {
  // Página y entrada
  "Importación inteligente": "Smart import",
  "Traiga sus clientes, flota, conductores y pedidos desde Drivin u otro sistema, con su propio archivo.":
    "Bring your customers, fleet, drivers and orders over from Drivin or any other system, with your own file.",
  "Traiga sus maestros desde Drivin u otro sistema: la IA propone, usted revisa y confirma.":
    "Bring your master data over from Drivin or any other system: AI proposes, you review and confirm.",
  "La IA propone": "AI proposes",
  "Lee los encabezados de su archivo y sugiere qué columna va a cada campo, con su nivel de confianza.":
    "It reads your file's headers and suggests which column goes to each field, with its confidence.",
  "TMS valida": "TMS validates",
  "Cada fila pasa por las mismas reglas que un registro hecho a mano: duplicados, formatos, referencias.":
    "Every row goes through the same rules as a record made by hand: duplicates, formats, references.",
  "Usted confirma": "You confirm",
  "Ajusta el mapeo, corrige filas en la vista previa y elige qué importar. Nada se crea sin su clic.":
    "Adjust the mapping, fix rows in the preview and choose what to import. Nothing is created without your click.",
  "Sus datos no salen": "Your data stays here",
  "La IA solo ve encabezados y ejemplos enmascarados. Sin IA, los presets hacen el mapeo igual.":
    "AI only sees headers and masked samples. Without AI, the presets do the mapping anyway.",
  "¿Qué quiere importar? Orden sugerido: clientes y ubicaciones, flota, conductores y, al final, pedidos.":
    "What do you want to import? Suggested order: customers and locations, fleet, drivers and, last, orders.",
  "Importar {{what}}": "Import {{what}}",
  "Sin permiso": "No permission",
  "Empiece trayendo sus maestros": "Start by bringing your master data over",
  "¿Viene de Drivin u otro sistema? Suba su exportación de clientes, flota o conductores: la IA propone el mapeo de columnas, TMS valida cada fila y usted confirma.":
    "Coming from Drivin or another system? Upload your customer, fleet or driver export: AI proposes the column mapping, TMS validates every row and you confirm.",
  "Importar clientes": "Import customers",
  "Ver qué se puede importar": "See what can be imported",

  // Maestros
  "Clientes (puntos de entrega)": "Customers (delivery points)",
  "Locales de sus clientes: se crean como ubicaciones de tipo Cliente con uso Destino.":
    "Your customers' sites: created as locations of type Customer used as Destination.",
  "Almacenes, CDs, plantas, tiendas: cualquier lugar, con su tipo y su uso.":
    "Warehouses, DCs, plants, stores: any place, with its type and use.",
  "Flota con patente/placa, tipo de vehículo y capacidad en kg y m³.":
    "Fleet with licence plate, vehicle type and capacity in kg and m³.",
  "Nombre, documento, teléfono y licencia de cada conductor.":
    "Each driver's name, document, phone and licence.",
  "Pedidos con origen, destino, fecha, ventana y líneas, por la importación de pedidos.":
    "Orders with origin, destination, date, window and lines, through the order import.",
  "Necesita el permiso para gestionar este maestro.": "You need the permission to manage this master.",
  "cliente": "customer",
  "clientes": "customers",
  "ubicación": "location",
  "ubicaciones": "locations",
  "vehículo": "vehicle",
  "vehículos": "vehicles",
  "conductor": "driver",
  "conductores": "drivers",
  "fila de pedido": "order row",
  "filas de pedido": "order rows",

  // Paso 1
  "Subir archivo": "Upload file",
  "Mapeo sugerido": "Suggested mapping",
  "Vista previa": "Preview",
  "¿Qué va a importar?": "What are you importing?",
  "¿De dónde viene el archivo?": "Where does the file come from?",
  "Exportación de Drivin": "Drivin export",
  "Otro sistema o Excel": "Another system or Excel",
  "El preset reconoce encabezados habituales («Código cliente», «Comuna», «Ventana», «Patente», «Capacidad kg»...). Funciona sin IA.":
    "The preset recognises common headers (“Código cliente”, “Comuna”, “Ventana”, “Patente”, “Capacidad kg”...). It works without AI.",
  "Proponer el mapeo con IA": "Propose the mapping with AI",
  "La IA solo ve los encabezados y hasta 5 ejemplos por columna, enmascarados: sin nombres, teléfonos, correos, documentos ni direcciones. Usted revisa cada propuesta.":
    "AI only sees the headers and up to 5 masked samples per column: no names, phones, emails, documents or addresses. You review every proposal.",
  "Su usuario no tiene la asistencia IA: el mapeo lo propondrá el preset y usted podrá ajustarlo.":
    "Your user does not have AI assistance: the preset will propose the mapping and you can adjust it.",
  "Arrastre aquí su archivo .xlsx o .csv, o haga clic para elegirlo": "Drop your .xlsx or .csv file here, or click to choose it",
  "{{kb}} KB · haga clic para cambiarlo": "{{kb}} KB · click to change it",
  "Hasta 5 MB y 5.000 filas. La primera fila debe ser la de encabezados.":
    "Up to 5 MB and 5,000 rows. The first row must hold the headers.",
  "Solo se pueden importar archivos .xlsx o .csv.": "Only .xlsx or .csv files can be imported.",
  "El archivo pesa más de 5 MB. Divídalo e impórtelo por partes.": "The file is larger than 5 MB. Split it and import it in parts.",
  "Analizar archivo": "Analyse file",
  "Analizando...": "Analysing...",

  // Paso 2
  "{{n}} filas": "{{n}} rows",
  "{{n}} columnas": "{{n}} columns",
  "Mapeo propuesto por IA": "Mapping proposed by AI",
  "Preset «Exportación de Drivin»": "“Drivin export” preset",
  "Preset automático": "Automatic preset",
  "Generado por IA · verifique antes de actuar. Cada línea muestra su confianza; cambie lo que no corresponda.":
    "AI-generated · verify before acting. Each line shows its confidence; change whatever does not fit.",
  "Mapeo sin IA: se usó el preset y lo que usted eligió.": "Mapping without AI: the preset and your choices were used.",
  "Su usuario no tiene la asistencia IA; el mapeo lo propuso el preset.": "Your user does not have AI assistance; the preset proposed the mapping.",
  "La asistencia IA no está activada en esta instalación; el mapeo lo propuso el preset.":
    "AI assistance is not enabled in this installation; the preset proposed the mapping.",
  "La asistencia IA está desactivada para esta empresa; el mapeo lo propuso el preset.":
    "AI assistance is turned off for this company; the preset proposed the mapping.",
  "Se agotó el cupo diario de IA; el mapeo lo propuso el preset.": "The daily AI quota is spent; the preset proposed the mapping.",
  "El modelo no quiso proponer el mapeo; se usó el preset.": "The model declined to propose the mapping; the preset was used.",
  "La IA no respondió a tiempo o con un formato válido; se usó el preset.": "AI did not answer in time or in a valid format; the preset was used.",
  "Faltan campos obligatorios: {{fields}}. Elija una columna o un valor fijo.":
    "Required fields are missing: {{fields}}. Pick a column or a fixed value.",
  "{{n}} propuesta(s) de la IA se descartaron por no ser válidas; el preset completó esos campos.":
    "{{n}} AI proposal(s) were discarded as invalid; the preset filled those fields.",
  "Mapeo de columnas": "Column mapping",
  "Campo de TMS": "TMS field",
  "Columna del archivo": "File column",
  "Transformación": "Transform",
  "Valor fijo / si está vacío": "Fixed value / when blank",
  "Ejemplo": "Example",
  "Si falta, TMS lo genera": "If missing, TMS generates it",
  "Columna para {{field}}": "Column for {{field}}",
  "Transformación para {{field}}": "Transform for {{field}}",
  "Valor fijo para {{field}}": "Fixed value for {{field}}",
  "— Sin asignar —": "— Not mapped —",
  "— Ninguno —": "— None —",
  "Columnas del archivo que no se importan:": "File columns that are not imported:",
  "Lo que puede ver la IA de este archivo": "What AI can see of this file",
  "Encabezados, la forma de cada columna y hasta 5 ejemplos enmascarados. Nada más sale de TMS.":
    "Headers, each column's shape and up to 5 masked samples. Nothing else leaves TMS.",
  "Ver vista previa": "See preview",
  "Atrás": "Back",
  "Tal cual": "As is",
  "A mayúsculas": "Upper case",
  "Nombre propio": "Proper name",
  "Normalizar distrito": "Normalise district",
  "Inicio de la ventana («08:00-12:00»)": "Window start (“08:00-12:00”)",
  "Fin de la ventana («08:00-12:00»)": "Window end (“08:00-12:00”)",
  "Nombres (de nombre completo)": "Given names (from full name)",
  "Apellidos (de nombre completo)": "Surnames (from full name)",
  "Latitud de «lat, lng»": "Latitude of “lat, lng”",
  "Longitud de «lat, lng»": "Longitude of “lat, lng”",
  "Solo dígitos": "Digits only",
  "Toneladas → kg": "Tonnes → kg",
  "Gramos → kg": "Grams → kg",
  "Litros → m³": "Litres → m³",
  "cm³ → m³": "cm³ → m³",
  "Horas → minutos": "Hours → minutes",
  "Segundos → minutos": "Seconds → minutes",

  // Campos
  "Tipo de ubicación": "Location type",
  "Uso (origen / destino)": "Use (origin / destination)",
  "Distrito / comuna": "District / comuna",
  "Provincia / ciudad": "Province / city",
  "Departamento / región": "Department / region",
  "Código de zona": "Zone code",
  "Tiempo de servicio (min)": "Service time (min)",
  "Correo de contacto": "Contact email",
  "Patente / placa": "Licence plate",
  "Código de tipo de vehículo": "Vehicle type code",
  "Código de transportista": "Carrier code",
  "Capacidad (kg)": "Capacity (kg)",
  "Capacidad (m³)": "Capacity (m³)",
  "Capacidad (pallets)": "Capacity (pallets)",
  "Categoría de licencia": "Licence category",
  "Vencimiento de licencia": "Licence expiry",
  "Código de origen": "Origin code",
  "Código de destino": "Destination code",
  "Descripción del material": "Material description",
  "Unidad de medida": "Unit of measure",
  "Pallets de la línea": "Line pallets",

  // Problemas del mapeo
  "«{{field}}» es obligatorio: elija una columna o un valor fijo.": "“{{field}}” is required: pick a column or a fixed value.",
  "Se ignoró un campo que no existe en TMS.": "A field that does not exist in TMS was ignored.",
  "La columna «{{column}}» no está en el archivo.": "Column “{{column}}” is not in the file.",
  "«{{field}}» estaba asignado dos veces; se dejó el primero.": "“{{field}}” was mapped twice; the first one was kept.",
  "La transformación elegida no sirve para «{{field}}».": "The chosen transform does not fit “{{field}}”.",
  "El valor fijo de «{{field}}» no es válido.": "The fixed value of “{{field}}” is not valid.",
  "«{{field}}» falta: va junto con su pareja.": "“{{field}}” is missing: it goes together with its pair.",
  "La columna «{{column}}» alimenta varios campos: {{field}}.": "Column “{{column}}” feeds several fields: {{field}}.",
  "El archivo no trae código: TMS generará uno por fila (estable para este archivo).":
    "The file has no code: TMS will generate one per row (stable for this file).",
  "Sin código: se usará la patente como código del vehículo.": "No code: the plate will be used as the vehicle code.",
  "Sin código: se usará el número de documento como código del conductor.": "No code: the document number will be used as the driver code.",
  "Sin número de pedido: cada fila será un pedido.": "No order number: each row will be one order.",
  "Se descartó una propuesta de la IA para «{{field}}» que no era válida.": "An invalid AI proposal for “{{field}}” was discarded.",

  // Paso 3
  "Filtrar filas": "Filter rows",
  "Válidas": "Valid",
  "Advertencias": "Warnings",
  "{{with}} con coordenadas · {{to}} sin coordenadas con dirección · {{none}} sin dirección.":
    "{{with}} with coordinates · {{to}} without coordinates but with an address · {{none}} without an address.",
  "Las que no traen coordenadas se pueden geocodificar al terminar (lo dudoso queda para revisar, con ayuda de la IA).":
    "Those without coordinates can be geocoded when done (doubtful ones are left for review, with AI help).",
  "No hay geocodificador configurado: podrá ubicarlas luego desde Ubicaciones.":
    "No geocoder is configured: you can place them later from Locations.",
  "Geocodificar después de importar": "Geocode after importing",
  "La empresa tiene muchos registros: la búsqueda de duplicados por nombre revisó solo una parte. Los duplicados por código sí se detectan siempre al importar.":
    "The company has many records: the duplicate check by name only covered part of them. Duplicates by code are always caught on import.",
  "Vista previa de filas": "Row preview",
  "Seleccionar las filas de esta página": "Select the rows on this page",
  "Importar la fila {{n}}": "Import row {{n}}",
  "Corregir la fila {{n}}": "Fix row {{n}}",
  "+{{n}} más": "+{{n}} more",
  "Se geocodificará: {{query}}": "Will be geocoded: {{query}}",
  "Revalidar fila": "Re-check row",
  "No hay filas con este filtro.": "No rows match this filter.",
  "{{n}} de {{total}} filas seleccionadas": "{{n}} of {{total}} rows selected",
  "Importar {{n}} {{what}}": "Import {{n}} {{what}}",
  "¿Importar {{n}} {{what}}?": "Import {{n}} {{what}}?",
  "Cada registro se crea con las mismas reglas, auditoría y permisos que uno hecho a mano. Lo que ya exista se omite; volver a importar el mismo archivo no duplica nada.":
    "Each record is created with the same rules, audit and permissions as one made by hand. Whatever already exists is skipped; importing the same file again duplicates nothing.",

  // Problemas de fila
  "{{field}}: falta el dato.": "{{field}}: missing.",
  "{{field}}: el texto es demasiado largo.": "{{field}}: the text is too long.",
  "{{field}}: no es un número ({{detail}}).": "{{field}}: not a number ({{detail}}).",
  "{{field}}: no puede ser negativo.": "{{field}}: cannot be negative.",
  "{{field}}: se redondeó ({{detail}}).": "{{field}}: rounded ({{detail}}).",
  "{{field}}: separador ambiguo, se leyó {{detail}}. Verifique.": "{{field}}: ambiguous separator, read as {{detail}}. Check it.",
  "{{field}}: coordenada ilegible ({{detail}}).": "{{field}}: unreadable coordinate ({{detail}}).",
  "{{field}}: fuera de rango ({{detail}}).": "{{field}}: out of range ({{detail}}).",
  "{{field}}: la coordenada es 0, probablemente vacía.": "{{field}}: the coordinate is 0, probably empty.",
  "Latitud y longitud van juntas.": "Latitude and longitude go together.",
  "{{field}}: hora ilegible ({{detail}}).": "{{field}}: unreadable time ({{detail}}).",
  "{{field}}: ventana ilegible ({{detail}}); se espera «08:00-12:00».": "{{field}}: unreadable window ({{detail}}); “08:00-12:00” expected.",
  "{{field}}: fecha ilegible ({{detail}}); se espera día/mes/año.": "{{field}}: unreadable date ({{detail}}); day/month/year expected.",
  "{{field}}: teléfono con caracteres no válidos.": "{{field}}: the phone has invalid characters.",
  "{{field}}: no es un correo válido.": "{{field}}: not a valid email.",
  "{{field}}: valor no reconocido ({{detail}}).": "{{field}}: unrecognised value ({{detail}}).",
  "La ventana termina antes de empezar ({{detail}}).": "The window ends before it starts ({{detail}}).",
  "La ventana tiene inicio o fin, no ambos.": "The window has a start or an end, not both.",
  "{{field}}: «{{detail}}» no existe en sus maestros.": "{{field}}: “{{detail}}” does not exist in your master data.",
  "{{field}}: repetido en el archivo ({{detail}}).": "{{field}}: repeated in the file ({{detail}}).",
  "fila {{n}}": "row {{n}}",
  "Ya existe en TMS como {{detail}}: se omitirá.": "Already in TMS as {{detail}}: it will be skipped.",
  "Mismo nombre y dirección que {{detail}}: ¿es el mismo lugar?": "Same name and address as {{detail}}: is it the same place?",
  "Mismo nombre y dirección que otra fila ({{detail}}).": "Same name and address as another row ({{detail}}).",
  "Sin código en el archivo: se usará {{detail}}.": "No code in the file: {{detail}} will be used.",
  "La licencia ya venció ({{detail}}).": "The licence has expired ({{detail}}).",
  "Otra línea del pedido {{detail}} tiene errores.": "Another line of order {{detail}} has errors.",
  "{{field}}: {{detail}}": "{{field}}: {{detail}}",
  "No se pudo guardar ({{detail}}).": "Could not be saved ({{detail}}).",

  // Paso 4
  "Importando {{done}} de {{total}}...": "Importing {{done}} of {{total}}...",
  "Por lotes de {{n}} filas. Si se corta, vuelva a importar el mismo archivo: lo ya creado se omite.":
    "In batches of {{n}} rows. If it stops, import the same file again: whatever was created is skipped.",
  "Creados": "Created",
  "Ya existían (omitidos)": "Already existed (skipped)",
  "Con error": "With errors",
  "{{n}} ubicaciones se crearon sin coordenadas.": "{{n}} locations were created without coordinates.",
  "Geocodifíquelas ahora o más tarde desde Ubicaciones.": "Geocode them now or later from Locations.",
  "Ubíquelas desde Ubicaciones cuando haya un geocodificador.": "Place them from Locations once a geocoder is available.",
  "Geocodificar ahora": "Geocode now",
  "Filas no importadas": "Rows not imported",
  "Descargar errores (.xlsx)": "Download errors (.xlsx)",
  "Todo lo seleccionado quedó en TMS.": "Everything selected is now in TMS.",
  "Importación terminada": "Import finished",
  "{{n}} creados": "{{n}} created",
};
