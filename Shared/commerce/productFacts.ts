/**
 * What a product's filters may say of it.
 *
 * A subcategory's page offers a filter for everything a shopper compares its
 * products on (`subcategoryFields.ts`), and most listings record a brand, a
 * size and nothing else: the rest is in the name — "UNV 8 MP Bullet Network
 * Camera", "Keratin Shampoo - 500ml". So the answers are read from three
 * places, the seller's own word always first:
 *
 *  1. the specification row for that field;
 *  2. a variant's option named for it — a phone sold in 128 and 256 GB;
 *  3. only when neither says anything, the product's name in both languages,
 *     its tags, its brand and its model — and only when those say nothing
 *     either, the opening of its description, which says what a thing is
 *     where the name is a model number (`openingOf`).
 *
 * Every answer comes out as the filter offers it (`filterFields.ts`): "١٢٨
 * جيجابايت", "128GB" and "128 gb" are 128, "Space grey" is Grey, 591 ml is
 * the band 500–999 ml — so two sellers' spellings are one tick, on the
 * website and in both apps, which only ever compare what this wrote.
 *
 * **These are for the filters and nothing else.** A name is not a promise: a
 * page that listed "Water resistant: Yes" because the title said IP68 would be
 * the shop saying it. The product page's specifications stay the rows a
 * seller recorded.
 *
 * It runs on the server as a product is shaped (`services/catalog.ts`) and
 * where the demo's catalogue is made. The words it knows are a large table,
 * so nothing the shop's first download carries may import it.
 */
import { SPEC_NAMESPACE, type AttributeField } from "./attributeSchema.js";
import { COMES_FIRST, FACT_WORDS, NAME_ONLY, ONLY_PHRASES } from "./factWords.js";
import { bandFor, filterFieldsFor, isYesNo, type FilterField } from "./filterFields.js";
import { searchWords } from "./search.js";
import { departmentSlugOf, openingOf } from "./subcategories.js";
import type { Product } from "./types.js";
import { latinDigits } from "./typedQuantity.js";

/** A filter's answers per field key, as `FilterAnswer.value`s or the seller's own words. */
export type ProductFacts = Record<string, string[]>;

export type FactsInput = {
  /** The department's slug and the subcategory's. No subcategory, no facts: its page is where the filters are. */
  department: string | null | undefined;
  subcategory: string | null | undefined;
  /** The name in every language the product has one. */
  titles: readonly (string | null | undefined)[];
  tags: readonly string[];
  /** The openings of its descriptions, in the languages it has them (`openingOf`). */
  openings?: readonly (string | null | undefined)[];
  attributes: readonly { namespace: string; key: string; value: string }[];
  options: readonly { name: string; values: readonly string[] }[];
};

/* ---------------------------------------------------------------- words --- */

type Phrase = { answer: string; stems: string[] };

/** Every way a phrase is said, longest first, so "rose gold" is read before "gold". */
function phrasesOf(entries: Iterable<readonly [answer: string, words: readonly string[]]>): Phrase[] {
  const seen = new Set<string>();
  const phrases: Phrase[] = [];
  for (const [answer, words] of entries) {
    for (const word of words) {
      const stems = searchWords(word);
      const key = stems.join(" ");
      if (!key || seen.has(key)) continue;
      seen.add(key);
      phrases.push({ answer, stems });
    }
  }
  return phrases.map((phrase, index) => ({ phrase, index })).sort((left, right) => right.phrase.stems.length - left.phrase.stems.length || left.index - right.index).map(entry => entry.phrase);
}

/** The answers whose words are in a text, in the order found: a word is read once, by the longest phrase it is in. */
function said(stems: readonly string[], phrases: readonly Phrase[]): string[] {
  const used = new Array<boolean>(stems.length).fill(false);
  const found: string[] = [];
  for (const { answer, stems: phrase } of phrases) {
    for (let at = 0; at + phrase.length <= stems.length; at += 1) {
      if (phrase.some((stem, index) => used[at + index] || stems[at + index] !== stem)) continue;
      for (let index = 0; index < phrase.length; index += 1) used[at + index] = true;
      if (!found.includes(answer)) found.push(answer);
    }
  }
  return found;
}

