/**
 * The rows under a product page's Specifications tab.
 *
 * Apart from `productDetail.ts` because it reads the attribute schema, and
 * with it every subcategory's filters (`subcategoryFields.ts`): the product
 * page needs that table and the first download of every other page does not.
 */
import { fieldFor, shownOption } from "./attributeSchema.js";
import { isConditionRow } from "./condition.js";
import { DEPARTMENTS } from "./departments.js";
import { REVIEW_NAMESPACE } from "./productDetail.js";
import { foldText } from "./search.js";
import type { Product } from "./types.js";

export type SpecificationRow = { label: string; value: string };

/**
 * What to render under the Specifications tab.
 *
 * Both halves, not one or the other. A store can have a couple of structured
 * metafields AND a spec block written into the description; showing only the
 * metafields would silently drop the longer list, which is the half a shopper
 * actually came to read. `rows` is empty when no metafields are configured and
 * `text` is empty when the description is blank — both empty means nothing to
 * show.
 */
export type Specifications = { rows: SpecificationRow[]; text: string };

type Specified = Pick<Product, "attributes"> & { productType?: string | null; specsFrom?: string | null };

/**
 * The structured rows, each with the key it is the same row by on another
 * product: the field's where the department's schema knows it, else the
 * seller's own label folded, so two stores' "Colour" are one row.
 */
export function specificationRows(product: Specified, options: { arabic?: boolean } = {}): (SpecificationRow & { key: string })[] {
  /* `specsFrom` first: a grocery product names no department (the shop does
     not show Grocery) and its rows still follow Grocery's schema. */
  const department = product.specsFrom ?? DEPARTMENTS.find(entry => entry.name === product.productType)?.slug ?? null;
  return product.attributes
    /* The condition is said by its own badge and note, never as a row. */
    .filter((attribute) => attribute.namespace !== REVIEW_NAMESPACE && !isConditionRow(attribute))
    .map((attribute) => {
      /* A row the department's schema knows takes the schema's label in the
         page's language and the field's own unit: "Memory: 12" was the
         seller typing the number into a field whose unit is GB. */
      const field = fieldFor(department, attribute.key);
      const label = field ? (options.arabic ? field.labelAr : field.label) : attribute.label;
      /* A chosen answer in the page's language: "Type: الهواتف". */
      return {
        key: field ? field.key : `own:${foldText(attribute.label).trim()}`,
        label,
        value: withUnit(shownOption(field, attribute.value, Boolean(options.arabic)), field?.unit ?? null),
      };
    });
}

/** Specification content: structured metafields first, then the description. */
export function specifications(product: Specified & Pick<Product, "description">, options: { arabic?: boolean } = {}): Specifications {
  return {
    rows: specificationRows(product, options).map(({ label, value }) => ({ label, value })),
    text: product.description.trim(),
  };
}

/**
 * A value with its field's unit after it, unless the seller already wrote one
 * — "12" becomes "12 GB", "12GB" is spaced the same way, and "1 TB" stays as
 * it is.
 */
export function withUnit(value: string, unit: string | null): string {
  const trimmed = value.trim();
  if (!unit || !trimmed) return trimmed;
  /* Only a bare number takes the unit; anything with a letter in it already says what it is. */
  if (/^[\d٠-٩.,\s]+$/.test(trimmed)) return `${trimmed} ${unit}`;
  const figure = trimmed.toLowerCase().endsWith(unit.toLowerCase()) ? trimmed.slice(0, -unit.length).trim() : "";
  return /^[\d٠-٩.,]+$/.test(figure) ? `${figure} ${unit}` : trimmed;
}
