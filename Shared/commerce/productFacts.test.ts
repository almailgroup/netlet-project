import { describe, expect, it } from "vitest";
import { firstDownload } from "../i18n/messagePlacement.js";
import { filterFieldsFor } from "./filterFields.js";
import { factsFor, withOwnFacts, type FactsInput } from "./productFacts.js";
import type { Product } from "./types.js";

const read = (department: string, subcategory: string, title: string, more: Partial<FactsInput> = {}) =>
  factsFor({ department, subcategory, titles: [title], tags: [], attributes: [], options: [], ...more });
const spec = (key: string, value: string) => ({ namespace: "spec", key, value });

describe("what a product answers its filters with", () => {
  it("takes the seller's own row, however it was typed, as the filter's answer", () => {
    for (const typed of ["128", "128GB", "128 gb", "١٢٨ جيجابايت"]) {
      expect(read("electronics", "phones", "A phone", { attributes: [spec("storage", typed)] })?.storage, typed).toEqual(["128"]);
    }
    expect(read("electronics", "phones", "A phone", { attributes: [spec("storage", "1 TB")] })?.storage).toEqual(["1024"]);
    expect(read("electronics", "phones", "A phone", { attributes: [spec("colour", "Space grey")] })?.colour).toEqual(["Grey"]);
  });

  it("takes the options a shopper chooses between, every one of them", () => {
    const facts = read("electronics", "phones", "A phone", { options: [{ name: "Capacity", values: ["128GB", "256GB"] }, { name: "Color", values: ["Midnight", "Starlight"] }] });
    expect(facts?.storage).toEqual(["128", "256"]);
    expect(facts?.colour).toEqual(["Black", "White"]);
  });

  it("reads the name only where the seller recorded nothing", () => {
    expect(read("electronics", "phones", "Samsung Galaxy S26 12GB RAM 256GB Black")).toMatchObject({ ram: ["12"], storage: ["256"], colour: ["Black"], os: ["Android"] });
    // The row wins over the name.
    expect(read("electronics", "phones", "Galaxy 256GB", { attributes: [spec("storage", "512 GB")] })?.storage).toEqual(["512"]);
    // An Arabic name says as much.
    expect(read("electronics", "phones", "هاتف 256 جيجابايت أسود")).toMatchObject({ storage: ["256"], colour: ["Black"] });
  });

  it("never takes a model number for a chip", () => {
    expect(read("electronics", "phones", "Samsung Galaxy A17 128GB")?.processor).toBeUndefined();
    expect(read("electronics", "phones", "Apple iPhone 17 Pro")?.processor).toEqual(["Apple"]);
  });

  it("leaves a filter unanswered where nothing says", () => {
    expect(read("electronics", "phones", "A phone")?.storage).toBeUndefined();
    expect(read("electronics", "phones", "A phone")?.waterresistant).toBeUndefined();
  });

  it("takes a recorded No as an answer: not one to filter by, and not one the name can overrule", () => {
    expect(read("electronics", "phones", "Phone, waterproof IP68")?.waterresistant).toEqual(["Yes"]);
    expect(read("electronics", "phones", "Phone, waterproof IP68", { attributes: [spec("waterresistant", "No")] })?.waterresistant).toBeUndefined();
    expect(read("electronics", "phones", "A phone", { attributes: [spec("waterresistant", "نعم")] })?.waterresistant).toEqual(["Yes"]);
  });

  it("knows nothing outside a subcategory, whose page is where the filters are", () => {
    expect(factsFor({ department: "electronics", subcategory: null, titles: ["Phone 128GB"], tags: [], attributes: [], options: [] })).toBeUndefined();
    expect(factsFor({ department: null, subcategory: "phones", titles: ["Phone 128GB"], tags: [], attributes: [], options: [] })).toBeUndefined();
  });

  it("answers only filters the page has, and never with a comma, which an address would split", () => {
    const facts = read("style", "women", "Dress", { attributes: [spec("material", "Cotton, Silk"), spec("nosuchrow", "x")] })!;
    const keys = filterFieldsFor("style", "women").map(field => field.key);
    for (const [key, values] of Object.entries(facts)) {
      expect(keys).toContain(key);
      for (const value of values) expect(value).not.toContain(",");
    }
  });

  it("puts the same facts on a product as it stands, for the demo's shelf", () => {
    const product = {
      id: "1", title: "Phone 128GB", tags: [], productType: "Electronics", subcategory: "phones", options: [],
      attributes: [{ namespace: "spec", key: "colour", label: "Colour", value: "Black" }],
    } as unknown as Product;
    expect(withOwnFacts(product).facts).toMatchObject({ storage: ["128"], colour: ["Black"] });
  });
});

describe("where the filter tables are downloaded", () => {
  it("never in the first download, which is the shop's frame and the home page", () => {
    const first = firstDownload();
    expect(first.length).toBeGreaterThan(100);
    for (const table of ["productFacts", "factWords", "filterFields", "attributeSchema", "subcategoryFields"]) {
      expect(first.filter(file => file.endsWith(`/${table}.ts`)), table).toEqual([]);
    }
  });
});
