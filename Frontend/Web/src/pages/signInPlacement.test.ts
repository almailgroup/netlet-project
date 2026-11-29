/**
 * The sign-in card's top holds still while its other ways in arrive.
 *
 * Apple's, Google's and the phone's buttons come with `auth.providers`, a
 * round trip after the form is drawn (the page's code is preloaded from the
 * HTML; the data starts with the app). The card was centred in `<main>` by
 * flex, so it moved up by half their height as they came: 0.03 on /signin and
 * 0.10 on /signup at 1024, in both languages. Its top is set from the window
 * now, so the card grows downward.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("the sign-in page's card", () => {
  const source = readFileSync(new URL("./SignIn.tsx", import.meta.url), "utf8");
  const main = /<main id="main"[^>]*>/.exec(source)?.[0] ?? "";

  it("reads the page's main", () => {
    expect(main).toContain("PAGE_SPACE");
  });

  it("is not centred by flex, which moves it as it grows", () => {
    expect(main).not.toMatch(/justify-center/);
  });

  it("takes its top from the window's height", () => {
    expect(main).toMatch(/lg:pt-\[max\(2rem,calc\(\(100svh_-_77px_-_50rem\)\/2\)\)\]/);
  });
});
