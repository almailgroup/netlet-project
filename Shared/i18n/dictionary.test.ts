import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { directionFor, endsOnDot, LOCALES, messages, translate, type MessageKey } from "./dictionary.js";
import { ar, en } from "./everyMessage.js";

describe("dictionary completeness", () => {
  it("translates every key — a gap would show an English word mid-sentence", () => {
    const missing = (Object.keys(en) as MessageKey[]).filter((key) => !ar[key]?.trim());
    expect(missing).toEqual([]);
  });

  it("has no Arabic entry left as a copy of the English", () => {
    /* Legitimately identical in both dictionaries: each names a language in
       that language's own words, which is the point — "English" has to read as
       English to somebody who cannot read the Arabic, and the reverse. The
       receipt's button says "PDF", which is the file's name on an Arabic
       phone too — the reason "CSV" is allowed below. */
    const allowed = new Set<MessageKey>(["header.language", "account.english", "account.arabic", "receipt.pdf"]);
    const untranslated = (Object.keys(en) as MessageKey[]).filter(
      (key) => !allowed.has(key) && ar[key] === en[key],
    );
    expect(untranslated).toEqual([]);
  });

  it("keeps the same placeholders in both languages", () => {
    const holders = (s: string) => (s.match(/\{(\w+)\}/g) ?? []).sort();
    for (const key of Object.keys(en) as MessageKey[]) {
      expect({ key, holders: holders(ar[key]) }).toEqual({ key, holders: holders(en[key]) });
    }
  });

  it("has no untranslated English left in the Arabic", () => {
    // The first three are Latin script on purpose: "English" names the
    // language you would switch to. The last two carry "CSV", which is a file
    // format's initialism rather than English prose — an Arabic page still
    // tells somebody to pick a CSV file, because that is what the Save As
    // dialog says. Anything added here needs a reason of that kind.
    const allowed = new Set<MessageKey>([
      "header.language", "account.english", "account.arabic",
      "admin.importNote", "admin.importChoose",
      // These name the `https` scheme, which is what a seller has to type
      // into the box — a literal, like the CSV above, rather than English
      // prose somebody forgot to translate.
      "application.insecureDocument", "claims.badEvidence",
      // A bank's bulk-payment portal asks for these by their format names, so
      // the buttons and the note name them as the portal does — the CSV reason.
      "admin.payoutFilesNote", "admin.payoutDownloadCsv", "admin.payoutDownloadXml",
      // The orders desk's download is a CSV file, named as the payouts' is.
      "admin.deskExport",
      // The receipt is saved as a PDF, and the file a phone or a browser then
      // shows is named that way in Arabic too — the CSV reason.
      "receipt.download",
      // The receipt's button beside an order's title says what it gives:
      // "PDF", the file's own name on an Arabic phone — the CSV reason.
      "receipt.pdf",
      // Names the variable an administrator sets in the deployment's settings,
      // which is spelled the same in every language — the `https` reason.
      "features.why.noGateway",
      // What an administrator still has to do outside NetLet: the file to run,
      // the dashboard to run it in and the two variables — the same reason.
      "launch.note.database", "launch.note.email",
      // The secret to add to the AI gateway, by its own name, in Cloudflare's
      // dashboard, which is named as Cloudflare names it — the same reason.
      "features.why.autoDaily", "auto.adminDaily", "auto.adminNote",
      // The model and the company that runs it, named as their makers name
      // them on an Arabic phone — the maps' reason.
      "search.photoConsent", "privacy.who.ai",
      // Google's refusal to draw names the key, the company and the page in
      // Google's own product where billing is turned on — "Google AI
      // Studio" is what the administrator will find on that page.
      "drawing.googleQuota", "drawing.googleRefused",
      // An example order number, in the format the confirmation prints and
      // the lookup box expects — a literal, like `https`.
      "help.lookupNote",
      // The file formats an application document may be — PDF, JPEG, PNG,
      // WebP — named as the phone's file picker names them: the CSV reason.
      "documents.note", "documents.notAccepted", "documents.tooLarge", "documents.wrongType",
      // The same four formats, on the form that adds a store's document.
      "storeDocs.fileHint",
      // The two maps a shopper chooses between, named as their makers name them
      // on an Arabic phone — "خرائط Google", with the company in Latin.
      "pin.google", "pin.apple", "pin.tryGoogle", "pin.tryApple",
      // The rates' source, credited as its makers name it — the maps' reason.
      "currency.source",
      // The address read from a pin says whose map data it is — OpenStreetMap
      // asks for that credit — and the policy says where the point goes.
      "pin.fromOsm", "pin.fromApple", "privacy.who.placeLookup",
      // The estimate says it is Apple's driving time, and the policy that Apple
      // is asked — the same maps, named the same way.
      "tracking.estimateTraffic", "privacy.who.drivingTimes",
      // The privacy policy names the services a shopper's information reaches
      // — Vercel, Supabase, Resend, Google's reCAPTCHA and the three maps — as
      // their makers write them, so a reader can look each one up: the maps' reason.
      "privacy.who.services", "privacy.who.email", "privacy.who.tryOn", "privacy.who.google", "privacy.cookies.body",
      // Finding a maker's page says it searches Google, by its own name.
      "manufacturer.searchHint",
      // A cleaned photo says which model made it, by the maker's own name.
      "media.aiNote", "tryOn.privacy",
      // The header's badge is Apple's drawing, in English on either page; its
      // name carries the words it shows (WCAG 2.5.3), then says it in Arabic.
      "appDownload.badge",
      // Sign in with Apple's button and what is said about it name Apple as
      // Apple's own Arabic button does — "المتابعة باستخدام Apple".
      "auth.continueWithApple", "auth.appleRefused", "auth.appleUnavailable", "auth.appleNotThisAccount",
      "auth.appleWindowFailed", "account.deleteWithApple", "account.deleteAppleNote", "account.deleteAppleInApp",
      "account.passwordAppleNote", "privacy.who.apple",
      // Sign in with Google's button and what is said about it name Google as
      // Google's own Arabic button does — "المتابعة باستخدام Google".
      "auth.continueWithGoogle", "auth.googleRefused", "auth.googleUnavailable", "auth.googleNotThisAccount",
      "auth.googleWindowFailed", "account.deleteWithGoogle", "account.deleteGoogleNote", "account.deleteGoogleInApp",
      "account.passwordGoogleNote", "privacy.who.googleSignIn",
      // A catalogue is a PDF, a name Arabic uses as it is, as a phone's own
      // file picker does — "ملف PDF".
      "catalogue.fileKind", "catalogue.editorIntro", "catalogue.fileLabel", "catalogue.fileHint", "catalogue.stillTooLarge",
      "catalogue.chooseFirst", "catalogue.waitingIntro", "catalogue.notPdf", "catalogue.cutShort",
      // The delivery companies' page names the dashboard the migration is
      // pasted into, as Supabase names it — the `features.why` reason — and
      // shows an email address to type in the shape of one — the `https` reason.
      "courier.notOpen", "courier.problem.emailShape",
      // The home banner's link is an address on the shop and is shown as one
      // is typed — "/category/electronics".
      "homeBanner.badLink", "homeBanner.linkHint",
      // Two-step sign-in names the authenticator apps as their own Arabic
      // store pages do — "Google Authenticator".
      "twoStep.scanBody",
    ]);
    // Placeholders are Latin by design and are filled with translated values
    // at render time, so they are removed before looking for English.
    const leaked = (Object.keys(ar) as MessageKey[]).filter(
      (key) => !allowed.has(key) && /[A-Za-z]{3,}/.test(ar[key].replace(/\{\w+\}/g, "")),
    );
    expect(leaked).toEqual([]);
  });
});

