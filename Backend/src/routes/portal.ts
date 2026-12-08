/**
 * The portal's own search (`Backend/src/services/portalSearch.ts`): every desk
 * this person opens, searched at once. Each desk's function scopes its own
 * rows, so this resolves who is asking and nothing more.
 */
import { z } from "zod";
import { PORTAL_SEARCH_MAX } from "../../../Shared/inventory/portalSearch.js";
import { resolveActor } from "../services/inventory.js";
import { searchPortal } from "../services/portalSearch.js";
import { protectedProcedure, router } from "../core/trpc.js";

export const portalRouter = router({
  search: protectedProcedure
    /* Longer than the search reads: it cuts what was typed itself, so a pasted line is searched rather than refused. */
    .input(z.object({ q: z.string().max(PORTAL_SEARCH_MAX * 4) }))
    .query(async ({ ctx, input }) => {
      const actor = await resolveActor(ctx.user);
      return searchPortal(actor, input.q);
    }),
});
