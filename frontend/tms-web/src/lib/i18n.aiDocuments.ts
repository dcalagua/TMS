// ── IA-2 lector de documentos e IA-5 normalización de direcciones (ADR-035, adenda) ──
// Su propio mapa, como los demás módulos recientes; `i18n.ts` solo lo funde. La clave es el español.
export const EN_AI_DOCUMENTS: Record<string, string> = {
  // Botones y panel
  "Leer con IA": "Read with AI",
  "Leer cargo con IA": "Read signed copy with AI",
  "Verificar guía con IA": "Check guide with AI",
  "Leer otro documento": "Read another document",
  "Usar estos datos": "Use these values",
  "Confirmar con estos datos": "Confirm with these values",
  "Lectura con IA · {{type}}": "AI reading · {{type}}",
  "La IA propone los datos; usted los revisa. Nada se guarda desde aquí.":
    "AI proposes the values; you review them. Nothing is saved from here.",
  "Datos leídos del documento": "Values read from the document",
  "Leyendo el documento...": "Reading the document...",
  "Campo": "Field",
  "Valor leído": "Value read",
  "Confianza": "Confidence",
  "Revisar · {{value}} %": "Check · {{value}} %",
  "Líneas leídas": "Lines read",
  "Observaciones de la IA": "AI remarks",
  "Generado por IA · verifique antes de guardar": "AI-generated · verify before saving",
  "Verificaciones": "Checks",
  "Verificaciones con TMS": "Checks against TMS",
  "Verificaciones con TMS · {{count}} por revisar": "Checks against TMS · {{count}} to review",
  "Las verificaciones las hace TMS con reglas y con sus propios datos, no la IA.":
    "Checks are made by TMS with rules and its own data, not by the AI.",
  "No parece el documento esperado. Revise que subió el archivo correcto.":
    "This does not look like the expected document. Check you uploaded the right file.",
  "El archivo supera 10 MB. Envíe una foto o un PDF más liviano.":
    "The file exceeds 10 MB. Send a lighter photo or PDF.",
  "Suba la foto o el PDF de la factura y la IA propondrá los datos.":
    "Upload the invoice photo or PDF and AI will propose the values.",
  "Datos propuestos por la IA a partir del documento: revíselos antes de registrar.":
    "Values proposed by AI from the document: review them before registering.",

  // Tipos de documento
  "Factura del transportista": "Carrier invoice",
  "Cargo firmado": "Signed copy",

  // Campos
  "RUC del emisor": "Issuer tax id",
  "Comprobante que corrige": "Document it corrects",
  "Fecha de emisión": "Issue date",
  "Tasa de impuesto (%)": "Tax rate (%)",
  "Importe del impuesto": "Tax amount",
  "Menciona detracción": "Mentions SPOT detraction",
  "Detracción (%)": "Detraction (%)",
  "Importe de la detracción": "Detraction amount",
  "Menciona retención": "Mentions withholding",
  "Importe de la retención": "Withholding amount",
  "Código del comprobante": "Document code",
  "Clave de acceso / autorización": "Access key / authorisation",
  "Inicio del traslado": "Transport start",
  "Fin del traslado": "Transport end",
  "RUC del transportista": "Carrier tax id",
  "Punto de llegada": "Destination",
  "Identificación del destinatario": "Recipient id",
  "Motivo del traslado": "Transfer reason",
  "Firmado": "Signed",
  "Sellado": "Stamped",
  "Fecha de recepción": "Receipt date",
  "Hora de recepción": "Receipt time",
  "Observaciones del receptor": "Receiver remarks",

  // Cruces
  "{{field}} {{doc}}: dígito verificador válido.": "{{field}} {{doc}}: valid check digit.",
  "{{field}} {{doc}} no es válido: el dígito verificador no coincide.":
    "{{field}} {{doc}} is not valid: the check digit does not match.",
  "El RUC {{doc}} es del transportista {{tms}}.": "Tax id {{doc}} belongs to carrier {{tms}}.",
  "Ningún transportista registrado tiene el RUC {{doc}}.": "No registered carrier has tax id {{doc}}.",
  "El RUC del documento es el del transportista elegido.": "The document's tax id is the chosen carrier's.",
  "El RUC del documento ({{doc}}) no es el del transportista elegido ({{tms}}).":
    "The document's tax id ({{doc}}) is not the chosen carrier's ({{tms}}).",
  "El número {{doc}} tiene el formato del país.": "Number {{doc}} has the country's format.",
  "El número {{doc}} no tiene el formato del país (p. ej. {{tms}}).":
    "Number {{doc}} does not have the country's format (e.g. {{tms}}).",
  "Subtotal más impuesto da el total ({{doc}}).": "Subtotal plus tax equals the total ({{doc}}).",
  "El total del documento ({{doc}}) no es subtotal más impuesto ({{tms}}).":
    "The document total ({{doc}}) is not subtotal plus tax ({{tms}}).",
  "La tasa de {{doc}} % está admitida por el régimen fiscal.": "The {{doc}} % rate is allowed by the tax regime.",
  "La tasa de {{doc}} % no es una de las admitidas por el régimen fiscal ({{tms}}).":
    "The {{doc}} % rate is not one the tax regime allows ({{tms}}).",
  "El documento menciona detracción (SPOT): {{doc}}. TMS la calculará al registrar.":
    "The document mentions a SPOT detraction: {{doc}}. TMS will compute it on registration.",
  "El documento menciona detracción (SPOT). TMS la calculará al registrar.":
    "The document mentions a SPOT detraction. TMS will compute it on registration.",
  "El documento menciona una retención: {{doc}}.": "The document mentions a withholding: {{doc}}.",
  "El documento menciona una retención.": "The document mentions a withholding.",
  "Línea {{n}}: el envío {{tms}} existe en TMS.": "Line {{n}}: shipment {{tms}} exists in TMS.",
  "Línea {{n}}: no hay ningún envío {{doc}} en TMS.": "Line {{n}}: there is no shipment {{doc}} in TMS.",
  "Línea {{n}}: el envío {{doc}} es de otro transportista ({{tms}}).":
    "Line {{n}}: shipment {{doc}} belongs to another carrier ({{tms}}).",
  "Las líneas suman {{tms}} y el subtotal es {{doc}}.": "The lines add up to {{tms}} and the subtotal is {{doc}}.",
  "{{field}}: no tiene la forma que exige el país.": "{{field}}: not in the shape the country requires.",
  "La clave de acceso tiene un dígito verificador válido.": "The access key has a valid check digit.",
  "La clave de acceso está mal leída o mal escrita: el dígito verificador no coincide.":
    "The access key was misread or mistyped: the check digit does not match.",
  "La clave de acceso es de una guía de remisión.": "The access key is a remission guide's.",
  "La clave de acceso es de un comprobante tipo {{doc}}, no de una guía de remisión ({{tms}}).":
    "The access key is for a type {{doc}} document, not a remission guide ({{tms}}).",
  "El RUC del emisor coincide con la clave de acceso.": "The issuer's tax id matches the access key.",
  "El RUC del emisor ({{doc}}) no es el de la clave de acceso ({{tms}}).":
    "The issuer's tax id ({{doc}}) is not the access key's ({{tms}}).",
  "El número coincide con la clave de acceso.": "The number matches the access key.",
  "El número {{doc}} no es el de la clave de acceso ({{tms}}).": "Number {{doc}} is not the access key's ({{tms}}).",
  "La fecha de emisión coincide con la clave de acceso.": "The issue date matches the access key.",
  "La fecha de emisión ({{doc}}) no es la de la clave de acceso ({{tms}}).":
    "The issue date ({{doc}}) is not the access key's ({{tms}}).",
  "La placa {{doc}} es la del viaje.": "Plate {{doc}} is the trip's.",
  "La placa del documento ({{doc}}) no coincide con la del viaje ({{tms}}).":
    "The document's plate ({{doc}}) does not match the trip's ({{tms}}).",
  "El transportista del documento es el del viaje.": "The document's carrier is the trip's.",
  "El transportista del documento ({{doc}}) no es el del viaje ({{tms}}).":
    "The document's carrier ({{doc}}) is not the trip's ({{tms}}).",
  "El ERP registró este documento ({{tms}}).": "The ERP registered this document ({{tms}}).",
  "El ERP no registró ningún documento {{doc}} aquí.": "The ERP registered no document {{doc}} here.",
  "La clave de acceso": "The access key",
  "La placa": "The plate",
  "El RUC del transportista": "The carrier's tax id",
  "El RUC del emisor": "The issuer's tax id",
  "La fecha de emisión": "The issue date",
  "La fecha de inicio del traslado": "The transport start date",
  "{{what}} coincide con la copia del ERP.": "{{what}} matches the ERP's copy.",
  "{{what}} del papel ({{doc}}) no coincide con la copia del ERP ({{tms}}).":
    "{{what}} on paper ({{doc}}) does not match the ERP's copy ({{tms}}).",
  "El cargo es del documento {{tms}}.": "The signed copy is of document {{tms}}.",
  "El cargo es del documento {{doc}}, no de {{tms}}.": "The signed copy is of document {{doc}}, not {{tms}}.",
  "Tiene la firma del receptor.": "It has the receiver's signature.",
  "No se ve la firma del receptor.": "The receiver's signature is not visible.",
  "Tiene el sello del receptor.": "It has the receiver's stamp.",
  "No se ve un sello del receptor.": "No receiver stamp is visible.",
  "La fecha de recepción ({{doc}}) es posterior a hoy.": "The receipt date ({{doc}}) is after today.",
  "La fecha de recepción ({{doc}}) es anterior al despacho ({{tms}}).":
    "The receipt date ({{doc}}) is before dispatch ({{tms}}).",
  "La fecha coincide con la que reportó el transportista.": "The date matches the one the carrier reported.",
  "La fecha de recepción ({{doc}}) no es la que reportó el transportista ({{tms}}).":
    "The receipt date ({{doc}}) is not the one the carrier reported ({{tms}}).",

  // Estados
  "La asistencia IA no está activada en esta instalación.": "AI assistance is not enabled in this installation.",
  "La asistencia IA está activada pero falta configurar el proveedor.":
    "AI assistance is enabled but the provider is not configured.",
  "La asistencia IA está desactivada para esta empresa (Configuración de la empresa).":
    "AI assistance is off for this company (Company settings).",
  "El modelo no quiso leer este documento. Complete los datos a mano.":
    "The model declined to read this document. Enter the values by hand.",
  "La IA no pudo leer el documento. Pruebe con una foto más nítida o complete los datos a mano.":
    "AI could not read the document. Try a sharper photo or enter the values by hand.",
  "La IA está desactivada para esta empresa. Un administrador puede activarla en Configuración de la empresa.":
    "AI is off for this company. An administrator can turn it on in Company settings.",
  "La IA está activada pero falta configurar el proveedor.": "AI is enabled but the provider is not configured.",
  "Comprobando si la IA está disponible...": "Checking whether AI is available...",

  // Observación del cargo
  "Cargo leído con IA": "Signed copy read with AI",
  "firmado": "signed",
  "sin firma visible": "no visible signature",
  "con sello": "stamped",
  "sin sello": "no stamp",
  "recibió {{name}}": "received by {{name}}",
  "el {{date}}{{time}}": "on {{date}}{{time}}",
  "obs.: {{text}}": "remarks: {{text}}",

  // IA-5 direcciones
  "Dirección normalizada por IA": "Address normalised by AI",
  "Encontrada gracias a la normalización": "Found thanks to normalisation",
  "Antes": "Before",
  "Después": "After",
  "Usar dirección normalizada": "Use normalised address",
  "Reintentar las ambiguas con la dirección normalizada por IA": "Retry ambiguous ones with the AI-normalised address",
  "La IA propone; nada se guarda hasta que pulse «Aplicar» en cada fila.":
    "AI proposes; nothing is saved until you press «Apply» on each row.",
  "IA: normalizando la dirección...": "AI: normalising the address...",
  "IA: no se pudo normalizar.": "AI: could not normalise.",
  "IA: ubicación aplicada.": "AI: location applied.",
  "IA: tampoco se encontró con la dirección normalizada.": "AI: not found with the normalised address either.",
  "IA: «{{line}}»": "AI: «{{line}}»",
  "sin cambios": "unchanged",
  "No se pudo aplicar la ubicación. Inténtalo de nuevo.": "Could not apply the location. Try again.",
};
