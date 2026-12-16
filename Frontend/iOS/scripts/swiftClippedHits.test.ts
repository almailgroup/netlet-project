import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A clip in SwiftUI hides what spills past a view's box and leaves it
   pressable. The card picture on "Add a payment method" has two faint circles
   drawn past its corners and clipped away; the top one reached about 100
   points above the card, over the lower half of the PayPal tile on the English
   page, and a press there went to an invisible circle — PayPal could not be
   chosen from its lower half (iOS run 49693519008, the Visa test's hierarchy:
   the card form's area starting at y 280 under a tile at 246–362). A picture
   that fills its box or is moved inside it, and is then clipped, says where it
   can be pressed: `.contentShape(…)` with the clip's own shape, or
   `.allowsHitTesting(false)` for a picture nothing is meant to press.
   `RemoteImage` clips and shapes itself, so a fill through it is not one. */
const CLIP = /\.clipped\(|\.clipShape\(/;
const SPILLS = /\.scaledToFill\(\)|contentMode:\s*\.fill|\.offset\(|\.position\(/;
const SAYS_WHERE = /\.contentShape\(|\.allowsHitTesting\(false\)/;
const LOOK_BACK = 60;
const LOOK_ON = 4;

const IOS = path.resolve(import.meta.dirname, "..");
const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets"].map((folder) => path.join(IOS, folder));

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** How far a line opens (+) or closes (−) brackets, its strings left out. */
function opens(line: string): number {
  const code = line.replace(/"(?:[^"\\]|\\.)*"/g, '""');
  let depth = 0;
  for (const ch of code) {
    if (ch === "{" || ch === "(" || ch === "[") depth += 1;
    else if (ch === "}" || ch === ")" || ch === "]") depth -= 1;
  }
  return depth;
}

/** Every clip in a file, and the ones whose spilled content is left pressable, comments left out. */
export function clippedSpills(text: string): { clips: number; open: number[] } {
  const lines = text.split("\n").map((line) => line.replace(/\/\/.*$/, ""));
  const spillsOn = (line: string) => SPILLS.test(line) && !/\bRemoteImage\(/.test(line);
  let clips = 0;
  const open: number[] = [];
  lines.forEach((line, index) => {
    if (!CLIP.test(line)) return;
    clips += 1;
    // What this clip clips: the view it is a modifier of, read back to where
    // that view starts — its own modifiers, and whatever its brackets hold —
    // and no further than the clip before it in the same chain.
    let spills = spillsOn(line.split(CLIP)[0]);
    let depth = 0;
    for (let back = index - 1; back >= Math.max(0, index - LOOK_BACK) && !/^\s*[A-Za-z_]/.test(line); back -= 1) {
      const code = lines[back];
      const trimmed = code.trim();
      depth -= opens(code);
      if (depth > 0) {
        if (spillsOn(code)) spills = true;
        continue;
      }
      if (trimmed === "") continue;
      if (trimmed.startsWith(".")) {
        if (CLIP.test(code)) break;
        if (spillsOn(code)) spills = true;
        continue;
      }
      if (/^[}\])]/.test(trimmed)) {
        if (spillsOn(code)) spills = true;
        continue;
      }
      // The line the view starts on.
      if (spillsOn(code)) spills = true;
      break;
    }
    if (!spills) return;
    const after = lines.slice(index, index + LOOK_ON + 1).join("\n");
    if (!SAYS_WHERE.test(after)) open.push(index + 1);
  });
  return { clips, open };
}

describe("a clipped picture in the app", () => {
  it("is told apart from one that says where it can be pressed", () => {
    const circles = [
      "GeometryReader { box in",
      "    Circle().fill(Color.white.opacity(0.07))",
      "        .offset(x: box.size.width * 0.55, y: -box.size.width * 0.3)",
      "}",
      ".clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))",
    ];
    expect(clippedSpills(circles.join("\n")).open).toEqual([5]);
    expect(clippedSpills([...circles, ".allowsHitTesting(false)"].join("\n")).open).toEqual([]);
    expect(clippedSpills("Image(uiImage: p).resizable().scaledToFill()\n    .frame(width: 40, height: 40)\n    .clipShape(Circle())").open).toEqual([3]);
    expect(clippedSpills("Image(uiImage: p).resizable().scaledToFill()\n    .clipShape(Circle())\n    .contentShape(Circle())").open).toEqual([]);
    // A picture that fits its box spills nothing.
    expect(clippedSpills("Image(uiImage: p).resizable().scaledToFit()\n    .clipShape(Circle())").open).toEqual([]);
    // RemoteImage clips and shapes itself.
    expect(clippedSpills("RemoteImage(reference: url, contentMode: .fill)\n    .frame(width: 48, height: 48)\n    .clipShape(RoundedRectangle(cornerRadius: 10))").open).toEqual([]);
    // A clip reads back only to the clip before it.
    expect(clippedSpills("Image(uiImage: p).resizable().scaledToFill()\n    .clipped()\n    .contentShape(Rectangle())\n    .overlay(Color.clear.clipShape(Circle()))").open).toEqual([]);
    expect(clippedSpills("// .offset(x: 4)\nColor.red.clipShape(Circle())").open).toEqual([]);
  });

  it("never leaves what it clips away pressable", () => {
    const sources = APP_FOLDERS.flatMap(swiftSources);
    expect(sources.length).toBeGreaterThan(250);
    let clips = 0;
    const found = sources.flatMap(({ file, text }) => {
      const read = clippedSpills(text);
      clips += read.clips;
      return read.open.map((line) => `${file}:${line}`);
    });
    expect(clips).toBeGreaterThan(100);
    expect(found).toEqual([]);
  });

  it("is never RemoteImage's, which clips and shapes its own box", () => {
    const remote = readFileSync(path.join(IOS, "NetLet/Views/Components/RemoteImage.swift"), "utf-8");
    const box = remote.slice(remote.indexOf("PipelinedImage(url: url"), remote.indexOf("struct PipelinedImage"));
    expect(box).toMatch(/\.frame\(width: box\.size\.width, height: box\.size\.height\)[\s\S]*\.clipped\(\)[\s\S]*\.contentShape\(Rectangle\(\)\)/);
  });
});
