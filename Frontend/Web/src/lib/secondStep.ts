/**
 * Two-step sign-in's second step on the website (`services/twoStep.ts`).
 *
 * A sign-in by an account with two-step sign-in on — a password, an emailed
 * code, Apple, Google, a phone, a finished reset — answers with a ticket in
 * place of a session (`TwoStepChallenge`, read off the error's data). Every
 * door's refusal handler asks `useTakeSecondStep` first: a ticket turns the
 * form into the code step, and any other refusal is the door's own to say.
 */
import { createContext, useContext } from "react";

/** The ticket a sign-in answered with in place of a session, or null for any other refusal. */
export function twoStepTicketOf(error: unknown): string | null {
  if (!error || typeof error !== "object") return null;
  const data = (error as { data?: { twoStepTicket?: unknown } | null }).data;
  return typeof data?.twoStepTicket === "string" && data.twoStepTicket ? data.twoStepTicket : null;
}

/** Opens the code step for a ticket; outside a sign-in form, a ticket has nowhere to go. */
export const SecondStepContext = createContext<(ticket: string) => void>(() => {});

/** In a sign-in's refusal handler: answers true when the refusal was a ticket, now taken by the form. */
export function useTakeSecondStep(): (error: unknown) => boolean {
  const open = useContext(SecondStepContext);
  return error => {
    const ticket = twoStepTicketOf(error);
    if (!ticket) return false;
    open(ticket);
    return true;
  };
}
