/**
 * The rail that is about this shopper.
 *
 * Three things here are deliberate, and all three are the same idea: the rail
 * says exactly what it is and never more.
 *
 * **It only draws when it is "for you".** The server sends `personalised`,
 * and with too little to go on the rail is absent. It used to fall back to
 * "Popular right now" on the home page, where it was the fourth shelf of the
 * same dozen products in a different order; it lives on `/saved` now, under
 * the hearts it learns from, and a generic list there would be a fifth. A rail
 * headed "Picked for you" over a generic list is a claim a shopper checks once
 * and never trusts again — the same reason there are no invented seller
 * counts on the sign-in wall.
 *
 * **It shows what it thinks it knows.** The interest terms are printed under
 * the heading, in the shopper's own language. A shop that profiles somebody
 * and will not say what it decided is asking for trust it has not offered any
 * way to check, and "because you have been looking at lighting, home" is
 * something a person can disagree with.
 *
 * **It says when a model was involved**, and only when one actually was.
 * `refinedByModel` is false on every fallback — no key, a timeout, a refusal —
 * so the badge cannot appear over a plain sort.
 *
 * **On the home page it is a shelf, and held to a shelf's floor.** Below
 * `MIN_SHELF_PRODUCTS` it is not drawn there — two cards in a row built for
 * four read as a broken shelf, the reason the strips above it have the floor.
 * On `/saved` it is drawn from one, where it sits under the hearts it learns
 * from and is the page's own answer rather than one shelf among several.
 *
 * Three states, never two: `QueryGate` is the same gate the portal uses, so a
 * failed query says so instead of rendering as an empty shelf.
 *
 * **It is asked when the page appears, never while somebody is on it**, on
 * the owner's word ("make sure the products stay in their place when adding
 * them to the cart"). It was asked with the bag drawn, and a shopper's first
 * add is what gives a bag its id, so the rail turned personal and appeared
 * above the brands, the stores and New arrivals, pushing the card just
 * pressed down the page; and the server leaves out what is in the bag, so a
 * product added from the rail vanished from it. It asks with the bag this
 * device held when the page appeared (`cartId`, known before the bag is
 * read), and not again on the window coming back into focus; the next page
 * that draws it asks afresh. The app's rail does the same.
 *
 * **It carries the device's browsing history**, on the owner's word ("based
 * on each customer's interests, browsing history, and purchase behavior"):
 * the products this device opened lately (`lib/recentlyViewed.ts`), sent as
 * ids with the request and never stored — the weakest signal, and the one a
 * guest who has saved nothing still has. **And `deals` is the same rail over
 * the deals alone** — "Deals picked for you", the owner's second shelf — the
 * server narrowing its candidates to what is on offer (`onOffer`), under its
 * own title and note, drawn on the same rule.
 */
import { ProductCard } from "@/components/product/ProductCard";
import { QueryGate } from "@/components/ui/QueryGate";
import { useCart } from "@/contexts/CartContext";
import { trpc } from "@/lib/trpc";
import { useTranslation } from "@/hooks/useTranslation";
import { listText } from "@/lib/listText";
import { shownReason, shownTerm } from "@shared/commerce/tasteWords";
import { useState } from "react";
import type { Product } from "@shared/commerce/types";
import type { TasteReason } from "@shared/commerce/taste";
import { Sparkles } from "lucide-react";
import { MIN_SHELF_PRODUCTS } from "@/content/homeLayout";
import { viewedIds } from "@/lib/recentlyViewed";
import { failedToLoad } from "@/lib/queryState";

/**
 * The rail's question: the bag and what this device had looked at as they were
 * when the page appeared, kept for as long as it is open. The home page asks
 * the same (`useForMe` from there, one request between them) to know when the
 * rails have answered before drawing the shelves under them.
 *
 * The bag goes in the request because a signed-out shopper's cart is the
 * strongest signal they have given us, and the server has no other way to
 * know which one is theirs. The account, when there is one, is read from the
 * session — it is deliberately not something a caller can name.
 */
export function useForMe(deals: boolean, enabled = true) {
  const { locale } = useTranslation();
  const { cartId } = useCart();
  const [askedWith] = useState(cartId);
  const [viewed] = useState(() => viewedIds());
  const query = trpc.recommendations.forMe.useQuery(
    { cartId: askedWith, limit: 8, locale, viewed, ...(deals ? { onOffer: true } : {}) },
    { enabled, refetchOnWindowFocus: false, refetchOnReconnect: false },
  );
  return query;
}

