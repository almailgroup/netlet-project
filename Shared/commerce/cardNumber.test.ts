import { describe, expect, it } from "vitest";
import {
  cardBrand,
  cardDigits,
  cardMaxDigits,
  cardNumberProblem,
  cardUnsupported,
  cvcDigits,
  cvcLength,
  expiryProblem,
  formatCardNumber,
  formatExpiry,
  luhnValid,
} from "./cardNumber";

/* The Swift (`CardNumberTests`) and Kotlin (`CardNumberTest`) twins run these same cases. */
describe("a card number as it is typed", () => {
  it("keeps the digits, Arabic-Indic ones read as digits", () => {
    expect(cardDigits("4242 4242-4242 4242")).toBe("4242424242424242");
    expect(cardDigits("٤٢٤٢ ٤٢٤٢")).toBe("42424242");
    expect(cardDigits("1".repeat(25))).toHaveLength(19);
  });

  it("knows the network from the first digits", () => {
    const cases: [string, string | null][] = [
      ["4", "visa"],
      ["4111111111111111", "visa"],
      ["51", "mastercard"],
      ["5555555555554444", "mastercard"],
      ["2221", "mastercard"],
      ["2720", "mastercard"],
      ["2223003122003222", "mastercard"],
      ["34", "amex"],
      ["378282246310005", "amex"],
      ["5", null],
      ["22", null],
      ["2220", null],
      ["2721", null],
      ["3", null],
      ["36", null],
      ["6011", null],
      ["", null],
    ];
    for (const [digits, brand] of cases) expect(cardBrand(digits), digits).toBe(brand);
  });

  it("says a number is none of the three as soon as it cannot become one", () => {
    const cases: [string, boolean][] = [
      ["", false],
      ["4", false],
      ["5", false],
      ["50", true],
      ["56", true],
      ["2", false],
      ["27", false],
      ["272", false],
      ["2721", true],
      ["28", true],
      ["20", true],
      ["3", false],
      ["35", true],
      ["6", true],
      ["1", true],
    ];
    for (const [digits, unsupported] of cases) expect(cardUnsupported(digits), digits).toBe(unsupported);
  });

  it("groups the digits as the card prints them", () => {
    expect(formatCardNumber("4242424242424242")).toBe("4242 4242 4242 4242");
    expect(formatCardNumber("424242")).toBe("4242 42");
    expect(formatCardNumber("378282246310005")).toBe("3782 822463 10005");
    expect(formatCardNumber("3782822463100059")).toBe("3782 822463 10005");
    expect(formatCardNumber("4242424242424242424")).toBe("4242 4242 4242 4242 424");
    expect(cardMaxDigits("amex")).toBe(15);
    expect(cardMaxDigits("mastercard")).toBe(16);
    expect(cardMaxDigits("visa")).toBe(19);
  });

  it("checks the check digit", () => {
    expect(luhnValid("4242424242424242")).toBe(true);
    expect(luhnValid("4242424242424241")).toBe(false);
    expect(luhnValid("378282246310005")).toBe(true);
    expect(luhnValid("5555555555554444")).toBe(true);
    expect(luhnValid("")).toBe(false);
  });

  it("says what is wrong only when it is", () => {
    const cases: [string, string | null][] = [
      ["", null],
      ["4242", null],
      ["4242424242424242", null],
      ["4242424242424241", "invalid"],
      ["378282246310005", null],
      ["378282246310006", "invalid"],
      ["5555555555554444", null],
      ["5555555555554445", "invalid"],
      ["6011", "unsupported"],
      ["99", "unsupported"],
    ];
    for (const [digits, problem] of cases) expect(cardNumberProblem(digits), digits).toBe(problem);
  });

  it("asks four security digits of an American Express and three of the rest", () => {
    expect(cvcLength("amex")).toBe(4);
    expect(cvcLength("visa")).toBe(3);
    expect(cvcLength(null)).toBe(3);
    expect(cvcDigits("12345", "amex")).toBe("1234");
    expect(cvcDigits("1a2٣4", "visa")).toBe("123");
  });

  it("writes the expiry as MM/YY", () => {
    const cases: [string, string][] = [
      ["", ""],
      ["1", "1"],
      ["4", "04"],
      ["12", "12"],
      ["12/", "12/"],
      ["123", "12/3"],
      ["1229", "12/29"],
      ["12/29", "12/29"],
      ["١٢٢٩", "12/29"],
      ["122930", "12/29"],
    ];
    for (const [typed, shown] of cases) expect(formatExpiry(typed), typed).toBe(shown);
  });

  it("says when the expiry is not a month or has passed", () => {
    const now = { year: 2026, month: 12 };
    const cases: [string, string | null][] = [
      ["", null],
      ["1", null],
      ["13", "month"],
      ["00", "month"],
      ["12/2", null],
      ["12/26", null],
      ["11/26", "past"],
      ["01/27", null],
      ["06/25", "past"],
    ];
    for (const [expiry, problem] of cases) expect(expiryProblem(expiry, now), expiry).toBe(problem);
  });
});
