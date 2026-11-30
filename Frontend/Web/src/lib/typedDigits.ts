import { latinDigits } from "@shared/commerce/typedQuantity";

/**
 * A number box takes the digits an Arabic keyboard types.
 *
 * A phone's Arabic keyboard, and its number pad on an Arabic page, can type
 * ٠–٩ and the Arabic decimal mark ٫. The shop's quantity boxes, phone
 * numbers and addresses fold them when they read a box, but the portal's
 * money and count boxes did not, so a seller who typed "١٢٫٥٠٠" for a price
 * was told to "enter an amount like 12.500" — or, where a box had no check
 * of its own, met the server's "not in the shape we expected". Fifty boxes
 * each folding for themselves is how one gets missed, so this folds as the
 * keys are typed, in every box that says it holds a number
 * (`inputmode` decimal, numeric or tel): the Latin digits are inserted in
 * place of the Arabic ones, and the box and whatever reads it see only them.
 */

/** Arabic-Indic and Extended Arabic-Indic digits, and the Arabic decimal mark. */
const EASTERN = /[٠-٩۰-۹٫]/;

/** What is typed, with its digits Latin and its decimal mark a full stop. */
export function latinTyped(text: string): string {
  return latinDigits(text).replace(/٫/g, ".");
}

/** Whether a box says it holds a number. */
export function holdsNumber(inputMode: string): boolean {
  return inputMode === "decimal" || inputMode === "numeric" || inputMode === "tel";
}

let started = false;

export function startTypedDigits(doc: Document = document): void {
  if (started) return;
  started = true;
  doc.addEventListener("beforeinput", event => {
    const typed = event as InputEvent;
    const box = typed.target;
    if (!(box instanceof HTMLInputElement) || typed.isComposing) return;
    if (!holdsNumber(box.inputMode) || !typed.data || !EASTERN.test(typed.data)) return;
    /* The browser's own insertion, so the caret, undo and React's onChange
       all see an ordinary typed character. */
    if (doc.execCommand("insertText", false, latinTyped(typed.data))) typed.preventDefault();
  }, true);
}
