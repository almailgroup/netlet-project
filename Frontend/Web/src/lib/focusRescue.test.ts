/**
 * When what held the keyboard leaves the page, the keyboard goes to what took
 * its place.
 *
 * Removing a cart line, moving a saved product to the cart, taking it out of
 * Saved: each removes the button the keyboard was on, so focus fell to
 * <body> and the next Tab started from the top of the page. Found walking
 * the cart page and Saved by keyboard at 1440.
 */
import { describe, expect, it } from "vitest";
import { pickStop, type TrailStep } from "./focusRescue";

interface Node { name: string; connected: boolean; root?: boolean; kids: Node[]; stops: string[] }
const node = (name: string, kids: Node[] = [], stops: string[] = [], connected = true): Node => ({ name, connected, kids, stops });
const api = {
  connected: (n: Node) => n.connected,
  isPageRoot: (n: Node) => Boolean(n.root),
  children: (n: Node) => n.kids,
  stops: (n: Node) => n.stops,
};

describe("the keyboard after its control leaves", () => {
  it("goes to the same control on the item now in the gone one's place", () => {
    // A list of three cards, each with Remove and Move; the middle one went.
    const first = node("first", [], ["first:remove", "first:move"]);
    const third = node("third", [], ["third:remove", "third:move"]);
    const list = node("list", [first, third]);
    const gone = node("second", [], [], false);
    const trail: TrailStep<Node>[] = [{ parent: gone, index: 1, stop: 1 }, { parent: list, index: 1, stop: 1 }];
    expect(pickStop(trail, api)).toBe("third:move");
  });

  it("goes to the one before it when the last item went", () => {
    const first = node("first", [], ["first:remove", "first:move"]);
    const list = node("list", [first]);
    expect(pickStop([{ parent: list, index: 1, stop: 0 }], api)).toBe("first:remove");
  });

  it("goes up a level when the list is empty, to what follows it", () => {
    const list = node("list", []);
    const after = node("after", [], ["browse"]);
    const section = node("section", [node("heading"), list, after]);
    expect(pickStop([{ parent: list, index: 0, stop: 0 }, { parent: section, index: 1, stop: 0 }], api)).toBe("browse");
  });

  it("never reaches across a page that was swapped", () => {
    const main = { ...node("main", [node("newPage", [], ["link"])]), root: true };
    expect(pickStop([{ parent: main, index: 0, stop: 0 }], api)).toBeNull();
  });
});
