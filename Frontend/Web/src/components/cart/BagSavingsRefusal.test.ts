/**
 * A code checkout refuses is said, the way a line's code box says it.
 *
 * The order's discount code and gift card boxes drew their refusal ("We do
 * not recognise that code.") as a `role="status"` paragraph inserted with its
 * words, which a screen reader often does not announce, and left the field
 * unmarked — so somebody pressing Enter on a wrong code heard nothing. The
 * line's own code box (`LineCode`) already said it as an alert on an invalid
 * field. Found by walking checkout by keyboard at 1440.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./BagSavings.tsx", import.meta.url), "utf8");
const box = source.slice(source.indexOf("function CodeBox("), source.indexOf("export function PointsSwitch("));

describe("the order's code box", () => {
  it("reads the box", () => {
    expect(box).toContain("placeholder=");
  });

  it("marks the field invalid on a refusal", () => {
    expect(box).toMatch(/aria-invalid=\{saysNo \? true : undefined\}/);
  });

  it("says a refusal as an alert and a code taken as a status", () => {
    expect(box).toMatch(/role=\{saysNo \? "alert" : "status"\}/);
  });
});
