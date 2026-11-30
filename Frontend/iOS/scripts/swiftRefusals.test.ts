import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A press the server refuses is said in the app too, the website's
   `mutationRefusals.test.ts`. A mutation sent with `try?` drops its refusal:
   the driver's "Stop sharing" was `_ = try? await …call(API.stopSharing)`
   followed by `stillVisible = false`, so a refused stop told the driver their
   last position was gone while shoppers could still see it. What is left must
   be a write nobody pressed for, named below with the reason nobody is told. */
const BACKGROUND: Record<string, string> = {
  categoriseImport: "a model's guess for an import's unplaced rows; without one they stay unplaced, as the import shows",
  deviceRequest: "asked by itself as the portal opens; a refusal leaves Ask for access, which says its own",
  fraudSeen: "marks a desk's alerts read as it opens",
  markNoticesRead: "marks a page read as it is opened",
  recordView: "counts a product page opened; nobody is told about a count",
  setDeliveryArea: "syncs the area chosen on the phone; the phone keeps it anyway",
  setDefaultAddress: "syncs the address in use; the phone's key carries it anyway",
};

const IOS = path.resolve(import.meta.dirname, "..");

function swiftFiles(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return swiftFiles(full);
    return entry.name.endsWith(".swift") ? [full] : [];
  });
}

const sources = swiftFiles(path.join(IOS, "NetLet")).map((file) => ({ file, text: readFileSync(file, "utf8") }));

/** Every `static let name = Procedure<…>(mutation: "…")`, by its Swift name. */
const mutations = new Set(
  sources.flatMap(({ text }) =>
    [...text.matchAll(/static let (\w+)\s*=\s*Procedure<[^\n]*?>\(mutation:/g)].map((match) => match[1]),
  ),
);

/** Each mutation sent with `try?`, its file and line. */
const dropped = sources.flatMap(({ file, text }) =>
  [...text.matchAll(/try\?\s+await\s+[\w.]*\.call\(API\.(\w+)/g)]
    .filter((match) => mutations.has(match[1]))
    .map((match) => ({
      name: match[1],
      where: `${path.relative(IOS, file)}:${text.slice(0, match.index).split("\n").length}`,
    })),
);

describe("an app mutation the server refuses is said", () => {
  it("reads the app's mutations", () => {
    expect(mutations.size).toBeGreaterThan(150);
  });

  it("never drops a refusal with try?, but for a write nobody pressed for", () => {
    expect(dropped.filter((call) => !(call.name in BACKGROUND)).map((call) => `${call.where} (${call.name})`)).toEqual([]);
  });

  it("names no background write the app does not send with try?", () => {
    const sent = new Set(dropped.map((call) => call.name));
    expect(Object.keys(BACKGROUND).filter((name) => !sent.has(name))).toEqual([]);
  });
});
