/**
 * A plan and its items are named in the page's language. The server sends
 * each item's Arabic title beside its English one, and the first draw of the
 * plans read only the English, so the Arabic account page said "Full cream
 * milk 1L" where the product page says "حليب كامل الدسم ١ لتر".
 */
import { describe, expect, it, vi } from "vitest";

vi.mock("@/hooks/useTranslation", () => ({ useTranslation: () => ({ t: (key: string) => key, isArabic: false }) }));

const { itemTitle, leftOutTitle, planTitle } = await import("./ScheduleFields");

const t = (key: string, values?: Record<string, string>) => (values ? `${key}:${JSON.stringify(values)}` : key);
const milk = { title: "Full cream milk 1L", titleAr: "حليب كامل الدسم ١ لتر" };
const bread = { title: "Arabic bread, 6 loaves", titleAr: null };

describe("a plan's name", () => {
  it("names an item in the page's language, the English where there is no Arabic", () => {
    expect(itemTitle(milk, true)).toBe("حليب كامل الدسم ١ لتر");
    expect(itemTitle(milk, false)).toBe("Full cream milk 1L");
    expect(itemTitle(bread, true)).toBe("Arabic bread, 6 loaves");
    expect(itemTitle({ title: "Laban", titleAr: "  " }, true)).toBe("Laban");
  });

  it("is its own name, else its one product, else its first and more — in the page's language", () => {
    expect(planTitle({ name: "Weekly groceries", items: [milk] }, t, true)).toBe("Weekly groceries");
    expect(planTitle({ name: null, items: [milk] }, t, true)).toBe("حليب كامل الدسم ١ لتر");
    expect(planTitle({ name: null, items: [milk, bread] }, t, true)).toBe(`auto.untitled:${JSON.stringify({ product: "حليب كامل الدسم ١ لتر" })}`);
    expect(planTitle({ name: null, items: [milk, bread] }, t, false)).toBe(`auto.untitled:${JSON.stringify({ product: "Full cream milk 1L" })}`);
    expect(planTitle({ name: null, items: [] }, t, true)).toBe("auto.title");
  });

  it("names what a run left out as the item is named now, the run's own title for an item since removed", () => {
    const plan = { items: [{ id: 6, ...milk }] };
    expect(leftOutTitle(plan, { item: 6, title: "Full cream milk 1L" }, true)).toBe("حليب كامل الدسم ١ لتر");
    expect(leftOutTitle(plan, { item: 6, title: "Full cream milk 1L" }, false)).toBe("Full cream milk 1L");
    expect(leftOutTitle(plan, { item: 9, title: "Laban 1L" }, true)).toBe("Laban 1L");
  });
});
