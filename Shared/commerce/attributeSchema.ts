/**
 * What a specification row *is*, per department.
 *
 * Requirement 3.1.7's remaining half. `products.attributes` is free-form
 * `jsonb`, which is what let the storefront render whatever a merchant typed —
 * and it is also why the same fact arrives as "RAM", "Ram Size" and
 * "Memory (GB)" from three sellers, so nothing can filter on it and nothing
 * can compare two laptops.
 *
 * ## The decisions
 *
 * **A schema per department, in code, beside the departments themselves.**
 * The alternative is a table and an editor for it, which is a second product
 * to maintain before anybody has asked for one — and departments are already
 * code here for the same reason. When a merchant needs a field that is not
 * listed, they type it, and it still renders: the schema *offers* rows, it
 * does not restrict them.
 *
 * **Free-form rows survive untouched.** A seller who recorded "Warranty note"
 * before this existed keeps it. Anything else would be a schema that deletes
 * merchant data on first save, which is the fastest way to be switched off.
 *
 * **The key is stable and the label is translated.** `ram` is what a filter
 * groups on; "Ram Size" and "الذاكرة" are what people read. Keying on the
 * English label — which is what the free-form rows effectively do — is why
 * one capital letter splits a facet in two.
 *
 * **Units belong to the field, not to the value.** A seller typing "16 GB"
 * and another typing "16" is the same split again. The unit is printed beside
 * the value, so both record `16`.
 */

import { isConditionRow } from "./condition.js";
import { subcategoriesOf, typeOptions } from "./subcategories.js";
import { SUBCATEGORY_FIELDS, subcategoryFields } from "./subcategoryFields.js";

/** One row a department expects. */
export type AttributeField = {
  /** Stable, lower-case, what a facet groups on. Never shown. */
  key: string;
  label: string;
  labelAr: string;
  /** Printed after the value. The seller records the number alone. */
  unit?: string;
  /** When the answer is one of a few, so two sellers cannot spell it apart. */
  options?: string[];
  /**
   * The same answers in Arabic, in the same order — what an Arabic page and
   * an Arabic editor show. The English is what is stored, a stable key.
   */
  optionsAr?: string[];
  /**
   * Other names a seller gives the same thing as a variant's option — "Color"
   * for Colour, "Capacity" for Storage — read as this row by the filters
   * (`specValuesOf`). The label in either language and the key count already.
   */
  aliases?: string[];
  /**
   * The answers its filter always offers, for a row the seller types: a
   * phone's 128, 256 and 512 GB. The editor still takes anything, and an
   * answer of the seller's own is offered beside these.
   */
  choices?: string[];
  /** The same in Arabic, in the same order. */
  choicesAr?: string[];
  /** Where its filter cuts a number into bands: `[6, 6.5]` is under 6, 6 to 6.4, and 6.5 and over. */
  ranges?: number[];
  /** The smallest step between two of its numbers, which is where a band's last number stops. One unless said. */
  step?: number;
  /** Its filter offers the shop's colour families, as swatches (`colours.ts`). */
  colours?: boolean;
  /** A product has one answer: the first of these its title names, when the seller recorded none. */
  single?: boolean;
};

/**
 * The department's "Type": which of its subcategories a product is, chosen
 * from their names (`Shared/commerce/subcategories.ts`). First in every
 * department's rows, because it is what files the product on the Categories
 * page — and a product nobody has set it for is filed by its words.
 */
function typeField(departmentSlug: string): AttributeField {
  return { key: "type", label: "Type", labelAr: "النوع", ...typeOptions(departmentSlug) };
}

/**
 * The rows each department expects, by slug.
 *
 * Deliberately short. A schema that asks for twenty fields is one sellers
 * abandon halfway, and every unanswered row is a blank on a product page.
 * These are the ones a shopper actually compares on.
 */
