/**
 * Loading a shelf from a spreadsheet, and guessing where each thing belongs.
 *
 * Requirements 3.3.3 (bulk upload, AI-assisted entry) and 3.3.5 (auto-
 * categorise on bulk upload). Pure, for the reason every other rule here is:
 * an importer is exercised by uploading a real file and looking at what came
 * out, and a rule you can only test that way is one nobody tests. What it
 * decides is what ends up in the shop.
 *
 * ## CSV, not `.xlsx`
 *
 * Excel writes CSV from Save As and every spreadsheet on earth reads it, while
 * parsing `.xlsx` means a zip reader, an XML parser and a dependency carrying
 * both — to arrive at the same rows a seller can already export in two clicks.
 * The honest trade is stated on the page rather than hidden: "export as CSV".
 *
 * Three things about real spreadsheet exports are handled because they are
 * what actually breaks an importer, not because they are interesting:
 *
 * - **Excel writes a UTF-8 BOM**, so the first header arrives as `﻿title`
 *   and an exact match on `title` fails on every file a Windows seller sends.
 * - **A quoted field may contain commas, newlines and doubled quotes.** A
 *   split on `,` turns one Arabic description into four broken columns.
 * - **Line endings are CRLF**, and a trailing `\r` silently becomes part of
 *   the last column's value — a price of `"12.000\r"` parses as NaN.

And four that a seller's own file found, each of which made rows vanish or
refused a good file before it was handled:

 * - **A quote opens a quoted field only at the field's start.** A name typed
 *   `Samsung 27" monitor` with nobody quoting it opened a field that never
 *   closed, and every row after it disappeared into one cell.
 * - **The separator is read off the header line**: a comma, or a semicolon
 *   (Excel's Save As on a computer whose list separator is one — many Arabic
 *   and European Windows setups) or a tab (rows copied out of a sheet).
 * - **A row keeps its spreadsheet's number**, blank rows counted, so "line 4"
 *   is the row a seller sees as 4.
 * - **Digits typed on an Arabic keyboard are digits**, and `٫` is the decimal
 *   point, in the price, the was-price and the stock.
 *
 * ## Nothing is created from a file that contradicts itself
 *
 * Every row is checked and the problems are reported *with their line numbers*
 * before anything is written. A partial import is the worst outcome: the
 * seller cannot tell what landed, and running the corrected file again
 * duplicates whatever did. So the plan is all-or-nothing and the preview is
 * what they approve.
 *
 * ## The category guess never overrides a seller
 *
 * `suggestDepartment` is consulted only for a row that left the column empty.
 * It scores the title and description against each department's own words and
 * **returns null rather than guessing** when nothing matches — a product filed
 * under the wrong department is harder to find than one filed under none, and
 * "Other" is a department containing everything.
 */
import { DEPARTMENTS } from "../commerce/departments.js";
import { latinDigits } from "../commerce/typedQuantity.js";

/**
 * The most rows one upload may carry.
 *
 * A ceiling rather than no ceiling, because every row is written inside one
 * transaction: a file of fifty thousand lines would hold a connection open
 * long enough to look like an outage. Generous enough that no real catalog
 * meets it in one go, and the message says to split the file rather than
 * silently taking the first thousand — which is the `QueryGate` lie again.
 */
export const BULK_UPLOAD_LIMIT = 1000;

/**
 * What one row's cells may hold, which the server's `bulkCreate` refuses past.
 *
 * Its own schema reads these, so the two cannot drift: a cell over one of them
 * used to pass the preview and then have the whole file refused as "not in the
 * shape we expected", with no row named. The plan names the row instead.
 */
export const BULK_LIMITS = {
  title: 255,
  sku: 64,
  description: 20_000,
  imageUrl: 2000,
  category: 120,
  stock: 1_000_000,
} as const;

/* ------------------------------------------------------------------ csv --- */

/** What separates a file's fields. */
export type CsvSeparator = "," | ";" | "\t";

const SEPARATORS: readonly CsvSeparator[] = [",", ";", "\t"];

/** A spreadsheet row, with the number the spreadsheet gives it. */
export type CsvRecord = { line: number; cells: string[] };

/**
 * Every record of a file, blank ones included, read with one separator.
 *
 * A quote opens a quoted field only where the field starts (after any spaces,
 * which go): one in the middle of a field — an inch mark, a nickname — is a
 * quote, as a spreadsheet would show it.
 */
