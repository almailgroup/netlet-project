/**
 * The shop's colours, as families.
 *
 * Sellers write "Midnight", "Space grey", "Off white" and "كحلي", and a
 * filter that lists each as its own colour is one nobody can use: a shopper
 * looking for blue means all of them. So a colour is filed under a family
 * (`productFacts.ts` reads the words), the filter offers the families as
 * swatches, and a colour no family knows keeps the seller's own word.
 *
 * `swatch` is a hex colour, or one of two words the clients draw themselves:
 * `clear` for something see-through and `multi` for many colours at once. The
 * name is always beside it, so a colour is never told by its swatch alone.
 */
export type ColourFamily = { value: string; ar: string; swatch: string };

export const COLOUR_FAMILIES: readonly ColourFamily[] = [
  { value: "Black", ar: "أسود", swatch: "#17181c" },
  { value: "White", ar: "أبيض", swatch: "#ffffff" },
  { value: "Grey", ar: "رمادي", swatch: "#8b9099" },
  { value: "Silver", ar: "فضي", swatch: "#c9ced6" },
  { value: "Gold", ar: "ذهبي", swatch: "#d4af37" },
  { value: "Rose gold", ar: "ذهبي وردي", swatch: "#dfa695" },
  { value: "Beige", ar: "بيج", swatch: "#dcc9a6" },
  { value: "Brown", ar: "بني", swatch: "#7b4b2a" },
  { value: "Red", ar: "أحمر", swatch: "#cc2b2b" },
  { value: "Pink", ar: "وردي", swatch: "#f08bb1" },
  { value: "Purple", ar: "بنفسجي", swatch: "#7d4cc2" },
  { value: "Blue", ar: "أزرق", swatch: "#2563c9" },
  { value: "Navy", ar: "كحلي", swatch: "#16264f" },
  { value: "Turquoise", ar: "فيروزي", swatch: "#2bb3b1" },
  { value: "Green", ar: "أخضر", swatch: "#2f8a4c" },
  { value: "Yellow", ar: "أصفر", swatch: "#f0c419" },
  { value: "Orange", ar: "برتقالي", swatch: "#ef7d22" },
  { value: "Clear", ar: "شفاف", swatch: "clear" },
  { value: "Multicolour", ar: "متعدد الألوان", swatch: "multi" },
];