export const ATTRIBUTE_SCHEMA: Record<string, AttributeField[]> = {
  electronics: [
    typeField("electronics"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "model", label: "Model", labelAr: "الطراز" },
    { key: "ram", label: "Memory", labelAr: "الذاكرة", unit: "GB" },
    { key: "storage", label: "Storage", labelAr: "السعة التخزينية", unit: "GB" },
    { key: "warranty", label: "Warranty", labelAr: "الضمان" },
  ],
  "home-and-kitchen": [
    typeField("home-and-kitchen"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "material", label: "Material", labelAr: "الخامة" },
    { key: "capacity", label: "Capacity", labelAr: "السعة", unit: "L" },
    { key: "power", label: "Power", labelAr: "القدرة", unit: "W" },
  ],
  beauty: [
    typeField("beauty"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "volume", label: "Volume", labelAr: "الحجم", unit: "ml" },
    { key: "skintype", label: "Skin type", labelAr: "نوع البشرة" },
  ],
  style: [
    typeField("style"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "material", label: "Material", labelAr: "الخامة" },
    { key: "fit", label: "Fit", labelAr: "القَصّة", options: ["Regular", "Slim", "Relaxed", "Oversized"], optionsAr: ["عادية", "ضيقة", "مريحة", "واسعة"] },
  ],
  grocery: [
    typeField("grocery"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "origin", label: "Country of origin", labelAr: "بلد المنشأ" },
    { key: "storage", label: "Storage", labelAr: "طريقة الحفظ", options: ["Ambient", "Chilled", "Frozen"], optionsAr: ["في درجة حرارة الغرفة", "مبرّد", "مجمّد"] },
  ],
  "health-and-wellness": [
    typeField("health-and-wellness"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "form", label: "Form", labelAr: "الشكل", options: ["Tablets", "Capsules", "Powder", "Liquid", "Gummies"], optionsAr: ["أقراص", "كبسولات", "بودرة", "سائل", "حلوى مضغ"] },
    { key: "count", label: "Pack size", labelAr: "عدد الحبات" },
  ],
  baby: [
    typeField("baby"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "age", label: "Age range", labelAr: "العمر المناسب" },
    { key: "size", label: "Size", labelAr: "المقاس" },
  ],
  "toys-and-games": [
    typeField("toys-and-games"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "age", label: "Age range", labelAr: "العمر المناسب" },
    { key: "batteries", label: "Batteries", labelAr: "البطاريات", options: ["Not needed", "Included", "Not included"], optionsAr: ["لا تحتاج", "مرفقة", "غير مرفقة"] },
  ],
  "sports-and-outdoors": [
    typeField("sports-and-outdoors"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "material", label: "Material", labelAr: "الخامة" },
    { key: "weight", label: "Weight", labelAr: "الوزن", unit: "kg" },
  ],
  automotive: [
    typeField("automotive"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "fits", label: "Fits", labelAr: "يناسب" },
    { key: "volume", label: "Volume", labelAr: "الحجم", unit: "L" },
  ],
  "tools-and-home-improvement": [
    typeField("tools-and-home-improvement"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "power", label: "Power", labelAr: "القدرة", unit: "W" },
    { key: "voltage", label: "Voltage", labelAr: "الجهد", unit: "V" },
    { key: "warranty", label: "Warranty", labelAr: "الضمان" },
  ],
  "pet-supplies": [
    typeField("pet-supplies"),
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
    { key: "lifestage", label: "Life stage", labelAr: "المرحلة العمرية", options: ["Young", "Adult", "Senior", "All ages"], optionsAr: ["صغير", "بالغ", "كبير السن", "جميع الأعمار"] },
    { key: "weight", label: "Weight", labelAr: "الوزن", unit: "kg" },
  ],
  "books-and-stationery": [
    typeField("books-and-stationery"),
    { key: "author", label: "Author", labelAr: "المؤلف" },
    { key: "language", label: "Language", labelAr: "اللغة", options: ["Arabic", "English", "Arabic and English"], optionsAr: ["العربية", "الإنجليزية", "العربية والإنجليزية"] },
    { key: "pages", label: "Pages", labelAr: "عدد الصفحات" },
    { key: "brand", label: "Brand", labelAr: "العلامة التجارية" },
  ],
};

/**
 * A recorded answer as a page reads it: the Arabic of one of the field's own
 * options on an Arabic page, and anything else as the seller wrote it.
 */
export function shownOption(field: AttributeField | null | undefined, value: string, arabic: boolean): string {
  if (!arabic || !field?.options || !field.optionsAr) return value;
  const index = field.options.findIndex(option => option.toLowerCase() === value.trim().toLowerCase());
  return index >= 0 ? field.optionsAr[index] ?? value : value;
}

