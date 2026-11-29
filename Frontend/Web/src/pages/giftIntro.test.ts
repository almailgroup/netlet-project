/**
 * A gift list opened from its shared link does not tell the giver to type a
 * phone number. The page's intro is the finder's instruction ("Enter their
 * mobile number, or the name they show on their list…"), and above a list the
 * link already found it read as a step the giver had missed. Found by walking
 * a shared list as a relative would.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("the gift page's intro", () => {
  it("is the finder's alone", () => {
    const source = readFileSync(new URL("./GiftList.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/<PageHeading title=\{t\("gift\.heading"\)\} note=\{token \? undefined : t\("gift\.intro"\)\} \/>/);
  });
});
