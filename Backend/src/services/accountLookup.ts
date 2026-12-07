/**
 * Finding an account the way NetLet's people type one.
 *
 * An account made with a phone alone has no email (migration 0077), so every
 * desk that finds an account by email alone could neither find nor take on a
 * driver or a shop assistant who signed up by phone. These are the one
 * reading every such desk uses: People's search, adding somebody to a store,
 * a delivery company or NetLet's team, and granting a membership.
 */
import { and, eq, sql, type SQL } from "drizzle-orm";
import { users } from "../../database/schema.js";
import { kuwaitMobile } from "../../../Shared/auth/phone.js";
import { likeContains, searchWords } from "../../../Shared/likePattern.js";

/** Digits and the ways people space them, Arabic-Indic digits included — no letters. */
const NUMBER_TYPED = /^[\d\s+()\-٠-٩۰-۹]+$/;

/** A Kuwaiti mobile typed whole, in any spelling, or null for anything with a letter in it. */
export function numberTyped(typed: string | null | undefined): string | null {
  const value = (typed ?? "").trim();
  return value && NUMBER_TYPED.test(value) ? kuwaitMobile(value) : null;
}

/**
 * The account somebody typed: an email, or the Kuwaiti mobile an account
 * made with a phone holds. A number that is not a Kuwaiti mobile is read as
 * an email, and so names nobody.
 */
export function accountTyped(typed: string): SQL {
  const phone = typed.includes("@") ? null : kuwaitMobile(typed);
  return phone ? eq(users.phone, phone) : eq(users.email, typed.trim().toLowerCase());
}

/**
 * Accounts holding every word in their email, their name or their number;
 * a number typed whole is that number. Undefined when nothing was typed.
 */
export function accountsMatching(query: string | null | undefined): SQL | undefined {
  const words = searchWords(query);
  if (!words.length) return undefined;
  const phone = numberTyped(query);
  if (phone) return eq(users.phone, phone);
  return and(
    ...words.map(word => sql`(lower(coalesce(${users.email}, '')) like ${likeContains(word)} or lower(coalesce(${users.name}, '')) like ${likeContains(word)} or coalesce(${users.phone}, '') like ${likeContains(word)})`),
  );
}