function records(body: string, separator: CsvSeparator, most = Infinity): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = "";
  let quoted = false;

  for (let index = 0; index < body.length && rows.length < most; index += 1) {
    const character = body[index];

    if (quoted) {
      if (character !== '"') { field += character; continue; }
      /* A doubled quote inside a quoted field is one quote. */
      if (body[index + 1] === '"') { field += '"'; index += 1; continue; }
      quoted = false;
      continue;
    }

    if (character === '"' && field.trim() === "") { field = ""; quoted = true; continue; }
    if (character === separator) { row.push(field); field = ""; continue; }
    if (character === "\r") continue;
    if (character === "\n") { row.push(field); rows.push(row); row = []; field = ""; continue; }
    field += character;
  }

  if (rows.length < most) {
    row.push(field);
    rows.push(row);
  }
  return rows;
}

const withoutMark = (text: string) => text.replace(/^\uFEFF/, "");

/**
 * The separator the header line uses: whichever splits it into the most
 * columns, a comma when none does better. Read with quoting, so a header
 * cell like "Price; KWD" in quotes does not count.
 */
export function csvSeparator(text: string): CsvSeparator {
  const body = withoutMark(text);
  let best: CsvSeparator = ",";
  let most = 0;
  for (const separator of SEPARATORS) {
    const count = records(body, separator, 1)[0]?.length ?? 0;
    if (count > most) { best = separator; most = count; }
  }
  return best;
}

/**
 * A spreadsheet's rows with their numbers, blank rows left out.
 *
 * Written out rather than pulled in: the grammar is small, the edge cases
 * above are the whole job, and a parser whose failure mode is "one seller's
 * catalog is silently wrong" is worth being able to read.
 */
export function readCsv(text: string): CsvRecord[] {
  /* Excel's BOM. Stripped once, here, so no column name ever carries it. */
  const body = withoutMark(text);
  return records(body, csvSeparator(body))
    .map((cells, index) => ({ line: index + 1, cells }))
    /* A file ending in a newline leaves one empty row; so does a blank line
       somebody left between blocks. Neither is a product — but the rows after
       it keep the numbers the spreadsheet gives them. */
    .filter(record => record.cells.some(cell => cell.trim() !== ""));
}

/** A spreadsheet's rows, from its text, blank ones left out. */
export function parseCsv(text: string): string[][] {
  return readCsv(text).map(record => record.cells);
}

/* -------------------------------------------------------------- columns --- */

/**
 * What each column is called, and what else it may be called.
 *
 * Aliases because a seller exports from their own system and "Product Name",
 * "name" and "title" are the same column — refusing a file over a header
 * somebody's ERP chose is the importer failing at the only step where it can
 * still be helpful. Matching is case-insensitive and ignores spaces and
 * underscores, so `Compare At Price` and `compare_at_price` are one thing.
 */
export const COLUMNS = {
  title: ["title", "name", "productname", "product"],
  sku: ["sku", "code", "barcode"],
  price: ["price", "sellingprice", "unitprice"],
  compareAtPrice: ["compareatprice", "wasprice", "rrp", "listprice"],
  stock: ["stock", "quantity", "qty", "onhand"],
  category: ["category", "department", "type", "producttype"],
  description: ["description", "details", "about"],
  imageUrl: ["imageurl", "image", "photo", "picture"],
} as const;

export type ColumnName = keyof typeof COLUMNS;

const normaliseHeader = (value: string) => value.trim().toLowerCase().replace(/[\s_-]/g, "");

/** Which column of the file each field came from, or -1 for absent. */
export function mapHeaders(header: string[]): Record<ColumnName, number> {
  const found = {} as Record<ColumnName, number>;
  for (const name of Object.keys(COLUMNS) as ColumnName[]) {
    const aliases = COLUMNS[name] as readonly string[];
    found[name] = header.findIndex(cell => aliases.includes(normaliseHeader(cell)));
  }
  return found;
}

/* ------------------------------------------------------------ the plan --- */

export type DraftProduct = {
  /** The file's own line number, so a problem can be pointed at. */
  line: number;
  title: string;
  sku: string | null;
  price: string;
  compareAtPrice: string | null;
  stock: number;
  /** What the seller typed, or what was guessed. Null when neither. */
  category: string | null;
  /** True when this row's department was guessed rather than given (3.3.5). */
  categoryGuessed: boolean;
  description: string;
  imageUrl: string | null;
};

