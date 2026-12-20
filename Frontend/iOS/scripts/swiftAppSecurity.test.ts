import path from "node:path";
import { describe, expect, it } from "vitest";
import { IOS, swiftSources } from "./swiftSource";

/* What the security patches for the app hold, read from the Swift (the Mac
   runs the Swift tests; this runs on every push):

   - A launch switch (`-NetLetDemo`, `-NetLetAPIBaseURL`, `-NetLetLockAnswers`
     and the rest) is read in `LaunchSwitches.swift` alone, whose release
     branch answers none of them: a release cannot be pointed at another
     server, answer from the recordings or stand in a lock that always opens.
   - A release takes only an https server.
   - Only `Clipboard` writes the pasteboard, and a driver's password goes as a
     secret: on this phone alone, gone after two minutes.
   - A card number being typed and a driver's password being handed over are
     covered in the app switcher.
   - The captcha box has its navigation and window delegates. */

const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets"].map((folder) => path.join(IOS, folder));
const SWITCHES = path.join("NetLet", "Utilities", "LaunchSwitches.swift");
const CLIPBOARD = path.join("NetLet", "Utilities", "Clipboard.swift");

/** A line with its comment taken off (a URL's `://` is not one). */
const code = (line: string) => line.replace(/(^|[^:])\/\/.*$/, "$1");

/** The lines of a file that read a launch switch for themselves. */
export function switchesRead(text: string): number[] {
  return text.split("\n").flatMap((line, index) =>
    /forKey:\s*"NetLet[A-Z]|"-NetLet[A-Z]/.test(code(line)) ? [index + 1] : [],
  );
}

/** The lines of a file that write the pasteboard for themselves. */
export function pasteboardWrites(text: string): number[] {
  return text.split("\n").flatMap((line, index) => (/\bUIPasteboard\b/.test(code(line)) ? [index + 1] : []));
}

/** What a file's `#else` branch says, up to its `#endif`. */
function releaseBranch(text: string): string {
  const at = text.indexOf("#else");
  return at === -1 ? "" : text.slice(at, text.indexOf("#endif", at));
}

const sources = APP_FOLDERS.flatMap(swiftSources);
const source = (file: string) => sources.find((entry) => entry.file === file)?.text ?? "";

describe("the app's launch switches", () => {
  it("are found however they are written", () => {
    expect(switchesRead('let demo = defaults.bool(forKey: "NetLetDemo")')).toEqual([1]);
    expect(switchesRead('arguments.contains("-NetLetDemo")')).toEqual([1]);
    expect(switchesRead('UserDefaults.standard.string(forKey:  "NetLetOpen")')).toEqual([1]);
    expect(switchesRead('defaults.string(forKey: "netlet.language")')).toEqual([]);
    expect(switchesRead("// `-NetLetOpen checkout` starts on checkout")).toEqual([]);
    expect(switchesRead('let url = URL(string: "https://netlet.net") // "-NetLetX"')).toEqual([]);
  });

  it("are read by LaunchSwitches alone, which a release answers with nothing", () => {
    expect(sources.length).toBeGreaterThan(250);
    const found = sources
      .filter(({ file }) => file !== SWITCHES)
      .flatMap(({ file, text }) => switchesRead(text).map((line) => `${file}:${line}`));
    expect(found).toEqual([]);
    const release = releaseBranch(source(SWITCHES));
    expect(release).toMatch(/func string\([^)]*\)\s*->\s*String\?\s*\{\s*nil\s*\}/);
    expect(release).toMatch(/func bool\([^)]*\)\s*->\s*Bool\s*\{\s*false\s*\}/);
    expect(release).toMatch(/func demo\([^)]*\)\s*->\s*Bool\s*\{\s*false\s*\}/);
    expect(release).not.toMatch(/forKey|defaults\.(string|bool|double)|arguments\.contains/);
  });

  it("never let a release talk to a server in the clear", () => {
    const configuration = source(path.join("NetLet", "Services", "Networking", "APIConfiguration.swift"));
    expect(releaseBranch(configuration)).toMatch(/allowsPlainHTTP = false/);
    expect(configuration).toMatch(/usable\(candidate, plainHTTP: allowsPlainHTTP\)/);
  });
});

describe("secrets on screen and on the pasteboard", () => {
  it("only Clipboard writes the pasteboard, and the driver's password goes as a secret", () => {
    expect(pasteboardWrites("UIPasteboard.general.string = text")).toEqual([1]);
    expect(pasteboardWrites("// UIPasteboard.general synced it to a Mac")).toEqual([]);
    const found = sources
      .filter(({ file }) => file !== CLIPBOARD)
      .flatMap(({ file, text }) => pasteboardWrites(text).map((line) => `${file}:${line}`));
    expect(found).toEqual([]);
    expect(source(CLIPBOARD)).toMatch(/\.localOnly: true/);
    expect(source(CLIPBOARD)).toMatch(/\.expirationDate:/);
    expect(source(path.join("NetLet", "Views", "Portal", "PortalCouriersViews.swift"))).toMatch(/Clipboard\.copy\(text, secret: true\)/);
  });

  it("covers the card form and the driver's handover in the app switcher", () => {
    expect(source(path.join("NetLet", "Views", "Account", "AddPaymentMethodSheet.swift"))).toMatch(/\.hiddenInAppSwitcher\(\)/);
    const couriers = source(path.join("NetLet", "Views", "Portal", "PortalCouriersViews.swift"));
    const sheet = couriers.slice(couriers.indexOf("struct NewDriverSheet"));
    expect(sheet.slice(0, sheet.indexOf("private func handOverCard"))).toMatch(/\.hiddenInAppSwitcher\(\)/);
  });

  it("keeps the captcha box to Google's widget", () => {
    const captcha = source(path.join("NetLet", "Views", "Auth", "CaptchaView.swift"));
    expect(captcha).toMatch(/view\.navigationDelegate = context\.coordinator/);
    expect(captcha).toMatch(/view\.uiDelegate = context\.coordinator/);
    expect(captcha).toMatch(/message\.frameInfo\.isMainFrame/);
    expect(captcha).toMatch(/CaptchaRules\.token\(/);
  });
});
