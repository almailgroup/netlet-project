/**
 * The co-pilot's conversation, apart from the panel that draws it (the apps'
 * `CopilotChat` and `CopilotSheet`): the turns, the wait for an answer, and
 * the answer typed out.
 *
 * **One question at a time.** A second one sent while an answer is on its way
 * was answered over the first, since each reply wrote the whole list back as
 * it stood when its question was asked. **And a new conversation leaves the old
 * one behind**: an answer still on its way brought every turn that had just been
 * cleared back with it. Each conversation has a number (`round`), and whatever
 * comes back to an older one is let go.
 */
import type { CopilotAction, CopilotTurn } from "@shared/ai/copilot";
import { createTypist, type Typist } from "./typist";

/** `shown` is as much of an answer as has been typed out; absent once it all has. */
export type Turn = CopilotTurn & { actions?: CopilotAction[]; failed?: boolean; shown?: string };

export type CopilotState = { turns: Turn[]; asking: boolean };

export class CopilotConversation {
  state: CopilotState = { turns: [], asking: false };
  private round = 0;
  private typing: Typist | null = null;

  constructor(private readonly changed: (state: CopilotState) => void) {}

  private put(next: Partial<CopilotState>) {
    this.state = { ...this.state, ...next };
    this.changed(this.state);
  }

  /** An answer is on its way or still being typed. */
  get busy(): boolean {
    return this.state.asking || this.state.turns.some(turn => turn.shown !== undefined);
  }

  /**
   * Asks `text`, already held to the rule. `answer` is handed the turns to
   * send and gives back the turn to draw, a refusal included; it never throws.
   * Answers whether the question was sent.
   */
  async ask(text: string, answer: (sent: CopilotTurn[]) => Promise<Turn>, instant = false): Promise<boolean> {
    if (this.busy) return false;
    const round = this.round;
    const asked: Turn[] = [...this.state.turns, { role: "admin", text: text.trim() }];
    this.put({ turns: asked, asking: true });
    const said = await answer(asked.filter(turn => !turn.failed).map(({ role, text: words }) => ({ role, text: words })));
    if (round !== this.round) return true;
    if (said.failed) {
      this.put({ turns: [...asked, said], asking: false });
      return true;
    }
    this.put({ turns: [...asked, { ...said, shown: "" }], asking: false });
    const last = (turn: Turn) => {
      if (round === this.round) this.put({ turns: [...asked, turn] });
    };
    const typist = createTypist(shown => last({ ...said, shown }), { instant });
    this.typing = typist;
    typist.write(said.text);
    await typist.finish();
    last(said);
    if (this.typing === typist) this.typing = null;
    return true;
  }

  /** A new conversation. */
  clear() {
    this.round += 1;
    this.typing?.flush();
    this.typing = null;
    this.put({ turns: [], asking: false });
  }

  /** The panel's page is going: nothing more is typed. */
  leave() {
    this.round += 1;
    this.typing?.flush();
  }
}
