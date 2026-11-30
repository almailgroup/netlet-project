import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A button greyed out over an empty box says nothing about why: the press
   does nothing and nobody is told what is missing. The website's forms say
   it under the box once the button is pressed (`formValidation.test.ts`), and
   so do the app's now — the payout's bank reference, a review's reason, a
   store's damage report, the applications desk, a price answer, /sell's
   store name and about twenty more greyed out over their box.

   This reads every `.disabled(…)` in the app's views and names each clause
   that waits on a box's trimmed text, or on a number typed in it reading as
   one (`PhoneNumber.normalise(typed) == nil` greyed the wishlists' Save,
   `!valid` a shipment's count, `amount <= 0` a shelf's Receive, a trim
   taken first, `trimmed.isEmpty` or `empty`, the support forms' Send). A figure
   greyed over a problem it says beside the box — a reorder point, a
   packing rate — is in the list below. A helper with its sentence beside it
   — a code box's Apply, the AI drafts, a type-the-name-to-delete box — is
   named in the list below with its reason. */
const IOS = path.resolve(import.meta.dirname, "..");
const VIEWS = path.join(IOS, "NetLet", "Views");

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** What `.disabled(` holds, to its closing parenthesis. */
function disabledArguments(text: string): string[] {
  const found: string[] = [];
  for (const match of text.matchAll(/\.disabled\(/g)) {
    let depth = 1;
    let i = match.index! + match[0].length;
    const start = i;
    for (; i < text.length && depth > 0; i += 1) {
      if (text[i] === "(") depth += 1;
      else if (text[i] === ")") depth -= 1;
    }
    found.push(text.slice(start, i - 1));
  }
  return found;
}

/** Each clause that greys a button out over a box's words, named by the box. */
function greyedOver(text: string): string[] {
  return disabledArguments(text).flatMap((argument) =>
    argument
      .split(/\|\||&&/)
      .filter((clause) => /trimmingCharacters\([^)]*\)(\.lowercased\(\))?\.(isEmpty|count\s*<)|==\s*""|\.normalise\([^)]*\)\s*==\s*nil|^\s*!valid\s*$|amount\s*<=\s*0|^\s*(empty|trimmed\.isEmpty)\s*$|^\s*problem\s*!=\s*nil\s*$/.test(clause))
      .map((clause) => (clause.trim().replace(/^!/, "").match(/[A-Za-z_][A-Za-z0-9_.]*/)?.[0] ?? clause.trim()).replace(/\.trimmingCharacters$/, "")),
  );
}

const ALLOWED = new Set([
  /* A code's Apply sits in the box it applies, as on the website. */
  "NetLet/Views/Cart/BagSavingsCard.swift (draft)",
  /* The AI drafts work from a box beside them and say what they draft from. */
  "NetLet/Views/Sell/NewListingView.swift (model.draft.title)",
  "NetLet/Views/Portal/PortalHelpDeskViews.swift (topic)",
  /* A shelf's reorder point says "A reorder point is a whole number…" under it. */
  "NetLet/Views/Portal/PortalDeskViews.swift (valid)",
  /* Each says its problem beside the button as it is typed or chosen: a
     stock move (its stepper at zero is nothing to apply), a shipment to
     NetLet, membership bought with points (the cost line), and the chat's
     Send over an empty draft, the convention every messaging app keeps. */
  "NetLet/Views/Portal/PortalProductEditorView.swift (problem)",
  "NetLet/Views/Portal/PortalFulfilmentView.swift (problem)",
  "NetLet/Views/Account/AccountView.swift (problem)",
  "NetLet/Views/Assistant/ChatParts.swift (problem)",
]);

describe("an app button", () => {
  const sources = swiftSources(VIEWS);

  it("is read", () => {
    expect(sources.length).toBeGreaterThan(100);
    expect(sources.flatMap((source) => disabledArguments(source.text)).length).toBeGreaterThan(150);
  });

  it("greys no button out over an empty box", () => {
    const greyed = sources
      .flatMap((source) => greyedOver(source.text).map((box) => `${source.file} (${box})`))
      .filter((where) => !ALLOWED.has(where));
    expect(greyed).toEqual([]);
  });
});
