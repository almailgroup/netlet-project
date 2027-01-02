/**
 * The overview's "what to do first": the next step open with its button, the
 * rest as links, a step NetLet is checking never asked for again, and nothing
 * drawn once it is all done.
 */
import type { LaunchStep } from "@shared/inventory/launch";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { Router } from "wouter";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ locale: "en", dir: "ltr", t: (key: string, params?: Record<string, unknown>) => (params ? `${key} ${JSON.stringify(params)}` : key) }),
}));
const { LaunchList } = await import("./LaunchList");

const step = (key: LaunchStep["key"], rest: Partial<LaunchStep> = {}): LaunchStep => ({ key, done: false, waiting: false, href: `/admin/${key}`, ...rest });
const drawn = (steps: LaunchStep[], audience: "netlet" | "store" = "store") =>
  renderToStaticMarkup(createElement(Router, { ssrPath: "/admin" }, createElement(LaunchList, { list: { audience, steps } })));

describe("LaunchList", () => {
  it("opens the next step and keeps the others one line each, still links", () => {
    const html = drawn([step("addProduct", { done: true }), step("goLive"), step("documents")]);
    expect(html).toContain("launch.titleStore");
    expect(html).toContain("launch.progress {&quot;done&quot;:1,&quot;total&quot;:3}");
    expect(html).toContain("launch.act.goLive");
    expect(html).toContain("launch.note.goLive");
    expect(html).not.toContain("launch.act.documents");
    expect(html).not.toContain("launch.note.documents");
    expect(html).toContain('href="/admin/documents"');
    /* Done is a fact, not a way in. */
    expect(html).not.toContain('href="/admin/addProduct"');
  });

  it("says a product NetLet is checking is with NetLet, and moves on", () => {
    const html = drawn([step("addProduct", { done: true }), step("goLive", { waiting: true }), step("documents")]);
    expect(html).toContain("launch.waiting.goLive");
    expect(html).not.toContain("launch.act.goLive");
    expect(html).toContain("launch.act.documents");
  });

  it("says how, for a step done outside NetLet, and offers no button for it", () => {
    const html = drawn([step("store"), step("email", { href: null })], "netlet");
    expect(html).toContain("launch.note.email");
    expect(html).not.toContain("launch.act.email");
  });

  it("is gone once everything is done", () => {
    expect(drawn([step("addProduct", { done: true }), step("goLive", { done: true })])).toBe("");
  });
});