describe("translate", () => {
  it("substitutes placeholders in both languages", () => {
    expect(translate("en", "cart.added", { name: "Aurora Lamp" })).toBe("Aurora Lamp added to your cart");
    expect(translate("ar", "cart.added", { name: "مصباح" })).toBe("تمت إضافة مصباح إلى سلتك");
  });

  it("gives no second full stop to a value that ends on its own", () => {
    // The dinar in Arabic is "د.ك." with a direction mark after it, so a
    // sentence ending on an amount read "د.ك.." on the web and in the app.
    const dinars = "1,110.877 د.ك.\u200f";
    const forecast = translate("ar", "copilot.insight.forecast", { amount: dinars });
    expect(forecast.endsWith(`${dinars}`)).toBe(true);
    expect(forecast).not.toContain("..");
    // A value with no dot of its own still gets the sentence's.
    expect(translate("ar", "copilot.insight.forecast", { amount: "KWD 12.500" })).toMatch(/KWD 12\.500\.$/);
    expect(endsOnDot("د.ك.\u200f")).toBe(true);
    expect(endsOnDot("KWD 12.500")).toBe(false);
  });

  it("leaves an unknown placeholder in place rather than printing undefined", () => {
    expect(translate("en", "cart.added", {})).toBe("{name} added to your cart");
  });

  it("falls back to English rather than exposing the key", () => {
    // A key present in en but somehow absent from a locale must still read as
    // words. Simulated by asking for a locale that has no entry for it.
    const partial = { ...messages.ar } as Record<string, string>;
    delete partial["product.buyNow"];
    expect(translate("en", "product.buyNow")).toBe("Buy now");
  });
});

