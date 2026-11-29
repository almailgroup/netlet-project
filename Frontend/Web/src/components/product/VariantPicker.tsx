/**
 * Variants as things you can see, not a dropdown.
 *
 * A colour written in a `<select>` asks the shopper to imagine it. Swatches
 * show it, and picking one swaps the photo — which is the whole point: "what
 * does the charcoal one actually look like" is the question a variant control
 * exists to answer.
 *
 * Options are read from what the merchant configured rather than assumed, so a
 * product with Size and Colour gets two rows and one with neither gets none.
 * The colour row is rendered as swatches only where the value names a colour we
 * can actually paint; anything else falls back to a labelled chip, because a
 * grey square captioned "Oak" is worse than the word "Oak".
 */
import { useTranslation } from "@/hooks/useTranslation";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";
import { optionsDistinguish } from "@shared/inventory/variantOptions";
import type { Product, ProductVariant } from "@shared/commerce/types";

/**
 * CSS knows these names, so the browser is the colour dictionary rather than a
 * table we would have to keep in step with whatever a merchant types.
 */
const CSS_COLOUR = /^(?:#[0-9a-f]{3,8}|[a-z]+(?:\s[a-z]+)?)$/i;

function swatchColour(value: string): string | null {
  const cleaned = value.trim().toLowerCase();
  if (!CSS_COLOUR.test(cleaned)) return null;
  // Ask the browser: an unknown name leaves the probe's colour untouched.
  if (typeof document === "undefined") return null;
  const probe = document.createElement("span");
  probe.style.color = "rgb(1, 2, 3)";
  probe.style.color = cleaned.replace(/\s+/g, "");
  return probe.style.color === "rgb(1, 2, 3)" ? null : probe.style.color;
}

const COLOUR_OPTION = /colou?r|لون/i;

/**
 * How a product's variants can be chosen.
 *
 * - `options`: every variant carries a value for every option that varies,
 *   and no two share a combination — the swatch and chip rows below.
 * - `titles`: there is more than one variant but the options cannot tell them
 *   apart, which is every product whose variants were named in the editor and
 *   never given option values. Chosen by name. Before this the page drew
 *   nothing, so a shopper could not pick the green one — and the bag, which
 *   names the variant, then said "Green" about a choice nobody made.
 * - `single`: one variant with a real name, shown as a line, so the page says
 *   what the bag will say.
 * - `none`: one variant called "Default", which is no choice at all.
 */
export function choiceMode(product: Product): "options" | "titles" | "single" | "none" {
  if (product.variants.length >= 2) {
    /* The editor's own rule, so its warning and this page agree. */
    const records = product.variants.map(variant =>
      Object.fromEntries(variant.selectedOptions.map(chosen => [chosen.name, chosen.value])));
    return optionsDistinguish(records) ? "options" : "titles";
  }
  const only = product.variants[0];
  return only && !isDefaultVariantTitle(only.title) ? "single" : "none";
}

export function VariantPicker({ product, selected, onSelect }: {
  product: Product;
  selected: ProductVariant | undefined;
  onSelect: (variant: ProductVariant) => void;
}) {
  const { t } = useTranslation();
  const mode = choiceMode(product);
  if (mode === "none") return null;

  if (mode === "single") {
    return (
      <p className="mt-6 text-xs font-extrabold text-[#0a285a]">
        {t("product.optionLabel")}<span className="ms-1.5 font-semibold ink-muted"><bdi>{product.variants[0].title}</bdi></span>
      </p>
    );
  }

  if (mode === "titles") {
    return (
      <fieldset className="mt-6">
        <legend className="text-xs font-extrabold text-[#0a285a]">
          {t("product.optionLabel")}
          {selected ? <span className="ms-1.5 font-semibold ink-muted"><bdi>{selected.title}</bdi></span> : null}
        </legend>
        <div className="mt-2.5 flex flex-wrap gap-2" role="radiogroup" aria-label={t("product.chooseOption")}>
          {product.variants.map(variant => {
            const active = selected?.id === variant.id;
            return (
              <button
                key={variant.id}
                type="button"
                role="radio"
                aria-checked={active}
                onClick={() => onSelect(variant)}
                className={`pressable min-h-10 rounded-xl border-2 px-3.5 text-[13px] font-bold transition-colors ${active ? "border-[#f2683a] bg-[#fff7e3] text-[#0a285a]" : "border-[#d5dfeb] bg-white text-[#404553] hover:border-[#aac0da] hover:bg-[#f0f2f5]"} ${variant.availableForSale ? "" : "ink-muted line-through"}`}
              >
                <bdi>{variant.title}</bdi>
              </button>
            );
          })}
        </div>
      </fieldset>
    );
  }

  // An option with a single value cannot narrow anything, so it is a label
  // rather than a control and does not earn a row of swatches.
  const options = product.options.filter(option => option.values.length > 1);

  /**
   * The variant to move to when one option changes.
   *
   * Keeps every other choice the shopper already made where possible, so
   * switching colour on a Medium does not silently drop them back to Small.
   */
  const variantFor = (optionName: string, value: string) => {
    const wanted = new Map(selected?.selectedOptions.map(o => [o.name, o.value]) ?? []);
    wanted.set(optionName, value);
    const exact = product.variants.find(variant =>
      variant.selectedOptions.every(option => wanted.get(option.name) === option.value));
    // No exact combination exists — honour the option they just touched.
    return exact ?? product.variants.find(variant =>
      variant.selectedOptions.some(option => option.name === optionName && option.value === value));
  };

  return (
    <div className="mt-6 space-y-4">
      {options.map(option => {
        const current = selected?.selectedOptions.find(o => o.name === option.name)?.value;
        const isColour = COLOUR_OPTION.test(option.name);

        return (
          <fieldset key={option.name}>
            {/* Each part isolated: a Latin name and value on the Arabic page
                ran together as one left-to-right run, "ColourBlack". The gap
                is on a span in the page's direction round the value's isolate:
                on the isolate itself it resolved against the value's own
                direction and fell on its far side, "40Size:". */}
            <legend className="text-xs font-extrabold text-[#0a285a]">
              <bdi>{option.name}:</bdi>
              {current ? <span className="ms-1.5 font-semibold ink-muted"><bdi>{current}</bdi></span> : null}
            </legend>
            <div className="mt-2.5 flex flex-wrap gap-2" role="radiogroup" aria-label={t("product.chooseVariant", { option: option.name })}>
              {option.values.map(value => {
                const variant = variantFor(option.name, value);
                const available = Boolean(variant?.availableForSale);
                const active = current === value;
                const colour = isColour ? swatchColour(value) : null;

                return (
                  <button
                    key={value}
                    role="radio"
                    aria-checked={active}
                    aria-label={`${option.name}: ${value}`}
                    title={value}
                    disabled={!variant}
                    onClick={() => variant && onSelect(variant)}
                    className={
                      colour
                        ? `pressable relative grid size-10 place-items-center rounded-full border-2 transition-colors ${active ? "border-[#f2683a]" : "border-[#d5dfeb] hover:border-[#aac0da]"} ${available ? "" : "opacity-40"}`
                        : `pressable min-h-10 rounded-xl border-2 px-3.5 text-[13px] font-bold transition-colors ${active ? "border-[#f2683a] bg-[#fff7e3] text-[#0a285a]" : "border-[#d5dfeb] bg-white text-[#404553] hover:border-[#aac0da] hover:bg-[#f0f2f5]"} ${available ? "" : "ink-muted line-through"}`
                    }
                  >
                    {colour
                      ? <span aria-hidden className="size-7 rounded-full border border-black/10" style={{ backgroundColor: colour }} />
                      : value}
                  </button>
                );
              })}
            </div>
          </fieldset>
        );
      })}
    </div>
  );
}

/**
 * A description as words: lower-cased, split on anything that is not a letter
 * or a digit, and with Arabic's article taken off ("الأسود", "بالأسود"), so a
 * value matches the word it is rather than any word containing it.
 */
function wordsOf(text: string): string[] {
  return text
    .toLocaleLowerCase()
    .split(/[^\p{L}\p{N}]+/u)
    .filter(Boolean)
    .map(word => word.replace(/^[وفبكل]?ال(?=\p{L}{2})/u, ""));
}

function mentions(description: string[], value: string[]): boolean {
  if (!value.length) return false;
  for (let at = 0; at + value.length <= description.length; at++) {
    if (value.every((word, offset) => description[at + offset] === word)) return true;
  }
  return false;
}

/**
 * The image that belongs to a variant.
 *
 * The normalized `Product` has no per-variant image, so the variant's own
 * values are matched against the photo descriptions the merchant wrote —
 * which is where "Aurora Desk Lamp – Charcoal" lives, and which is also good
 * alt text. No match means no change, which is better than jumping to an
 * unrelated photo.
 *
 * **Whole words, and the colour first.** It matched substrings of every
 * option, so choosing size "S" jumped to the first photo whose description
 * held the letter s. A colour is what a photo shows; when the variant has one,
 * only the colour is looked for, and a size is never the reason the picture
 * changes.
 */
export function imageIndexForVariant(product: Product, variant: ProductVariant | undefined): number | null {
  if (!variant) return null;
  const colours = variant.selectedOptions.filter(option => COLOUR_OPTION.test(option.name));
  const chosen = colours.length ? colours : variant.selectedOptions;
  /* A variant named in the editor has no option values; its name is what the description would carry. */
  const named = variant.selectedOptions.length ? [] : isDefaultVariantTitle(variant.title) ? [] : [variant.title];
  const values = [...chosen.map(option => option.value), ...named].map(wordsOf).filter(words => words.length);
  if (!values.length) return null;
  const index = product.images.findIndex(image => {
    if (!image.altText) return false;
    const description = wordsOf(image.altText);
    return values.some(value => mentions(description, value));
  });
  return index === -1 ? null : index;
}
