import { describe, expect, it } from "vitest";
import { formatMoney } from "./locale";

/** El espacio que `Intl` pone entre la cifra y la moneda es duro (U+00A0): no se parte la línea. */
const NBSP = " ";

describe("formatMoney, el único formateador de dinero (F-10)", () => {
  it("pinta la moneda del dato con Intl.NumberFormat y sus decimales", () => {
    expect(formatMoney(1234.5, "PEN")).toBe(`1234,50${NBSP}PEN`);
    expect(formatMoney(12345.5, "PEN")).toBe(`12.345,50${NBSP}PEN`);
    expect(formatMoney(0, "USD")).toBe(`0,00${NBSP}US$`);
    // Los decimales son los de la moneda (ISO 4217), no un toFixed(2) para todas.
    expect(formatMoney(1234.5, "CLP")).toBe(`1235${NBSP}CLP`);
  });

  it("normaliza el código, y sin moneda válida pinta el número solo: nunca una inventada", () => {
    expect(formatMoney(10, " pen ")).toBe(`10,00${NBSP}PEN`);
    expect(formatMoney(10, null)).toBe("10,00");
    expect(formatMoney(10, "")).toBe("10,00");
    expect(formatMoney(10, "SOLES")).toBe("10,00");
  });

  it("un decimal en texto se pinta exacto, sin pasar por number", () => {
    expect(formatMoney("0.30", "PEN")).toBe(`0,30${NBSP}PEN`);
    expect(formatMoney("12345678901234567.89", "PEN")).toBe(`12.345.678.901.234.567,89${NBSP}PEN`);
    expect(formatMoney("1.5e3", "PEN")).toBe("-");
    expect(formatMoney("abc", "PEN")).toBe("-");
  });

  it("sin cifra no hay importe", () => {
    expect(formatMoney(null, "PEN")).toBe("-");
    expect(formatMoney(undefined, "PEN")).toBe("-");
    expect(formatMoney(Number.NaN, "PEN")).toBe("-");
  });

  it("el signo explícito lo pone Intl: más, menos y el cero sin signo", () => {
    expect(formatMoney(5, "PEN", { signed: true })).toBe(`+5,00${NBSP}PEN`);
    expect(formatMoney(-50, "PEN", { signed: true })).toBe(`-50,00${NBSP}PEN`);
    expect(formatMoney(0, "PEN", { signed: true })).toBe(`0,00${NBSP}PEN`);
  });

  it("PEN: dos decimales, separador de miles desde las cinco cifras, código detrás", () => {
    expect(formatMoney(1234.5, "PEN")).toBe(`1234,50${NBSP}PEN`);
    expect(formatMoney(1234567.891, "PEN")).toBe(`1.234.567,89${NBSP}PEN`);
    expect(formatMoney(0.5, "PEN")).toBe(`0,50${NBSP}PEN`);
    expect(formatMoney("1500", "PEN")).toBe(`1500,00${NBSP}PEN`);
  });

  it("USD: la misma cifra con el símbolo de la moneda, sin convertir nada", () => {
    expect(formatMoney(1234.5, "USD")).toBe(`1234,50${NBSP}US$`);
    expect(formatMoney(1234567.891, "USD")).toBe(`1.234.567,89${NBSP}US$`);
    expect(formatMoney(0.5, "usd")).toBe(`0,50${NBSP}US$`);
    // La moneda decide, no el valor: el mismo número en PEN y en USD son dos importes distintos.
    expect(formatMoney(100, "PEN")).not.toBe(formatMoney(100, "USD"));
  });

  it("negativos: el signo menos lo pone Intl, en PEN y en USD", () => {
    expect(formatMoney(-1234.5, "PEN")).toBe(`-1234,50${NBSP}PEN`);
    expect(formatMoney(-1234.5, "USD")).toBe(`-1234,50${NBSP}US$`);
    expect(formatMoney("-0.30", "PEN")).toBe(`-0,30${NBSP}PEN`);
    expect(formatMoney(-50, "USD", { signed: true })).toBe(`-50,00${NBSP}US$`);
  });

  it("un negativo que redondea a cero no se pinta «-0,00»", () => {
    expect(formatMoney(-0.004, "PEN")).toBe(`0,00${NBSP}PEN`);
    expect(formatMoney("-0.004", "PEN")).toBe(`0,00${NBSP}PEN`);
    expect(formatMoney(-0, "USD")).toBe(`0,00${NBSP}US$`);
    expect(formatMoney(-0.004, "PEN", { signed: true })).toBe(`0,00${NBSP}PEN`);
  });

  it("redondeo a los decimales de la moneda: el medio, lejos del cero (HALF_UP, como el backend)", () => {
    // number y texto redondean igual; el texto, además, sin pasar por coma flotante.
    expect(formatMoney(2.345, "PEN")).toBe(`2,35${NBSP}PEN`);
    expect(formatMoney("2.345", "PEN")).toBe(`2,35${NBSP}PEN`);
    expect(formatMoney(2.344, "PEN")).toBe(`2,34${NBSP}PEN`);
    expect(formatMoney(1.005, "PEN")).toBe(`1,01${NBSP}PEN`);
    expect(formatMoney(0.125, "USD")).toBe(`0,13${NBSP}US$`);
    expect(formatMoney(0.995, "USD")).toBe(`1,00${NBSP}US$`);
    expect(formatMoney("999999.995", "USD")).toBe(`1.000.000,00${NBSP}US$`);
    // Los negativos, simétricos: -2,345 es -2,35, no -2,34.
    expect(formatMoney(-2.345, "PEN")).toBe(`-2,35${NBSP}PEN`);
    expect(formatMoney("-2.345", "USD")).toBe(`-2,35${NBSP}US$`);
  });

  it("un costo unitario puede llevar más decimales que la moneda", () => {
    expect(formatMoney(0.01234, "PEN", { maximumFractionDigits: 4 })).toBe(`0,0123${NBSP}PEN`);
    expect(formatMoney(2, "PEN", { maximumFractionDigits: 4 })).toBe(`2,00${NBSP}PEN`);
  });
});

