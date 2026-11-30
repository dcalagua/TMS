import { describe, expect, it } from "vitest";
import {
  channelLabel, eventLabel, formatScore, insertPlaceholder, placeholdersIn, policyChannels, renderTemplate, statusTone,
  toggleChannel, unknownPlaceholders,
} from "./customerNotifications";

const PLACEHOLDERS = [
  { key: "cliente", sample: "María" },
  { key: "pedido", sample: "SO-10045" },
  { key: "eta", sample: "hoy entre las 10:00 y las 11:00" },
  { key: "enlace", sample: "https://tms.example/t/Ab3" },
];

describe("plantillas de avisos al cliente", () => {
  it("encuentra los marcadores en orden y sin repetir, con o sin espacios", () => {
    expect(placeholdersIn("Hola {{cliente}}, pedido {{ pedido }}. {{cliente}} {{eta}}")).toEqual(["cliente", "pedido", "eta"]);
    expect(placeholdersIn("Sin marcadores")).toEqual([]);
  });

  it("señala los marcadores que el backend no conoce", () => {
    expect(unknownPlaceholders("Hola {{cliente}}, {{precio}} y {{chofer}}", PLACEHOLDERS)).toEqual(["precio", "chofer"]);
    expect(unknownPlaceholders("Hola {{cliente}}", PLACEHOLDERS)).toEqual([]);
  });

  it("pinta la vista previa con los ejemplos y deja visible lo desconocido", () => {
    expect(renderTemplate("Hola {{cliente}}, tu pedido {{pedido}} llega {{eta}}. {{enlace}}", PLACEHOLDERS))
      .toBe("Hola María, tu pedido SO-10045 llega hoy entre las 10:00 y las 11:00. https://tms.example/t/Ab3");
    expect(renderTemplate("Total {{precio}}", PLACEHOLDERS)).toBe("Total {{precio}}");
  });

  it("inserta un marcador en el cursor o en lugar de la selección", () => {
    expect(insertPlaceholder("Hola , gracias", "cliente", 5, 5)).toEqual({ text: "Hola {{cliente}}, gracias", caret: 16 });
    expect(insertPlaceholder("Hola XX!", "cliente", 5, 7)).toEqual({ text: "Hola {{cliente}}!", caret: 16 });
    // Sin cursor conocido, al final.
    expect(insertPlaceholder("Hola ", "pedido", undefined, undefined)).toEqual({ text: "Hola {{pedido}}", caret: 15 });
  });

  it("nombra eventos y estados, y cae al valor crudo si no lo conoce", () => {
    expect(eventLabel("TRIP_DISPATCHED")).toBe("Tu pedido salió");
    expect(eventLabel("SOMETHING_NEW" as never)).toBe("SOMETHING_NEW");
    expect(statusTone("FAILED")).toBe("overdue");
    expect(statusTone("SENT")).toBe("done");
  });

  it("escribe el puntaje de recomendación con su signo", () => {
    expect(formatScore(42.4)).toBe("+42");
    expect(formatScore(-10)).toBe("−10");
    expect(formatScore(0)).toBe("0");
    expect(formatScore(null)).toBe("—");
  });
});

describe("canales de un aviso (V86)", () => {
  it("añade y quita canales en el orden del catálogo, sin dejar la lista vacía", () => {
    expect(toggleChannel(["WHATSAPP"], "EMAIL")).toEqual(["WHATSAPP", "EMAIL"]);
    expect(toggleChannel(["EMAIL"], "WHATSAPP")).toEqual(["WHATSAPP", "EMAIL"]);
    expect(toggleChannel(["WHATSAPP", "EMAIL"], "WHATSAPP")).toEqual(["EMAIL"]);
    expect(toggleChannel(["EMAIL"], "EMAIL")).toEqual(["EMAIL"]);
  });

  it("lee los canales de un backend anterior a V86 desde el canal único", () => {
    expect(policyChannels({ channel: "SMS" })).toEqual(["SMS"]);
    expect(policyChannels({ channel: "WHATSAPP", channels: ["WHATSAPP", "EMAIL"] })).toEqual(["WHATSAPP", "EMAIL"]);
    expect(channelLabel("EMAIL")).toBe("Correo");
  });
});
