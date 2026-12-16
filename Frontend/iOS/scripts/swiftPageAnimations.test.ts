import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { IOS, codeOnly } from "./swiftSource.js";

/* An `.animation(_:value:)` hung on the whole app animates every change made
   in the same moment as its value — a cart line leaving with its toast, a
   page's layout as the search opened — and a page that moves under the
   shopper's scroll is the glitch `CartView` learnt to avoid ("an animation
   goes on the view that moves, never on a page"). The search and the toast
   carry their animations in layers of their own (`SearchLayer`,
   `ToastLayer`); this fails if one is hung on the tab view again. */

const ROOT = path.join(IOS, "NetLet", "App", "RootView.swift");

/** The modifiers chained onto the root's `TabView`, as their lines. */
export function tabViewChain(text: string): string[] {
  const code = codeOnly(text);
  const lines = code.split("\n");
  const start = lines.findIndex((line) => /^\s*TabView\(/.test(line));
  if (start === -1) return [];
  const indent = lines[start].match(/^\s*/)![0];
  // Past the tab view's own braces, to the first line back at its indentation.
  let depth = 0;
  let end = start;
  for (let i = start; i < lines.length; i += 1) {
    for (const ch of lines[i]) {
      if (ch === "{" || ch === "(" || ch === "[") depth += 1;
      else if (ch === "}" || ch === ")" || ch === "]") depth -= 1;
    }
    if (depth === 0) {
      end = i;
      break;
    }
  }
  // Then every line at that indentation that starts a modifier, until the
  // body's own close.
  const chain: string[] = [];
  for (let i = end + 1; i < lines.length; i += 1) {
    const line = lines[i];
    if (line.trim() === "") continue;
    const lead = line.match(/^\s*/)![0];
    if (lead.length < indent.length) break;
    if (lead === indent && line.trim().startsWith(".")) chain.push(line.trim());
  }
  return chain;
}

describe("the root tab view", () => {
  it("reads the modifiers chained onto it", () => {
    const sample = [
      "    var body: some View {",
      "        TabView(selection: x) {",
      "            Text(\"a\")",
      "                .animation(.default, value: 1)",
      "        }",
      "        .overlay { SearchLayer() }",
      "        .animation(.easeOut, value: app.toastMessage)",
      "    }",
    ].join("\n");
    expect(tabViewChain(sample)).toEqual([".overlay { SearchLayer() }", ".animation(.easeOut, value: app.toastMessage)"]);
  });

  it("carries no animation of its own", () => {
    const chain = tabViewChain(readFileSync(ROOT, "utf-8"));
    // It read the chain, not nothing: the overlays and every sheet hang there.
    expect(chain.length).toBeGreaterThan(10);
    expect(chain.filter((line) => line.startsWith(".animation("))).toEqual([]);
  });
});