const COLOUR_WORDS: Record<string, readonly string[]> = {
  Black: ["black", "jet black", "onyx", "اسود", "سوداء", "اسود مطفي"],
  White: ["white", "off white", "ivory", "ابيض", "بيضاء", "اوف وايت"],
  Grey: ["grey", "gray", "space grey", "space gray", "graphite", "charcoal", "anthracite", "رمادي", "رصاصي", "فحمي"],
  Silver: ["silver", "فضي", "فضية"],
  Gold: ["gold", "golden", "ذهبي", "ذهبية"],
  "Rose gold": ["rose gold", "pink gold", "ذهبي وردي", "روز جولد"],
  Beige: ["beige", "بيج"],
  Brown: ["brown", "بني"],
  Red: ["red", "burgundy", "maroon", "احمر", "حمراء", "عنابي"],
  Pink: ["pink", "fuchsia", "وردي", "زهري", "فوشي"],
  Purple: ["purple", "violet", "بنفسجي", "موف"],
  Blue: ["blue", "sky blue", "ازرق", "زرقاء", "سماوي"],
  Navy: ["navy", "navy blue", "midnight blue", "dark blue", "كحلي"],
  Turquoise: ["turquoise", "teal", "فيروزي", "تركوازي"],
  Green: ["green", "army green", "olive green", "اخضر", "خضراء", "زيتي"],
  Yellow: ["yellow", "mustard", "اصفر", "صفراء"],
  Orange: ["orange", "برتقالي"],
  Clear: ["transparent", "شفاف", "شفافة"],
  Multicolour: ["multicolour", "multicolor", "multi colour", "multi color", "rainbow", "متعدد الالوان", "ملون"],
};

/** Words that are a colour only where a seller was asked for one: a "coffee" lipstick, never a coffee machine. */
const COLOUR_NAMES: Record<string, readonly string[]> = {
  Black: ["midnight", "obsidian", "ebony", "smokey"],
  White: ["starlight", "snow", "pearl"],
  Grey: ["titanium", "natural titanium", "slate", "ash", "stone", "smoke", "steel"],
  Silver: ["chrome", "platinum"],
  Gold: ["champagne", "blonde", "blond"],
  "Rose gold": ["copper"],
  Beige: ["cream", "nude", "sand", "khaki", "off beige", "sable", "natural", "desert titanium", "كريمي", "سكري"],
  Brown: ["chocolate", "coffee", "camel", "tan", "walnut", "bronze", "mocha", "chestnut", "brunette", "terracotta", "caramel", "wood", "oak"],
  Red: ["wine", "cherry", "crimson", "ruby", "berry"],
  Pink: ["rose", "blush", "raspberry", "hibiscus"],
  Purple: ["lavender", "lilac", "mauve", "plum", "grape"],
  Blue: ["azure", "sky", "cobalt", "ocean", "denim"],
  Turquoise: ["aqua", "cyan"],
  Green: ["olive", "mint", "emerald", "sage", "forest"],
  Yellow: ["lemon"],
  Orange: ["peach", "peachy", "coral", "apricot", "rust"],
  Clear: ["clear", "crystal", "cristal"],
};

const TITLE_COLOURS = phrasesOf(Object.entries(COLOUR_WORDS));
const NAMED_COLOURS = phrasesOf([...Object.entries(COLOUR_WORDS), ...Object.entries(COLOUR_NAMES)]);

/** The halves of "Drawers and cabinet", unless they are answers themselves ("Arabic and English"). */
function halves(answer: string, all: readonly string[]): { parts: string[]; both: boolean } {
  const parts = answer.split(/\s+(?:and|&)\s+|\s+و(?=\S)/).map(part => part.trim()).filter(Boolean);
  if (parts.length < 2) return { parts: [], both: false };
  const lower = all.map(entry => entry.toLowerCase());
  return { parts, both: parts.every(part => lower.includes(part.toLowerCase())) };
}

/* -------------------------------------------------------------- numbers --- */

const NUMBER = String.raw`(\d+(?:\.\d+)?)`;
/** Not the start of a longer word: "5 mm" is no metre, "3 in 1" no inch. */
const END = String.raw`(?![\p{L}\p{N}])`;

