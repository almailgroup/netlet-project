/**
 * NetLet's phone is written the one way a person reads it out.
 *
 * The footer wrote "+965 5080 8606" (`displayNumber`), and the help centre and
 * the account's help wrote the same number raw, "+96550808606" — eleven
 * digits nobody can read off a screen into a dial pad. Found on /help at 390.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const src = path.resolve(import.meta.dirname, "..");

function sources(): [string, string][] {
  const out: [string, string][] = [];
  const walk = (dir: string) => {
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.name.endsWith(".tsx")) out.push([path.relative(src, full), readFileSync(full, "utf8")]);
    }
  };
  walk(src);
  return out;
}

describe("a number shoppers call", () => {
  it("reads every page", () => {
    expect(sources().length).toBeGreaterThan(200);
  });

  it("is never drawn as raw digits after a plus", () => {
    const raw = sources()
      .filter(([, source]) => /\+\{(phone|whatsapp|number|contact\.\w+)\}/.test(source))
      .map(([file]) => file);
    expect(raw).toEqual([]);
  });
});
