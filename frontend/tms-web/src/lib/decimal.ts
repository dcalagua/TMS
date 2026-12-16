/**
 * Aritmética decimal exacta para las pocas cuentas de dinero que el navegador todavía hace (F-10):
 * una suma que se enseña al lado del total de un documento, el impuesto que un botón propone, los
 * totales de las filas que el usuario filtró. El valor es un entero `bigint` de unidades a una
 * escala (`12345n` a escala 2 es 123,45), nunca un número binario en coma flotante: 0,1 + 0,2 da
 * 0,3 y no 0,30000000000000004.
 *
 * La entrada es la forma canónica de un decimal ("1234.50", la del backend y la de un `<input>`).
 * Un `number` entra por `String(n)`, que es el decimal más corto que lo representa, es decir, el que
 * escribió la persona o mandó el servidor. Los totales que se guardan los sigue calculando la base.
 */

export interface Decimal {
  /** El valor sin la coma: 123,45 es `12345n`. */
  readonly units: bigint;
  /** Cuántas de esas cifras son decimales. */
  readonly scale: number;
}

const CANONICAL = /^([-+])?(\d+)(?:\.(\d*))?(?:[eE]([-+]?\d+))?$/;

const pow10 = (exponent: number): bigint => 10n ** BigInt(exponent);

/** Un decimal desde su texto canónico o desde un `number` finito; `null` si no lo es. */
export function parseDecimal(value: string | number | null | undefined): Decimal | null {
  if (value === null || value === undefined) return null;
  if (typeof value === "number" && !Number.isFinite(value)) return null;
  const match = CANONICAL.exec(typeof value === "number" ? String(value) : value.trim());
  if (!match) return null;
  const fraction = match[3] ?? "";
  const exponent = Number(match[4] ?? 0);
  let units = BigInt(`${match[2]}${fraction}`);
  let scale = fraction.length - exponent;
  if (scale < 0) {
    units *= pow10(-scale);
    scale = 0;
  }
  return { units: match[1] === "-" ? -units : units, scale };
}

function rescale(value: Decimal, scale: number): Decimal {
  return scale <= value.scale ? value : { units: value.units * pow10(scale - value.scale), scale };
}

export function addDecimal(a: Decimal, b: Decimal): Decimal {
  const scale = Math.max(a.scale, b.scale);
  return { units: rescale(a, scale).units + rescale(b, scale).units, scale };
}

export function subtractDecimal(a: Decimal, b: Decimal): Decimal {
  return addDecimal(a, { units: -b.units, scale: b.scale });
}

export function multiplyDecimal(a: Decimal, b: Decimal): Decimal {
  return { units: a.units * b.units, scale: a.scale + b.scale };
}

/** Un porcentaje de `value`: `value × rate / 100`, sin redondear. */
export function percentOf(value: Decimal, rate: Decimal): Decimal {
  const product = multiplyDecimal(value, rate);
  return { units: product.units, scale: product.scale + 2 };
}

/** Redondeo a `decimals` lejos del cero en el medio, como `RoundingMode.HALF_UP` en Java. */
export function roundDecimalHalfUp(value: Decimal, decimals: number): Decimal {
  if (value.scale <= decimals) return rescale(value, decimals);
  const divisor = pow10(value.scale - decimals);
  const magnitude = value.units < 0n ? -value.units : value.units;
  let quotient = magnitude / divisor;
  if ((magnitude % divisor) * 2n >= divisor) quotient += 1n;
  return { units: value.units < 0n ? -quotient : quotient, scale: decimals };
}

/** La suma exacta de los valores que se pueden leer; `null` si ninguno se puede. */
export function sumDecimals(values: Iterable<string | number | null | undefined>): Decimal | null {
  let total: Decimal | null = null;
  for (const value of values) {
    const parsed = parseDecimal(value);
    if (parsed) total = total ? addDecimal(total, parsed) : parsed;
  }
  return total;
}

export function compareDecimal(a: Decimal, b: Decimal): number {
  const scale = Math.max(a.scale, b.scale);
  const left = rescale(a, scale).units;
  const right = rescale(b, scale).units;
  if (left === right) return 0;
  return left < right ? -1 : 1;
}

export function absDecimal(value: Decimal): Decimal {
  return value.units < 0n ? { units: -value.units, scale: value.scale } : value;
}

/** El texto canónico, con todas sus decimales: `{12345n, 2}` → "123.45". Es lo que va a un `<input>`. */
export function decimalToString(value: Decimal): string {
  const negative = value.units < 0n;
  const digits = (negative ? -value.units : value.units).toString().padStart(value.scale + 1, "0");
  const whole = digits.slice(0, digits.length - value.scale);
  const fraction = value.scale > 0 ? `.${digits.slice(digits.length - value.scale)}` : "";
  return `${negative ? "-" : ""}${whole}${fraction}`;
}

/**
 * De vuelta a `number`, para los tipos de la API que ya lo son. El número es el `double` más cercano
 * al decimal exacto, así que al pintarlo con `formatMoney` se lee la cifra correcta.
 */
export function decimalToNumber(value: Decimal): number {
  return Number(decimalToString(value));
}

/**
 * El texto con que se rellena un `<input>` de importe: canónico (punto decimal), con `decimals`
 * cifras y redondeo HALF_UP, sin `toFixed`. Vacío si no hay valor.
 */
export function toDecimalInput(value: number | null | undefined, decimals = 2): string {
  const parsed = parseDecimal(value);
  return parsed ? decimalToString(roundDecimalHalfUp(parsed, decimals)) : "";
}

/** `a + b` sin coma flotante, para acumular importes que ya llegaron como `number`. */
export function addMoney(a: number, b: number): number {
  const left = parseDecimal(a);
  const right = parseDecimal(b);
  if (!left || !right) return a + b;
  return decimalToNumber(addDecimal(left, right));
}

/** `a − b` sin coma flotante: lo que falta de un importe después de un cobro. */
export function subtractMoney(a: number, b: number): number {
  const left = parseDecimal(a);
  const right = parseDecimal(b);
  if (!left || !right) return a - b;
  return decimalToNumber(subtractDecimal(left, right));
}