type Reader = { pattern: RegExp; per: (unit: string) => number };
const reader = (units: string, per: (unit: string) => number = () => 1, before = ""): Reader =>
  ({ pattern: new RegExp(`${before}(?<![\\p{L}\\d.])${NUMBER}\\s*-?\\s*(${units})${END}`, "giu"), per });

const litres = "ml|mls|مل|مللي|ملي|l|lt|ltr|ltrs|litres?|liters?|لتر|ليتر|fl\\.?\\s*oz|cl";
const inLitres = (unit: string) => (/^(?:l|lt|ltrs?|lit\w*|لتر|ليتر)$/i.test(unit) ? 1 : /oz/i.test(unit) ? 0.0295735 : /cl/i.test(unit) ? 0.01 : 0.001);
const grams = "kg|kgs|kilos?|كجم|كيلو|كغ|gms?|gr|g|grams?|جرام|غرام|جم|غ";
const inGrams = (unit: string) => (/^(?:k|كج|كي|كغ)/i.test(unit) ? 1000 : 1);
const lengths = "mm|ملم|مم|cm|cms|سم|m|mtrs?|met(?:re|er)s?|متر|امتار|أمتار";
const inMetres = (unit: string) => (/^(?:mm|ملم|مم)$/i.test(unit) ? 0.001 : /^(?:cms?|سم)$/i.test(unit) ? 0.01 : 1);

/** How each unit is written in a name, and what turns it into the field's own. */
const READERS: Record<string, Reader> = {
  GB: reader("gb|tb|gig|جيجا(?:بايت)?|جيجابايت|تيرا(?:بايت)?|جي\\s?بي", unit => (/^(?:tb|تيرا)/i.test(unit) ? 1024 : 1)),
  in: reader("inch(?:es)?|in(?!\\s*\\d)|\"|”|″|''|بوصة|بوصه|انش|إنش"),
  ml: reader(litres, unit => inLitres(unit) * 1000),
  L: reader(litres, inLitres),
  g: reader(grams, inGrams),
  kg: reader(grams, unit => inGrams(unit) / 1000),
  W: reader("kw|w|watts?|كيلو\\s?واط|واط|وات", unit => (/^k|^كيلو/i.test(unit) ? 1000 : 1)),
  mAh: reader("mah|مللي\\s?امبير|مللي\\s?أمبير|ملي\\s?امبير"),
  Hz: reader("hz|هرتز"),
  MP: reader("mp|mpx|mega\\s?pixels?|ميجا\\s?بكسل|ميغا\\s?بكسل"),
  h: reader("hours?|hrs?|h|ساعة|ساعات"),
  mm: reader(lengths, unit => inMetres(unit) * 1000),
  cm: reader(lengths, unit => inMetres(unit) * 100),
  m: reader(lengths, inMetres),
  V: reader("v|volts?|فولت"),
};
/* An inch mark ends itself, so nothing has to follow it. */
READERS.in.pattern = new RegExp(`(?<![\\p{L}\\d.])${NUMBER}\\s*-?\\s*(?:(?:inch(?:es)?|in(?!\\s*\\d)|بوصة|بوصه|انش|إنش)${END}|["”″]|'')()`, "giu");

const tidy = (value: number): number => Math.round(value * 100) / 100;

/** A text ready to be read for numbers: Latin digits, lower case, "1,000" as 1000. */
function numeric(text: string): string {
  return latinDigits(text).toLowerCase().replace(/(\d),(\d{3})(?!\d)/g, "$1$2").replace(/[٫]/g, ".");
}

/** Every number in the text written with this unit, in the field's own. */
function withUnit(text: string, unit: string): number[] {
  const how = READERS[unit];
  if (!how) return [];
  return Array.from(numeric(text).matchAll(how.pattern), match => tidy(Number(match[1]) * how.per(match[2] ?? "")));
}

