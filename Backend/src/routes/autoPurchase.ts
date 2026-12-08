/**
 * Auto purchase (migration 0095), as endpoints.
 *
 * Every procedure is protected and every query is scoped by `ctx.user.id`
 * inside `Backend/src/services/autoPurchase.ts`, for the reason orders are: a
 * plan's id is a serial, so another shopper's has to be refused by the query
 * itself. `autoPurchase.create` and `autoPurchase.add` are the feature
 * switch's entries — off stops new plans and new items, and the plans already
 * set up keep running, can be paused and can be deleted, because a switch
 * closes the door and never locks anybody in the room.
 */
import { z } from "zod";
import { TRPCError } from "@trpc/server";
import { AUTO_NAME_MAX, AUTO_REPEATS, MAX_AUTO_ITEMS, MAX_AUTO_QUANTITY } from "../../../Shared/commerce/autoPurchase.js";
import { assertCan } from "../../../Shared/inventory/permissions.js";
import {
  AutoPurchaseRefused,
  addToPlan,
  autoPurchaseOverview,
  changeItem,
  changePlan,
  createPlan,
  myPlans,
  runDueAutoPurchases,
} from "../services/autoPurchase.js";
import { ENV } from "../core/env.js";
import { resolveActor } from "../services/inventory.js";
import { rowId } from "../core/schemas.js";
import { protectedProcedure, router } from "../core/trpc.js";

async function guard<T>(work: () => Promise<T>): Promise<T> {
  try {
    return await work();
  } catch (error) {
    if (error instanceof AutoPurchaseRefused) {
      const code = error.reason === "auto.notFound" ? "NOT_FOUND" : error.reason === "auto.notOpen" ? "PRECONDITION_FAILED" : "BAD_REQUEST";
      throw new TRPCError({ code, message: error.reason });
    }
    const message = error instanceof Error ? error.message : "";
    if (message.startsWith("FORBIDDEN:")) throw new TRPCError({ code: "FORBIDDEN", message: message.slice("FORBIDDEN:".length) });
    throw error;
  }
}

const money = z.string().regex(/^\d{1,9}(\.\d{1,3})?$/);
const quantity = z.number().int().min(1).max(MAX_AUTO_QUANTITY);
/* The shapes only; whether the hour is ahead is the rule's answer. */
const schedule = {
  repeat: z.enum(AUTO_REPEATS),
  day: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  hour: z.number().int().min(0).max(23),
};
const item = z.object({
  variantId: rowId,
  quantity,
  /* The price of one as the page showed it: one that moved since is refused,
     never agreed to unseen. Optional, for an app that sends none. */
  expectPrice: money.nullish(),
});

export const autoPurchaseRouter = router({
  mine: protectedProcedure.query(({ ctx }) => guard(() => myPlans(ctx.user.id))),

  create: protectedProcedure
    .input(z.object({
      name: z.string().max(AUTO_NAME_MAX * 4).nullish(),
      ...schedule,
      /* Absent or null: the account's default address. */
      addressId: rowId.nullish(),
      items: z.array(item).min(1).max(MAX_AUTO_ITEMS),
    }))
    .mutation(({ ctx, input }) => guard(() => createPlan(ctx.user.id, input))),

  /** One product into a plan the shopper already has. */
  add: protectedProcedure
    .input(item.extend({ planId: rowId }))
    .mutation(({ ctx, input }) => guard(() => addToPlan(ctx.user.id, input.planId, input))),

  change: protectedProcedure
    .input(z.object({
      id: rowId,
      change: z.discriminatedUnion("action", [
        z.object({ action: z.literal("pause") }),
        z.object({ action: z.literal("resume") }),
        z.object({ action: z.literal("skip") }),
        z.object({ action: z.literal("delete") }),
        z.object({ action: z.literal("rename"), name: z.string().max(AUTO_NAME_MAX * 4).nullable() }),
        z.object({ action: z.literal("address"), addressId: rowId }),
        z.object({ action: z.literal("schedule"), ...schedule }),
      ]),
    }))
    .mutation(({ ctx, input }) => guard(() => changePlan(ctx.user.id, input.id, input.change))),

  changeItem: protectedProcedure
    .input(z.object({
      id: rowId,
      change: z.discriminatedUnion("action", [
        z.object({ action: z.literal("quantity"), quantity }),
        z.object({ action: z.literal("acceptPrice"), price: money }),
        z.object({ action: z.literal("remove") }),
      ]),
    }))
    .mutation(({ ctx, input }) => guard(() => changeItem(ctx.user.id, input.id, input.change))),

  /** Counts, and when the scheduler last asked — an administrator's question. */
  overview: protectedProcedure.query(async ({ ctx }) => guard(async () => {
    assertCan(await resolveActor(ctx.user), "platform.configure");
    return { ...(await autoPurchaseOverview()), scheduled: ENV.cronSecret.length > 0 };
  })),

  /**
   * Run every plan whose hour has come, now: for an administrator with no
   * scheduler yet, or checking one. Safe to press twice — each run is claimed
   * before it is placed.
   */
  runDue: protectedProcedure.mutation(async ({ ctx }) => guard(async () => {
    assertCan(await resolveActor(ctx.user), "platform.configure");
    return runDueAutoPurchases();
  })),
});
