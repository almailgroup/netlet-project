import { describe, expect, it } from "vitest";
import { emptiedNoteKey, placeFailure } from "./placeOutcome";

/*
 * A press on Confirm that fails has two very different meanings. A refusal is
 * the server's own answer — sold out, a code that stopped — and the order was
 * not placed. Anything else is no answer at all: the connection dropped, the
 * request timed out, the function fell over after its transaction committed.
 * The order may exist. The page said "That order could not be placed" for
 * both, and then showed an empty cart, which invites a second order by hand.
 */
describe("what a failed Place order means", () => {
  it("is a refusal only when the server said so", () => {
    expect(placeFailure({ message: "order.outOfStock", data: { httpStatus: 400 } })).toBe("refused");
    expect(placeFailure({ message: "Please login (10001)", data: { httpStatus: 401 } })).toBe("refused");
    expect(placeFailure({ message: "error.tooManyRequests", data: { httpStatus: 429 } })).toBe("refused");
  });

  it("is unanswered when nothing came back, or a fault did", () => {
    expect(placeFailure({ message: "Failed to fetch" })).toBe("unanswered");
    expect(placeFailure({ message: "Failed to fetch", data: null })).toBe("unanswered");
    expect(placeFailure({ message: "The request took too long", data: undefined })).toBe("unanswered");
    expect(placeFailure({ message: "error.serverProblem", data: { httpStatus: 500 } })).toBe("unanswered");
    expect(placeFailure({ message: "", data: { httpStatus: 504 } })).toBe("unanswered");
  });
});

describe("what an emptied checkout says after a press that failed", () => {
  it("says the cart changed when that is what the server said", () => {
    expect(emptiedNoteKey("order.cartChanged", true)).toBe("order.cartChanged");
  });

  it("says the order may have gone through after any other failure", () => {
    expect(emptiedNoteKey("order.empty", true)).toBe("checkout.maybePlaced");
    expect(emptiedNoteKey("Failed to fetch", true)).toBe("checkout.maybePlaced");
    expect(emptiedNoteKey(null, true)).toBe("checkout.maybePlaced");
  });

  it("says nothing of the kind when no press failed", () => {
    expect(emptiedNoteKey(null, false)).toBeNull();
  });
});
