/**
 * A driver's day on the delivery portal (delivery.netlet.net, on the owner's
 * word), read off the board the server already scoped to the driver's
 * company. Pure, so what the page counts is tested without a browser.
 *
 * **First come, on the owner's choice**: every parcel the company was given
 * is every one of its drivers' to collect, and the press on "Collected" makes
 * it theirs (`carriedByMe`). So "To collect" is the company's and "On my way"
 * and "Delivered" are the driver's own.
 */
import { fromFils, toFils } from "../money.js";
import { kuwaitDay } from "../kuwaitDay.js";

/** The board's facts this needs, and no more. */
export type DayParcel = {
  orderId: number;
  carriedByMe: boolean;
  paymentMethod: string | null;
  paymentCollectedAt: Date | string | null;
  /** What the shopper still owes on the whole order. */
  orderTotal: string;
  paidOnline: unknown | null;
  deliveredAt: Date | string | null;
};

/** The parcels this driver collected, in the board's order. */
export function mine<T extends Pick<DayParcel, "carriedByMe">>(parcels: readonly T[]): T[] {
  return parcels.filter(parcel => parcel.carriedByMe);
}

/** Whether the driver collects cash for this parcel's order at the door. */
export function collectsCash(parcel: Pick<DayParcel, "paymentMethod" | "paymentCollectedAt" | "paidOnline" | "orderTotal">): boolean {
  return parcel.paymentMethod === "cod" && !parcel.paymentCollectedAt && !parcel.paidOnline && toFils(parcel.orderTotal) > 0n;
}

/**
 * The cash a driver collects on the parcels in hand: each order's figure
 * once, however many of its parcels they carry — it is one payment at one
 * door, the board's own rule — and how many orders it is from.
 */
export function cashToCollect(parcels: readonly DayParcel[]): { amount: string; orders: number } {
  const owed = new Map<number, bigint>();
  for (const parcel of parcels) {
    if (collectsCash(parcel)) owed.set(parcel.orderId, toFils(parcel.orderTotal));
  }
  let total = 0n;
  for (const fils of owed.values()) total += fils;
  return { amount: fromFils(total), orders: owed.size };
}

/** The parcels delivered on today's Kuwaiti day, newest first. */
export function deliveredToday<T extends Pick<DayParcel, "deliveredAt">>(parcels: readonly T[], now: Date = new Date()): T[] {
  const today = kuwaitDay(now);
  return parcels
    .filter(parcel => parcel.deliveredAt && kuwaitDay(new Date(parcel.deliveredAt)) === today)
    .sort((a, b) => new Date(b.deliveredAt!).getTime() - new Date(a.deliveredAt!).getTime());
}

/**
 * A telephone link for a number as an order or a store holds it: digits with
 * a `+` for one already international, `+965` before eight local digits, and
 * nothing for anything that cannot be dialled. Arabic-Indic digits count.
 */
export function dialLink(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const digits = [...raw]
    .map(character => {
      const code = character.codePointAt(0) ?? 0;
      if (code >= 0x0660 && code <= 0x0669) return String(code - 0x0660);
      if (code >= 0x06f0 && code <= 0x06f9) return String(code - 0x06f0);
      return character;
    })
    .join("")
    .replace(/\D/g, "");
  if (digits.length === 8) return `tel:+965${digits}`;
  if (digits.length >= 10 && digits.length <= 15) return `tel:+${digits.replace(/^00/, "")}`;
  return null;
}
