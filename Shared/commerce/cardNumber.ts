/**
 * A card number as it is typed into "Add a payment method", on the owner's
 * word ("once you enter your card number it should automatically detect what
 * type of card it is. Visa, Mastercard or American Express"). Pure, so the
 * website, the iPhone (`CardNumber` in Swift) and Android (`CardNumber` in
 * Kotlin) recognise a number alike, each tested on this file's cases.
 *
 * Nothing here keeps or sends a number: the sheet is a preview of saving a
 * card, and its Save stays off until a payment provider takes the number
 * itself. These rules are what the sheet says as somebody types.
 */
import { latinDigits } from "./typedQuantity.js";

export type CardBrand = "visa" | "mastercard" | "amex";

/** The networks NetLet takes, in the order they are drawn. */
export const CARD_BRANDS: readonly CardBrand[] = ["visa", "mastercard", "amex"];

/** The longest number any of them has. */
export const MAX_CARD_DIGITS = 19;

/** The digits of what was typed — spaces, dashes and Arabic-Indic digits allowed — at most `MAX_CARD_DIGITS`. */
export function cardDigits(typed: string): string {
  return latinDigits(typed).replace(/\D/g, "").slice(0, MAX_CARD_DIGITS);
}

/**
 * Which network a number belongs to, as soon as its first digits say so, and
 * null while they could still be another or are none of the three. Visa
 * starts with 4; Mastercard with 51 to 55 or 2221 to 2720; American Express
 * with 34 or 37.
 */
export function cardBrand(digits: string): CardBrand | null {
  if (digits.startsWith("4")) return "visa";
  if (/^3[47]/.test(digits)) return "amex";
  if (/^5[1-5]/.test(digits)) return "mastercard";
  if (digits.length >= 4) {
    const first4 = Number(digits.slice(0, 4));
    if (first4 >= 2221 && first4 <= 2720) return "mastercard";
  }
  return null;
}

/** Whether the digits so far can no longer become a number of any of the three. */
export function cardUnsupported(digits: string): boolean {
  if (digits === "" || cardBrand(digits) !== null) return false;
  const first = digits[0];
  if (first === "3") return digits.length >= 2;
  if (first === "5") return digits.length >= 2;
  if (first === "2") {
    // 2221 to 2720: the prefix so far must still be able to land in it.
    for (let low = 2221; low <= 2720; low++) if (String(low).startsWith(digits.slice(0, 4))) return false;
    return true;
  }
  return true;
}

/** How long a number of this network is. */
export function cardLengths(brand: CardBrand | null): readonly number[] {
  if (brand === "amex") return [15];
  if (brand === "mastercard") return [16];
  if (brand === "visa") return [13, 16, 19];
  return [16];
}

/** How many digits the box takes for this network. */
export function cardMaxDigits(brand: CardBrand | null): number {
  return Math.max(...cardLengths(brand));
}

/** How a network's numbers are grouped on the card: 4-6-5 for American Express, fours for the rest. */
export function cardGroups(brand: CardBrand | null): readonly number[] {
  return brand === "amex" ? [4, 6, 5] : [4, 4, 4, 4, 3];
}

/** The digits written as the card prints them. */
export function formatCardNumber(digits: string): string {
  const brand = cardBrand(digits);
  const kept = digits.slice(0, cardMaxDigits(brand));
  const groups = cardGroups(brand);
  const out: string[] = [];
  let at = 0;
  for (const size of groups) {
    if (at >= kept.length) break;
    out.push(kept.slice(at, at + size));
    at += size;
  }
  return out.join(" ");
}

/** The check digit every card number carries (Luhn). */
export function luhnValid(digits: string): boolean {
  if (!/^\d+$/.test(digits)) return false;
  let sum = 0;
  for (let index = 0; index < digits.length; index++) {
    let digit = Number(digits[digits.length - 1 - index]);
    if (index % 2 === 1) {
      digit *= 2;
      if (digit > 9) digit -= 9;
    }
    sum += digit;
  }
  return sum % 10 === 0;
}

/**
 * What to say under the number, or null: `unsupported` as soon as the first
 * digits are none of the three networks, `invalid` once it is a whole number
 * whose check digit is wrong. A number still being typed says nothing.
 */
export function cardNumberProblem(digits: string): "unsupported" | "invalid" | null {
  if (cardUnsupported(digits)) return "unsupported";
  const brand = cardBrand(digits);
  if (brand === null) return null;
  // Whole: as long as the network's numbers go, or a Visa of the usual sixteen.
  const whole = digits.length >= cardMaxDigits(brand) || (brand === "visa" && digits.length === 16);
  if (whole && !luhnValid(digits)) return "invalid";
  return null;
}

/** How many digits the security code has: four on the front of an American Express, three on the back of the rest. */
export function cvcLength(brand: CardBrand | null): number {
  return brand === "amex" ? 4 : 3;
}

/** The security code's digits, at most as many as the network's. */
export function cvcDigits(typed: string, brand: CardBrand | null): string {
  return latinDigits(typed).replace(/\D/g, "").slice(0, cvcLength(brand));
}

/** An expiry as typed, written MM/YY: the slash comes by itself after the month. */
export function formatExpiry(typed: string): string {
  let digits = latinDigits(typed).replace(/\D/g, "").slice(0, 4);
  // A single month digit above 1 is that month: "4" is April.
  if (digits.length === 1 && Number(digits) > 1) digits = `0${digits}`;
  if (digits.length <= 2) return digits.length === 2 && typed.includes("/") ? `${digits}/` : digits;
  return `${digits.slice(0, 2)}/${digits.slice(2)}`;
}

/**
 * What to say under the expiry, or null: `month` once a month that is not 01
 * to 12 is typed, `past` once a whole date before this month is. `now` is the
 * shopper's own month, given by whoever asks.
 */
export function expiryProblem(expiry: string, now: { year: number; month: number }): "month" | "past" | null {
  const digits = expiry.replace(/\D/g, "");
  if (digits.length < 2) return null;
  const month = Number(digits.slice(0, 2));
  if (month < 1 || month > 12) return "month";
  if (digits.length < 4) return null;
  const year = 2000 + Number(digits.slice(2, 4));
  if (year < now.year || (year === now.year && month < now.month)) return "past";
  return null;
}
