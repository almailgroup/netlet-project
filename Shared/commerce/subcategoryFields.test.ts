import { describe, expect, it } from "vitest";
import { ATTRIBUTE_SCHEMA, fieldFor, fieldsFor, freeFormRows, mergeAttributes, subOfType, type AttributeField } from "./attributeSchema.js";
import { DEPARTMENTS } from "./departments.js";
import { filterFieldsFor } from "./filterFields.js";
import { SUBCATEGORIES } from "./subcategories.js";
import { SUBCATEGORY_FIELDS } from "./subcategoryFields.js";

/** What makes two rows the same field: what a page prints and a seller chooses from. */
const shape = (field: AttributeField) => ({
  label: field.label, labelAr: field.labelAr, unit: field.unit ?? null,
  options: field.options ?? null, optionsAr: field.optionsAr ?? null,
});

describe("each subcategory's own rows", () => {
  it("are broad enough to compare its products by", () => {
    /* On the owner's word: "the filters that will be shown should be professional and broad". */
    for (const [department, subs] of Object.entries(SUBCATEGORY_FIELDS)) {
      for (const [sub, fields] of Object.entries(subs)) expect(fields.length, `${department}/${sub}`).toBeGreaterThanOrEqual(4);
    }
    for (const sub of ["phones", "tablets", "computers", "wearables", "cameras"]) expect(SUBCATEGORY_FIELDS.electronics[sub].length, sub).toBeGreaterThanOrEqual(10);
  });

  it("cover every subcategory of every department, and name none that is not one", () => {
    for (const department of DEPARTMENTS) {
      const subs = SUBCATEGORIES[department.slug] ?? [];
      const table = SUBCATEGORY_FIELDS[department.slug] ?? {};
      for (const sub of subs) expect(table[sub.slug]?.length ?? 0, `${department.slug}/${sub.slug}`).toBeGreaterThan(0);
      expect(Object.keys(table).sort()).toEqual(subs.map(sub => sub.slug).sort());
    }
  });

  it("mean one thing per key inside a department, the department's own row included", () => {
    for (const department of DEPARTMENTS) {
      const byKey = new Map<string, AttributeField>();
      for (const field of [...(ATTRIBUTE_SCHEMA[department.slug] ?? []), ...Object.values(SUBCATEGORY_FIELDS[department.slug] ?? {}).flat()]) {
        const seen = byKey.get(field.key);
        if (seen) expect(shape(field), `${department.slug}: ${field.key}`).toEqual(shape(seen));
        else byKey.set(field.key, field);
      }
    }
  });

  it("have keys an address can carry, answers in both languages, and no row twice in one subcategory", () => {
    for (const [department, subs] of Object.entries(SUBCATEGORY_FIELDS)) {
      for (const [sub, fields] of Object.entries(subs)) {
        const keys = fields.map(field => field.key);
        expect(new Set(keys).size, `${department}/${sub}`).toBe(keys.length);
        for (const field of fields) {
          expect(field.key).toMatch(/^[a-z0-9]{1,40}$/);
          expect(field.labelAr.trim()).not.toBe("");
          if (field.optionsAr) expect(field.optionsAr.length).toBe(field.options?.length);
          if (field.choicesAr) expect(field.choicesAr.length).toBe(field.choices?.length);
          /* An answer travels in an address as one of a comma's list. */
          for (const answer of [...(field.options ?? []), ...(field.choices ?? [])]) expect(answer, `${department}/${sub} ${field.key}`).not.toContain(",");
        }
      }
    }
  });

  it("are offered by the editor once the Type names the subcategory, in either language", () => {
    expect(subOfType("electronics", "Mobile phones")).toBe("phones");
    expect(subOfType("electronics", "الهواتف")).toBe("phones");
    expect(subOfType("electronics", "A toaster")).toBeNull();
    const keys = fieldsFor("electronics", "phones").map(field => field.key);
    expect(keys.slice(0, 6)).toEqual(["type", "brand", "model", "ram", "storage", "warranty"]);
    expect(keys).toContain("screen");
    expect(keys.filter(key => key === "storage")).toHaveLength(1);
    // Without the subcategory, the department's rows alone.
    expect(fieldsFor("electronics").map(field => field.key)).not.toContain("screen");
  });

  it("keep a phone's screen size as a row of its schema, and leave it to the free-form rows without", () => {
    const rows = mergeAttributes([], "electronics", { type: "Mobile phones", screen: "6.1" }, "phones");
    expect(rows.find(row => row.key === "screen")).toMatchObject({ namespace: "spec", label: "Screen size", value: "6.1" });
    expect(freeFormRows(rows, "electronics", "phones")).toEqual([]);
    expect(freeFormRows(rows, "electronics").map(row => row.key)).toEqual(["screen"]);
  });

  it("label a row on a product page without knowing the subcategory, the department's own taking their other names", () => {
    expect(fieldFor("electronics", "screen")?.labelAr).toBe("حجم الشاشة");
    expect(fieldFor("electronics", "storage")?.aliases).toContain("Capacity");
    expect(filterFieldsFor("electronics", "phones")[0]).toMatchObject({ key: "storage", unit: "GB" });
  });
});