/**
 * La guarda: el lineamiento se cumple solo mientras nadie vuelva a pintar dinero a mano. Recorre el
 * código fuente (no las pruebas) y falla con el archivo y la línea de lo que se coló.
 */
const SOURCES = import.meta.glob(["../**/*.ts", "../**/*.tsx", "!../**/*.test.*"], {
  query: "?raw", import: "default", eager: true,
}) as Record<string, string>;

function offenders(pattern: RegExp, allowed: (file: string) => boolean = () => false): string[] {
  const found: string[] = [];
  for (const [path, source] of Object.entries(SOURCES)) {
    // Las claves vienen relativas a lib/ ("./locale.ts", "../pages/..."): se dejan relativas a src/.
    const file = path.startsWith("./") ? `lib/${path.slice(2)}` : path.replace(/^\.\.\//, "");
    if (allowed(file)) continue;
    source.split("\n").forEach((line, index) => {
      if (pattern.test(line)) found.push(`${file}:${index + 1}: ${line.trim()}`);
    });
  }
  return found;
}

describe("la guarda de F-10 sobre el código fuente", () => {
  it("sólo lib/locale.ts construye un formato de moneda", () => {
    expect(offenders(/style\s*[:=]\s*["']currency["']/, (file) => file === "lib/locale.ts")).toEqual([]);
    // countUp.ts anima cifras ya formateadas: reconstruye el número, nunca una moneda.
    expect(offenders(/new Intl\.NumberFormat\(/, (file) => file === "lib/locale.ts" || file === "lib/countUp.ts")).toEqual([]);
  });

  it("ningún importe se muestra con toFixed", () => {
    const money = /\b\w*(amount|Amount|total|Total|price|Price|cost|Cost|balance|Balance|remaining|Remaining|paid|Paid|subtotal|Subtotal|tax|Tax|due|Due)\w*\??\.toFixed\(/;
    expect(offenders(money)).toEqual([]);
  });

  it("ninguna pantalla pega la moneda a una cifra formateada aparte", () => {
    expect(offenders(/fmt(Decimal|Number)\([^)]*\)\}?\s*\$?\{[^}]*[cC]urrency/)).toEqual([]);
    expect(offenders(/\{\{(amount|sum|threshold|total)\}\}\s*\{\{currency\}\}/)).toEqual([]);
  });
});
