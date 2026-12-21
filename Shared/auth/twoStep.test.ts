/** Two-step sign-in's rules (`Shared/auth/twoStep.ts`): who must use it, and how a typed code is read. */
import { describe, expect, it } from "vitest";
import { otpauthUri, readCode, readRecoveryCode, showRecoveryCode, showSecret, twoStepRequired } from "./twoStep.js";

describe("who must use it", () => {
  it("is NetLet's people and a store's owners and managers", () => {
    expect(twoStepRequired({ admin: true, storeRanks: [] })).toBe(true);
    expect(twoStepRequired({ admin: false, storeRanks: ["owner"] })).toBe(true);
    expect(twoStepRequired({ admin: false, storeRanks: ["staff", "manager"] })).toBe(true);
    expect(twoStepRequired({ admin: false, storeRanks: ["staff"] })).toBe(false);
    expect(twoStepRequired({ admin: false, storeRanks: [] })).toBe(false);
  });

  it("is an employee with a grant too, while the team's switch says required", () => {
    expect(twoStepRequired({ admin: false, storeRanks: [], granted: true })).toBe(true);
    expect(twoStepRequired({ admin: false, storeRanks: [], granted: true, teamOptional: true })).toBe(false);
  });

  it("is optional for a member holding a role once a full administrator says so", () => {
    expect(twoStepRequired({ admin: true, storeRanks: [], seated: true })).toBe(true);
    expect(twoStepRequired({ admin: true, storeRanks: [], seated: true, teamOptional: true })).toBe(false);
  });

  it("stays required for a full administrator, the owner and a store's owner or manager", () => {
    expect(twoStepRequired({ admin: true, storeRanks: [], seated: false, teamOptional: true })).toBe(true);
    expect(twoStepRequired({ admin: true, storeRanks: [], seated: true, owner: true, teamOptional: true })).toBe(true);
    expect(twoStepRequired({ admin: false, storeRanks: ["manager"], granted: true, teamOptional: true })).toBe(true);
    expect(twoStepRequired({ admin: false, storeRanks: ["owner"], teamOptional: true })).toBe(true);
  });
});

describe("a typed code", () => {
  it("reads six digits, in any of the digits a phone types", () => {
    expect(readCode("123456")).toBe("123456");
    expect(readCode("123 456")).toBe("123456");
    expect(readCode("١٢٣٤٥٦")).toBe("123456");
    expect(readCode("۱۲۳۴۵۶")).toBe("123456");
    expect(readCode("12345")).toBeNull();
    expect(readCode("12345a")).toBeNull();
  });

  it("reads a backup code in any case, with its dash or without", () => {
    expect(readRecoveryCode("abcde-fghjk")).toBe("ABCDEFGHJK");
    expect(readRecoveryCode("ABCDEFGHJK")).toBe("ABCDEFGHJK");
    /* O, I, L, 0 and 1 are never in one, so nobody misreads them. */
    expect(readRecoveryCode("ABCDEFGHJO")).toBeNull();
    expect(readRecoveryCode("ABCDE")).toBeNull();
    expect(showRecoveryCode("ABCDEFGHJK")).toBe("ABCDE-FGHJK");
  });
});

describe("what the authenticator app reads", () => {
  it("names NetLet and the account, with the key and the code's shape", () => {
    const uri = otpauthUri({ secret: "JBSWY3DPEHPK3PXP", account: "noura@example.com" });
    expect(uri.startsWith("otpauth://totp/NetLet:noura%40example.com?")).toBe(true);
    const query = new URL(uri).searchParams;
    expect(query.get("secret")).toBe("JBSWY3DPEHPK3PXP");
    expect(query.get("issuer")).toBe("NetLet");
    expect(query.get("digits")).toBe("6");
    expect(query.get("period")).toBe("30");
    expect(showSecret("JBSWY3DPEHPK3PXP")).toBe("JBSW Y3DP EHPK 3PXP");
  });
});