export type ForMeQuery = ReturnType<typeof useForMe>;

export function RecommendedRail({ saved, onSave, onQuickView, quiet = false, deals = false, asked }: {
  saved: string[];
  onSave: (id: string, title: string) => void;
  onQuickView: (product: Product) => void;
  /** Draw nothing while it loads or if it fails: on the home page it is one
      shelf among several, and a loading line or an error there is noise. */
  quiet?: boolean;
  /** Only what is on offer: "Deals picked for you". */
  deals?: boolean;
  /**
   * The page's own read of this rail, when it waited for it. The home page
   * holds its shelves until the rails have answered; asked again here, once
   * the shelves were drawn, a signed-in shopper's bag id had arrived in
   * between, so the rail asked a different question and its answer landed
   * after the shelves and pushed them down (0.185 on a phone). Handed in, the
   * rail draws exactly what the page waited for.
   */
  asked?: ForMeQuery;
}) {
  const { t, locale } = useTranslation();
  const own = useForMe(deals, !asked);
  const query = asked ?? own;

  if (quiet && !query.data) return null;
  /* An optional rail that could not be read is simply not drawn: an error
     card where a shelf of suggestions might have been is noise. */
  if (failedToLoad(query)) return null;
  return (
    <QueryGate audience="shopper" queries={[query]}>
      {() => {
        const data = query.data;
        if (!data || !data.personalised || data.items.length === 0) return null;
        if (quiet && data.items.length < MIN_SHELF_PRODUCTS) return null;

        return (
          <section id={deals ? "for-you-deals" : "for-you"} className="container py-9 sm:py-12" aria-labelledby={deals ? "for-you-deals-title" : "for-you-title"}>
            <div className="mb-5 flex flex-wrap items-end justify-between gap-4">
              <div className="min-w-0">
                <h2 id={deals ? "for-you-deals-title" : "for-you-title"} className="text-xl font-extrabold text-[#0a285a] sm:text-2xl">
                  {t(deals ? "rail.personalDeals.title" : "taste.railPersonal")}
                </h2>
                <p dir="auto" className="mt-1 max-w-prose text-xs leading-5 ink-muted">
                  {t(deals ? "rail.personalDeals.note" : "taste.railNotePersonal", { terms: listText(data.terms.slice(0, 4).map(term => { const shown = shownTerm(term); return "key" in shown ? t(shown.key) : shown.text; }), locale) })}
                </p>
              </div>
              {/* Only when a model actually ran. Every fallback sends false. */}
              {data.refinedByModel ? (
                <span className="inline-flex shrink-0 items-center gap-1.5 rounded-full border border-[#e6e9ef] bg-white px-3 py-1.5 text-[12px] font-semibold text-[#0a285a]">
                  <Sparkles className="size-3 ink-accent" aria-hidden />
                  {t("taste.refined")}
                </span>
              ) : null}
            </div>

            <div className="hide-scrollbar flex gap-3 overflow-x-auto overflow-y-hidden pb-1 lg:grid lg:grid-cols-4 lg:overflow-visible">
              {data.items.slice(0, 4).map(item => (
                <div key={item.product.id} className="min-w-[172px] sm:min-w-[195px] lg:min-w-0">
                  <ProductCard
                    compact
                    product={item.product}
                    note={<ReasonNote reasons={item.reasons} />}
                    saved={saved.includes(item.product.id)}
                    onSave={() => onSave(item.product.id, item.product.title)}
                    onQuickView={() => onQuickView(item.product)}
                  />
                </div>
              ))}
            </div>
          </section>
        );
      }}
    </QueryGate>
  );
}

/**
 * Why this one, in one line.
 *
 * The first reason only. Two on a 172px card is a paragraph where a label
 * belongs, and the first is the most specific by construction — `rankByTaste`
 * orders them that way.
 */
function ReasonNote({ reasons }: { reasons: TasteReason[] }) {
  const { t } = useTranslation();
  const reason = reasons[0];
  if (!reason) return null;
  const shown = shownReason(reason);

  return (
    <span dir="auto" className="type-label line-clamp-2 ink-accent">
      {shown ? t(reason.key, { value: "key" in shown ? t(shown.key) : shown.text }) : t(reason.key)}
    </span>
  );
}
