import { getLang } from "./i18n";

/**
 * Formato regional, construido sobre `Intl` para que el navegador sea el dueño de las reglas
 * en vez de que el código arrastre sus propios separadores y patrones de fecha.
 *
 * Aquí solo pasa la *presentación*. Los valores que van al backend conservan su forma
 * canónica: una fecha ISO sigue siendo ISO y un decimal sigue siendo punto decimal.
 */

const EMPTY = "-";

const LOCALES: Record<string, string> = { es: "es-ES", en: "en-GB" };

/** El locale BCP-47 del idioma activo de la interfaz. */
export const localeFor = (lang = getLang()): string => LOCALES[lang] ?? "es-ES";

/** Acepta tanto un instante ISO como un `yyyy-mm-dd` pelado, que es lo que el backend usa
 * para las fechas de plan. Una fecha pelada se lee en hora local para que no salte de día
 * al cruzar zonas horarias. */
function parseDate(value: string): Date | null {
  const bare = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  const date = bare
    ? new Date(Number(bare[1]), Number(bare[2]) - 1, Number(bare[3]))
    : new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

function asDate(value: string | Date | null | undefined): Date | null {
  if (!value) return null;
  return value instanceof Date ? value : parseDate(value);
}

export function fmtDate(value: string | Date | null | undefined): string {
  const date = asDate(value);
  return date ? new Intl.DateTimeFormat(localeFor(), { dateStyle: "medium" }).format(date) : EMPTY;
}

export function fmtDateTime(value: string | Date | null | undefined): string {
  const date = asDate(value);
  return date
    ? new Intl.DateTimeFormat(localeFor(), { dateStyle: "medium", timeStyle: "short" }).format(date)
    : EMPTY;
}

/**
 * Solo la hora, para una pantalla cuya fecha ya se dice una vez arriba: una fila de la torre
 * de control que pone "14:00" en lugar de "21 ago 2026, 14:00" once veces en la misma columna.
 *
 * Se pinta en la zona horaria del *navegador*, como cualquier otro instante del producto. Eso
 * es lo correcto para un operador sentado en la zona del propio depósito, y conviene saberlo
 * cuando no lo está: el valor que viaja lleva su offset, y el backend ya hizo la única
 * conversión que decide un hecho de negocio (a qué día pertenece una ventana de servicio).
 */
export function fmtTime(value: string | Date | null | undefined): string {
  const date = asDate(value);
  return date ? new Intl.DateTimeFormat(localeFor(), { timeStyle: "short" }).format(date) : EMPTY;
}

export function fmtNumber(
  value: number | null | undefined,
  options: Intl.NumberFormatOptions = {},
): string {
  if (value === null || value === undefined || Number.isNaN(value)) return EMPTY;
  return new Intl.NumberFormat(localeFor(), options).format(value);
}

/** Un conteo simple: pallets, pedidos, paradas. Sin decimales. */
export const fmtQuantity = (value: number | null | undefined): string =>
  fmtNumber(value, { maximumFractionDigits: 0 });

export const fmtDecimal = (value: number | null | undefined, fractionDigits = 2): string =>
  fmtNumber(value, { minimumFractionDigits: 0, maximumFractionDigits: fractionDigits });

export const fmtWeightKg = (value: number | null | undefined): string =>
  fmtNumber(value, { style: "unit", unit: "kilogram", unitDisplay: "short", maximumFractionDigits: 2 });

/** `Intl` no tiene una unidad `cubic-meter` sancionada (ECMA-402 lista un set fijo), así que
 * se localiza el número y se le añade el símbolo SI, idéntico en los dos idiomas del producto. */
export function fmtVolumeM3(value: number | null | undefined): string {
  const amount = fmtNumber(value, { maximumFractionDigits: 2 });
  return amount === EMPTY ? EMPTY : `${amount} m³`;
}

/** Superficie de piso en m² (geometría de carga, V62). Mismo criterio que `fmtVolumeM3`. */
export function fmtAreaM2(value: number | null | undefined): string {
  const amount = fmtNumber(value, { maximumFractionDigits: 2 });
  return amount === EMPTY ? EMPTY : `${amount} m²`;
}

/** Una longitud en metros: el alto de una pila, el de un vehículo. Dos decimales bastan. */
export function fmtMetres(value: number | null | undefined): string {
  const amount = fmtNumber(value, { maximumFractionDigits: 2 });
  return amount === EMPTY ? EMPTY : `${amount} m`;
}

/** `value` es un porcentaje ya expresado 0-100, como reporta el backend el uso de capacidad. */
export function fmtPercent(value: number | null | undefined, fractionDigits = 0): string {
  if (value === null || value === undefined || Number.isNaN(value)) return EMPTY;
  return new Intl.NumberFormat(localeFor(), { style: "percent", maximumFractionDigits: fractionDigits })
    .format(value / 100);
}

/** Lo que `formatMoney` deja ajustar. La moneda no está aquí: la pone siempre el dato. */
export interface MoneyFormatOptions {
  /** Signo explícito, para una diferencia o una corrección: «+5,00 PEN», «-20,00 PEN»; el cero va sin signo. */
  signed?: boolean;
  /** Más decimales que los de la moneda, para un costo unitario bajo el céntimo (el costo por kg). */
  maximumFractionDigits?: number;
}

const ISO_CURRENCY = /^[A-Z]{3}$/;
const DECIMAL_TEXT = /^[-+]?\d+(\.\d+)?$/;
const MONEY_FORMATS = new Map<string, Intl.NumberFormat>();

function moneyFormat(currency: string | null, options: MoneyFormatOptions): Intl.NumberFormat {
  const locale = localeFor();
  const maxDigits = options.maximumFractionDigits;
  const key = `${locale}|${currency ?? ""}|${options.signed ? "signed" : ""}|${maxDigits ?? ""}`;
  let format = MONEY_FORMATS.get(key);
  if (!format) {
    // "negative" y no "auto": lo que redondea a cero (-0,004, o un -0) no se pinta «-0,00».
    const settings: Intl.NumberFormatOptions = { signDisplay: options.signed ? "exceptZero" : "negative" };
    if (currency) {
      // Los decimales por defecto son los de la moneda (ISO 4217): 2 en PEN y USD, 0 en CLP.
      settings.style = "currency";
      settings.currency = currency;
      if (maxDigits !== undefined) settings.maximumFractionDigits = maxDigits;
    } else {
      // Sin moneda no hay decimales que heredar: los de un importe.
      settings.maximumFractionDigits = maxDigits ?? 2;
      settings.minimumFractionDigits = Math.min(2, settings.maximumFractionDigits);
    }
    try {
      format = new Intl.NumberFormat(locale, settings);
    } catch {
      // Un motor anterior a Intl.NumberFormat v3 (Firefox < 116) no conoce "negative": el signo de siempre.
      format = new Intl.NumberFormat(locale, { ...settings, signDisplay: options.signed ? "exceptZero" : "auto" });
    }
    MONEY_FORMATS.set(key, format);
  }
  return format;
}

/**
 * **El** formateador de dinero de la suite (lineamiento F-10): todo importe que se ve pasa por aquí,
 * y ninguna pantalla arma el suyo con `toFixed` ni pega la moneda a mano.
 *
 * - **Moneda explícita, la del dato.** Un tarifario, una factura, un costo llevan la suya. No hay
 *   moneda por defecto: TMS opera en varios países (ADR-027) y suponer una pintaría soles en una
 *   factura en dólares. Sin moneda válida (tres letras ISO 4217) se pinta el número solo, nunca una
 *   moneda inventada.
 * - **`Intl.NumberFormat`.** Separadores, símbolo, posición y decimales de la moneda los decide el
 *   navegador para el idioma de la interfaz.
 * - **Sin cuentas en coma flotante.** Aquí no se redondea, ni se multiplica, ni se cambia el signo:
 *   el valor se entrega tal cual a `Intl`. Un decimal en texto ("1234.50", el de un formulario o el
 *   de `lib/decimal`) se pinta exacto, sin pasar por `number`. Los totales los calcula la base.
 */
export function formatMoney(
  value: number | string | null | undefined,
  currency: string | null | undefined,
  options: MoneyFormatOptions = {},
): string {
  if (value === null || value === undefined) return EMPTY;
  let amount: number | `${number}`;
  if (typeof value === "string") {
    const text = value.trim();
    if (!DECIMAL_TEXT.test(text)) return EMPTY;
    amount = text as `${number}`;
  } else {
    if (!Number.isFinite(value)) return EMPTY;
    amount = value;
  }
  const code = currency?.trim().toUpperCase() ?? "";
  if (!ISO_CURRENCY.test(code)) return moneyFormat(null, options).format(amount);
  try {
    return moneyFormat(code, options).format(amount);
  } catch {
    // Un código bien formado que el motor no reconoce: el número, y el código tal como vino.
    return `${moneyFormat(null, options).format(amount)} ${code}`;
  }
}

/** Distancia en kilómetros, con el símbolo pegado al número localizado. */
export function fmtKm(value: number | null | undefined): string {
  const amount = fmtNumber(value, { maximumFractionDigits: 1 });
  return amount === EMPTY ? EMPTY : `${amount} km`;
}

/** Duración en minutos → "2 h 15 min" / "45 min". */
export function fmtMinutes(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return EMPTY;
  const total = Math.round(value);
  const h = Math.floor(total / 60);
  const m = total % 60;
  if (h === 0) return `${m} min`;
  return m === 0 ? `${h} h` : `${h} h ${m} min`;
}

/** El `yyyy-mm-dd` que esperan los endpoints con fecha de servicio o de plan. */
export function toIsoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** Hoy en el formato que espera un `<input type="date">` y los filtros de fecha. */
export const today = (): string => toIsoDate(new Date());

/** «123,45 kg CO₂e»; arriba de una tonelada, en toneladas. */
export function fmtCo2e(kg: number | null | undefined): string {
  if (kg === null || kg === undefined) return "—";
  return kg >= 1000 ? `${fmtDecimal(kg / 1000, 2)} t CO₂e` : `${fmtDecimal(kg, 2)} kg CO₂e`;
}
