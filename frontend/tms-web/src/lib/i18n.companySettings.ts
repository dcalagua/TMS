// ── Configuración › Empresa: país con bandera y prefijos por defecto ──
// Su propio mapa, fundido en `i18n.en.ts`. La clave sigue siendo el texto en español.
export const EN_COMPANY_SETTINGS: Record<string, string> = {
  "Los prefijos por defecto van delante del correlativo: «TO-» produce TO-00000001.":
    "Default prefixes go in front of the sequence: “TO-” produces TO-00000001.",
  "Prefijo por defecto de pedidos": "Default order prefix",
  "Prefijo por defecto de envíos": "Default shipment prefix",
  "Se usa cuando el pedido no trae tipo. Los pedidos del ERP llevan el prefijo de su tipo (Maestros › Tipos de pedido) y conservan su número de ERP como referencia.":
    "Used when the order carries no type. ERP orders take their type's prefix (Master data › Order types) and keep their ERP number as a reference.",
  "Se usa para orígenes sin prefijo propio. Cada almacén u origen puede tener su prefijo y su numeración en":
    "Used for origins without a prefix of their own. Each warehouse or origin can have its own prefix and numbering in",
  "Maestros › Orígenes": "Master data › Origins",
  "Se aplica a una fila de importación que deje el país en blanco y, si no hay país fiscal, al régimen de impuestos.":
    "Applies to an import row that leaves the country blank and, when there is no fiscal country, to the tax regime.",
  "Elige un país de la lista": "Choose a country from the list",
  "Ningún país coincide": "No country matches",
  "Por defecto": "Default",
};
