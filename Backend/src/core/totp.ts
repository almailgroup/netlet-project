/**
 * The arithmetic of two-step sign-in (RFC 6238 over RFC 4226), with Node's
 * own crypto and no dependency: a shared key, the thirty-second step it is
 * hashed with, and the six digits a phone shows. The rules round it are
 * `Shared/auth/twoStep.ts`; the database half is `services/twoStep.ts`.
 *
 * **The key is kept encrypted** (AES-256-GCM) under a key derived from
 * JWT_SECRET (HKDF, its own label), so a copy of the database alone is not a
 * copy of everybody's authenticator. Changing JWT_SECRET therefore stops
 * every authenticator app's codes opening: backup codes are hashed without it
 * and still work, and each account sets two-step up again
 * (`docs/SECURITY.md` says when that is worth it).
 */
import { createCipheriv, createDecipheriv, createHash, createHmac, hkdfSync, randomBytes, randomInt, timingSafeEqual } from "node:crypto";
import { RECOVERY_ALPHABET, RECOVERY_CODE_COUNT, RECOVERY_LENGTH, TOTP_DIGITS, TOTP_STEP_SECONDS, TOTP_WINDOW } from "../../../Shared/auth/twoStep.js";
import { ENV } from "./env.js";

const BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

export function base32Encode(bytes: Uint8Array): string {
  let bits = 0;
  let value = 0;
  let out = "";
  for (const byte of bytes) {
    value = (value << 8) | byte;
    bits += 8;
    while (bits >= 5) {
      out += BASE32[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) out += BASE32[(value << (5 - bits)) & 31];
  return out;
}

export function base32Decode(text: string): Buffer {
  const clean = text.toUpperCase().replace(/[\s=]/g, "");
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const character of clean) {
    const index = BASE32.indexOf(character);
    if (index < 0) throw new Error("not base32");
    value = (value << 5) | index;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 255);
      bits -= 8;
    }
  }
  return Buffer.from(out);
}

/** A new shared key: 20 random bytes, written as base32 for the authenticator. */
export function newSecret(): string {
  return base32Encode(randomBytes(20));
}

/** The step a moment falls in. */
export function stepAt(ms: number): number {
  return Math.floor(ms / 1000 / TOTP_STEP_SECONDS);
}

/** The code for one step (RFC 4226's dynamic truncation, HMAC-SHA1). */
export function codeFor(secret: string, step: number): string {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(step));
  const digest = createHmac("sha1", base32Decode(secret)).update(counter).digest();
  const offset = digest[digest.length - 1] & 0x0f;
  const binary = ((digest[offset] & 0x7f) << 24) | (digest[offset + 1] << 16) | (digest[offset + 2] << 8) | digest[offset + 3];
  return String(binary % 10 ** TOTP_DIGITS).padStart(TOTP_DIGITS, "0");
}

/**
 * The step a typed code belongs to, within the window round now, or null. A
 * step at or before `lastStep` is refused: a code works once.
 */
export function matchingStep(secret: string, code: string, now: number, lastStep: number | null): number | null {
  if (!new RegExp(`^\\d{${TOTP_DIGITS}}$`).test(code)) return null;
  const given = Buffer.from(code);
  const current = stepAt(now);
  for (let offset = -TOTP_WINDOW; offset <= TOTP_WINDOW; offset++) {
    const step = current + offset;
    if (lastStep !== null && step <= lastStep) continue;
    if (timingSafeEqual(Buffer.from(codeFor(secret, step)), given)) return step;
  }
  return null;
}

function keyOf(): Buffer {
  if (!ENV.cookieSecret) throw new Error("JWT_SECRET is required for two-step sign-in");
  return Buffer.from(hkdfSync("sha256", ENV.cookieSecret, "netlet", "netlet-two-step-secret", 32));
}

/** The shared key, sealed for the database: `v1.<iv>.<tag>.<ciphertext>`. */
export function sealSecret(secret: string): string {
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", keyOf(), iv);
  const sealed = Buffer.concat([cipher.update(secret, "utf8"), cipher.final()]);
  return ["v1", iv.toString("base64url"), cipher.getAuthTag().toString("base64url"), sealed.toString("base64url")].join(".");
}

/** The shared key back out of the database, or null for anything that does not open. */
export function openSecret(sealed: string): string | null {
  const [version, iv, tag, body] = sealed.split(".");
  if (version !== "v1" || !iv || !tag || !body) return null;
  try {
    // The whole tag or nothing: left to itself Node opens on one cut to four bytes.
    const decipher = createDecipheriv("aes-256-gcm", keyOf(), Buffer.from(iv, "base64url"), { authTagLength: 16 });
    decipher.setAuthTag(Buffer.from(tag, "base64url"));
    return Buffer.concat([decipher.update(Buffer.from(body, "base64url")), decipher.final()]).toString("utf8");
  } catch {
    return null;
  }
}

/** Ten new backup codes, and the hashes kept of them. */
export function newRecoveryCodes(): { codes: string[]; hashes: string[] } {
  const codes = Array.from({ length: RECOVERY_CODE_COUNT }, () =>
    Array.from({ length: RECOVERY_LENGTH }, () => RECOVERY_ALPHABET[randomInt(RECOVERY_ALPHABET.length)]).join(""),
  );
  return { codes, hashes: codes.map(hashRecoveryCode) };
}

export function hashRecoveryCode(code: string): string {
  return createHash("sha256").update(`netlet-recovery:${code}`).digest("hex");
}