export type RowProblem = {
  line: number;
  column: ColumnName | null;
  /** A message key, never a sentence: this is read on an Arabic page too. */
  reason:
    | "bulk.noTitle"
    | "bulk.badPrice"
    | "bulk.badStock"
    | "bulk.duplicateSku"
    | "bulk.missingColumns"
    | "bulk.longTitle"
    | "bulk.longSku"
    | "bulk.longDescription"
    | "bulk.longImage"
    | "bulk.stockTooHigh";
};

export type UploadPlan = {
  products: DraftProduct[];
  problems: RowProblem[];
  /** How many rows had their department guessed, for the line that says so. */
  guessed: number;
};

/** Money as this shop stores it: up to three decimal places, never a float. */
const MONEY = /^\d{1,9}(\.\d{1,3})?$/;

const cell = (row: string[], at: number) => (at >= 0 ? (row[at] ?? "").trim() : "");

/** A figure as a seller may type it: Arabic-Indic digits are digits and ٫ is the point. */
const figure = (text: string) => latinDigits(text).replace(/\u066B/g, ".");

/**
 * Turn a file into a plan, or into the reasons there is no plan.
 *
 * Nothing is written from this: the seller sees the rows and the problems and
 * presses the button, so an importer cannot surprise somebody with what it
 * decided a column meant.
 */
export function planUpload(text: string, categories: string[] = DEPARTMENTS.map(d => d.name)): UploadPlan {
  const rows = readCsv(text);
  if (rows.length < 2) {
    return { products: [], problems: [{ line: 1, column: null, reason: "bulk.missingColumns" }], guessed: 0 };
  }

  const header = mapHeaders(rows[0].cells);
  /* Title and price are the two a product cannot exist without — one is what
     it is, the other is what it costs, and `assertPriced` refuses to publish
     anything at zero anyway. */
  if (header.title < 0 || header.price < 0) {
    return { products: [], problems: [{ line: rows[0].line, column: null, reason: "bulk.missingColumns" }], guessed: 0 };
  }

  const products: DraftProduct[] = [];
  const problems: RowProblem[] = [];
  const seenSkus = new Set<string>();
  const refuse = (line: number, column: ColumnName, reason: RowProblem["reason"]) => { problems.push({ line, column, reason }); };

  for (const { line, cells: row } of rows.slice(1)) {
    const title = cell(row, header.title);
    if (!title) { refuse(line, "title", "bulk.noTitle"); continue; }
    if (title.length > BULK_LIMITS.title) { refuse(line, "title", "bulk.longTitle"); continue; }

    const price = figure(cell(row, header.price));
    if (!MONEY.test(price)) { refuse(line, "price", "bulk.badPrice"); continue; }

    const stockText = figure(cell(row, header.stock));
    const stock = stockText === "" ? 0 : Number(stockText);
    if (!Number.isInteger(stock) || stock < 0) { refuse(line, "stock", "bulk.badStock"); continue; }
    if (stock > BULK_LIMITS.stock) { refuse(line, "stock", "bulk.stockTooHigh"); continue; }

    const sku = cell(row, header.sku) || null;
    if (sku && sku.length > BULK_LIMITS.sku) { refuse(line, "sku", "bulk.longSku"); continue; }
    if (sku && seenSkus.has(sku.toLowerCase())) {
      /* A file naming one code twice contradicts itself, and picking either
         row is choosing for the seller. */
      refuse(line, "sku", "bulk.duplicateSku");
      continue;
    }

    const description = cell(row, header.description);
    if (description.length > BULK_LIMITS.description) { refuse(line, "description", "bulk.longDescription"); continue; }
    const imageUrl = cell(row, header.imageUrl) || null;
    if (imageUrl && imageUrl.length > BULK_LIMITS.imageUrl) { refuse(line, "imageUrl", "bulk.longImage"); continue; }
    if (sku) seenSkus.add(sku.toLowerCase());

    const compareAt = figure(cell(row, header.compareAtPrice));
    /* A department name too long to be one names nothing, as a misspelt one
       does, so it is read as none typed and guessed like an empty cell. */
    const written = cell(row, header.category);
    const typed = written.length > BULK_LIMITS.category ? "" : written;
    const guess = typed ? null : suggestDepartment(`${title} ${description}`, categories);

    products.push({
      line,
      title,
      sku,
      price,
      compareAtPrice: MONEY.test(compareAt) ? compareAt : null,
      stock,
      category: typed || guess,
      categoryGuessed: !typed && guess !== null,
      description,
      imageUrl,
    });
  }

  return { products, problems, guessed: products.filter(product => product.categoryGuessed).length };
}

