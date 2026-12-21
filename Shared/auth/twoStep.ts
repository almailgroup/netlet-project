/**
 * Two-step sign-in with an authenticator app (migration 0098, on the owner's
 * word: "Admins, team and store owners" must use it). Pure, so the server,
 * the three apps' forms and the tests read one rule.
 *
 * The app is any that speaks RFC 6238 — Google Authenticator, Microsoft
 * Authenticator, Apple Passwords: a six-digit code from a shared key, a new
 * one every thirty seconds. Ten backup codes stand in for the phone, each
 * used once.
 */

export const TOTP_DIGITS = 6;
export const TOTP_STEP_SECONDS = 30;
/** A code from the step before or after is accepted too, for a phone's clock a little off. */
export const TOTP_WINDOW = 1;
export const RECOVERY_CODE_COUNT = 10;
/** A backup code: ten letters and digits nobody mixes up, written as two groups of five. */
export const RECOVERY_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
export const RECOVERY_LENGTH = 10;
/** How long the second step waits after the first is done. */
export const TWO_STEP_TICKET_MS = 5 * 60 * 1000;
/** Wrong codes one sign-in may try before it starts again from the password. */
export const MAX_TWO_STEP_MISSES = 5;

const ARABIC_DIGITS = /[\u0660-\u0669]/g;
const PERSIAN_DIGITS = /[\u06f0-\u06f9]/g;

/** What was typed, read as a six-digit code (Arabic-Indic digits too), or null. */
export function readCode(typed: string): string | null {
  const latin = typed
    .replace(ARABIC_DIGITS, digit => String(digit.charCodeAt(0) - 0x0660))
    .replace(PERSIAN_DIGITS, digit => String(digit.charCodeAt(0) - 0x06f0))
    .replace(/[\s-]/g, "");
  return new RegExp(`^\\d{${TOTP_DIGITS}}$`).test(latin) ? latin : null;
}

/** What was typed, read as a backup code (any case, spaces and dashes ignored), or null. */
export function readRecoveryCode(typed: string): string | null {
  const plain = typed.toUpperCase().replace(/[\s-]/g, "");
  if (plain.length !== RECOVERY_LENGTH) return null;
  for (const character of plain) if (!RECOVERY_ALPHABET.includes(character)) return null;
  return plain;
}

/** A backup code as it is shown: two groups of five. */
export function showRecoveryCode(code: string): string {
  return `${code.slice(0, 5)}-${code.slice(5)}`;
}

/**
 * Whether an account must use two-step sign-in: NetLet's administrators and
 * team, an employee with a grant, and a store's owners and managers, who set
 * prices and control payouts. A store's staff, a driver and a shopper may turn
 * it on, and are not made to.
 *
 * **A full administrator may make it optional for the team** (`teamOptional`,
 * on the owner's word): a member holding a role (`seated`) and an employee
 * with a grant are then not made to. A full administrator and the shop's
 * owner always are, and so is a store's owner or manager — the switch is the
 * team's, and a store's money is not NetLet's people to decide for.
 */
export function twoStepRequired(input: {
  admin: boolean;
  storeRanks: readonly string[];
  seated?: boolean;
  granted?: boolean;
  owner?: boolean;
  teamOptional?: boolean;
}): boolean {
  const teamOptional = Boolean(input.teamOptional);
  if (input.admin) return !input.seated || Boolean(input.owner) || !teamOptional;
  if (input.storeRanks.some(rank => rank === "owner" || rank === "manager")) return true;
  return Boolean(input.granted) && !teamOptional;
}

/** The address an authenticator app reads from the QR code. */
export function otpauthUri(input: { secret: string; account: string; issuer?: string }): string {
  const issuer = input.issuer ?? "NetLet";
  const label = `${encodeURIComponent(issuer)}:${encodeURIComponent(input.account)}`;
  const query = new URLSearchParams({
    secret: input.secret,
    issuer,
    algorithm: "SHA1",
    digits: String(TOTP_DIGITS),
    period: String(TOTP_STEP_SECONDS),
  });
  return `otpauth://totp/${label}?${query.toString()}`;
}

/** The key as it is typed by hand: groups of four. */
export function showSecret(secret: string): string {
  return secret.replace(/(.{4})/g, "$1 ").trim();
}
