import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { PERMISSIONS_POLICY, STRICT_TRANSPORT_HEADER } from "./contentSecurity.js";

/*
 * The headers Vercel's CDN sends on the pages it serves itself.
 *
 * Every page the function does not answer — the home page, checkout, the
 * account, sign-in, and every page of admin.netlet.net, vendor.netlet.net and
 * delivery.netlet.net — is the built index.html, served by the CDN with
 * nothing helmet adds. Measured on the live site before this: admin.netlet.net
 * and /checkout answered with no X-Frame-Options and no Content-Security-Policy
 * at all, so any site could frame the admin portal under a decoy and have an
 * administrator press its buttons. `contentSecurity.ts` puts the script policy
 * in the page; framing cannot go in a meta tag, so it goes here.
 */
type Rule = { source: string; headers: { key: string; value: string }[]; has?: unknown; missing?: unknown };
const config = JSON.parse(readFileSync(path.resolve(import.meta.dirname, "../../../vercel.json"), "utf8")) as { headers: Rule[] };

/** Every header the rules send on a path, the last rule winning a name. */
function headersFor(pathname: string): Map<string, string> {
  const sent = new Map<string, string>();
  for (const rule of config.headers) {
    if (rule.has || rule.missing) continue;
    /* The rules used here are plain regular expressions; a `:name` parameter
       would need path-to-regexp, and the test says so rather than guessing. */
    if (/:\w/.test(rule.source)) throw new Error(`Read ${rule.source} with path-to-regexp`);
    if (!new RegExp(`^${rule.source}$`).test(pathname)) continue;
    for (const { key, value } of rule.headers) sent.set(key.toLowerCase(), value);
  }
  return sent;
}

const PAGES = ["/", "/checkout", "/account/orders", "/signin", "/admin/orders", "/devices", "/dispatch/scan", "/products/brass-lamp", "/google-return.html"];

describe("the pages Vercel serves itself", () => {
  it.each(PAGES)("%s cannot be framed", (page) => {
    const sent = headersFor(page);
    expect(sent.get("x-frame-options")).toBe("DENY");
    expect(sent.get("content-security-policy")).toMatch(/frame-ancestors 'none'/);
  });

  it.each(PAGES)("%s is not sniffed and keeps its address to itself", (page) => {
    const sent = headersFor(page);
    expect(sent.get("x-content-type-options")).toBe("nosniff");
    expect(sent.get("referrer-policy")).toBe("strict-origin-when-cross-origin");
    /* Apple's and Google's sign-in windows answer through the page that
       opened them, so the opener is kept for popups and cut for the rest. */
    expect(sent.get("cross-origin-opener-policy")).toBe("same-origin-allow-popups");
  });

  it.each(PAGES)("%s asks the device for nothing NetLet does not use, and is https for good", (page) => {
    const sent = headersFor(page);
    /* The function sends the same words (`security.ts`), so a product's page
       and the home page cannot allow different things. */
    expect(sent.get("permissions-policy")).toBe(PERMISSIONS_POLICY);
    expect(sent.get("strict-transport-security")).toBe(STRICT_TRANSPORT_HEADER);
  });

  it("keeps the camera, the microphone and the location for the pages that use them", () => {
    for (const used of ["camera", "microphone", "geolocation"]) expect(PERMISSIONS_POLICY).toContain(`${used}=(self)`);
    for (const never of ["usb", "serial", "display-capture"]) expect(PERMISSIONS_POLICY).toContain(`${never}=()`);
  });

  it("leaves the function's own answers to the function", () => {
    /* A catalogue's PDF, a document and a photo are the function's, each with
       the headers it chose: the PDF leaves the page's policy off so a browser
       can draw it. */
    for (const route of ["/api/trpc/commerce.products.list", "/api/catalogues/12", "/media/abc.webp"]) {
      expect(headersFor(route).has("content-security-policy")).toBe(false);
    }
  });
});
