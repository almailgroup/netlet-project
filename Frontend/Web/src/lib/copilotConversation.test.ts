/** The co-pilot's conversation: one question at a time, and a new one starts clean. */
import { describe, expect, it } from "vitest";
import { CopilotConversation, type Turn } from "./copilotConversation";

const said = (text: string): Turn => ({ role: "copilot", text });
function later() {
  let give!: (turn: Turn) => void;
  const asked: string[][] = [];
  return { asked, give: (turn: Turn) => give(turn), answer: (sent: { text: string }[]) => { asked.push(sent.map(turn => turn.text)); return new Promise<Turn>(resolve => { give = resolve; }); } };
}

describe("the co-pilot's conversation", () => {
  it("carries the conversation, and never a turn that failed", async () => {
    const chat = new CopilotConversation(() => {});
    await chat.ask("What sold?", async () => said("Lamps."), true);
    await chat.ask("And today?", async () => ({ ...said("Unavailable"), failed: true }), true);
    const server = later();
    const asking = chat.ask("Try again", server.answer, true);
    expect(server.asked).toEqual([["What sold?", "Lamps.", "And today?", "Try again"]]);
    server.give(said("Nothing yet."));
    await asking;
    expect(chat.state.turns.at(-1)).toEqual(said("Nothing yet."));
    expect(chat.busy).toBe(false);
  });

  it("does not bring back a conversation that was cleared while an answer was on its way", async () => {
    const chat = new CopilotConversation(() => {});
    const server = later();
    const asking = chat.ask("What sold?", server.answer, true);
    chat.clear();
    expect(chat.busy).toBe(false);
    const next = chat.ask("What is low?", async () => said("The watch."), true);
    server.give(said("Lamps."));
    await Promise.all([asking, next]);
    expect(chat.state.turns.map(turn => turn.text)).toEqual(["What is low?", "The watch."]);
  });

  it("takes no second question while the first is being answered", async () => {
    const chat = new CopilotConversation(() => {});
    const server = later();
    const asking = chat.ask("What sold?", server.answer, true);
    expect(await chat.ask("And today?", async () => said("No."), true)).toBe(false);
    server.give(said("Lamps."));
    await asking;
    expect(chat.state.turns.map(turn => turn.text)).toEqual(["What sold?", "Lamps."]);
  });

  it("types an answer out and leaves it behind when it is cleared half-way", async () => {
    const seen: string[] = [];
    const chat = new CopilotConversation(state => { const shown = state.turns.at(-1)?.shown; if (shown) seen.push(shown); });
    const asking = chat.ask("What sold?", async () => said("Lamps, mostly, and then the watches."));
    while (!seen.length) await new Promise(resolve => setTimeout(resolve, 5));
    chat.clear();
    await asking;
    expect(chat.state.turns).toEqual([]);
  });
});
