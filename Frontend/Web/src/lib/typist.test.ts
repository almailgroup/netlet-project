import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createTypist } from "./typist";

describe("an answer typed as it arrives", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); });
  const typist = (seen: string[], instant = false) => createTypist(text => seen.push(text), { instant, now: () => Date.now() });

  it("puts a lump down a few letters at a time, and says when it is out", async () => {
    const seen: string[] = [];
    const typing = typist(seen);
    typing.write("Delivery takes two days.");
    expect(seen.at(-1)).toBe("D");
    vi.advanceTimersByTime(200);
    expect(seen.at(-1)!.length).toBeGreaterThan(5);
    expect(seen.at(-1)!.length).toBeLessThan(20);
    let done = false;
    void typing.finish().then(() => { done = true; });
    expect(typing.arrived()).toBe(true);
    await vi.advanceTimersByTimeAsync(100);
    expect(done).toBe(false);
    await vi.advanceTimersByTimeAsync(600);
    expect(seen.at(-1)).toBe("Delivery takes two days.");
    expect(done).toBe(true);
  });

  it("rests while nothing waits, and does not owe the wait afterwards", () => {
    const seen: string[] = [];
    const typing = typist(seen);
    typing.write("One.");
    vi.advanceTimersByTime(5000);
    expect(seen.at(-1)).toBe("One.");
    expect(vi.getTimerCount()).toBe(0);
    typing.write(" And a good deal more to say than that.");
    vi.advanceTimersByTime(32);
    expect(seen.at(-1)!.length).toBeLessThan(12);
  });

  it("waits for a marker still arriving without spinning, then steps over it", () => {
    const seen: string[] = [];
    const typing = typist(seen);
    typing.write("Try. [[search: ear");
    vi.advanceTimersByTime(3000);
    expect(seen.at(-1)).toBe("Try.");
    expect(vi.getTimerCount()).toBe(0);
    typing.write("buds]] Good.");
    vi.advanceTimersByTime(1000);
    expect(seen.at(-1)).toBe("Try. [[search: earbuds]] Good.");
  });

  it("puts everything down at once when flushed", async () => {
    const seen: string[] = [];
    const typing = typist(seen);
    typing.write("A long answer that is still being typed out.");
    const done = typing.finish();
    typing.flush();
    await done;
    expect(seen.at(-1)).toBe("A long answer that is still being typed out.");
    expect(vi.getTimerCount()).toBe(0);
  });

  it("types nothing for somebody who asked for less motion: the words land as they arrive", async () => {
    const seen: string[] = [];
    const typing = typist(seen, true);
    typing.write("Two days.");
    expect(seen).toEqual(["Two days."]);
    await typing.finish();
    expect(vi.getTimerCount()).toBe(0);
  });
});
