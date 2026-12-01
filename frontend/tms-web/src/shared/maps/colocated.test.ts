import { describe, expect, it } from "vitest";
import { groupByPosition, namesList, sequenceLabel } from "./colocated";

describe("groupByPosition", () => {
  it("junta lo que cae en el mismo punto y respeta el orden de aparición", () => {
    const groups = groupByPosition(
      [{ n: 1, p: [-12.0545, -77.017] }, { n: 2, p: [-12.1, -77] }, { n: 3, p: [-12.054500001, -77.017] }, { n: 4, p: null }],
      (item) => item.p as [number, number] | null,
    );
    expect(groups.map((group) => group.items.map((item) => item.n))).toEqual([[1, 3], [2]]);
  });
});

describe("sequenceLabel", () => {
  it("una parada, un rango seguido o cuántas", () => {
    expect(sequenceLabel([4])).toBe("4");
    expect(sequenceLabel([5, 3, 4])).toBe("3–5");
    expect(sequenceLabel([9, 2])).toBe("2+");
  });
});

describe("namesList", () => {
  it("corta la lista larga", () => {
    expect(namesList(["a", "b"], 6)).toBe("a<br>b");
    expect(namesList(["a", "b", "c"], 2)).toBe("a<br>b<br>+ 1");
    expect(namesList(["<b>x</b>"])).toBe("&lt;b&gt;x&lt;/b&gt;");
  });
});
