/**
 * A guest asked to sign in for a better price is given the way to.
 *
 * The panel said "Sign in to ask for a price" and drew its Sign in button
 * only when the page handed it `onSignIn`; the bag's line did, the product
 * page did not, so a guest opening it on the product page met words and no
 * control. The panel opens the sign-in itself when nobody hands it one.
 * Found opening it as a guest at 390.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./PriceOfferPanel.tsx", import.meta.url), "utf8");

describe("the price request for a guest", () => {
  it("always draws the sign-in, opening its own dialog when the page hands none", () => {
    expect(source).not.toMatch(/\{onSignIn \? \(/);
    expect(source).toMatch(/const signIn = onSignIn \?\? \(\(\) => setSigningIn\(true\)\);/);
    expect(source).toMatch(/signingIn \? <Suspense fallback=\{null\}><AuthDialog open onClose=\{\(\) => setSigningIn\(false\)\} \/><\/Suspense> : null/);
  });
});
