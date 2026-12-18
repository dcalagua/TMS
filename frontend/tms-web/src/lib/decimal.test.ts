import { describe, expect, it } from "vitest";
import {
  addMoney, compareDecimal, decimalToString, parseDecimal, percentOf, roundDecimalHalfUp, subtractMoney, sumDecimals,
  toDecimalInput,
} from "./decimal";

const d = (value: string) => {
  const parsed = parseDecimal(value);
  if (!parsed) throw new Error(`no es un decimal: ${value}`);
  return parsed;
};

describe("decimal exacto (F-10)", () => {
  it("lee el texto canónico, un number y la notación exponencial", () => {
    expect(decimalToString(d("1234.50"))).toBe("1234.50");
    expect(decimalToString(d("-0.05"))).toBe("-0.05");
    expect(decimalToString(parseDecimal(0.1)!)).toBe("0.1");
    expect(decimalToString(parseDecimal(1e21)!)).toBe("1000000000000000000000");
    expect(decimalToString(parseDecimal(1.5e-7)!)).toBe("0.00000015");
    for (const bad of ["", "abc", "1,5", "1.2.3", null, undefined, Number.NaN, Infinity]) {
      expect(parseDecimal(bad)).toBeNull();
    }
  });

  it("suma sin coma flotante: 0,1 + 0,2 es 0,3", () => {
    expect(0.1 + 0.2).not.toBe(0.3);
    expect(addMoney(0.1, 0.2)).toBe(0.3);
    expect(subtractMoney(0.3, 0.1)).toBe(0.2);
    expect(decimalToString(sumDecimals(["10.10", "20.20", "", "x", "0.05"])!)).toBe("30.35");
    expect(sumDecimals(["", "x"])).toBeNull();
  });

  it("redondea HALF_UP como Java, también con negativos", () => {
    expect(decimalToString(roundDecimalHalfUp(d("15.255"), 2))).toBe("15.26");
    expect(decimalToString(roundDecimalHalfUp(d("-15.255"), 2))).toBe("-15.26");
    expect(decimalToString(roundDecimalHalfUp(d("1.005"), 2))).toBe("1.01");
    expect(decimalToString(roundDecimalHalfUp(d("2.5"), 0))).toBe("3");
    expect(decimalToString(roundDecimalHalfUp(d("7"), 2))).toBe("7.00");
  });

  it("un porcentaje exacto: el IGV de 84,75 al 18 % es 15,26", () => {
    expect(decimalToString(roundDecimalHalfUp(percentOf(d("84.75"), d("18")), 2))).toBe("15.26");
  });

  it("compara sin importar la escala", () => {
    expect(compareDecimal(d("1.10"), d("1.1"))).toBe(0);
    expect(compareDecimal(d("0.01"), d("0.009"))).toBe(1);
    expect(compareDecimal(d("-1"), d("0"))).toBe(-1);
  });

  it("rellena un input con dos decimales y punto, sin toFixed", () => {
    expect(toDecimalInput(150.5)).toBe("150.50");
    expect(toDecimalInput(1.005)).toBe("1.01");
    expect(toDecimalInput(null)).toBe("");
  });
});
