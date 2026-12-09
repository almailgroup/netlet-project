import { describe, expect, it } from "vitest";
import { ATTEMPT_NOTE_MAX, ATTEMPT_REASON_KEY, ATTEMPT_REASONS, ATTEMPT_SHOPPER_KEY, attemptProblem, cleanAttemptNote } from "./deliveryAttempts";
import { NOTICE_RULES, noticeKey } from "./notices";

describe("a failed delivery's rule", () => {
  it("wants a reason it knows", () => {
    expect(attemptProblem({ reason: null })).toBe("attempt.reasonMissing");
    expect(attemptProblem({ reason: "lost" })).toBe("attempt.reasonMissing");
    for (const reason of ATTEMPT_REASONS.filter(one => one !== "other")) expect(attemptProblem({ reason })).toBeNull();
  });

  it("wants a note only for 'something else', and none past the column", () => {
    expect(attemptProblem({ reason: "other", note: "   " })).toBe("attempt.noteNeeded");
    expect(attemptProblem({ reason: "other", note: "Dog at the gate" })).toBeNull();
    expect(attemptProblem({ reason: "no_answer", note: "x".repeat(ATTEMPT_NOTE_MAX + 1) })).toBe("attempt.noteLong");
    expect(attemptProblem({ reason: "no_answer", note: "ب".repeat(ATTEMPT_NOTE_MAX) })).toBeNull();
  });

  it("keeps a note as one line, and nothing for blank", () => {
    expect(cleanAttemptNote("  gate \n locked  ")).toBe("gate locked");
    expect(cleanAttemptNote("   ")).toBeNull();
    expect(cleanAttemptNote(null)).toBeNull();
  });

  it("has a driver's word and a shopper's sentence for every reason", () => {
    for (const reason of ATTEMPT_REASONS) {
      expect(ATTEMPT_REASON_KEY[reason]).toBe(`attempt.reason.${reason}`);
      expect(ATTEMPT_SHOPPER_KEY[reason]).toBe(`attempt.shopper.${reason}`);
    }
  });

  /* The notice is stored with the reason's sentence, and a key the kind does not allow is never stored. */
  it("is told by its reason's sentence, and only one the kind allows", () => {
    for (const reason of ATTEMPT_REASONS) {
      expect(noticeKey({ kind: "delivery_attempt", key: ATTEMPT_SHOPPER_KEY[reason] })).toBe(ATTEMPT_SHOPPER_KEY[reason]);
    }
    expect(noticeKey({ kind: "delivery_attempt", key: "notice.orderPlaced" })).toBe(NOTICE_RULES.delivery_attempt.key);
    expect(noticeKey({ kind: "order_delivered", key: "attempt.shopper.refused" })).toBe("notice.orderDelivered");
  });
});
