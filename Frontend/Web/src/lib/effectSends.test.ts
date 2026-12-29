/**
 * An effect that sends something sends it once.
 *
 * What `useMutation` returns is a new object each time the call moves on —
 * sent, answered, refused — so an effect that names it as a dependency and
 * sends from it runs again because it sent. The one that wrote a new account's
 * language up went round until the answer had been read back: a dozen and a
 * half requests on a fast connection, and on a slow one as many as the server
 * would take before refusing the shopper outright, at their very first
 * sign-in. An effect that sends holds itself to once by a ref.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const root = path.resolve(import.meta.dirname, "..");
const files = readdirSync(root, { recursive: true, encoding: "utf8" }).filter(name => /\.tsx?$/.test(name) && !/\.test\./.test(name));

/** Each effect's whole call, brackets matched. */
function effects(source: string): string[] {
  const found: string[] = [];
  for (const start of source.matchAll(/\buse(?:Layout)?Effect\(/g)) {
    let depth = 0;
    for (let at = start.index + start[0].length - 1; at < source.length; at += 1) {
      if (source[at] === "(") depth += 1;
      if (source[at] === ")" && --depth === 0) { found.push(source.slice(start.index, at + 1)); break; }
    }
  }
  return found;
}

describe("an effect that sends", () => {
  it("is held to once by a ref wherever it runs again when its own request moves on", () => {
    let read = 0;
    const loose: string[] = [];
    for (const name of files) {
      const source = readFileSync(path.join(root, name), "utf8");
      for (const effect of effects(source)) {
        read += 1;
        const deps = /,\s*\[([^[\]]*)\]\s*\)$/.exec(effect);
        for (const [, sender] of effect.matchAll(/\b(\w+)\.mutate(?:Async)?\(/g)) {
          const reruns = !deps || deps[1].split(",").some(dep => dep.trim() === sender);
          /* `if (sent.current) return` or `if (… || !sent.current)`, set before it sends. */
          if (reruns && !/\.current\s*=\s*/.test(effect.slice(0, effect.indexOf(`${sender}.mutate`)))) loose.push(`${name}: ${sender}`);
          /* Let go of however it ended, a refusal is sent again at once, for as long as it is refused. */
          if (reruns && /\.finally\([^;]*\.current\s*=\s*false/.test(effect)) loose.push(`${name}: ${sender} lets go after a refusal`);
        }
      }
    }
    expect(read).toBeGreaterThan(150);
    expect(loose).toEqual([]);
  });
});