/** The namespace a schema row lives in, so it cannot collide with the score. */
export const SPEC_NAMESPACE = "spec";

export type Attribute = { namespace: string; key: string; label: string; value: string };

/**
 * The rows this department expects, and with a subcategory, that
 * subcategory's own after them (`subcategoryFields.ts`) — what the product
 * editor offers once the product's Type names it. Empty for a department with
 * no schema, which is fine.
 */
export function fieldsFor(departmentSlug: string | null | undefined, subSlug?: string | null): AttributeField[] {
  if (!departmentSlug) return [];
  const own = ATTRIBUTE_SCHEMA[departmentSlug] ?? [];
  const extra = subcategoryFields(departmentSlug, subSlug).filter(field => !own.some(row => row.key === field.key));
  return extra.length ? [...own, ...extra] : own;
}

/**
 * The subcategory a Type answer names, by its slug — the editor's question
 * that files a product, in either language — or null.
 */
export function subOfType(departmentSlug: string | null | undefined, type: string | null | undefined): string | null {
  const wanted = type?.trim().toLowerCase();
  if (!wanted) return null;
  return subcategoriesOf(departmentSlug).find(entry => entry.name.toLowerCase() === wanted || entry.nameAr === type?.trim())?.slug ?? null;
}

/** What the seller recorded for one schema field, or "". */
export function valueOf(attributes: Attribute[], key: string): string {
  return attributes.find(row => row.namespace === SPEC_NAMESPACE && row.key === key)?.value ?? "";
}

/**
 * Rows that are not part of this department's schema.
 *
 * What a seller typed before the schema existed, or needed and the schema did
 * not offer. They are kept and shown: a schema that deletes merchant data on
 * first save is one nobody uses twice. The review score is excluded — it lives
 * in the same column and is not a specification.
 */
export function freeFormRows(attributes: Attribute[], departmentSlug: string | null | undefined, subSlug?: string | null): Attribute[] {
  const known = new Set(fieldsFor(departmentSlug, subSlug).map(field => field.key));
  return attributes.filter(row =>
    row.namespace !== "reviews" && !isConditionRow(row) && !(row.namespace === SPEC_NAMESPACE && known.has(row.key)));
}

/**
 * Write the schema values back, keeping everything else exactly as it was.
 *
 * A blank clears the row rather than storing an empty string: "" renders as a
 * label with nothing after it, which reads as a shop that lost the value
 * rather than one that never had it.
 */
export function mergeAttributes(
  attributes: Attribute[],
  departmentSlug: string | null | undefined,
  values: Record<string, string>,
  subSlug?: string | null,
): Attribute[] {
  const fields = fieldsFor(departmentSlug, subSlug);
  const rest = freeFormRows(attributes, departmentSlug, subSlug);
  /* The score and the condition are kept as they were: neither is a row the
     specification form draws, and the condition has a control of its own. */
  const reviews = attributes.filter(row => row.namespace === "reviews" || isConditionRow(row));

  const filled = fields
    .filter(field => (values[field.key] ?? "").trim() !== "")
    .map(field => ({
      namespace: SPEC_NAMESPACE,
      key: field.key,
      /* The English label is stored beside the key so an older reader that
         knows nothing of the schema still has words to print. The key is what
         anything comparing two products groups on. */
      label: field.label,
      value: values[field.key].trim(),
    }));

  return [...reviews, ...filled, ...rest];
}

/**
 * The department's field for a key, if it or one of its subcategories asks
 * it — a key means one thing inside a department, so a product page labels a
 * phone's screen size without knowing it is a phone. A department's own row
 * takes a subcategory's other names for it (`aliases`).
 */
export function fieldFor(departmentSlug: string | null | undefined, key: string): AttributeField | null {
  if (!departmentSlug) return null;
  const own = (ATTRIBUTE_SCHEMA[departmentSlug] ?? []).find(field => field.key === key) ?? null;
  const sub = Object.values(SUBCATEGORY_FIELDS[departmentSlug] ?? {}).flat().find(field => field.key === key) ?? null;
  if (own && sub?.aliases && !own.aliases) return { ...own, aliases: sub.aliases };
  return own ?? sub;
}

/** The unit to print after a value, if the field declares one. */
export function unitFor(departmentSlug: string | null | undefined, key: string): string | null {
  return fieldFor(departmentSlug, key)?.unit ?? null;
}