/* ----------------------------------------------------- auto-categorising --- */

/**
 * The words that mean a department, in both languages.
 *
 * Keyed by slug rather than by name so a merchant department (one NetLet does
 * not know) simply has no words and is never guessed into — which is right:
 * these are NetLet's own departments, and inventing keywords for somebody else's
 * category would be guessing on their behalf.
 *
 * Arabic is here because half this catalog is typed in it, and an importer
 * that only understands English titles auto-categorises half a shop.
 */
export const DEPARTMENT_WORDS: Record<string, string[]> = {
  electronics: [
    "laptop", "phone", "mobile", "tablet", "camera", "headphone", "earbud", "speaker", "tv", "television",
    "monitor", "charger", "cable", "console", "router", "printer", "watch", "smart",
    "لابتوب", "هاتف", "جوال", "تابلت", "كاميرا", "سماعة", "سماعات", "تلفزيون", "شاشة", "شاحن", "ساعة",
  ],
  "home-and-kitchen": [
    "kettle", "pan", "pot", "cooker", "blender", "mug", "cup", "plate", "cutlery", "lamp", "cushion",
    "sofa", "chair", "table", "rug", "curtain", "towel", "mattress", "vacuum", "kitchen", "oven",
    "غلاية", "قدر", "مقلاة", "خلاط", "كوب", "صحن", "مصباح", "وسادة", "أريكة", "كرسي", "طاولة", "سجاد", "مطبخ",
  ],
  beauty: [
    "cream", "serum", "lipstick", "perfume", "shampoo", "lotion", "makeup", "skincare", "fragrance",
    "moisturiser", "moisturizer", "cleanser", "mascara", "nail",
    "كريم", "سيروم", "عطر", "شامبو", "مكياج", "عناية", "بشرة", "مرطب",
  ],
  style: [
    "shirt", "dress", "abaya", "trouser", "jeans", "shoe", "sneaker", "sandal", "bag", "handbag",
    "scarf", "jacket", "coat", "sunglasses", "belt", "cotton", "silk",
    "قميص", "فستان", "عباية", "بنطلون", "حذاء", "حقيبة", "وشاح", "جاكيت", "نظارة",
  ],
  grocery: [
    "rice", "oil", "sugar", "flour", "tea", "coffee", "milk", "cheese", "tomato", "date", "honey",
    "water", "juice", "spice", "kg", "litre", "liter", "pack",
    "أرز", "زيت", "سكر", "طحين", "شاي", "قهوة", "حليب", "جبن", "طماطم", "تمر", "عسل", "ماء", "عصير", "بهار",
  ],
  "health-and-wellness": [
    "vitamin", "supplement", "capsule", "protein", "whey", "omega", "collagen", "thermometer", "bandage",
    "first aid", "massager", "blood pressure",
    "فيتامين", "مكمل", "كبسولات", "بروتين", "كولاجين", "ميزان حرارة", "ضماد", "مساج",
  ],
  baby: [
    "baby", "diaper", "nappy", "nappies", "stroller", "pacifier", "feeding bottle", "crib", "onesie", "newborn", "infant",
    "حفاض", "حفاضات", "رضاعة", "عربة اطفال", "مواليد", "رضع", "لهاية",
  ],
  "toys-and-games": [
    "toy", "lego", "doll", "puzzle", "board game", "plush", "teddy", "remote control", "playset",
    "لعبة", "ألعاب", "العاب", "دمية", "ليغو", "بزل", "دبدوب",
  ],
  "sports-and-outdoors": [
    "dumbbell", "kettlebell", "treadmill", "yoga", "tent", "camping", "football", "basketball", "bicycle",
    "fishing", "swimming", "padel", "racket",
    "دمبل", "خيمة", "كشتة", "كرة", "دراجة", "سنارة", "سباحة", "بادل",
  ],
  automotive: [
    "car charger", "car mount", "car cover", "car wash", "car care", "car battery", "tyre", "tire", "engine oil",
    "motor oil", "dash cam", "dashcam", "wiper", "spark plug",
    "سيارة", "سيارات", "اطار", "تاير", "زيت محرك", "مساحات", "بواجي",
  ],
  "tools-and-home-improvement": [
    "drill", "hammer", "screwdriver", "wrench", "pliers", "toolbox", "tool kit", "sander", "paint roller",
    "garden hose", "lawn", "led bulb", "extension cord", "padlock",
    "دريل", "مطرقة", "شاكوش", "مفك", "منشار", "خرطوم", "لمبة", "قفل",
  ],
  "pet-supplies": [
    "pet food", "pet bed", "pet toy", "pets", "cat food", "dog food", "cat litter", "puppy", "kitten", "leash",
    "aquarium", "bird cage", "parrot", "hamster",
    "قطط", "كلاب", "قطة", "كلب", "حيوانات", "طيور", "حوض سمك",
  ],
  "books-and-stationery": [
    "book", "novel", "notebook", "pencil", "stationery", "stapler", "marker", "sketchbook", "crayon", "ballpoint",
    "كتاب", "كتب", "رواية", "دفتر", "قلم", "اقلام", "قرطاسية",
  ],
};

