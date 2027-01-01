import { describe, expect, it } from "vitest";
import { catalogExample } from "./LiveSearch";
import type { MessageKey } from "@shared/i18n/dictionary";
import { ar, en } from "@shared/i18n/everyMessage";
import type { Product } from "@shared/commerce/types";

const typed = (...types: (string | null)[]) => types.map(productType => ({ productType }) as Product);
const english = (key: MessageKey) => en[key];
const arabic = (key: MessageKey) => ar[key];

describe("the search placeholder's example", () => {
  it("names a department in the page's own language", () => {
    expect(catalogExample(typed("Electronics"), english, false)).toBe("electronics");
    expect(catalogExample(typed("Electronics"), arabic, true)).toBe(ar["category.electronics"]);
  });

  /* "ابحث عن electronics" was the bug: a seller's English word on the Arabic page. */
  it("never puts a seller's English word in the Arabic field", () => {
    expect(catalogExample(typed(null, "Garden tools"), english, false)).toBe("garden tools");
    expect(catalogExample(typed("Garden tools"), arabic, true)).toBeNull();
    expect(catalogExample(typed("Garden tools", "عطور"), arabic, true)).toBe("عطور");
  });

  /* "Search for books & stationery" lost its end in a phone's field. */
  it("prefers an example a narrow field shows whole", () => {
    expect(catalogExample(typed("Books & stationery", "Toys & games", "Beauty"), english, false)).toBe("beauty");
    expect(catalogExample(typed("Books & stationery", "Toys & games"), english, false)).toBe("books & stationery");
  });

  it("asks plainly when the shelf has nothing to draw on", () => {
    expect(catalogExample([], english, false)).toBeNull();
  });
});
