/**
 * A sign-in that passed its first step and must pass a second one
 * (two-step sign-in, `services/twoStep.ts`).
 *
 * Thrown from `startSession` in place of a session: every door onto a
 * session goes through it, so every door asks. It is a refusal the pages
 * read like any other (`auth.twoStepNeeded`), and the error formatter hands
 * on its ticket as `data.twoStepTicket`, which the page sends back with the
 * code (`auth.twoStepVerify`). Never the code's own words: nothing about the
 * account goes in it but its ticket.
 */
import { TRPCError } from "@trpc/server";

export class TwoStepChallenge extends TRPCError {
  readonly ticket: string;

  constructor(ticket: string) {
    super({ code: "UNAUTHORIZED", message: "auth.twoStepNeeded" });
    this.ticket = ticket;
  }
}
