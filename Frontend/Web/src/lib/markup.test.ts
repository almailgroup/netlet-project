/**
 * Markup invariants across client page code, enforced by reading the source.
 *
 * Both rules here are the kind that cost nothing to follow and are invisible
 * when broken: the page still renders, in the wrong language's direction or
 * with forty image requests in flight. A reviewer will not catch either
 * reliably, so a test does.
 *
 * --- 1. `dir` on a block element does two jobs, and page code usually wants one.
 *
 * Setting `dir="ltr"` isolates the text run *and* moves the whole block to the
 * left of its container. On an Arabic page that is how an email address ends
 * up alone at the far edge while the label above it hugs the other side — the
 * account card, the people list and the store header all did exactly that.
 *
 * The fix is `<bdi dir="ltr">` around the value: the run reads left to right,
 * the line it sits on still takes the page's side. So `dir="ltr"` is allowed
 * only where taking a side is the actual intent:
 *
 * - a form control, where it sets the direction the shopper types in;
 * - an inline run (`span`, `time`, `bdi`), which has no side of its own;
 * - `pre`, where the content is a stack trace and left-aligned is correct.
 *
 * `dir="auto"` is deliberately not policed. On merchant prose — a description,
 * a specification row — flipping the block is the documented intent: the text
 * is in whatever language the merchant typed and should be laid out as such.
 *
 * --- 2. Every `<img>` states how it loads.
 *
 * There was one `loading="lazy"` in the whole storefront, so a category page
 * fired every product photo at once — worst exactly where NetLet sells, on a
 * phone. The rule is that the attribute is present, not what it says: the
 * picture of the product on its own page should be `eager`, and the answer is
 * a judgement about the page rather than something a test can make.
 *
 * --- 3. There is one dropdown, and it is the shop's.
 *
 * A native `<select>` opens the operating system's list — grey, square, in
 * the system font — under fields that are otherwise NetLet's own, and the
 * owner asked for every one of them to be designed. `components/ui/Select.tsx`
 * takes the same `<option>` children and the same `onChange`, so a new one
 * written the old way is a one-letter fix; this is what notices it.
 *
 * --- 4. One hover tint.
 *
 * The header's controls shade navy at 6% under a pointer, and the owner asked
 * for everything on the site to answer a pointer that way. Before, nine greys
 * a shade apart did the job on different pages — #f7f9fc, #f2f5f9, #e7edf5,
 * pearl — which read as nine designers. A bare control gets the tint from the
 * stylesheet with no class at all; one with its own fill takes the tint
 * (`hover:bg-[#0a285a]/[.06]`) or, on white, the same colour solid
 * (`hover:bg-[#f0f2f5]`). The rest of the allowed list is a state's own
 * colour: a darker step of a filled navy or red button, a pale red under red
 * words, a white tint on navy.
 */
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const INLINE_OR_TYPED = new Set(["input", "textarea", "span", "time", "bdi", "pre"]);

/**
 * Source with its comments removed.
 *
 * Both guards below read markup out of the file, and this codebase explains
 * itself at length — `Thumb.tsx` describes the broken-image case in prose
 * containing a literal `<img>`, and half the files here discuss `dir="ltr"` by
 * name. Scanned raw, a guard reports its own documentation as a violation,
 * which trains everybody to ignore it.
 *
 * Block and JSX comments go; line comments only when they begin a line, so a
 * `https://` inside a string survives.
 */
function withoutComments(source: string): string {
  return source
    .replace(/\/\*[\s\S]*?\*\//g, "")
    .replace(/^[ \t]*\/\/.*$/gm, "");
}

/** Every `.tsx` under the client, as `[repo-relative path, source]`. */
function clientSources(): [string, string][] {
  const root = path.resolve(import.meta.dirname, "../..");
  const out: [string, string][] = [];
  const walk = (dir: string) => {
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      if (entry.name.startsWith(".")) continue;
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      // The unused shadcn primitives are left as they came.
      else if (entry.name.endsWith(".tsx") && !full.includes(`${path.sep}ui${path.sep}`)) {
        out.push([path.relative(root, full), withoutComments(readFileSync(full, "utf-8"))]);
      }
    }
  };
  walk(path.join(root, "src"));
  return out;
}

/**
 * The tag each `dir="ltr"` sits on: walk back to the `<` that opened the tag,
 * refusing to cross a `>` so an attribute is never credited to an element that
 * already closed.
 */
