/*
 * A browse page's two reads (`useBrowseShelf`), over a stand-in for tRPC: the
 * page's own hundred, and what the whole of the shelf holds of a brand ticked.
 */
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { beforeEach, describe, expect, it, vi } from "vitest";

type Answer = { data?: { id: string }[]; isError?: boolean; isPending?: boolean; isPlaceholderData?: boolean };
let own: Answer = {};
let brand: Answer = {};
const asked: { input: Record<string, unknown>; enabled: boolean }[] = [];

vi.mock("@/hooks/useTranslation", () => ({ useTranslation: () => ({ locale: "en" }) }));
vi.mock("@/lib/trpc", () => ({
  trpc: {
    commerce: {
      products: {
        list: {
          useQuery: (input: Record<string, unknown>, options: { enabled?: boolean }) => {
            asked.push({ input, enabled: options.enabled !== false });
            const answer = input.brands ? brand : own;
            return { isError: false, isPending: false, isPlaceholderData: false, ...answer };
          },
        },
      },
    },
  },
}));

const { useBrowseShelf } = await import("./useCatalog");
const hundred = Array.from({ length: 100 }, (_, index) => ({ id: `p${index}` }));

function shelf(brands: string[]) {
  let seen: ReturnType<typeof useBrowseShelf> | undefined;
  const Probe = () => {
    seen = useBrowseShelf({ slug: "electronics", refurbished: false, filters: { sub: null, occasion: null, onOffer: false, brands } });
    return null;
  };
  renderToStaticMarkup(createElement(Probe));
  return seen!;
}

describe("useBrowseShelf", () => {
  beforeEach(() => {
    asked.length = 0;
    own = { data: hundred };
    brand = { data: [{ id: "p3" }, { id: "old" }] };
  });

  it("draws a brand's older products after the page's own, each once", () => {
    const answer = shelf(["Dolce, Co"]);
    expect(answer.products.map(product => product.id)).toEqual([...hundred.map(product => product.id), "old"]);
    expect(answer.looking).toBe(false);
    expect(answer.unread).toBeNull();
    expect(asked.at(-1)).toMatchObject({ enabled: true, input: { brands: ["Dolce, Co"] } });
  });

  it("asks nothing more once the page holds everything there is, or nothing is ticked", () => {
    own = { data: hundred.slice(0, 40) };
    expect(shelf(["Dolce, Co"]).products).toHaveLength(40);
    expect(asked.at(-1)!.enabled).toBe(false);
    own = { data: hundred };
    expect(shelf([]).products).toHaveLength(100);
    expect(asked.at(-1)!.enabled).toBe(false);
  });

  it("says a brand is still being looked for, and when it could not be asked", () => {
    brand = { data: undefined, isPending: true };
    expect(shelf(["Dolce, Co"])).toMatchObject({ looking: true, unread: null });
    /* It read as nothing found, and the page said no products match. */
    brand = { data: undefined, isError: true };
    const failed = shelf(["Dolce, Co"]);
    expect(failed.looking).toBe(false);
    expect(failed.unread).not.toBeNull();
  });
});
