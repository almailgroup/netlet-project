/**
 * The home page's banner, as endpoints (`Shared/commerce/homeBanner.ts`).
 * `list` is public — the home page draws it on every visit; `set` is
 * NetLet's own desk (`content.manage`, decided in the data layer).
 */
import { TRPCError } from "@trpc/server";
import { z } from "zod";
import { HOME_BANNER_LINK_TYPED_MAX, HOME_BANNER_NAME_MAX, MAX_HOME_BANNERS, cleanBannerLink, cleanBannerName } from "../../../Shared/commerce/homeBanner.js";
import { HomeBannerRefused, homeBanners, setHomeBanners } from "../services/homeBanner.js";
import { resolveActor } from "../services/inventory.js";
import { protectedProcedure, publicProcedure, router } from "../core/trpc.js";

const banner = z.object({
  picture: z.string().min(1).max(200),
  link: z.string().max(HOME_BANNER_LINK_TYPED_MAX).nullable(),
  nameEn: z.string().max(HOME_BANNER_NAME_MAX + 40).nullable(),
  nameAr: z.string().max(HOME_BANNER_NAME_MAX + 40).nullable(),
});

export const homeBannerRouter = router({
  list: publicProcedure.query(() => homeBanners()),
  set: protectedProcedure
    .input(z.object({ banners: z.array(banner).max(MAX_HOME_BANNERS + 4) }))
    .mutation(async ({ ctx, input }) => {
      const actor = await resolveActor(ctx.user);
      const cleaned = input.banners.map(entry => ({
        picture: entry.picture.trim(),
        link: cleanBannerLink(entry.link),
        nameEn: cleanBannerName(entry.nameEn),
        nameAr: cleanBannerName(entry.nameAr),
      }));
      try {
        return await setHomeBanners(actor, cleaned);
      } catch (error) {
        if (error instanceof HomeBannerRefused) throw new TRPCError({ code: "BAD_REQUEST", message: error.reason });
        const message = error instanceof Error ? error.message : "";
        if (message.startsWith("FORBIDDEN:")) throw new TRPCError({ code: "FORBIDDEN", message: message.slice("FORBIDDEN:".length) });
        throw error;
      }
    }),
});