function tagsCarryingLtr(source: string): string[] {
  const tags: string[] = [];
  for (const match of source.matchAll(/dir="ltr"/g)) {
    const before = source.slice(0, match.index);
    const open = before.lastIndexOf("<");
    if (open === -1 || before.slice(open).includes(">")) continue;
    const name = /^<\s*([A-Za-z][\w.-]*)/.exec(before.slice(open))?.[1];
    if (name) tags.push(name);
  }
  return tags;
}

describe("bidi isolation", () => {
  it("keeps dir=ltr off block elements", () => {
    const offenders = clientSources().flatMap(([file, source]) =>
      tagsCarryingLtr(source)
        .filter((tag) => !INLINE_OR_TYPED.has(tag))
        .map((tag) => `${file}: <${tag} dir="ltr">`),
    );
    expect(offenders).toEqual([]);
  });

  it("finds the tag an attribute belongs to", () => {
    expect(tagsCarryingLtr(`<p dir="ltr">x</p>`)).toEqual(["p"]);
    expect(tagsCarryingLtr(`<p className="a"\n  dir="ltr"\n>x</p>`)).toEqual(["p"]);
    expect(tagsCarryingLtr(`<p><bdi dir="ltr">x</bdi></p>`)).toEqual(["bdi"]);
    // Past the closing bracket the attribute belongs to no tag at all.
    expect(tagsCarryingLtr(`<p>dir="ltr"</p>`)).toEqual([]);
  });
});

/**
 * The whole attribute list of every `<img …>` in a file, one string each.
 *
 * Scanned rather than matched with a regex, because JSX puts `>` inside an
 * attribute: `onError={() => reset()}` ends the tag as far as `[^>]` is
 * concerned, so a regex reads the attributes up to the arrow and reports a
 * perfectly correct image as missing everything after it. Tracking brace depth
 * is the difference between a guard and a guard that cries wolf.
 */
function imageTags(source: string): string[] {
  const tags: string[] = [];
  for (const match of source.matchAll(/<img\b/g)) {
    let depth = 0;
    let index = match.index + match[0].length;
    const start = index;
    while (index < source.length) {
      const char = source[index];
      if (char === "{") depth += 1;
      else if (char === "}") depth -= 1;
      else if (char === ">" && depth === 0) break;
      index += 1;
    }
    tags.push(source.slice(start, index).replace(/\/$/, ""));
  }
  return tags;
}

/**
 * The element whose only child is a merchant's product title, and whether it
 * takes the title's own direction. A title is merchant text in whatever
 * language was typed; inside the Arabic page an English one took the page's
 * direction, so a clamped or truncated title put its "…" at the wrong end —
 * "…EXYNOS 2600, 12GB RAM".
 */
const TITLE = /<([A-Za-z][\w.]*)((?:[^<>]|=>)*)>\s*\{(product\.title|item\.product\.title|lineTitle\([^)]*\)|line\.productTitle)\}\s*<\//g;

