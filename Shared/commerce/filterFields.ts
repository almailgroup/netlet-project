/**
 * What a subcategory's filters offer, ready to draw.
 *
 * `subcategoryFields.ts` says what is asked; this turns each row into the
 * answers its filter always offers — the row's own options, the sizes a
 * number comes in, the bands it is cut into, the colour families — each with
 * the value an address carries and the words both languages show. The page
 * then draws what it is handed, and so do the two apps, which read this very
 * table from `filters.json` (`filterTable`): a band's edges and its words are
 * worked out once.
 *
 * **A band says exactly what is in it.** "100–249 ml" and "250–499 ml", never
 * "100–250" beside "250–500", where nobody can say which one a 250 ml bottle
 * is in. The last number of a band is one step short of the next cut.
 *
 * **A big number is said in its big unit**: 1024 GB is 1 TB, 1000 ml a litre.
 * Units are in the page's language, and a band of Latin digits is isolated in
 * Arabic, where a bare dash between two numbers is read from the wrong end.
 */
import { fieldFor, type AttributeField } from "./attributeSchema.js";
import { COLOUR_FAMILIES } from "./colours.js";
import { SUBCATEGORY_FIELDS, subcategoryFields } from "./subcategoryFields.js";

export type FilterAnswer = {
  /** What an address and `Product.facts` carry. Never shown. */
  value: string;
  label: string;
  labelAr: string;
  /** A colour's swatch (`colours.ts`). */
  swatch?: string;
};

export type FilterField = AttributeField & {
  /** What the filter always offers, in order. Empty when the answers are whatever sellers wrote. */
  answers: FilterAnswer[];
  /** How the answers are laid out: colour dots, a grid of short sizes, or a list. */
  look: "swatches" | "tiles" | "list";
};

export const UNITS_AR: Record<string, string> = {
  GB: "جيجابايت", TB: "تيرابايت", in: "بوصة", ml: "مل", L: "لتر", g: "غ", kg: "كجم", W: "واط", kW: "كيلوواط",
  mAh: "مللي أمبير", Hz: "هرتز", MP: "ميجابكسل", h: "ساعة", cm: "سم", mm: "ملم", m: "م", V: "فولت",
};

/** The larger unit a number is said in once it reaches it. */
export const LARGER: Record<string, { unit: string; per: number }> = {
  GB: { unit: "TB", per: 1024 },
  ml: { unit: "L", per: 1000 },
  g: { unit: "kg", per: 1000 },
};

function said(value: number): string {
  /* Thousands are grouped, and a decimal kept only when there is one. */
  const rounded = Math.round(value * 100) / 100;
  const [whole, fraction] = String(rounded).split(".");
  return whole.replace(/\B(?=(\d{3})+(?!\d))/g, ",") + (fraction ? `.${fraction}` : "");
}

function scaled(unit: string | undefined, value: number): { value: number; unit: string | undefined } {
  const larger = unit ? LARGER[unit] : undefined;
  return larger && value >= larger.per ? { value: value / larger.per, unit: larger.unit } : { value, unit };
}

const unitWord = (unit: string | undefined, arabic: boolean) => (unit ? ` ${arabic ? UNITS_AR[unit] ?? unit : unit}` : "");
const isolate = (text: string) => `\u2066${text}\u2069`;

/** One number with its unit: "128 GB", "1 TB", "1 تيرابايت". */
export function amountLabel(unit: string | undefined, value: number, arabic: boolean): string {
  const shown = scaled(unit, value);
  return `${said(shown.value)}${unitWord(shown.unit, arabic)}`;
}

/** The bands a row's cut points make, lowest first. */
export function bandsOf(field: Pick<AttributeField, "ranges" | "step" | "unit">): FilterAnswer[] {
  const cuts = field.ranges ?? [];
  if (!cuts.length) return [];
  const step = field.step ?? 1;
  const bands: FilterAnswer[] = [{
    value: `under-${cuts[0]}`,
    label: `Under ${amountLabel(field.unit, cuts[0], false)}`,
    labelAr: `أقل من ${amountLabel(field.unit, cuts[0], true)}`,
  }];
  for (let index = 0; index < cuts.length - 1; index += 1) {
    const from = cuts[index];
    const to = Math.round((cuts[index + 1] - step) * 100) / 100;
    const value = `${from}-to-${cuts[index + 1]}`;
    if (to <= from) {
      bands.push({ value, label: amountLabel(field.unit, from, false), labelAr: amountLabel(field.unit, from, true) });
      continue;
    }
    const low = scaled(field.unit, from);
    const high = scaled(field.unit, to);
    const same = low.unit === high.unit;
    const words = (arabic: boolean) => {
      const numbers = same ? `${said(low.value)}–${said(high.value)}` : `${said(low.value)}${unitWord(low.unit, arabic)} – ${said(high.value)}`;
      return `${arabic && same ? isolate(numbers) : numbers}${unitWord(high.unit, arabic)}`;
    };
    bands.push({ value, label: words(false), labelAr: words(true) });
  }
  const last = cuts[cuts.length - 1];
  bands.push({ value: `from-${last}`, label: `${amountLabel(field.unit, last, false)} and over`, labelAr: `${amountLabel(field.unit, last, true)} فأكثر` });
  return bands;
}

