/**
 * A delivery company's details: what the form refuses, what is stored, and
 * the way back into the form.
 */
import { describe, expect, it } from "vitest";
import { courierColumns, courierDraftOf, courierProblems, EMPTY_COURIER, isCalendarDay, licenceState, readCashLimit } from "./courierProfile";

const draft = (overrides: Partial<typeof EMPTY_COURIER> = {}) => ({ ...EMPTY_COURIER, name: "Fast Wheels", ...overrides });

describe("a delivery company's problems", () => {
  it("asks for nothing but a name", () => {
    expect(courierProblems(draft())).toEqual({});
    expect(courierProblems(draft({ name: "  " }))).toEqual({ name: "nameNeeded" });
  });

  it("holds a phone to a Kuwaiti number, Arabic-Indic digits included", () => {
    expect(courierProblems(draft({ contactPhone: "123" })).contactPhone).toBe("phoneShape");
    expect(courierProblems(draft({ contactPhone: "+965 5080 8606" })).contactPhone).toBeUndefined();
    expect(courierProblems(draft({ contactPhone: "٥٠٨٠٨٦٠٦" })).contactPhone).toBeUndefined();
  });

  it("refuses an IBAN whose check digits do not add up", () => {
    expect(courierProblems(draft({ payoutIban: "KW00NBOK0000000000001234567890" })).payoutIban).toBe("ibanInvalid");
    expect(courierProblems(draft({ payoutIban: "KW81CBKU0000000000001234560101" })).payoutIban).toBeUndefined();
  });

  it("wants both hours or neither, the end after the start", () => {
    expect(courierProblems(draft({ worksFrom: "09:00" })).worksFrom).toBe("hoursBoth");
    expect(courierProblems(draft({ worksFrom: "21:00", worksUntil: "09:00" })).worksUntil).toBe("hoursOrder");
    expect(courierProblems(draft({ worksFrom: "09:00", worksUntil: "21:00" }))).toEqual({});
  });

  it("reads a cash limit only while cash is taken", () => {
    expect(courierProblems(draft({ cashLimit: "abc" })).cashLimit).toBe("cashLimitShape");
    expect(courierProblems(draft({ cashLimit: "0" })).cashLimit).toBe("cashLimitShape");
    expect(courierProblems(draft({ cashLimit: "abc", collectsCash: false })).cashLimit).toBeUndefined();
    expect(readCashLimit("٢٥٠٫٥")).toBe("250.5");
  });

  it("knows a real day from a made-up one", () => {
    expect(isCalendarDay("2027-02-28")).toBe(true);
    expect(isCalendarDay("2027-02-30")).toBe(false);
    expect(courierProblems(draft({ licenceExpiresOn: "2027-13-01" })).licenceExpiresOn).toBe("dayInvalid");
  });
});

describe("what is stored", () => {
  it("stores blanks as nothing, all six governorates as nothing, and the IBAN as it will be paid", () => {
    const columns = courierColumns(draft({
      areas: ["capital", "hawalli", "farwaniya", "ahmadi", "jahra", "mubarak-al-kabeer"],
      payoutIban: "kw81 cbku 0000 0000 0000 1234 5601 01",
      workDays: ["tue", "sun"],
      worksFrom: "09:00",
      worksUntil: "21:00",
      cashLimit: "250",
    }));
    expect(columns.areas).toBeNull();
    expect(columns.contactName).toBeNull();
    expect(columns.payoutIban).toBe("KW81CBKU0000000000001234560101");
    expect(columns.workDays).toEqual(["sun", "tue"]);
    expect(columns.cashLimit).toBe("250");
  });

  it("keeps no cash limit for a company that takes no cash", () => {
    expect(courierColumns(draft({ collectsCash: false, cashLimit: "250" })).cashLimit).toBeNull();
  });

  it("comes back into the form as it was saved", () => {
    const saved = { ...courierColumns(draft({ areas: ["jahra"], vehicles: ["van", "bike"], cashLimit: "250.500", worksFrom: "09:00", worksUntil: "21:00" })), worksFrom: "09:00:00", worksUntil: "21:00:00", cashLimit: "250.500" };
    const back = courierDraftOf(saved);
    expect(back.areas).toEqual(["jahra"]);
    expect(back.vehicles).toEqual(["bike", "van"]);
    expect(back.worksFrom).toBe("09:00");
    expect(back.cashLimit).toBe("250.5");
    expect(courierProblems(back)).toEqual({});
  });
});

describe("a licence's last day", () => {
  it("is said as passed, ending within a month, or standing", () => {
    expect(licenceState(null, "2026-12-09")).toBe("none");
    expect(licenceState("2026-12-08", "2026-12-09")).toBe("expired");
    expect(licenceState("2026-12-30", "2026-12-09")).toBe("soon");
    expect(licenceState("2027-06-01", "2026-12-09")).toBe("valid");
  });
});
