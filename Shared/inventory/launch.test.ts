import { describe, expect, it } from "vitest";
import type { Actor } from "./permissions.js";
import type { TeamArea, TeamSeat } from "./team.js";
import { launchLeft, nextStep, shopSteps, storeSteps, type ShopFacts } from "./launch.js";

const nothing: ShopFacts = { databaseCurrent: false, approvedStores: 0, onSale: 0, couriers: 0, banners: 0, emailConfigured: false };
const everything: ShopFacts = { databaseCurrent: true, approvedStores: 1, onSale: 1, couriers: 1, banners: 1, emailConfigured: true };
const full: Actor = { kind: "admin", userId: 1 };
const keys = (steps: { key: string }[]) => steps.map(step => step.key);

describe("what is left before NetLet opens", () => {
  it("is the whole list for a full administrator, and gone once all of it is true", () => {
    expect(keys(shopSteps(full, nothing))).toEqual(["database", "store", "firstProduct", "courier", "banner", "email"]);
    expect(launchLeft(shopSteps(full, nothing))).toBe(true);
    expect(nextStep(shopSteps(full, nothing))?.key).toBe("database");
    expect(launchLeft(shopSteps(full, everything))).toBe(false);
    expect(nextStep(shopSteps(full, everything))).toBeNull();
  });

  it("offers a member of the team only what their role can do", () => {
    const member = (areas: TeamArea[]): Actor => ({ kind: "admin", userId: 2, team: { roleId: 1, slug: null, name: "x", nameAr: null, areas } satisfies TeamSeat });
    const catalogue = keys(shopSteps(member(["catalogue"]), nothing));
    expect(catalogue).toContain("firstProduct");
    expect(catalogue).not.toContain("store");
    expect(catalogue).not.toContain("database");
    expect(shopSteps({ kind: "customer", userId: 3 }, nothing)).toEqual([]);
  });
});

describe("what is left before a store sells", () => {
  const at = (role: "owner" | "manager" | "staff"): Actor => ({ kind: "vendor", userId: 2, vendorId: 7, role });

  it("is a product, a product on sale and its papers, for the owner", () => {
    expect(keys(storeSteps(at("owner"), 7, { products: 0, published: 0, inReview: 0, documents: 0 }))).toEqual(["addProduct", "goLive", "documents"]);
    /* Papers are an owner's; nothing at all is for somebody who only counts stock. */
    expect(keys(storeSteps(at("manager"), 7, { products: 0, published: 0, inReview: 0, documents: 0 }))).toEqual(["addProduct", "goLive"]);
    expect(storeSteps(at("staff"), 7, { products: 0, published: 0, inReview: 0, documents: 0 })).toEqual([]);
    /* Before 0080 there is nowhere to put them. */
    expect(keys(storeSteps(at("owner"), 7, { products: 0, published: 0, inReview: 0, documents: null }))).toEqual(["addProduct", "goLive"]);
  });

  it("says a product NetLet is checking is NetLet's turn, and moves on to the next", () => {
    const steps = storeSteps(at("owner"), 7, { products: 1, published: 0, inReview: 1, documents: 0 });
    expect(steps.find(step => step.key === "goLive")).toMatchObject({ done: false, waiting: true });
    expect(nextStep(steps)?.key).toBe("documents");
    /* One on sale is the step, whatever else waits. */
    expect(storeSteps(at("owner"), 7, { products: 2, published: 1, inReview: 1, documents: 1 }).every(step => step.done && !step.waiting)).toBe(true);
  });
});