/** The band a number falls in, by its value, or null for a row with no bands. */
export function bandFor(field: Pick<AttributeField, "ranges">, value: number): string | null {
  const cuts = field.ranges ?? [];
  if (!cuts.length || !Number.isFinite(value)) return null;
  if (value < cuts[0]) return `under-${cuts[0]}`;
  for (let index = cuts.length - 1; index >= 0; index -= 1) {
    if (value >= cuts[index]) return index === cuts.length - 1 ? `from-${cuts[index]}` : `${cuts[index]}-to-${cuts[index + 1]}`;
  }
  return null;
}

/** A row answered yes or no. */
export function isYesNo(field: Pick<AttributeField, "options">): boolean {
  return field.options?.length === 2 && field.options[0] === "Yes" && field.options[1] === "No";
}

/** The answers a row's filter always offers, in their order. */
export function answersOf(field: AttributeField): FilterAnswer[] {
  if (field.colours) return COLOUR_FAMILIES.map(family => ({ value: family.value, label: family.value, labelAr: family.ar, swatch: family.swatch }));
  if (field.ranges?.length) return bandsOf(field);
  /* "No" is not something anybody looks for: a yes-or-no filter is one tick. */
  if (isYesNo(field)) return [{ value: "Yes", label: "Yes", labelAr: field.optionsAr?.[0] ?? "Yes" }];
  if (field.options?.length) return field.options.map((value, index) => ({ value, label: value, labelAr: field.optionsAr?.[index] ?? value }));
  return (field.choices ?? []).map((value, index) => {
    const number = Number(value);
    if (field.unit && Number.isFinite(number)) return { value, label: amountLabel(field.unit, number, false), labelAr: amountLabel(field.unit, number, true) };
    return { value, label: value, labelAr: field.choicesAr?.[index] ?? value };
  });
}

/** Short answers sit in a grid, colours as dots, and everything else in a list. */
function lookOf(field: AttributeField, answers: FilterAnswer[]): FilterField["look"] {
  if (field.colours) return "swatches";
  if (field.ranges?.length || !field.choices?.length) return "list";
  return answers.every(answer => answer.label.length <= 8) ? "tiles" : "list";
}

/**
 * The filters a subcategory's page offers, in its order: its own rows, each
 * taking the department's other names for it, so a department's row and a
 * subcategory's are one filter.
 */
export function filterFieldsFor(departmentSlug: string | null | undefined, subSlug: string | null | undefined): FilterField[] {
  return subcategoryFields(departmentSlug, subSlug).map(row => {
    const field = { ...fieldFor(departmentSlug, row.key), ...row };
    const answers = answersOf(field);
    return { ...field, answers, look: lookOf(field, answers) };
  });
}

/** A filter's answer as a page says it: the table's own words, or the seller's with the row's unit after a number. */
export function answerLabel(field: Pick<FilterField, "answers" | "unit" | "options" | "optionsAr">, value: string, arabic: boolean): string {
  const answer = field.answers.find(entry => entry.value === value);
  if (answer) return arabic ? answer.labelAr : answer.label;
  const option = field.options?.indexOf(value) ?? -1;
  if (option >= 0) return arabic ? field.optionsAr?.[option] ?? value : value;
  const number = Number(value);
  return field.unit && value.trim() !== "" && Number.isFinite(number) ? amountLabel(field.unit, number, arabic) : value;
}

/**
 * Every subcategory's filters, as the two apps read them (`filters.json`):
 * each filter once, however many pages ask it, and each page as the places of
 * its own in that list. With it the units, so a seller's own "48" is said in
 * the apps as it is here (`answerLabel`).
 */
export function filterTable(): {
  fields: Pick<FilterField, "key" | "label" | "labelAr" | "unit" | "aliases" | "options" | "optionsAr" | "look" | "answers">[];
  pages: Record<string, Record<string, number[]>>;
  unitsAr: Record<string, string>;
  larger: Record<string, { unit: string; per: number }>;
} {
  const seen = new Map<string, number>();
  const fields: ReturnType<typeof filterTable>["fields"] = [];
  const pages: Record<string, Record<string, number[]>> = {};
  for (const [department, subs] of Object.entries(SUBCATEGORY_FIELDS)) {
    pages[department] = {};
    for (const sub of Object.keys(subs)) {
      pages[department][sub] = filterFieldsFor(department, sub).map(({ key, label, labelAr, unit, aliases, options, optionsAr, look, answers }) => {
        const field = { key, label, labelAr, unit, aliases, options, optionsAr, look, answers };
        const same = JSON.stringify(field);
        const known = seen.get(same);
        if (known !== undefined) return known;
        fields.push(field);
        seen.set(same, fields.length - 1);
        return fields.length - 1;
      });
    }
  }
  return { fields, pages, unitsAr: UNITS_AR, larger: LARGER };
}