/** Counts with no unit, by the words round them: "3 seater", "SPF 50", "set of 12". */
const COUNTS: Record<string, RegExp> = {
  pieces: /(\d+)\s*-?\s*(?:pcs?|pieces?|قطعة|قطع)(?![\p{L}\p{N}])|(?:set|pack) of (\d+)|طقم (\d+)/iu,
  count: /(\d+)\s*-?\s*(?:pcs?|pieces?|packs?|pk|count|ct|sheets?|tablets?|capsules?|caps|softgels?|gumm(?:y|ies)|wipes|lenses|diapers|حبة|حبه|كبسولة|كبسوله|قرص|قطعة|حفاضة|منديل)(?![\p{L}\p{N}])|pack of (\d+)|x\s?(\d+)$/iu,
  seats: /(\d+)\s*-?\s*(?:seat(?:er|s)?|مقاعد|مقعد|اشخاص)(?![\p{L}\p{N}])/iu,
  hdmi: /(\d+)\s*x?\s*hdmi/iu,
  channels: /(\d+)\s*-?\s*(?:ch|channels?|قناة|قنوات)(?![\p{L}\p{N}])/iu,
  threadcount: /(\d+)\s*-?\s*(?:tc|threads?)(?![\p{L}\p{N}])/iu,
  spf: /spf\s*\+?\s*(\d+)/iu,
  servings: /(\d+)\s*-?\s*(?:servings?|حصة)/iu,
  gears: /(\d+)\s*-?\s*(?:speeds?|gears?|سرعات|سرعة)(?![\p{L}\p{N}])/iu,
  sleeps: /(\d+)\s*-?\s*(?:persons?|people|man|men|اشخاص|أشخاص|شخص)(?![\p{L}\p{N}])/iu,
  pages: /(\d+)\s*-?\s*(?:pages?|sheets?|صفحة|ورقة)(?![\p{L}\p{N}])/iu,
  rim: /\br\s?(1[3-9]|2[0-4])\b/iu,
  size: /(?:size|مقاس)\s*[:#-]?\s*(xs|s|m|l|xl|xxl|[2-5]xl|\d{1,2}(?:\.5)?)(?![\p{L}\p{N}.]|\s?(?:cm|mm|in\b))/iu,
};

const SIZE_NAMES: Record<string, string> = {
  "extra small": "XS", "x small": "XS", small: "S", medium: "M", large: "L", "x large": "XL", "extra large": "XL", "2xl": "XXL", "xx large": "XXL", "xxxl": "3XL", "xxxxl": "4XL",
  "صغير": "S", "وسط": "M", "متوسط": "M", "كبير": "L",
};

/** An age, in months, wherever one is written: "3-6 months", "8+ years", "0-3M". */
function monthsIn(text: string): { from: number; to: number } | null {
  const written = numeric(text).replace(/[–—]/g, "-");
  const units = "(months?|mths?|mos?|m|years?|yrs?|y|اشهر|أشهر|شهر|شهرا|شهراً|سنوات|سنة|سنه|سنتين)";
  const months = (unit: string) => (/^(?:m|ا?أ?شهر|أشهر)/i.test(unit) ? 1 : 12);
  const range = new RegExp(`(\\d+)\\s*(?:-|to|الى|إلى)\\s*(\\d+)\\s*\\+?\\s*${units}${END}`, "iu").exec(written);
  if (range) return { from: Number(range[1]) * months(range[3]), to: Number(range[2]) * months(range[3]) };
  const under = new RegExp(`(?:under|up to|below|اقل من|أقل من|حتى)\\s*(?:(\\d+)\\s*)?${units}`, "iu").exec(written);
  if (under) return { from: 0, to: Number(under[1] ?? 2) * months(under[2]) };
  const open = new RegExp(`(\\d+)\\s*\\+?\\s*${units}${END}`, "iu").exec(written);
  if (open) return { from: Number(open[1]) * months(open[2]), to: Number(open[1]) * months(open[2]) + 1 };
  return null;
}

/* ------------------------------------------------------------- a field --- */

/** What one filter reads, worked out once for its subcategory. */
type Plan = {
  field: FilterField;
  /** Names a variant's option may carry to be this field. */
  names: Set<string>;
  /** What a recorded answer is matched by, and what a name is. */
  recorded: Phrase[];
  title: Phrase[];
  /** "Arabic and English" → its two halves, which are answers too. */
  both: Map<string, string[]>;
  ages: { answer: string; from: number; to: number }[] | null;
};

const foldName = (name: string) => name.trim().toLowerCase().replace(/\s+/g, " ");
const isNumber = (value: string) => /^\d+(?:\.\d+)?$/.test(value);

/** Whether the field's own answers are words rather than sizes. */
function wordsOf(field: AttributeField): { english: string[]; arabic: string[] } {
  if (field.options?.length) return { english: field.options, arabic: field.optionsAr ?? [] };
  const english = field.choices ?? [];
  return english.length && !english.every(isNumber) ? { english, arabic: field.choicesAr ?? [] } : { english: [], arabic: [] };
}

function planFor(field: FilterField): Plan {
  const { english, arabic } = wordsOf(field);
  const more = FACT_WORDS[field.key] ?? {};
  const both = new Map<string, string[]>();
  const own: [string, string[]][] = english.map((answer, index) => {
    const words = [answer];
    if (arabic[index]) words.push(arabic[index]);
    const split = halves(answer, english);
    if (split.both) both.set(answer, split.parts.map(part => english.find(entry => entry.toLowerCase() === part.toLowerCase()) ?? part));
    else words.push(...split.parts, ...(arabic[index] ? halves(arabic[index], arabic).parts : []));
    return [answer, words];
  });
  const extra: [string, readonly string[]][] = english.filter(answer => more[answer]).map(answer => [answer, more[answer]]);
  const ages = field.key === "age" ? english.map(answer => ({ answer, ...(monthsIn(answer) ?? { from: 0, to: 0 }) })) : null;
  /* An answer that is open at the top, "4 years and over", goes on. */
  if (ages) for (const entry of ages) if (/over/i.test(entry.answer)) entry.to = Number.POSITIVE_INFINITY;
  return {
    field,
    names: new Set([field.key, field.label, field.labelAr, ...(field.aliases ?? [])].map(foldName)),
    recorded: phrasesOf([...own, ...extra]),
    title: phrasesOf(isYesNo(field) || ONLY_PHRASES.has(field.key) ? extra : [...own, ...extra]),
    both,
    ages,
  };
}

const PLANS = new Map<string, Plan[]>();
function plansFor(department: string, subcategory: string): Plan[] {
  const key = `${department}/${subcategory}`;
  const known = PLANS.get(key);
  if (known) return known;
  const plans = filterFieldsFor(department, subcategory).map(planFor);
  PLANS.set(key, plans);
  return plans;
}

/** Both halves' answers when the two are said, and the halves of one that is. */
function withHalves(plan: Plan, answers: string[]): string[] {
  const all = new Set(answers);
  for (const [answer, parts] of plan.both) {
    if (all.has(answer)) parts.forEach(part => all.add(part));
    else if (parts.every(part => all.has(part))) all.add(answer);
  }
  return Array.from(all);
}

/** The age answers a span covers. */
function agesIn(plan: Plan, text: string): string[] {
  const span = plan.ages ? monthsIn(text) : null;
  if (!span || !plan.ages) return [];
  return plan.ages.filter(entry => entry.from < span.to && entry.to > span.from).map(entry => entry.answer);
}

const viscosity = (text: string) => /\b(\d{1,2})\s?w\s?-?\s?(\d{2})\b/i.exec(text);

/** A number as the filter files it: its band, or itself. */
const filed = (field: FilterField, value: number) => bandFor(field, value) ?? String(tidy(value));

/** What a recorded answer — a row's or an option's — says, as the filter offers it. */
function recordedValues(plan: Plan, raw: string): string[] {
  const { field } = plan;
  const text = latinDigits(raw).replace(/\s+/g, " ").trim();
  if (!text) return [];
  if (field.colours) return said(searchWords(text), NAMED_COLOURS);
  if (field.unit || field.ranges?.length) {
    const measured = field.unit ? withUnit(text, field.unit) : [];
    if (measured.length) return measured.map(value => filed(field, value));
    const bare = /\d+(?:\.\d+)?/.exec(numeric(text));
    return bare ? [filed(field, Number(bare[0]))] : [text.replace(/,/g, " ")];
  }
  if (plan.ages) {
    const ages = agesIn(plan, text);
    if (ages.length) return ages;
  }
  if (field.key === "viscosity") {
    const grade = viscosity(text);
    if (grade) return [`${grade[1]}W-${grade[2]}`];
  }
  if (plan.recorded.length) {
    const exact = wordsOf(field);
    const lower = text.toLowerCase();
    const at = exact.english.findIndex((answer, index) => answer.toLowerCase() === lower || exact.arabic[index] === text);
    if (at >= 0) return withHalves(plan, [exact.english[at]]);
    const answers = said(searchWords(text), plan.recorded);
    if (answers.length) return withHalves(plan, answers);
  } else if (field.choices?.every(isNumber)) {
    const bare = /\d+(?:\.\d+)?/.exec(numeric(text));
    if (bare) return [String(tidy(Number(bare[0])))];
  }
  if (field.key === "size") {
    const named = SIZE_NAMES[foldName(text.replace(/-/g, " "))];
    if (named) return [named];
    if (field.choices?.some(choice => choice.toLowerCase() === text.toLowerCase())) return [text.toUpperCase()];
    const number = /^(?:eu|size)?\s*(\d{1,2}(?:\.5)?)$/i.exec(text);
    if (number) return [number[1]];
  }
  /* The seller's own words, one a tick; a comma would split the address they travel in. */
  return text.split(/\s*[,،;|]\s*/).filter(Boolean);
}

/**
 * Memory and storage are both gigabytes, so which one a number is takes its
 * neighbours: "12GB RAM", "8GB/256GB", "16GB 512GB SSD" — and alone, a small
 * number is memory and a large one storage.
 */
function gigabytes(text: string): { ram: number | null; storage: number | null } {
  const written = numeric(text);
  const named = /(\d+)\s*gb\s*(?:of\s*)?(?:ram|memory|unified|lp?ddr\d?x?|ddr\d|رام|ذاكرة)|(?:ram|رام)\s*[:-]?\s*(\d+)\s*(?:gb)?/iu.exec(written);
  const pair = /(?<!\d)(\d{1,2})\s*(?:gb)?\s*[+/]\s*(\d{2,4})\s*(gb|tb)/iu.exec(written);
  const all = withUnit(text, "GB");
  let ram = named ? Number(named[1] ?? named[2]) : pair ? Number(pair[1]) : null;
  const rest = all.filter(value => value !== ram);
  if (ram === null && all.length > 1 && Math.min(...all) <= 64 && Math.min(...all) < Math.max(...all)) ram = Math.min(...all);
  else if (ram === null && all.length === 1 && all[0] <= 24) ram = all[0];
  const storage = (ram === null ? all : rest).filter(value => value > (ram ?? 0));
  return { ram, storage: storage.length ? Math.max(...storage) : null };
}

/** The part of a name before "with", "for" or "infused with": the thing itself, not what comes with it. */
const HEAD = new Set(["with", "for", "infus", "includ", "مع"]);
function headOf(stems: readonly string[]): readonly string[] {
  const at = stems.findIndex((stem, index) => index > 0 && HEAD.has(stem));
  return at > 0 ? stems.slice(0, at) : stems;
}

/** The first answer a name gives a filter that takes one: the longest phrase, the thing itself before what comes with it. */
function onlyOne(plan: Plan, titles: readonly string[][]): string | null {
  const first = COMES_FIRST[plan.field.key];
  if (first) {
    const phrases = plan.title.filter(phrase => first.includes(phrase.answer));
    for (const stems of titles) {
      const found = said(stems, phrases)[0];
      if (found) return found;
    }
  }
  for (const part of [headOf, (stems: readonly string[]) => stems]) {
    for (const stems of titles) {
      let best: { answer: string; words: number; rank: number } | null = null;
      for (const phrase of plan.title) {
        if (best && phrase.stems.length < best.words) break;
        if (!said(part(stems), [phrase]).length) continue;
        const rank = plan.field.options?.indexOf(phrase.answer) ?? 0;
        if (!best || rank < best.rank) best = { answer: phrase.answer, words: phrase.stems.length, rank };
      }
      if (best) return best.answer;
    }
  }
  return null;
}

/** What the product's name says for a field, when the seller recorded nothing. */
function titleValues(plan: Plan, names: readonly string[], stems: readonly string[][], sub: { hasRam: boolean }): string[] {
  const { field } = plan;
  if (field.colours) return firstOf(stems, words => said(words, TITLE_COLOURS));
  if (field.key === "ram" || (field.key === "storage" && field.unit === "GB")) {
    return firstOf(names, name => {
      const read = gigabytes(name);
      const value = field.key === "ram" ? read.ram : read.storage ?? (sub.hasRam ? null : read.ram);
      return value === null ? [] : [filed(field, value)];
    });
  }
  if (field.unit) return firstOf(names, name => withUnit(name, field.unit!).slice(0, 1).map(value => filed(field, value)));
  const counted = COUNTS[field.key];
  if (counted) {
    const read = firstOf(names, name => {
      const match = counted.exec(numeric(name));
      const value = match?.slice(1).find(Boolean);
      return value ? recordedValues(plan, value) : [];
    });
    if (read.length || field.ranges?.length) return read;
  }
  if (field.key === "tyresize") return firstOf(names, name => (/\d{3}\/\d{2}\s?z?r\s?\d{2}/i.exec(name)?.slice(0, 1) ?? []).map(size => size.toUpperCase().replace(/\s+/g, "")));
  if (field.key === "viscosity") return firstOf(names, name => (viscosity(name) ? recordedValues(plan, name) : []));
  if (plan.ages) return firstOf(names, name => agesIn(plan, name));
  if (field.key === "batterydays") {
    return firstOf(names, name => {
      const days = Number(/(\d+)\s*-?\s*(?:days?|يوم|أيام|ايام)/iu.exec(numeric(name))?.[1]);
      return Number.isFinite(days) && field.options ? [field.options[days <= 1 ? 0 : days <= 4 ? 1 : days <= 7 ? 2 : 3]] : [];
    });
  }
  if (!plan.title.length) return [];
  if (field.single) {
    const answer = onlyOne(plan, stems.map(words => [...words]));
    return answer ? [answer] : [];
  }
  /* A name is one thing said twice, in two languages, so either may say it. */
  return withHalves(plan, Array.from(new Set(stems.flatMap(words => said(words, plan.title)))));
}

/** The first of these that says anything. */
function firstOf<T>(from: readonly T[], read: (value: T) => string[]): string[] {
  for (const value of from) {
    const found = read(value);
    if (found.length) return found;
  }
  return [];
}

/** What a product's subcategory filters may say of it, or undefined when nothing is known. */
export function factsFor(input: FactsInput): ProductFacts | undefined {
  if (!input.department || !input.subcategory) return undefined;
  const plans = plansFor(input.department, input.subcategory);
  if (!plans.length) return undefined;
  const rows = input.attributes.filter(row => row.namespace === SPEC_NAMESPACE);
  const row = (key: string) => rows.filter(entry => entry.key === key).map(entry => entry.value);
  const titles = input.titles.filter((title): title is string => Boolean(title?.trim()));
  /* The brand and the model say as much as a name does: a Galaxy is an Android. */
  const names = [...titles, [...row("brand"), ...row("model")].join(" "), input.tags.join(" ")].filter(Boolean);
  const stems = names.map(name => searchWords(name));
  const openings = (input.openings ?? []).filter((opening): opening is string => Boolean(opening?.trim()));
  const openingStems = openings.map(opening => searchWords(opening));
  const sub = { hasRam: plans.some(plan => plan.field.key === "ram") };

  const facts: ProductFacts = {};
  for (const plan of plans) {
    const recorded = [
      ...row(plan.field.key),
      ...input.options.filter(option => plan.names.has(foldName(option.name))).flatMap(option => option.values),
    ];
    const values = new Set(recorded.flatMap(raw => recordedValues(plan, raw)));
    if (!values.size) titleValues(plan, names, stems, sub).forEach(value => values.add(value));
    if (!values.size && openings.length && !NAME_ONLY.has(plan.field.key)) titleValues(plan, openings, openingStems, sub).forEach(value => values.add(value));
    /* A recorded "No" is an answer — nothing is read from the name over it — and nothing anybody filters by. */
    if (isYesNo(plan.field)) values.delete("No");
    if (values.size) facts[plan.field.key] = Array.from(values);
  }
  return Object.keys(facts).length ? facts : undefined;
}

/**
 * A shaped product with its facts, where there is no server to read both
 * languages: the demo's catalogue, the apps' recorded answers and the tests.
 */
export function withOwnFacts(product: Product): Product {
  const facts = factsFor({
    department: product.specsFrom ?? departmentSlugOf(product.productType),
    subcategory: product.subcategory,
    titles: [product.title],
    tags: product.tags,
    openings: [openingOf(product.description)],
    attributes: product.attributes,
    options: product.options,
  });
  return facts ? { ...product, facts } : product;
}