function titlesWithoutDirection(source: string): string[] {
  const found: string[] = [];
  for (const match of source.matchAll(TITLE)) {
    const [, tag, attributes, expression] = match;
    if (tag === "bdi" || /\bdir="auto"/.test(attributes) || /\bdir=\{/.test(attributes)) continue;
    /* Not drawn as text: an option of the shop's own dropdown is named by it. */
    if (tag === "option") continue;
    found.push(`<${tag}>{${expression}}`);
  }
  return found;
}

describe("product titles", () => {
  it("take their own direction wherever they are drawn", () => {
    const offenders = clientSources().flatMap(([file, source]) =>
      titlesWithoutDirection(source).map(entry => `${file}: ${entry}`));
    expect(offenders).toEqual([]);
  });

  it("reads a title on a tag with an arrow function among its attributes", () => {
    expect(titlesWithoutDirection(`<Link href={href} onClick={() => go()} className="x">{product.title}</Link>`)).toEqual(["<Link>{product.title}"]);
    expect(titlesWithoutDirection(`<p dir="auto" className="x">{product.title}</p>`)).toEqual([]);
    expect(titlesWithoutDirection(`<bdi>{product.title}</bdi>`)).toEqual([]);
  });
});

describe("image loading", () => {
  it("gives every image an explicit loading strategy", () => {
    const offenders = clientSources().flatMap(([file, source]) =>
      imageTags(source)
        .filter((attributes) => !/\bloading=/.test(attributes))
        .map((attributes) => `${file}: <img ${attributes.trim().replace(/\s+/g, " ").slice(0, 70)}…>`),
    );
    expect(offenders).toEqual([]);
  });

  it("reads a tag's attributes whether it is written on one line or many", () => {
    expect(imageTags(`<img src="a" loading="lazy" />`)).toEqual([` src="a" loading="lazy" `]);
    expect(imageTags(`<img\n  src="a"\n  loading="lazy"\n/>`)).toHaveLength(1);
    expect(imageTags(`<img src="a" /><img src="b" />`)).toHaveLength(2);
    expect(imageTags(`no images here`)).toEqual([]);
    /*
     * The one a regex gets wrong: the arrow in a handler is a `>`, so matching
     * to the first `>` truncates the attributes and reports a correct image as
     * missing its loading strategy.
     */
    expect(imageTags(`<img src="a" onError={() => reset()} loading="lazy" />`)[0])
      .toContain(`loading="lazy"`);
  });

  it("reads code, not the prose explaining it", () => {
    const documented = `/** Handles a broken <img> by drawing a fallback. */\nconst x = 1;`;
    expect(imageTags(withoutComments(documented))).toEqual([]);
    // A line comment goes; a URL that merely looks like one does not.
    expect(withoutComments(`  // <img src="x">\nconst u = "https://a.test/b";`))
      .toContain("https://a.test/b");
  });
});

describe("dropdowns", () => {
  it("draws every select with the shop's own", () => {
    const native = clientSources()
      .filter(([, source]) => /<select[\s>]/.test(source))
      .map(([file]) => file);
    expect(native).toEqual([]);
  });
});

describe("hover", () => {
  const ALLOWED = new Set([
    "hover:bg-[#0a285a]/[.06]", // the header's tint
    "hover:bg-[#f0f2f5]", // the same, solid, on a white fill
    "hover:bg-[#0d3372]", // a step of navy on a navy button
    "hover:bg-[#7a2a1e]", // a step of red on a red button
    "hover:bg-[#fdeceb]", // under red words
    "hover:bg-[#fdf5f3]",
    "hover:bg-[#fff5f3]",
    "hover:bg-white/[.12]", // the tint on navy
    "hover:bg-transparent", // a part of a control that shades as a whole
    "disabled:hover:bg-white",
  ]);

  it("shades every control with the one tint", () => {
    const strays = clientSources().flatMap(([file, source]) =>
      [...source.matchAll(/(?:[\w-]+:)*hover:bg-[^\s"'`}]+/g)]
        .map(match => match[0].replace(/^(?:(?!disabled:)[\w-]+:)*(?=(?:disabled:)?hover:)/, ""))
        .filter(cls => !ALLOWED.has(cls))
        .map(cls => `${file}: ${cls}`),
    );
    expect(strays).toEqual([]);
  });
});

/**
 * A row that scrolls sideways never scrolls up and down.
 *
 * `overflow-x: auto` alone makes `overflow-y` auto too, so anything that
 * sticks out of a row by a pixel lets a trackpad or a wheel scroll the row
 * vertically and cut its cards off. The owner met it on Bestsellers: the big
 * outlined places are set at a line height of 0.8, so each figure's text box
 * hangs 20px under its own box (13px on a phone), and the row scrolled down by
 * those 20px. Every sideways row says `overflow-y-hidden` beside it, or names
 * the vertical scroll it means to have.
 */
describe("sideways rows", () => {
  /** Every `.tsx` under the client, the `ui/` folders included. */
  function everySource(): [string, string][] {
    const root = path.resolve(import.meta.dirname, "../..");
    const out: [string, string][] = [];
    const walk = (dir: string) => {
      for (const entry of readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) walk(full);
        else if (entry.name.endsWith(".tsx")) out.push([path.relative(root, full), withoutComments(readFileSync(full, "utf-8"))]);
      }
    };
    walk(path.join(root, "src"));
    return out;
  }

  /** The class string each sideways scroll sits in: back to its opening quote, on to the same quote. */
  function sidewaysClasses(source: string): string[] {
    const found: string[] = [];
    for (const match of source.matchAll(/\boverflow-x-(?:auto|scroll)\b/g)) {
      const before = source.slice(0, match.index);
      const open = Math.max(before.lastIndexOf('"'), before.lastIndexOf("`"), before.lastIndexOf("'"));
      const quote = source[open];
      const close = source.indexOf(quote, match.index);
      found.push(source.slice(open + 1, close === -1 ? undefined : close));
    }
    return found;
  }

  const rows = everySource().flatMap(([file, source]) => sidewaysClasses(source).map(classes => [file, classes] as const));

  it("reads every sideways row", () => {
    /* A guard that finds nothing passes; count what it read. */
    expect(rows.length).toBeGreaterThanOrEqual(25);
  });

  it("keeps each from scrolling vertically", () => {
    const offenders = rows
      .filter(([, classes]) => !/\boverflow-y-(?:hidden|auto|scroll)\b/.test(classes))
      .map(([file, classes]) => `${file}: ${classes}`);
    expect(offenders).toEqual([]);
  });

  it("finds the class string a sideways scroll belongs to", () => {
    expect(sidewaysClasses(`<ul className="flex overflow-x-auto pb-1">`)).toEqual(["flex overflow-x-auto pb-1"]);
    expect(sidewaysClasses("<ul className={`flex overflow-x-auto ${extra}`}>")).toEqual(["flex overflow-x-auto ${extra}"]);
  });
});

/**
 * Every opening tag in a file, as `[name, attributes]`, read with the brace
 * depth so a `>` inside `{…}` does not end it.
 */
function openingTags(source: string): [string, string][] {
  const tags: [string, string][] = [];
  for (const match of source.matchAll(/<([a-z][\w]*)(?=[\s>])/g)) {
    let depth = 0;
    let index = match.index + match[0].length;
    const start = index;
    while (index < source.length) {
      const char = source[index];
      if (char === "{") depth += 1;
      else if (char === "}") depth -= 1;
      else if (char === ">" && depth === 0) break;
      index += 1;
    }
    tags.push([match[1], source.slice(start, index)]);
  }
  return tags;
}

/** An element with a direction of its own that carries logical inline spacing. */
function spacingAgainstItsOwnDirection(source: string): string[] {
  const found: string[] = [];
  for (const [name, attributes] of openingTags(source)) {
    if (name === "input" || name === "textarea") continue;
    const ownDirection = name === "bdi" || /\bdir=["{]/.test(attributes);
    const spacing = /className=[{"][^>]*?(?<![\w:-])(?:ms|me|ps|pe)-(?:\d|\[|px|auto)/.exec(attributes);
    if (ownDirection && spacing) found.push(`<${name}${attributes.slice(0, 80)}`);
  }
  return found;
}

describe("spacing beside a run with its own direction", () => {
  /* A logical margin or padding resolves against the element's own direction,
     so on an isolate (`<bdi>`, `dir="auto"`, `dir="ltr"`) holding Latin text
     on the Arabic page it landed on the run's far side: a product's option
     read "40Size:" with no gap, and the margin meant to part them sat at the
     outer edge. The gap belongs to the parent, in the page's direction. */
  it("is never on the run itself", () => {
    const offenders = clientSources().flatMap(([file, source]) =>
      spacingAgainstItsOwnDirection(source).map((tag) => `${file}: ${tag}`),
    );
    expect(offenders).toEqual([]);
  });

  it("finds it on an isolate and leaves the page's own spacing alone", () => {
    expect(spacingAgainstItsOwnDirection(`<bdi className="ms-1.5 font-semibold">x</bdi>`)).toHaveLength(1);
    expect(spacingAgainstItsOwnDirection(`<span dir="auto" className="ms-2">x</span>`)).toHaveLength(1);
    expect(spacingAgainstItsOwnDirection(`<span className="ms-2"><bdi>x</bdi></span>`)).toEqual([]);
    expect(spacingAgainstItsOwnDirection(`<bdi className="px-1.5">x</bdi>`)).toEqual([]);
    expect(spacingAgainstItsOwnDirection(`<input dir="ltr" className="ps-10" />`)).toEqual([]);
    expect(spacingAgainstItsOwnDirection(`<span dir="ltr" className="rtl:ps-2">x</span>`)).toEqual([]);
  });
});

/** A `dir="auto"` element whose first words are the page's own hidden label. */
function directionDecidedByLabel(source: string): string[] {
  return [...source.matchAll(/dir="auto"[^>]*>\s*<span className="sr-only">\{t\([^)]*\)/g)].map(match => match[0].replace(/\s+/g, " "));
}

describe("a run that takes its own direction", () => {
  /* `dir="auto"` reads the first strong letter inside it, hidden words
     included: the co-pilot's bubbles opened on "أنت:" for a screen reader, so
     an English question on the Arabic page read "?How are sales". */
  it("never starts with the page's own hidden label", () => {
    expect(clientSources().flatMap(([file, source]) => directionDecidedByLabel(source).map(tag => `${file}: ${tag}`))).toEqual([]);
  });

  it("finds one, and lets the label sit outside", () => {
    expect(directionDecidedByLabel(`<p dir="auto" className="x">\n  <span className="sr-only">{t("copilot.you")}: </span>{turn.text}</p>`)).toHaveLength(1);
    expect(directionDecidedByLabel(`<p><span className="sr-only">{t("copilot.you")}: </span><span dir="auto">{turn.text}</span></p>`)).toEqual([]);
  });
});
