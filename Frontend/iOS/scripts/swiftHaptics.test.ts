import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* Every haptic in the app is one of the owner's own patterns (`Haptic`), played
   by `Haptics`, which asks the shopper's Off, Soft or Strong first. A system
   generator or a `sensoryFeedback` would be felt with haptics turned off and
   would not be one of the patterns; `HapticPlayer` called directly would skip
   the setting the same way. And a pattern nothing plays, or a call to a haptic
   the app no longer has, is a piece of the change left out. */
const SYSTEM = [/\bUI\w*FeedbackGenerator\b/, /\bsensoryFeedback\b/, /\bAudioServicesPlay\w+/];
const PLAYER = /\bHapticPlayer\b/;
const FOLDER = path.join("NetLet", "Utilities");
const PATTERNS = path.join(FOLDER, "Haptic.swift");
const DOOR = path.join(FOLDER, "Haptics.swift");

const IOS = path.resolve(import.meta.dirname, "..");

type Source = { file: string; text: string };

function swiftSources(dir: string): Source[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    if (!entry.name.endsWith(".swift")) return [];
    const text = readFileSync(full, "utf-8").replace(/\/\*[\s\S]*?\*\//g, "").replace(/(^|\s)\/\/.*$/gm, "$1");
    return [{ file: path.relative(IOS, full), text }];
  });
}

const lines = (sources: Source[], shapes: RegExp[]) =>
  sources.flatMap(({ file, text }) =>
    text.split("\n").flatMap((line, index) => (shapes.some((shape) => shape.test(line)) ? [`${file}:${index + 1}`] : [])),
  );

const app = ["NetLet", "NetLetShared", "NetLetWidgets"].flatMap((folder) => swiftSources(path.join(IOS, folder)));
const text = (file: string) => app.find((source) => source.file === file)?.text ?? "";

describe("haptics in the iPhone app", () => {
  it("are the owner's patterns and never the system's generators", () => {
    expect(app.length).toBeGreaterThan(250);
    expect(lines([{ file: "a", text: "UIImpactFeedbackGenerator(style: .medium)" }], SYSTEM)).toEqual(["a:1"]);
    expect(lines([{ file: "a", text: ".sensoryFeedback(.success, trigger: x)" }], SYSTEM)).toEqual(["a:1"]);
    expect(lines(app, SYSTEM)).toEqual([]);
  });

  it("go through the one door that asks Off, Soft or Strong", () => {
    expect(PLAYER.test(text(DOOR))).toBe(true);
    expect(lines(app.filter(({ file }) => file !== PATTERNS && file !== DOOR), [PLAYER])).toEqual([]);
  });

  it("are each played somewhere", () => {
    const cases = [...text(PATTERNS).split("var beats")[0].matchAll(/^\s*case ([\w, ]+)$/gm)].flatMap((found) =>
      found[1].split(",").map((name) => name.trim()),
    );
    expect(cases).toHaveLength(29);
    const elsewhere = app.filter(({ file }) => file !== PATTERNS).map((source) => source.text);
    const played = (name: string) =>
      elsewhere.some((source) =>
        source.split("\n").some((line) => new RegExp(`\\.${name}\\b`).test(line) && /Haptic|[fF]eel|play\(|haptic:/.test(line)),
      );
    expect(cases.filter((name) => !played(name))).toEqual([]);
  });

  /* A `ButtonStyle` only knows that a finger is down, and a finger comes down
     to scroll as often as to press, so a pattern played from one was felt with
     nothing opened. Each look is worn through `FeltButton`, which plays as the
     button acts. */
  it("are played as a button acts, never as a finger lands", () => {
    const looks = app.flatMap(({ file, text: source }) => [...source.matchAll(/struct (\w+)(?:<[^>]*>)?: ButtonStyle\b/g)].map((found) => ({ file, name: found[1] })));
    expect(looks.length).toBeGreaterThanOrEqual(18);
    const all = app.map(({ text: source }) => source).join("\n");
    expect(looks.filter(({ name }) => !name.endsWith("Look") || !all.includes(`look: ${name}(`))).toEqual([]);
    expect(lines(app, [/isPressed[^\n]*Haptics?\./, /pressHaptic/])).toEqual([]);
  });

  it("are asked for by a name the app has", () => {
    const declared = new Set([...text(DOOR).matchAll(/static (?:func|let|var) (\w+)/g)].map((found) => found[1]));
    const asked = app.flatMap(({ file, text: source }) => [...source.matchAll(/\bHaptics\.(\w+)/g)].map((found) => ({ file, name: found[1] })));
    expect(asked.length).toBeGreaterThan(100);
    expect(asked.filter(({ name }) => !declared.has(name))).toEqual([]);
  });
});
