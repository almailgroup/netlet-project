import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { refineNoteFor } from "./refineNote";

describe("refineNoteFor", () => {
  it("says the hourly ceiling when the server refused for it", () => {
    expect(refineNoteFor(new Error("search.refineTooMany"))).toBe("search.refineTooMany");
  });

  it("says the model is unavailable for anything else", () => {
    expect(refineNoteFor(new Error("AI search is not configured."))).toBe("header.aiUnavailable");
    expect(refineNoteFor(new Error("Failed to fetch"))).toBe("header.aiUnavailable");
    expect(refineNoteFor("nothing")).toBe("header.aiUnavailable");
  });

  it("is what the search panel asks", () => {
    const source = readFileSync(new URL("../components/search/LiveSearch.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/refineNoteFor\(/);
    expect(source).not.toMatch(/setRefineMessage\(t\("header\.aiUnavailable"\)\)/);
  });
});
