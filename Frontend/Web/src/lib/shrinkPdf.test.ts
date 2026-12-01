import { describe, expect, it } from "vitest";
import { MIN_PAGE_EDGE, downsampleGrey, pageEdgeFor, pageQualityFor } from "./shrinkPdf";

const LIMIT = 5 * 1024 * 1024;

describe("drawing a catalogue's pages as pictures until it fits", () => {
  it("starts sharper for a short catalogue than a long one", () => {
    expect(pageEdgeFor(LIMIT, 8)).toBeGreaterThan(pageEdgeFor(LIMIT, 60));
  });

  it("never starts past what a page can show, nor under what can be read", () => {
    expect(pageEdgeFor(LIMIT, 1)).toBeLessThanOrEqual(2200);
    expect(pageEdgeFor(LIMIT, 2000)).toBe(MIN_PAGE_EDGE);
  });

  /* The owner's 11.4 MB brochure came out at 9.4 MB and was refused: a pass
     over the limit is followed by a smaller one, sized by what it came to. */
  it("draws smaller after a pass that came out over, by what it came to", () => {
    const next = pageEdgeFor(LIMIT, 40, { edge: 1600, bytes: 9.4 * 1024 * 1024 });
    expect(next).toBeLessThan(1600);
    /* Bytes follow the area: 1600 × √(5 / 9.4) ≈ 1167. */
    expect(Math.abs(next - 1167)).toBeLessThan(5);
  });

  it("draws sharper after a pass that came out well under", () => {
    expect(pageEdgeFor(LIMIT, 40, { edge: 1000, bytes: 1.2 * 1024 * 1024 })).toBeGreaterThan(1000);
  });

  it("stores a smaller page at a lower quality", () => {
    expect(pageQualityFor(2000)).toBeGreaterThan(pageQualityFor(1300));
    expect(pageQualityFor(1300)).toBeGreaterThan(pageQualityFor(800));
  });
});

describe("a cut-out's soft mask, stored again smaller", () => {
  it("averages the pixels each one covers", () => {
    const source = new Uint8Array([
      0, 255, 0, 255,
      255, 0, 255, 0,
      100, 100, 200, 200,
      100, 100, 200, 200,
    ]);
    expect([...downsampleGrey(source, 4, 4, 2, 2)]).toEqual([128, 128, 100, 200]);
  });

  it("keeps a solid mask solid", () => {
    expect([...downsampleGrey(new Uint8Array(30 * 20).fill(255), 30, 20, 7, 5)].every(value => value === 255)).toBe(true);
  });
});
