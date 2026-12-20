/**
 * Saying it is you again before a change that moves money: a store's payout
 * account (`payoutHold.ts`). A code from the account's authenticator app where
 * two-step sign-in is on, else the password — either counted as a sign-in's
 * guess is, so a session left open on a shared computer is not a way to guess
 * either one without a ceiling.
 */
import { TRPCError } from "@trpc/server";
import type { User } from "../../database/schema.js";
import { MAX_TWO_STEP_MISSES, readCode, readRecoveryCode } from "../../../Shared/auth/twoStep.js";
import { verifyCurrent } from "../core/passwordStore.js";
import { checkAuthAllowed, clearTwoStepMisses, recordAuthAttempt, recordTwoStepMiss, twoStepMissesFor } from "./rateLimit.js";
import { checkSecondStep, twoStepFacts } from "./twoStep.js";

export const confirmNeeded = () => new TRPCError({ code: "FORBIDDEN", message: "payout.confirmNeeded" });
const confirmWrong = () => new TRPCError({ code: "UNAUTHORIZED", message: "payout.confirmWrong" });
const tooMany = () => new TRPCError({ code: "TOO_MANY_REQUESTS", message: "auth.tooManyAttempts" });

/**
 * Passes when `typed` is the account's own code or password; throws the
 * refusal otherwise. A code is asked of the app only when two-step sign-in is
 * on, so a six-digit password is still a password.
 */
export async function confirmIdentity(user: User, typed: string | undefined, address: string | null): Promise<void> {
  const given = typed?.trim() ?? "";
  if (!given) throw confirmNeeded();
  const codeShaped = Boolean(readCode(given) || readRecoveryCode(given));
  if (codeShaped && (await twoStepFacts(user.id, user.role === "admin")).enrolled) {
    if ((await twoStepMissesFor(user.id)) >= MAX_TWO_STEP_MISSES) throw tooMany();
    if (!(await checkSecondStep(user.id, given))) {
      await recordTwoStepMiss(user.id, address);
      throw confirmWrong();
    }
    await clearTwoStepMisses(user.id);
    return;
  }
  const caller = { email: user.email ?? `user:${user.id}`, address };
  if (!(await checkAuthAllowed(caller, "login")).allowed) throw tooMany();
  if (!(await verifyCurrent(user, given))) {
    await recordAuthAttempt(caller, "login");
    throw confirmWrong();
  }
}
