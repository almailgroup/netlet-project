import { describe, expect, it, vi } from "vitest";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

/* On the owner's word: outside editing, a press on an item's words opens
   where it is, and a press on its photo opens its page on the shop. Before,
   both were the product page. */
vi.mock("@/lib/trpc", () => {
  const node = (path: string[]): unknown =>
    new Proxy(() => {}, {
      get(_target, key: string) {
        if (key === "useMutation") return () => ({ mutate: () => {}, isPending: false });
        if (key === "useQuery") return () => ({ data: undefined, isPending: false });
        if (key === "useUtils") return () => node([]);
        if (key === "invalidate") return () => Promise.resolve();
        if (key === "then") return undefined;
        return node([...path, key]);
      },
      apply() { return node(path); },
    });
  return { trpc: node([]) };
});
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({
    t: (key: string, params?: Record<string, unknown>) => (params?.name ? `${key}(${String(params.name)})` : key),
    tError: (message: string) => message,
    locale: "en",
    isArabic: false,
  }),
}));
vi.mock("@/contexts/CartContext", () => ({ useCart: () => ({ cartId: null, adoptCart: async () => {}, addItem: async () => {} }) }));
vi.mock("@/hooks/useFeature", () => ({ useFeature: () => true }));
/* A wide screen: the bar of the chosen items draws nothing while none is chosen. */
vi.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: () => true }));
vi.mock("@/hooks/useDateFormat", () => ({ useShortDayFormat: () => () => "day", useDateFormat: () => () => "day" }));
vi.mock("@/lib/haptics", () => ({ pressHaptic: () => {} }));
const none = () => null;
vi.mock("@/components/ui/ConfirmDialog", () => ({ ConfirmDialog: none }));
vi.mock("@/components/account/TrackParcels", () => ({ TrackParcels: none }));
vi.mock("@/components/account/OrderModify", () => ({ OrderModify: none }));
vi.mock("@/components/account/OrderAddress", () => ({ OrderAddress: none }));
vi.mock("@/components/account/OrderPayment", () => ({ OrderPayment: none }));
vi.mock("@/components/account/OrderHelp", () => ({ OrderHelp: none }));
vi.mock("@/components/account/OrderHandover", () => ({ HandoverCard: none, PaidOnlineNote: none }));
vi.mock("@/components/account/OrderWarranty", () => ({ WarrantyClaims: none, WarrantyForm: none }));
vi.mock("@/components/account/OrderReceipt", () => ({ ReceiptButton: none }));
/* The item's status band, drawn as what it was handed: whether it is the press for the tracker. */
vi.mock("@/components/account/OrderJourney", async () => {
  const { createElement: draw } = await import("react");
  return {
    ItemStatus: (props: { track: { open: boolean; controls: string } | null }) =>
      draw("i", { "data-track": props.track ? props.track.controls : "none", "data-open": String(props.track?.open ?? false) }),
  };
});
vi.mock("@/components/account/LineReturn", () => ({ LineReturnForm: none, mayRequestReturn: () => false, REASON_LABEL: {} }));

const { LineStatus, OrderAfterSales, OrderChooseAll, OrderLinePhoto, OrderLineTitle } = await import("./OrderActions");
const { laterEn, laterAr } = await import("@shared/i18n/laterMessages");

type Detail = Parameters<typeof OrderAfterSales>[0]["detail"];
type Line = Detail["lines"][number];

const line = (over: Partial<Line>): Line => ({
  id: 1,
  productTitle: "Desk lamp",
  productHandle: "desk-lamp",
  fulfilment: "pending",
  quantity: 1,
  variantId: 5,
  changeable: false,
  review: null,
  warrantyEligibility: { allowed: false },
  reviewEligibility: { allowed: false },
  returnState: { returnable: false, reason: "returns.notDelivered" },
  ...over,
} as Line);

/** An order whose one parcel holds the lines named. */
const orderWith = (lines: Line[], tracked: number[]): Detail => ({
  order: { status: "pending_payment" },
  lines,
  steps: {
    placedAt: "2026-11-01T07:00:00.000Z",
    cancelled: tracked.length === 0,
    parcels: tracked.length
      ? [{ key: "a", vendorName: "Acme", destinationLabel: null, fast: false, lineIds: tracked, items: tracked.length, step: "placed", deliveredAt: null, promise: null }]
      : [],
  },
  cancel: { cancellable: false, reason: "orders.cancelClosed" },
  change: { changeable: false },
  changeAddress: { changeable: false },
  paymentChange: { open: false },
  returns: [],
} as unknown as Detail);