/**
 * Which department a title sounds like, or null.
 *
 * Deterministic and keyword-based, and that is the choice rather than a
 * shortcut. A model could be asked, and this codebase's own rule is that **a
 * model reorders and never chooses** — so the most a model could honestly do
 * here is pick among the departments this already scored, for an answer a word
 * match gets right on "Brass Reading Lamp". What it would add is a network
 * call, a key, a timeout and a failure branch on the one path where being
 * slow is most obvious: a seller waiting on a preview of four hundred rows.
 *
 * **Null is a real answer.** A product filed under the wrong department is
 * harder to find than one filed under none, and the seller sees every guess in
 * the preview before anything is written.
 */
export function suggestDepartment(text: string, categories: string[]): string | null {
  const haystack = ` ${text.toLowerCase()} `;

  let best: { name: string; score: number } | null = null;
  for (const department of DEPARTMENTS) {
    /* Only ever a department this shop actually carries: guessing into one
       that is not in the catalog files a product nowhere anybody can browse. */
    if (!categories.includes(department.name)) continue;

    const words = DEPARTMENT_WORDS[department.slug] ?? [];
    const score = words.reduce((total, word) => (haystack.includes(` ${word}`) ? total + 1 : total), 0);
    if (score > 0 && (!best || score > best.score)) best = { name: department.name, score };
  }

  return best?.name ?? null;
}

/**
 * The file a seller starts from.
 *
 * Shipped as text rather than a link to a document nobody updates: it is
 * generated from `COLUMNS`, so a column added here appears in the template on
 * the next build and the two cannot drift.
 */
export function templateCsv(): string {
  const header = (Object.keys(COLUMNS) as ColumnName[]).map(name => COLUMNS[name][0]).join(",");
  return `${header}\nBrass Reading Lamp,LAMP-01,24.500,31.000,12,,A warm brass lamp for a side table,https://example.com/lamp.jpg\n`;
}

/* ----------------------------------------------- the model's second pass --- */

/** Rows one request may ask a model to file, and requests an account an hour (3.3.5). */
export const MAX_CATEGORISE_ROWS = 100;
export const MAX_CATEGORISE_PER_HOUR = 30;

/**
 * What a model said about the rows the words could not place, held to the
 * shop: only a line that was asked about, only one of the departments this
 * shop carries, spelled as it spells them. Anything else — a department it
 * invented, a line nobody sent, "Other" — is no answer, for the reason
 * `suggestDepartment` returns null rather than guess.
 */
export function departmentsFromModel(reply: Record<string, unknown> | null, asked: number[], categories: string[] = DEPARTMENTS.map(d => d.name)): Record<number, string> {
  const filed: Record<number, string> = {};
  if (!reply) return filed;
  const lines = new Set(asked);
  for (const [key, value] of Object.entries(reply)) {
    const line = Number(key);
    if (!Number.isInteger(line) || !lines.has(line) || typeof value !== "string") continue;
    const name = categories.find(category => category.toLowerCase() === value.trim().toLowerCase());
    if (name) filed[line] = name;
  }
  return filed;
}
