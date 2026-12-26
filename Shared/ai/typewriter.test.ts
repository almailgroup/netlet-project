import { describe, expect, it } from "vitest";
import { TYPE_RATE, typeOn, typeRate } from "./typewriter";

const typed = (text: string, shown: number, letters: number, arriving = true) => text.slice(0, typeOn(text, shown, letters, arriving));

describe("the typewriter", () => {
  it("types the letters it is owed and no more", () => {
    expect(typed("Hello there", 0, 0)).toBe("");
    expect(typed("Hello there", 0, 3)).toBe("Hel");
    expect(typed("Hello there", 3, 2)).toBe("Hello");
    expect(typed("Hello", 0, 50)).toBe("Hello");
  });

  it("brings a space or a line break with the letter after it", () => {
    expect(typed("Hello there", 5, 1)).toBe("Hello t");
    expect(typed("One.\n\nTwo.", 4, 1)).toBe("One.\n\nT");
    expect(typed("One.\n\n", 4, 5)).toBe("One.");
    expect(typed("One.\n\n", 4, 5, false)).toBe("One.\n\n");
  });

  it("steps over a whole marker at once and waits for one still arriving", () => {
    const whole = "Try these. [[search: wireless earbuds]] They last.";
    expect(typed(whole, 10, 0)).toBe("Try these. [[search: wireless earbuds]]");
    expect(typed(whole, 10, 1)).toBe("Try these. [[search: wireless earbuds]] T");
    expect(typed("Try these. [[search: wire", 10, 20)).toBe("Try these.");
    expect(typed("Try these. [", 10, 20)).toBe("Try these.");
    expect(typed("Try these. [[search: wire", 10, 99, false)).toBe("Try these. [[search: wire");
  });

  it("never shows a list's dash alone", () => {
    expect(typed("Look for:\n- battery", 9, 0)).toBe("Look for:");
    expect(typed("Look for:\n- battery", 9, 1)).toBe("Look for:\n- b");
    expect(typed("Look for:\n-", 9, 5)).toBe("Look for:");
    expect(typed("Look for:\n- ", 9, 5)).toBe("Look for:");
    expect(typed("- battery", 0, 1)).toBe("- b");
    expect(typed("a well-made one", 6, 2)).toBe("a well-m");
  });

  it("keeps a letter whole", () => {
    expect(typed("كُتُب", 0, 1)).toBe("كُ");
    expect(typed("👍🏽 yes", 0, 1)).toBe("👍🏽");
    expect(typed("👨‍👩‍👧 family", 0, 1)).toBe("👨‍👩‍👧");
    expect(typed("🇰🇼 Kuwait", 0, 1)).toBe("🇰🇼");
    expect(typed("e\u0301t", 0, 1)).toBe("e\u0301");
  });

  it("hurries when a lot is waiting", () => {
    expect(typeRate(0)).toBe(TYPE_RATE);
    expect(typeRate(40)).toBe(TYPE_RATE);
    expect(typeRate(720)).toBeCloseTo(300);
  });

  it("reaches the end of any answer, a letter at a time", () => {
    const answer = "Look for:\n- battery life\n- a case\n\n[[search: earbuds]]\n[[ask: Are they waterproof?]]";
    let shown = 0;
    let steps = 0;
    while (shown < answer.length && steps < 500) { shown = typeOn(answer, shown, 1, false); steps += 1; }
    expect(shown).toBe(answer.length);
  });
});