function drawn(item: Line, detail: Detail) {
  return renderToStaticMarkup(
    createElement(Router, { ssrPath: "/account/orders" },
      createElement(OrderAfterSales, { reference: "NL-1", detail, onRate: () => {} },
        createElement(OrderLinePhoto, { line: item }, createElement("img", { alt: "" })),
        createElement(OrderLineTitle, { line: item }),
        createElement(LineStatus, { line: item, detail }),
      ),
    ),
  );
}

describe("an opened order's item", () => {
  it("opens where it is from the band under it, its name words, and its page from its photo", () => {
    const item = line({});
    const html = drawn(item, orderWith([item], [1]));
    // The band is the press for the tracker the keyboard meets; the name no longer a second one.
    expect(html).toMatch(/<i data-track="[^"]+-line-1" data-open="false"><\/i>/);
    expect(html).toMatch(/<p dir="auto" class="[^"]*">Desk lamp<\/p>/);
    expect(html).not.toMatch(/<button[^>]*>Desk lamp/);
    expect(html).toMatch(/<a (?=[^>]*aria-label="product\.view\(Desk lamp\)")(?=[^>]*href="\/products\/desk-lamp")[^>]*><img/);
    expect(html).not.toMatch(/<a (?=[^>]*dir="auto")[^>]*>Desk lamp/);
  });

  it("opens its page from its words when nothing holds it to track, the photo then for the eye alone", () => {
    const item = line({ fulfilment: "cancelled" });
    const html = drawn(item, orderWith([item, line({ id: 2 })], [2]));
    expect(html).toMatch(/<a (?=[^>]*href="\/products\/desk-lamp")[^>]*>Desk lamp<\/a>/);
    expect(html).toMatch(/<a (?=[^>]*tabindex="-1")(?=[^>]*aria-hidden="true")[^>]*><img/);
    expect(html).toContain('data-track="none"');
  });

  it("still tracks an item the shop no longer shows, with no link from its photo", () => {
    const item = line({ productHandle: null });
    const html = drawn(item, orderWith([item], [1]));
    expect(html).toMatch(/data-track="[^"]+-line-1"/);
    expect(html).not.toContain("<a ");
  });
});

/* On the owner's word, over a picture of the app's order being edited with an
   arrow at the bare circle beside Done and the word "all": the circle that
   chooses the whole order says so. */
describe("the circle that chooses every item of an order", () => {
  it("is drawn with the word All, inside the one press", () => {
    const html = renderToStaticMarkup(createElement(OrderChooseAll, { state: "none", onToggle: () => {} }));
    // One checkbox, named for what it does, the word inside it and for the eye.
    expect(html).toMatch(/^<button (?=[^>]*role="checkbox")(?=[^>]*aria-checked="false")(?=[^>]*aria-label="orders\.chooseAllItems")[^>]*>.*<span aria-hidden="true" class="[^"]*">cart\.chooseAll<\/span><\/button>$/);
    expect(renderToStaticMarkup(createElement(OrderChooseAll, { state: "some", onToggle: () => {} }))).toContain('aria-checked="mixed"');
  });

  it("is named starting with the word it draws, in both languages", () => {
    // WCAG 2.5.3: somebody driving the page by voice says the word they see.
    expect(laterEn["orders.chooseAllItems"].startsWith(`${laterEn["cart.chooseAll"]}:`)).toBe(true);
    expect(laterAr["orders.chooseAllItems"].startsWith(`${laterAr["cart.chooseAll"]}:`)).toBe(true);
    // Saved items, Browsing history and Frequently bought: the same circle, the same rule.
    expect(laterEn["select.all"].startsWith(`${laterEn["cart.chooseAll"]}:`)).toBe(true);
    expect(laterAr["select.all"].startsWith(`${laterAr["cart.chooseAll"]}:`)).toBe(true);
  });

  it("carries its word inside the press on every page that has an All", () => {
    const src = join(__dirname, "..", "..");
    for (const file of ["components/account/AccountHistory.tsx", "components/account/AccountFrequent.tsx", "pages/Saved.tsx"]) {
      const text = readFileSync(join(src, file), "utf8");
      expect(text, file).toContain('word={t("cart.chooseAll")}');
      // Never the word as a span beside the circle, which a press on it did nothing for.
      expect(text, file).not.toMatch(/<span aria-hidden[^>]*>\{t\("cart\.chooseAll"\)\}<\/span>/);
    }
  });
});
