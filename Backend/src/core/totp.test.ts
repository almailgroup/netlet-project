/**
 * The authenticator codes (`core/totp.ts`): RFC 6238's own test vectors for
 * HMAC-SHA1, cut to six digits as every authenticator app shows them; the
 * window either side of now; a code working once; and the key sealed so a
 * copy of the database does not hold it.
 */
import { beforeAll, describe, expect, it, vi } from "vitest";

let totp: typeof import("./totp.js");

beforeAll(async () => {
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  totp = await import("./totp.js");
});

/* RFC 6238 Appendix B's key, "12345678901234567890" in ASCII, as base32. */
const RFC_KEY = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

describe("RFC 6238's vectors", () => {
  it.each([
    [59, "287082"],
    [1111111109, "081804"],
    [1111111111, "050471"],
    [1234567890, "005924"],
    [2000000000, "279037"],
    [20000000000, "353130"],
  ])("at %i seconds the code is %s", (seconds, code) => {
    expect(totp.codeFor(RFC_KEY, totp.stepAt(seconds * 1000))).toBe(code);
  });

  it("reads and writes base32 both ways", () => {
    expect(totp.base32Encode(Buffer.from("12345678901234567890"))).toBe(RFC_KEY);
    expect(totp.base32Decode(RFC_KEY.toLowerCase()).toString()).toBe("12345678901234567890");
  });
});

describe("matching a typed code", () => {
  const now = 1234567890 * 1000;
  it("takes the step before and after now, and nothing further", () => {
    const step = totp.stepAt(now);
    expect(totp.matchingStep(RFC_KEY, totp.codeFor(RFC_KEY, step), now, null)).toBe(step);
    expect(totp.matchingStep(RFC_KEY, totp.codeFor(RFC_KEY, step - 1), now, null)).toBe(step - 1);
    expect(totp.matchingStep(RFC_KEY, totp.codeFor(RFC_KEY, step + 1), now, null)).toBe(step + 1);
    expect(totp.matchingStep(RFC_KEY, totp.codeFor(RFC_KEY, step + 2), now, null)).toBeNull();
  });

  it("refuses a code from a step already used", () => {
    const step = totp.stepAt(now);
    expect(totp.matchingStep(RFC_KEY, totp.codeFor(RFC_KEY, step), now, step)).toBeNull();
    expect(totp.matchingStep(RFC_KEY, totp.codeFor(RFC_KEY, step + 1), now, step)).toBe(step + 1);
  });

  it("refuses anything that is not six digits", () => {
    expect(totp.matchingStep(RFC_KEY, "05924", now, null)).toBeNull();
    expect(totp.matchingStep(RFC_KEY, "0059240", now, null)).toBeNull();
    expect(totp.matchingStep(RFC_KEY, "abcdef", now, null)).toBeNull();
  });
});

describe("the key at rest", () => {
  it("is sealed so the database never holds it, and opens again", () => {
    const secret = totp.newSecret();
    expect(secret).toMatch(/^[A-Z2-7]{32}$/);
    const sealed = totp.sealSecret(secret);
    expect(sealed).not.toContain(secret);
    expect(totp.openSecret(sealed)).toBe(secret);
  });

  it("does not open when anything in it changed", () => {
    const [version, ...parts] = totp.sealSecret(totp.newSecret()).split(".");
    // One bit of each byte in turn, in the bytes and never in the letters: a
    // letter swapped for an A was sometimes an A already, and a base64 value's
    // last letter can carry bits that are not the value's.
    parts.forEach((part, index) => {
      const bytes = Buffer.from(part, "base64url");
      for (let place = 0; place < bytes.length; place += 1) {
        const turned = Buffer.from(bytes);
        turned[place] ^= 1;
        const changed = parts.map((kept, at) => (at === index ? turned.toString("base64url") : kept));
        expect(totp.openSecret([version, ...changed].join(".")), `part ${index}, byte ${place}`).toBeNull();
      }
    });
    expect(totp.openSecret("plain-text")).toBeNull();
  });

  it("does not open on a part of its tag", () => {
    const [version, iv, tag, body] = totp.sealSecret(totp.newSecret()).split(".");
    for (const length of [4, 8, 12, 15]) {
      const short = Buffer.from(tag, "base64url").subarray(0, length).toString("base64url");
      expect(totp.openSecret([version, iv, short, body].join(".")), `${length} bytes`).toBeNull();
    }
  });
});

describe("backup codes", () => {
  it("are ten, kept only as hashes", () => {
    const { codes, hashes } = totp.newRecoveryCodes();
    expect(codes).toHaveLength(10);
    expect(new Set(codes).size).toBe(10);
    for (const code of codes) expect(code).toMatch(/^[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{10}$/);
    expect(hashes).toEqual(codes.map(totp.hashRecoveryCode));
    expect(hashes.join()).not.toContain(codes[0]);
  });
});
