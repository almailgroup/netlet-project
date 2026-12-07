import { EMAIL_SHAPE } from "@/lib/emailShape";
import { kuwaitMobile, shownPhone } from "@shared/auth/phone";
import { normalisePhone } from "@shared/commerce/wishlist";

/*
 * An account as the portal's people meet one. An account made with a phone
 * alone has no email (migration 0077): the desks that find somebody by email
 * could not find it, and the rows that print an email printed a blank. The
 * server reads what is typed the same way (`accountTyped`).
 */

/** What is wrong with an account typed into a box — an email, or a Kuwaiti mobile — or null. */
export function accountProblem(value: string): "admin.accountRequired" | "admin.accountInvalid" | null {
  const typed = value.trim();
  if (!typed) return "admin.accountRequired";
  if (typed.includes("@")) return EMAIL_SHAPE.test(typed) ? null : "admin.accountInvalid";
  return kuwaitMobile(typed) ? null : "admin.accountInvalid";
}

type Named = { email?: string | null; phone?: string | null; name?: string | null };

/** The line that says how to reach an account: its email, else its number as people read one. */
export function contactLine(row: Named): string | null {
  if (row.email) return row.email;
  if (row.phone) return shownPhone(row.phone);
  return null;
}

/** What an account is called: its name, else its email or its number. */
export function accountName(row: Named): string {
  return row.name || contactLine(row) || "";
}

/** A number somebody typed, written as it is read out ("+965 5000 1111") when it is a Kuwaiti one, else as typed. */
export function readableNumber(typed: string): string {
  const phone = normalisePhone(typed);
  return phone ? shownPhone(phone) : typed;
}
