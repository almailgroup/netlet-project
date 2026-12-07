import { describe, expect, it } from "vitest";
import { accountName, accountProblem, contactLine, readableNumber } from "./account";

/* An account made with a phone alone has no email (0077): the portal's add
   boxes refused its number and its rows printed a blank where the address
   goes. */
describe("an account as the portal meets one", () => {
  it("takes an email or a Kuwaiti mobile in any spelling, and refuses the rest", () => {
    expect(accountProblem("noura@shop.test")).toBeNull();
    expect(accountProblem("9988 7766")).toBeNull();
    expect(accountProblem("+965 ٩٩٨٨ ٧٧٦٦")).toBeNull();
    expect(accountProblem("")).toBe("admin.accountRequired");
    expect(accountProblem("2222 3333")).toBe("admin.accountInvalid");
    expect(accountProblem("noura@")).toBe("admin.accountInvalid");
    expect(accountProblem("Noura")).toBe("admin.accountInvalid");
  });

  it("names it by its email, else its number, else its name", () => {
    expect(contactLine({ email: "noura@shop.test", phone: "+96599887766" })).toBe("noura@shop.test");
    expect(contactLine({ email: null, phone: "+96599887766" })).toBe("+965 9988 7766");
    expect(contactLine({ email: null, phone: null })).toBeNull();
    expect(accountName({ name: "", email: null, phone: "+96599887766" })).toBe("+965 9988 7766");
    expect(accountName({ name: "Bader", email: null, phone: "+96599887766" })).toBe("Bader");
  });

  it("writes a typed number as it is read out, and anything else as typed", () => {
    expect(readableNumber("+96550001111")).toBe("+965 5000 1111");
    expect(readableNumber("2222 3333")).toBe("+965 2222 3333");
    expect(readableNumber("ext. 12")).toBe("ext. 12");
  });
});
