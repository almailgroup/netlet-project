import { describe, expect, it } from "vitest";
import { DEPARTMENTS } from "./departments.js";
import { amountLabel, answerLabel, bandFor, bandsOf, filterFieldsFor, filterTable } from "./filterFields.js";
import { SUBCATEGORIES } from "./subcategories.js";

const field = (department: string, sub: string, key: string) => filterFieldsFor(department, sub).find(entry => entry.key === key)!;
const plain = (text: string) => text.replace(/[\u2066-\u2069]/g, "");

describe("a filter's answers", () => {
  it("are the sizes a thing comes in, a large one in its large unit, in both languages", () => {
    const storage = field("electronics", "phones", "storage");
    expect(storage.look).toBe("tiles");
    expect(storage.answers.find(answer => answer.value === "256")).toEqual({ value: "256", label: "256 GB", labelAr: "256 جيجابايت" });
    expect(storage.answers.find(answer => answer.value === "1024")).toEqual({ value: "1024", label: "1 TB", labelAr: "1 تيرابايت" });
    expect(amountLabel("ml", 1500, false)).toBe("1.5 L");
    expect(amountLabel("mAh", 5000, false)).toBe("5,000 mAh");
  });

  it("are colour families with a dot each", () => {
    const colour = field("electronics", "phones", "colour");
    expect(colour.look).toBe("swatches");
    expect(colour.answers.length).toBeGreaterThan(12);
    for (const answer of colour.answers) {
      expect(answer.swatch, answer.value).toMatch(/^#[0-9a-f]{6}$|^clear$|^multi$/);
      expect(answer.labelAr).not.toBe(answer.label);
    }
  });

  it("offer a yes-or-no row as one tick", () => {
    expect(field("electronics", "phones", "waterresistant").answers.map(answer => answer.value)).toEqual(["Yes"]);
  });

  it("are named in both languages on every page, each value once and fit for an address", () => {
    for (const department of DEPARTMENTS) {
      for (const sub of SUBCATEGORIES[department.slug] ?? []) {
        const fields = filterFieldsFor(department.slug, sub.slug);
        expect(new Set(fields.map(entry => entry.key)).size, `${department.slug}/${sub.slug}`).toBe(fields.length);
        for (const entry of fields) {
          const where = `${department.slug}/${sub.slug} ${entry.key}`;
          expect(new Set(entry.answers.map(answer => answer.value)).size, where).toBe(entry.answers.length);
          for (const answer of entry.answers) {
            expect(answer.value, where).not.toContain(",");
            expect(answer.label.trim() && answer.labelAr.trim(), where).toBeTruthy();
          }
        }
      }
    }
  });
});

describe("the bands a size is cut into", () => {
  const bottle = { ranges: [100, 250, 500, 1000], unit: "ml", step: 1 };

  it("say exactly what is in each, so no size is in two", () => {
    expect(bandsOf(bottle).map(band => band.label)).toEqual(["Under 100 ml", "100–249 ml", "250–499 ml", "500–999 ml", "1 L and over"]);
    expect(bandsOf(bottle).map(band => plain(band.labelAr))[1]).toBe("100–249 مل");
    // The dash between two numbers is held left to right inside the Arabic sentence.
    expect(bandsOf(bottle)[1].labelAr).toContain("\u2066100–249\u2069");
  });

  it("hold every number in the band its words say", () => {
    expect([99, 100, 249, 250, 999, 1000, 5000].map(size => bandFor(bottle, size)))
      .toEqual(["under-100", "100-to-250", "100-to-250", "250-to-500", "500-to-1000", "from-1000", "from-1000"]);
    expect(bandFor({ ranges: [] }, 5)).toBeNull();
    expect(bandFor(bottle, Number.NaN)).toBeNull();
    // Every band a number can be filed in is one the filter offers.
    for (const department of DEPARTMENTS) {
      for (const sub of SUBCATEGORIES[department.slug] ?? []) {
        for (const entry of filterFieldsFor(department.slug, sub.slug).filter(one => one.ranges?.length)) {
          for (const cut of [0, ...entry.ranges!.flatMap(value => [value - 0.01, value])]) {
            expect(entry.answers.map(answer => answer.value), `${sub.slug} ${entry.key} ${cut}`).toContain(bandFor(entry, cut));
          }
        }
      }
    }
  });
});

describe("an answer as the page says it", () => {
  it("is the table's own words, or the seller's with the unit after a number", () => {
    const storage = field("electronics", "phones", "storage");
    expect(answerLabel(storage, "128", false)).toBe("128 GB");
    expect(answerLabel(storage, "48", false)).toBe("48 GB");
    expect(answerLabel(storage, "48", true)).toBe("48 جيجابايت");
    expect(answerLabel(storage, "Expandable", true)).toBe("Expandable");
  });
});

describe("the table both apps read", () => {
  it("names every subcategory's filters, in order, as the website draws them", () => {
    const table = filterTable();
    for (const department of DEPARTMENTS) {
      for (const sub of SUBCATEGORIES[department.slug] ?? []) {
        const expected = filterFieldsFor(department.slug, sub.slug);
        const read = table.pages[department.slug][sub.slug].map(at => table.fields[at]);
        expect(read.map(entry => entry.key)).toEqual(expected.map(entry => entry.key));
        expect(read.map(entry => entry.answers)).toEqual(expected.map(entry => entry.answers));
        expect(read.map(entry => entry.look)).toEqual(expected.map(entry => entry.look));
      }
    }
  });
});
