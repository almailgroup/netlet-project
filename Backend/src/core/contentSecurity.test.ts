import { readFileSync } from "node:fs";
import path from "node:path";
import helmet from "helmet";
import type { Request, Response } from "express";
import { describe, expect, it } from "vitest";
import { CONTENT_SECURITY_POLICY, metaPolicy, policyText, withPolicyMeta } from "./contentSecurity.js";

const ROOT = path.resolve(import.meta.dirname, "../../..");

/** The policy helmet sends, read off a response the middleware wrote to. */
function helmetHeader(): string {
  const headers: Record<string, string> = {};
  const res = { setHeader: (name: string, value: string) => { headers[name.toLowerCase()] = value; } } as unknown as Response;
  helmet.contentSecurityPolicy({ useDefaults: false, directives: CONTENT_SECURITY_POLICY })({} as Request, res, () => {});
  return headers["content-security-policy"];
}

/** A policy as its directives, each as its words, whatever the separators. */
function directives(text: string): Map<string, string> {
  return new Map(text.split(";").map((part) => part.trim()).filter(Boolean).map((part) => {
    const [name, ...values] = part.split(/\s+/);
    return [name, values.join(" ")];
  }));
}

describe("the page's Content-Security-Policy", () => {
  it("is written the way helmet writes it, so the header and the page agree", () => {
    expect(directives(policyText())).toEqual(directives(helmetHeader()));
  });

  it("carries everything but the directives a meta tag cannot", () => {
    const header = directives(helmetHeader());
    const meta = directives(metaPolicy());
    expect(meta.has("frame-ancestors")).toBe(false);
    header.delete("frame-ancestors");
    expect(meta).toEqual(header);
  });

  it("lets no inline script, attribute handler or plugin run, and nothing frame the shop", () => {
    const policy = directives(policyText());
    expect(policy.get("script-src")).not.toMatch(/unsafe-inline|unsafe-eval|\*/);
    expect(policy.get("script-src-attr")).toBe("'none'");
    expect(policy.get("object-src")).toBe("'none'");
    expect(policy.get("base-uri")).toBe("'self'");
    expect(policy.get("frame-ancestors")).toBe("'none'");
  });
});

describe("withPolicyMeta", () => {
  const page = `<!doctype html>\n<html lang="en">\n  <head>\n    <script type="application/json" id="netlet-routes">{}</script>\n    <script src="/route-preload.js" async></script>\n    <meta charset="UTF-8" />\n    <title>NetLet</title>\n  </head>\n  <body></body>\n</html>`;

  it("puts the charset first and the policy before every script", () => {
    const html = withPolicyMeta(page, "default-src 'self'");
    const head = html.slice(html.indexOf("<head>"), html.indexOf("</head>"));
    expect(head.indexOf("<meta charset")).toBeLessThan(head.indexOf('http-equiv="Content-Security-Policy"'));
    expect(head.indexOf('http-equiv="Content-Security-Policy"')).toBeLessThan(head.indexOf("<script"));
    expect(html.match(/<meta charset/g)).toHaveLength(1);
  });

  it("escapes what would end the attribute", () => {
    expect(withPolicyMeta(page, `default-src "x" <y>`)).toContain('content="default-src &quot;x&quot; &lt;y>"');
  });

  it("refuses a page with no head rather than shipping it without a policy", () => {
    expect(() => withPolicyMeta("<html><body></body></html>", "default-src 'self'")).toThrow();
  });

  it("is written into every built page by the website's build", () => {
    /* The build step is a Vite plugin, which a test cannot run without a
       build; it is read instead, as the guards on the source are. */
    const config = readFileSync(path.join(ROOT, "Frontend/Web/vite.config.ts"), "utf8");
    expect(config).toMatch(/plugins:\s*\[[^\]]*pagePolicy\(\)/);
    expect(config).toContain("withPolicyMeta(html, metaPolicy())");
  });
});