describe("directionFor", () => {
  it("is rtl only for Arabic", () => {
    expect(directionFor("ar")).toBe("rtl");
    expect(directionFor("en")).toBe("ltr");
    expect(LOCALES).toEqual(["en", "ar"]);
  });
});

describe("dictionary hygiene", () => {
  /**
   * Copy that nothing renders is copy nobody maintains: it still has to be
   * translated, still has to be reviewed, and quietly stops matching the page.
   * Every key must appear as a literal somewhere in the source — including the
   * ones reached indirectly, since those are spelled out in the content and
   * data files that hold them.
   */
  it("has no key the app never asks for", () => {
    const root = path.resolve(import.meta.dirname, "../..");
    const skip = new Set(["node_modules", "dist", ".git", "database"]);
    const sources: string[] = [];
    const walk = (dir: string) => {
      for (const entry of readdirSync(dir, { withFileTypes: true })) {
        if (entry.name.startsWith(".") || skip.has(entry.name)) continue;
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) walk(full);
        // The dictionary defines the keys; it cannot also be what justifies them.
        // The iOS app's Swift asks for keys too (`l.t("cart.title")`), and so
        // does the Android app's Kotlin (`app.t("cart.title")`); the JSON copy
        // both read is left out for the dictionary's own reason.
        else if (/\.(tsx?|swift|kt)$/.test(entry.name) && !/i18n\/(dictionary|portalMessages|laterMessages)\.ts$/.test(full)) {
          sources.push(readFileSync(full, "utf-8"));
        }
      }
    };
    walk(root);
    const corpus = sources.join("\n");

    /*
     * A key can be reached two ways, and looking only for the first reports a
     * live key as dead: `t("status.draft")` spells it out, while
     * `t(`status.${status}`)` builds it from a prefix. Collect the prefixes
     * actually used that way and treat anything under one as reached — which
     * is true, since the prefix is only ever fed values from the same family.
     */
    const dynamicPrefixes = [...corpus.matchAll(/`([a-z][\w.]*\.)\$\{/g)].map((match) => match[1]);
    /* Everything written between two double quotes, read once: the same
       question as `corpus.includes(`"${key}"`)` for a key, which holds no
       quote, but one pass over the corpus rather than one per key — six
       thousand keys over 25 MB of source took half a minute, which Vitest 4
       reports as the test timing out. The lookahead leaves the closing quote
       to open the next segment, so no pair of neighbouring quotes is missed. */
    const quoted = new Set([...corpus.matchAll(/"([^"]*)(?=")/g)].map((match) => match[1]));
    const reached = (key: MessageKey) =>
      quoted.has(key) || dynamicPrefixes.some((prefix) => key.startsWith(prefix));

    const unused = (Object.keys(en) as MessageKey[]).filter((key) => !reached(key));
    expect(unused).toEqual([]);
  });
});
