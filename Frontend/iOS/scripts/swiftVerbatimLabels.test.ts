import { describe, expect, it } from "vitest";
import { APP_FOLDERS, codeOnly, pastString, swiftSources } from "./swiftSource";

/* An accessibility name written as a string literal is a LocalizedStringKey to
   SwiftUI: it is looked up as a translation, and each piece put into it is
   formatted for the page's locale, which on the Arabic page wraps every piece
   in direction isolates (U+2068 … U+2069) and writes a number in Arabic-Indic
   digits. VoiceOver does not hear the marks, but a UI test matching the name
   does: "Sign out: Chrome on Windows" on the Arabic page no longer began with
   "تسجيل الخروج:", and the Arabic half of SignedInDevicesUITests found no
   button (iOS run 50642153459) while the English half passed. Every name here
   is already in the page's words, so it is handed over as it stands, through
   `Text(verbatim:)`. */
const MODIFIERS = ["accessibilityLabel", "accessibilityValue", "accessibilityHint"];

/** Each accessibility name written as a literal with something put into it, with its line. */
export function interpolatedNames(text: string): { modifier: string; line: number }[] {
  const code = codeOnly(text);
  // The blanked literal is spaces in `code`, so the spaces before it are skipped in the source.
  const call = new RegExp(`\\.(${MODIFIERS.join("|")})\\(`, "g");
  const found: { modifier: string; line: number }[] = [];
  for (const match of code.matchAll(call)) {
    let at = match.index + match[0].length;
    while (text[at] === " " || text[at] === "\n" || text[at] === "\t") at += 1;
    if (text[at] !== '"') continue;
    const literal = text.slice(at, pastString(text, at));
    if (literal.includes("\\(")) found.push({ modifier: match[1], line: text.slice(0, at).split("\n").length });
  }
  return found;
}

describe("an accessibility name is handed over as it stands", () => {
  const files = APP_FOLDERS.flatMap(swiftSources);

  it("reads the app's sources", () => {
    expect(files.length).toBeGreaterThan(300);
  });

  it("finds the shape that failed in Arabic, and only that", () => {
    expect(interpolatedNames('Button("x") {}\n  .accessibilityLabel("\\(a): \\(b)")')).toEqual([{ modifier: "accessibilityLabel", line: 2 }]);
    expect(interpolatedNames('.accessibilityValue("\\(count)")')).toHaveLength(1);
    expect(interpolatedNames('.accessibilityLabel(Text(verbatim: "\\(a): \\(b)"))')).toEqual([]);
    expect(interpolatedNames('.accessibilityLabel(name)')).toEqual([]);
    expect(interpolatedNames('.accessibilityLabel("Close")')).toEqual([]);
    expect(interpolatedNames('// .accessibilityLabel("\\(a)")')).toEqual([]);
  });

  it("no view writes one as a literal with pieces put into it", () => {
    const found = files.flatMap(({ file, text }) => interpolatedNames(text).map((f) => `${file}:${f.line} .${f.modifier}`));
    expect(found).toEqual([]);
  });
});
