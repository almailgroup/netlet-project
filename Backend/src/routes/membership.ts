/**
 * NetLet membership (4.1), as endpoints. A shopper reads their own; granting,
 * ending and the programme's terms are NetLet's (`membership.manage`), guarded
 * in `Backend/src/services/membership.ts` beside the queries.
 */
import { z } from "zod";
import { TRPCError } from "@trpc/server";
import { MAX_GRANT_MONTHS, MAX_GRANT_NOTE, MAX_POINTS_PER_MONTH } from "../../../Shared/commerce/membership.js";
import { MembershipRefused, buyMembership, endMembership, getTerms, grantMembership, listMemberships, myMembership, programmeReport, setPointsPrice, setTerms } from "../services/membership.js";
import { resolveActor } from "../services/inventory.js";
import { rowId } from "../core/schemas.js";
import { protectedProcedure, router } from "../core/trpc.js";

async function guard<T>(work: () => Promise<T>): Promise<T> {
  try {
    return await work();
  } catch (error) {
    if (error instanceof MembershipRefused) {
      throw new TRPCError({ code: error.reason === "membership.notFound" || error.reason === "membership.noSuchAccount" ? "NOT_FOUND" : "BAD_REQUEST", message: error.reason });
    }
    const message = error instanceof Error ? error.message : "";
    if (message.startsWith("FORBIDDEN:")) throw new TRPCError({ code: "FORBIDDEN", message: message.slice("FORBIDDEN:".length) });
    throw error;
  }
}

export const membershipRouter = router({
  mine: protectedProcedure.query(({ ctx }) => guard(() => myMembership(ctx.user.id))),

  /* Over the rule's own ceiling, so the rule — not zod — names the problem. */
  grant: protectedProcedure
    /* `account` is an email or a Kuwaiti mobile; `email` is what an older app sends. */
    .input(z.object({
      account: z.string().trim().min(3).max(320).optional(),
      email: z.string().trim().min(3).max(320).optional(),
      months: z.number().int().min(0).max(MAX_GRANT_MONTHS + 1),
      note: z.string().max(MAX_GRANT_NOTE).nullish(),
    }))
    .mutation(async ({ ctx, input }) => guard(async () => grantMembership(await resolveActor(ctx.user), input))),

  end: protectedProcedure
    .input(z.object({ id: rowId }))
    .mutation(async ({ ctx, input }) => guard(async () => endMembership(await resolveActor(ctx.user), input.id))),

  list: protectedProcedure
    .input(z.object({ current: z.boolean().optional(), query: z.string().trim().max(160).optional(), page: z.number().int().min(1).max(10_000).optional() }).optional())
    .query(async ({ ctx, input }) => guard(async () => listMemberships(await resolveActor(ctx.user), input ?? {}))),

  terms: protectedProcedure.query(async ({ ctx }) => guard(async () => getTerms(await resolveActor(ctx.user)))),

  setTerms: protectedProcedure
    .input(z.object({ freeDeliveryOver: z.string().trim().max(16).nullable() }))
    .mutation(async ({ ctx, input }) => guard(async () => setTerms(await resolveActor(ctx.user), { freeDeliveryOver: input.freeDeliveryOver || null }))),

  report: protectedProcedure.query(async ({ ctx }) => guard(async () => programmeReport(await resolveActor(ctx.user)))),

  /* Buy whole months with the account's own NetLet points (4.1). Over the
     rule's ceiling, so the rule names the problem rather than zod. */
  buy: protectedProcedure
    .input(z.object({
      months: z.number().int().min(0).max(MAX_GRANT_MONTHS + 1),
      /* What the card said they cost, in points: a price that moved since is
         refused for the shopper to see the new one. Optional, for an app
         from before it. */
      expectPoints: z.number().int().min(0).max(MAX_POINTS_PER_MONTH * (MAX_GRANT_MONTHS + 1)).nullish(),
    }))
    .mutation(({ ctx, input }) => guard(() => buyMembership(ctx.user.id, input.months, new Date(), input.expectPoints ?? null))),

  /* What a month costs in points; "0" takes memberships off sale. */
  setPointsPrice: protectedProcedure
    .input(z.object({ pointsPerMonth: z.string().trim().max(12) }))
    .mutation(async ({ ctx, input }) => guard(async () => setPointsPrice(await resolveActor(ctx.user), input.pointsPerMonth))),
});
