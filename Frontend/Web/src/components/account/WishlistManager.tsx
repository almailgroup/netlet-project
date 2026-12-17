/**
 * The owner's half of wishlists, on `/account`.
 *
 * Two things here are the whole point and everything else is arrangement.
 *
 * **Publishing is a switch with its state written out, not a toggle with a
 * colour.** A shopper who cannot tell whether their list is visible will
 * assume the wrong one, and the expensive direction to be wrong in is
 * assuming it is private. So each list says "Private — only you can see this"
 * or "Published — anyone with your phone number can see this and buy from
 * it", in words, next to the control that changes it.
 *
 * **Making a list private again asks first, and says what it costs.** It
 * invalidates the link, which is the behaviour somebody wants and is also a
 * thing they can do by accident to a link already sitting in a family group
 * chat. `ConfirmDialog` carries the verb, the way signing out does.
 *
 * **The heart fills them**, on the owner's word: pressing it asks whether
 * the product goes on the private or the public wishlist (`WishChooser`),
 * so the lists are grouped here the same way — public, then private, each
 * saying who can see it. **They are two tiles, on the owner's word**, each
 * opening its own lists, the number family find the public ones by, and a
 * new list of that kind. A list can still be filled from Saved, and made
 * private or public afterwards.
 *
 * Nothing on this page says who claimed what, because the server never sends
 * it. That is not a rendering decision: `itemsForOwner` does not select those
 * columns, so the secrecy survives somebody rewriting this file.
 */
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useConfirmRemoval } from "@/components/ui/ConfirmRemoval";
import { QueryGate } from "@/components/ui/QueryGate";
import { Unfold } from "@/components/ui/Unfold";
import { Thumb } from "@/components/product/Thumb";
import { appPath } from "@/lib/basePath";
import { formatMoney } from "@/lib/format";
import { failedToLoad } from "@/lib/queryState";
import { trpc } from "@/lib/trpc";
import { useTranslation } from "@/hooks/useTranslation";
import { usePressGate, useRowPressGate } from "@/hooks/usePressGate";
import { useFeature } from "@/hooks/useFeature";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useProductsByIds } from "@/hooks/useCatalog";
import { LIST_PREVIEW_PHOTOS, formatPhone, normalisePhone } from "@shared/commerce/wishlist";
import { ArrowLeft, Check, ChevronDown, Eye, Gift, Heart, Link2, ListChecks, Lock, Pencil, Phone, Plus, Share2, ShoppingBag, Trash2 } from "lucide-react";
import type { Product } from "@shared/commerce/types";
import type { MessageKey } from "@shared/i18n/dictionary";
import { useId, useState, type ReactNode } from "react";
import { Link } from "wouter";
import { toast } from "sonner";
import { DiscButton } from "@/components/ui/DiscButton";
import { CARD } from "@/components/layout/Page";
import { GiftFinder } from "@/pages/GiftList";

export function WishlistManager() {
  const { t } = useTranslation();
  /* Switched off (2.3): an owner keeps their lists and can read them; making
     new ones and adding to them is what closes. */
  const on = useFeature("wishlists");
  const [openList, setOpenList] = useState<number | null>(null);
  /* Which tile is open, kept across opening a list and coming back. */
  const [openKind, setOpenKind] = useState<(typeof KINDS)[number] | null>(null);

  const lists = trpc.wishlists.mine.useQuery();
  const phone = trpc.wishlists.phone.useQuery();
  /* Every list's newest products in one read, for the photos on the cards. */
  const previews = useProductsByIds((lists.data ?? []).flatMap(list => list.previewIds ?? []));

  if (openList !== null) {
    return <ListDetail listId={openList} onBack={() => { setOpenList(null); void lists.refetch(); }} />;
  }

  return (
    <div className="space-y-5">
      {/* Somebody else's list, found by their number or the name on it —
          here, on the owner's word, where the account's own lists are, and
          at the top ("put the buy someone a gift field at the top"), never
          under the private lists, where it read as part of them. */}
      {on ? (
        <section aria-labelledby="find-a-list" className={`${CARD} p-4 sm:p-5`}>
          <h3 id="find-a-list" className="text-base font-extrabold text-[#0a285a]">{t("gift.heading")}</h3>
          <p className="mt-1 text-[13px] leading-5 ink-muted">{t("gift.intro")}</p>
          <div className="mt-3"><GiftFinder /></div>
        </section>
      ) : null}
      <p className="max-w-prose text-sm leading-6 ink-muted">{t(on ? "wish.intro" : "wish.switchedOff")}</p>

      <QueryGate audience="shopper" queries={[lists]}>
        {() => (
          <div>
            {/* Two tiles, Public and Private, on the owner's word — each
                opens its own lists and what can be done with them, so the
                page is two presses rather than a screen of both kinds. One
                is open at a time, and none to start with. */}
            <div className="grid grid-cols-2 gap-3">
              {KINDS.map(kind => {
                const isPublic = kind === "public";
                const count = (lists.data ?? []).filter(list => list.visibility === kind).length;
                const open = openKind === kind;
                return (
                  <button
                    key={kind}
                    id={`wish-tile-${kind}`}
                    type="button"
                    aria-expanded={open}
                    aria-controls={`wish-panel-${kind}`}
                    onClick={() => setOpenKind(open ? null : kind)}
                    className={`flex min-w-0 flex-col items-start gap-3 rounded-[1.35rem] border p-4 text-start transition-colors ${
                      open ? "border-[#0a285a] bg-[#eef2f8] hover:bg-[#0a285a]/[.06]" : "border-[#e2e6ee] bg-white hover:bg-[#f0f2f5]"
                    }`}
                  >
                    <span className="flex w-full items-start justify-between gap-2">
                      <span className={`grid size-12 shrink-0 place-items-center rounded-2xl ${isPublic ? "bg-[#d8ead8] text-[#2f5d33]" : "bg-[#e7edf5] text-[#0a285a]"}`}>
                        {isPublic ? <Gift className="size-6" aria-hidden /> : <Lock className="size-6" aria-hidden />}
                      </span>
                      <ChevronDown className={`mt-1 size-5 shrink-0 ink-muted transition-transform motion-reduce:transition-none ${open ? "rotate-180" : ""}`} aria-hidden />
                    </span>
                    <span className="min-w-0">
                      <span id={`wish-name-${kind}`} className="block text-[15px] font-extrabold leading-5 text-[#0a285a]">{t(isPublic ? "wish.publicGroup" : "wish.privateGroup")}</span>
                      <span className="mt-1 block text-[13px] leading-5 ink-muted">
                        {count === 0 ? t("wish.listsNone") : t("wish.listsCount", { count })}
                      </span>
                    </span>
                  </button>
                );
              })}
            </div>
            {KINDS.map(kind => {
              const isPublic = kind === "public";
              const group = (lists.data ?? []).filter(list => list.visibility === kind);
              return (
                <Unfold key={kind} open={openKind === kind} id={`wish-panel-${kind}`}>
                  <section aria-labelledby={`wish-name-${kind}`} className="space-y-3 pt-3">
                    <p className="max-w-prose text-sm leading-5 ink-muted">{t(isPublic ? "wish.publicGroupNote" : "wish.privateGroupNote")}</p>
                    {/* The number family find the public lists by, with them. */}
                    {isPublic ? (
                      <PhoneCard
                        current={phone.data === undefined ? undefined : phone.data ?? null}
                        failed={failedToLoad(phone)}
                        onRetry={() => void phone.refetch()}
                        onSaved={() => void phone.refetch()}
                      />
                    ) : null}
                    {group.length === 0 ? (
                      <p className="rounded-[1.35rem] border border-dashed border-[#c3ccda] bg-[#fbfaf6] px-5 py-4 text-sm leading-5 ink-muted">
                        {t(isPublic ? "wish.noPublic" : "wish.noPrivate")}
                      </p>
                    ) : (
                      <ul className="space-y-3">
                        {group.map(list => (
                          <ListRow
                            key={list.id}
                            list={list}
                            previews={previews}
                            /* "Add a number" only once the account is known to hold none. */
                            hasPhone={phone.data !== null}
                            onOpen={() => setOpenList(list.id)}
                            onChanged={() => void lists.refetch()}
                          />
                        ))}
                      </ul>
                    )}
                    {on ? <NewList visibility={kind} onCreated={() => void lists.refetch()} /> : null}
                  </section>
                </Unfold>
              );
            })}
          </div>
        )}
      </QueryGate>

    </div>
  );
}

/** The two kinds of list, public first: the heart asks in this order. */
const KINDS = ["public", "private"] as const;

/**
 * The number friends and family type.
 *
 * Validated with `normalisePhone` — the *same* function the server keys on, so
 * the form cannot accept a number the API would refuse. The failure this
 * prevents is quiet rather than loud: a number the client took and the server
 * could not key would simply never find anybody, and the shopper would blame
 * the feature.
 */
/** The number a family finds the published lists by. `current` is undefined
 *  until it is read: the card drew the "add a number" form over a number the
 *  account holds whenever the read had not come back. */
export function PhoneCard({ current, failed = false, onRetry, onSaved }: {
  current: string | null | undefined;
  failed?: boolean;
  onRetry?: () => void;
  onSaved: () => void;
}) {
  const { t, tError } = useTranslation();
  const [value, setValue] = useState("");
  /* Save pressed over an empty box or a number that is not one: said under
     the box, where Save greyed out with nothing beside it. */
  const [tried, setTried] = useState(false);
  /* The pencil opens the form on the number held, on the owner's word; the
     bin asks first ("it should ask you for confirmation before removing"). */
  const [editing, setEditing] = useState(false);
  const confirmRemoval = useConfirmRemoval();
  const save = trpc.wishlists.setPhone.useMutation();
  const inputId = useId();

  const typed = value.trim();
  const valid = normalisePhone(typed) !== null;
  const problem: MessageKey | null = !typed ? "auth.phoneRequired" : valid ? null : "wishlist.phoneInvalid";
  const shown = tried ? problem : null;

  const submit = (next: string | null) => {
    save.mutate({ phone: next }, {
      onSuccess: () => {
        setValue("");
        setTried(false);
        setEditing(false);
        onSaved();
        toast.success(t(next === null ? "wish.phoneCleared" : "wish.phoneSaved"));
      },
      onError: error => toast.error(tError(error.message)),
    });
  };

  const startEditing = () => {
    setValue(current ? formatPhone(current) : "");
    setTried(false);
    setEditing(true);
    /* The box the pencil opened takes the keyboard, its number selected. */
    requestAnimationFrame(() => {
      const box = document.getElementById(inputId) as HTMLInputElement | null;
      box?.focus();
      box?.select();
    });
  };

  return (
    <div className="rounded-[1.35rem] border border-[#d5dfeb] bg-white p-5">
      <h3 className="text-sm font-extrabold text-[#0a285a]">{t("wish.phoneHeading")}</h3>
      <p className="mt-1 max-w-prose text-xs leading-5 ink-muted">{t("wish.phoneNote")}</p>

      {current === undefined ? (
        failed ? (
          <p role="alert" className="mt-3 text-[13px] leading-5 text-[#404553]">
            {t("account.sectionFailed")}{" "}
            <button type="button" onClick={onRetry} className="font-bold text-[#0a285a] underline underline-offset-2">
              {t("home.refreshCatalog")}
            </button>
          </p>
        ) : (
          <span className="mt-3 block h-14 w-full animate-pulse rounded-2xl bg-[#eef1f6]" aria-hidden />
        )
      ) : current && !editing ? (
        <div className="mt-3 flex items-center gap-3 rounded-2xl border border-[#e2e6ee] bg-[#f6f8fb] py-2 pe-2 ps-3">
          <span className="grid size-10 shrink-0 place-items-center rounded-full bg-[#d8ead8] text-[#2f5d33]" aria-hidden>
            <Phone className="size-[18px]" />
          </span>
          {/* A phone number is Latin whichever language the page is in, and
              belongs on the line's own side. bdi, never dir on the block. */}
          <span className="min-w-0 flex-1 text-base font-extrabold tracking-[.04em] text-[#0a285a]">
            <bdi dir="ltr">{formatPhone(current)}</bdi>
          </span>
          {/* Two icons, on the owner's word: the pencil changes the number
              and the bin takes it off, after asking. */}
          <button
            type="button"
            onClick={startEditing}
            aria-label={t("wish.phoneEdit")}
            title={t("wish.phoneEdit")}
            className="grid size-11 shrink-0 place-items-center rounded-full border border-[#d5dfeb] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"
          >
            <Pencil className="size-[18px]" aria-hidden />
          </button>
          <button
            type="button"
            onClick={async () => {
              /* The site's removal question, portalled to <body>: drawn inside
                 the card, its heading sat between the card's and the lists',
                 out of order for a screen reader. */
              const sure = await confirmRemoval({
                title: t("wish.phoneRemoveAsk"),
                body: t("wish.phoneRemoveBody"),
                confirmLabel: t("wish.phoneClear"),
              });
              if (sure) submit(null);
            }}
            disabled={save.isPending}
            aria-label={t("wish.phoneClear")}
            title={t("wish.phoneClear")}
            className="grid size-11 shrink-0 place-items-center rounded-full border border-[#f3c9c3] bg-white text-[#8c2f22] hover:bg-[#fdeceb] disabled:opacity-60"
          >
            <Trash2 className="size-[18px]" aria-hidden />
          </button>
        </div>
      ) : (
        <form
          noValidate
          className="mt-3 flex flex-wrap items-end gap-2"
          onSubmit={event => {
            event.preventDefault();
            setTried(true);
            if (problem) { document.getElementById(inputId)?.focus(); return; }
            submit(typed);
          }}
        >
          <label className="min-w-0 flex-1 basis-48">
            <span className="block text-[12px] font-semibold ink-muted">{t("wish.phoneLabel")}</span>
            <input
              id={inputId}
              value={value}
              onChange={event => setValue(event.target.value)}
              onKeyDown={event => { if (event.key === "Escape" && editing) { event.preventDefault(); setEditing(false); setTried(false); } }}
              aria-invalid={shown ? true : undefined}
              aria-describedby={shown ? `${inputId}-problem` : undefined}
              inputMode="tel"
              autoComplete="tel"
              /* dir on a form control sets the typing direction, which is the
                 one place the markup guard allows it. */
              dir="ltr"
              placeholder={t("wish.phonePlaceholder")}
              className="glass-field mt-1 w-full rounded-full px-4 py-2.5 text-sm"
            />
          </label>
          <button
            type="submit"
            disabled={save.isPending}
            className="glass glass-navy pressable rounded-full px-5 py-2.5 text-xs font-extrabold disabled:opacity-60"
          >
            {t("wish.phoneSave")}
          </button>
          {editing ? (
            <button
              type="button"
              onClick={() => { setEditing(false); setTried(false); }}
              className="glass pressable rounded-full px-5 py-2.5 text-xs font-extrabold"
            >
              {t("common.cancel")}
            </button>
          ) : null}
          {shown ? <p id={`${inputId}-problem`} className="w-full text-[13px] font-semibold text-[#8c2f22]">{t(shown)}</p> : null}
        </form>
      )}

    </div>
  );
}

/** What each list's card shows the photos of: every list's previews, read once. */
type CardPhotos = { byId: Map<string, Product>; settled: boolean; waiting: boolean };

/**
 * A list's photos, on the owner's word: the newest four things on it, the
 * fourth counting the rest when there are more. Each square is fitted whole
 * on white, the shop's card rule; a product no longer on sale is a quiet
 * square with a bag. For the eye and the pointer alone — the list's name is
 * the press a keyboard and a screen reader meet.
 */
function ListPhotos({ list, photos, onOpen }: {
  list: { previewIds?: string[]; itemCount: number; visibility: "private" | "public" };
  photos: CardPhotos;
  onOpen: () => void;
}) {
  const { t } = useTranslation();
  const ids = (list.previewIds ?? []).slice(0, LIST_PREVIEW_PHOTOS);
  if (list.itemCount === 0 || ids.length === 0) {
    return (
      <div className="flex items-center gap-3 rounded-2xl border border-dashed border-[#c3ccda] bg-[#fbfaf6] px-4 py-4">
        <span className={`grid size-10 shrink-0 place-items-center rounded-full ${list.visibility === "public" ? "bg-[#d8ead8] text-[#2f5d33]" : "bg-[#e7edf5] text-[#0a285a]"}`} aria-hidden>
          <Heart className="size-[18px]" />
        </span>
        <p className="min-w-0 text-[13px] leading-5 ink-muted">{t("wish.cardEmpty")}</p>
      </div>
    );
  }
  const more = list.itemCount - LIST_PREVIEW_PHOTOS;
  return (
    <button type="button" tabIndex={-1} aria-hidden onClick={onOpen} className="grid w-full max-w-md grid-cols-4 gap-2 rounded-2xl">
      {Array.from({ length: LIST_PREVIEW_PHOTOS }, (_, index) => {
        const id = ids[index];
        const product = id ? photos.byId.get(id) : undefined;
        const last = index === LIST_PREVIEW_PHOTOS - 1 && more > 0;
        if (!id) return <span key={index} className="aspect-square rounded-xl border border-dashed border-[#d5dfeb] bg-[#fbfcfd]" />;
        return (
          <span key={id} className={`relative aspect-square overflow-hidden rounded-xl border border-[#e7edf5] bg-white ${!product && photos.waiting ? "animate-pulse bg-[#eef1f6]" : ""}`}>
            {product ? (
              <Thumb
                src={product.images[0]?.url}
                alt=""
                className="size-full bg-white object-contain"
                icon={<ShoppingBag className="size-5" />}
              />
            ) : photos.settled ? (
              <span className="grid size-full place-items-center text-[#8a9bb4]"><ShoppingBag className="size-5" /></span>
            ) : null}
            {last ? (
              <span className="absolute inset-0 grid place-items-center bg-[#0a285a]/70 text-lg font-extrabold text-white">
                <bdi dir="ltr">+{more + 1}</bdi>
              </span>
            ) : null}
          </span>
        );
      })}
    </button>
  );
}

/** One of a card's presses: a round picture over its word, on the owner's
 *  word ("make the icons better"). */
function CardAction({ icon, label, tone, onClick, disabled = false }: {
  icon: ReactNode;
  label: string;
  tone: "navy" | "green" | "slate" | "red";
  onClick: () => void;
  disabled?: boolean;
}) {
  const disc = {
    navy: "bg-[#0a285a] text-white",
    green: "bg-[#d8ead8] text-[#2f5d33]",
    slate: "bg-[#e7edf5] text-[#0a285a]",
    red: "bg-[#fdeceb] text-[#8c2f22]",
  }[tone];
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      className={`flex min-w-0 flex-1 basis-0 flex-col items-center gap-1.5 rounded-2xl px-1 py-2 text-center ${tone === "red" ? "hover:bg-[#fdeceb]" : "hover:bg-[#0a285a]/[.06]"} disabled:opacity-50`}
    >
      <span className={`grid size-11 place-items-center rounded-full ${disc}`} aria-hidden>{icon}</span>
      <span className={`text-[12px] font-extrabold leading-4 ${tone === "red" ? "text-[#8c2f22]" : "text-[#0a285a]"}`}>{label}</span>
    </button>
  );
}

function ListRow({ list, previews, hasPhone, onOpen, onChanged }: {
  list: { id: number; title: string; visibility: "private" | "public"; itemCount: number; previewIds?: string[] };
  previews: CardPhotos;
  hasPhone: boolean;
  onOpen: () => void;
  onChanged: () => void;
}) {
  const { t, tError } = useTranslation();
  const [confirming, setConfirming] = useState<"unpublish" | "delete" | null>(null);
  const update = trpc.wishlists.update.useMutation();
  const remove = trpc.wishlists.remove.useMutation();
  const utils = trpc.useUtils();
  const link = trpc.wishlists.shareLink.useQuery({ listId: list.id }, { enabled: list.visibility === "public" });

  const published = list.visibility === "public";

  const setVisibility = (visibility: "private" | "public") =>
    update.mutate({ listId: list.id, visibility }, {
      onSuccess: () => { onChanged(); void link.refetch(); setConfirming(null); },
      onError: error => toast.error(tError(error.message)),
    });

  /*
   * A phone hands the link to its own share sheet — WhatsApp, Messages — which
   * is where a family list is sent; a computer copies it. Either way the
   * address carries the site's base path, which the first version left off,
   * and a browser that refuses the clipboard is shown the link to copy by hand
   * rather than told nothing.
   */
  const touch = useMediaQuery("(pointer: coarse)");
  const canShare = touch && typeof navigator !== "undefined" && typeof navigator.share === "function";
  const [showLink, setShowLink] = useState(false);
  const url = link.data ? `${window.location.origin}${appPath(`/gifts/${link.data}`)}` : "";
  const share = async () => {
    if (!url) return;
    if (canShare) {
      try {
        await navigator.share({ title: list.title, url });
        return;
      } catch (error) {
        /* Closing the sheet is an answer, not a failure. */
        if (error instanceof DOMException && error.name === "AbortError") return;
      }
    }
    try {
      await navigator.clipboard.writeText(url);
      toast.success(t("wish.linkCopied"));
    } catch {
      setShowLink(true);
    }
  };

  return (
    <li className="rounded-[1.35rem] border border-[#d5dfeb] bg-white p-4 sm:p-5">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          {/* The heading holds the button, never the other way round: a
              heading inside a button is no heading to a screen reader. */}
          <h4 dir="auto" className="type-product text-lg text-[#0a285a]">
            <button type="button" onClick={onOpen} className="text-start hover:text-[#a44a2b]">{list.title}</button>
          </h4>
          <p className="mt-0.5 text-xs ink-muted">
            {list.itemCount === 1 ? t("wish.itemCountOne") : t("wish.itemCount", { count: list.itemCount })}
          </p>
        </div>

        {/* Text first, colour second — the state is never carried by hue. */}
        <span className={`inline-flex shrink-0 items-center gap-1.5 rounded-full px-3 py-1.5 text-[12px] font-extrabold ${published ? "bg-[#d8ead8] text-[#2f5d33]" : "bg-[#e7edf5] text-[#536b8c]"}`}>
          {published ? <Gift className="size-3.5" aria-hidden /> : <Lock className="size-3.5" aria-hidden />}
          {t(published ? "wish.public" : "wish.private")}
        </span>
      </div>

      <div className="mt-3">
        <ListPhotos list={list} photos={previews} onOpen={onOpen} />
      </div>

      {/* Who can see the list is said once, over the tile's lists, on the
          owner's word ("just a summary is enough"); a card says it no more. */}
      {published && link.data ? (
        <p className="mt-3 text-xs leading-5">
          <Link href={`/gifts/${link.data}`} className="inline-flex items-center gap-1 font-bold text-[#0a285a] underline underline-offset-2">
            <Eye className="size-3.5" aria-hidden />{t("wish.viewAsVisitor")}
          </Link>
        </p>
      ) : null}
      {published && !hasPhone ? (
        <p className="mt-1 max-w-prose text-xs leading-5 ink-accent">{t("wish.phoneNeeded")}</p>
      ) : null}

      {/* The presses keep to the photos' width: across a wide card, four
          tiles a quarter of the screen apart read as four unrelated things. */}
      <div className="mt-3 border-t border-[#e7edf5] pt-3">
      <div className="flex max-w-md gap-1" data-card-actions>
        <CardAction icon={<ListChecks className="size-5" />} label={t("wish.open")} tone="navy" onClick={onOpen} />
        {published ? (
          <>
            <CardAction
              icon={canShare ? <Share2 className="size-5" /> : <Link2 className="size-5" />}
              label={t(canShare ? "wish.shareLink" : "wish.copyLink")}
              tone="green"
              onClick={() => void share()}
              disabled={!link.data}
            />
            <CardAction icon={<Lock className="size-5" />} label={t("wish.unpublish")} tone="slate" onClick={() => setConfirming("unpublish")} />
          </>
        ) : (
          <CardAction
            icon={<Gift className="size-5" />}
            label={t("wish.publish")}
            tone="green"
            onClick={() => setVisibility("public")}
            disabled={update.isPending}
          />
        )}
        <CardAction icon={<Trash2 className="size-5" />} label={t("wish.deleteList")} tone="red" onClick={() => setConfirming("delete")} />
      </div>
      </div>
      {showLink && url ? (
        <label className="mt-3 block">
          <span className="block text-[12px] font-semibold ink-muted">{t("wish.linkLabel")}</span>
          <input
            readOnly
            value={url}
            /* dir on a form control sets the typing direction — allowed. */
            dir="ltr"
            onFocus={event => event.currentTarget.select()}
            className="glass-field mt-1 w-full rounded-full px-4 py-2.5 text-sm"
          />
        </label>
      ) : null}

      <ConfirmDialog
        open={confirming === "unpublish"}
        title={t("wish.unpublishWarning")}
        body={t("wish.unpublishBody")}
        confirmLabel={t("wish.unpublishConfirm")}
        pending={update.isPending}
        onConfirm={() => setVisibility("private")}
        onClose={() => setConfirming(null)}
      />
      <ConfirmDialog
        open={confirming === "delete"}
        tone="danger"
        title={t("wish.deleteWarning", { name: list.title })}
        body={t("wish.deleteBody")}
        confirmLabel={t("wish.deleteConfirm")}
        pending={remove.isPending}
        onConfirm={() => remove.mutate({ listId: list.id }, {
          onSuccess: () => { setConfirming(null); onChanged(); void utils.wishlists.wishedIds.invalidate(); },
          onError: error => toast.error(tError(error.message)),
        })}
        onClose={() => setConfirming(null)}
      />
    </li>
  );
}

function NewList({ visibility, onCreated }: { visibility: "public" | "private"; onCreated: () => void }) {
  const { t, tError } = useTranslation();
  const [title, setTitle] = useState("");
  /* An empty name is said under its box with the press: Create was greyed out with nothing beside it. */
  const [titleMissing, setTitleMissing] = useState(false);
  const titleId = useId();
  const create = trpc.wishlists.create.useMutation();
  /* A double-click made two lists of one name: React Query hears only the
     last of two calls, and both were made. */
  const gate = usePressGate();

  return (
    <form
      className="flex flex-wrap items-end gap-2 rounded-[1.35rem] border border-dashed border-[#c3ccda] p-5"
      onSubmit={event => {
        event.preventDefault();
        if (!title.trim()) { setTitleMissing(true); document.getElementById(titleId)?.focus(); return; }
        if (!gate(create.isPending)) return;
        /* Made under its tile, it is that kind at once. */
        create.mutate({ title: title.trim(), visibility }, {
          onSuccess: () => { setTitle(""); onCreated(); },
          onError: error => toast.error(tError(error.message)),
        });
      }}
    >
      <label className="min-w-0 flex-1">
        <span className="block text-[12px] font-semibold ink-muted">{t("wish.newListName")}</span>
        <input
          id={titleId}
          value={title}
          onChange={event => { setTitle(event.target.value); setTitleMissing(false); }}
          maxLength={120}
          placeholder={t("wish.newListPlaceholder")}
          aria-invalid={titleMissing ? true : undefined}
          aria-describedby={titleMissing ? `${titleId}-problem` : undefined}
          className="glass-field mt-1 w-full rounded-full px-4 py-2.5 text-sm"
        />
        {titleMissing ? <span id={`${titleId}-problem`} className="mt-1 block text-[12px] font-semibold text-[#8c2f22]">{t("wish.newListNameNeeded")}</span> : null}
      </label>
      <button
        type="submit"
        disabled={create.isPending}
        className="glass glass-navy pressable inline-flex items-center gap-1.5 rounded-full px-5 py-2.5 text-xs font-extrabold disabled:opacity-60"
      >
        <Plus className="size-3.5" aria-hidden />{t("wish.create")}
      </button>
    </form>
  );
}

/** One list: what is on it, and what can be added from Saved. */
export function ListDetail({ listId, onBack }: { listId: number; onBack: () => void }) {
  const { t, tError, locale } = useTranslation();
  const on = useFeature("wishlists");
  const detail = trpc.wishlists.get.useQuery({ listId });
  const add = trpc.wishlists.addItem.useMutation();
  const drop = trpc.wishlists.removeItem.useMutation();
  const move = trpc.wishlists.moveItem.useMutation();
  /* Row by row: a double-click on one row lands once, the next row is its own. */
  const rowGate = useRowPressGate();
  /* What is on a list fills its heart everywhere (`wishedIds`). */
  const utils = trpc.useUtils();
  /* The bin asks first, on the owner's word: it took an item off at once. */
  const [removing, setRemoving] = useState<{ id: number; name: string } | null>(null);
  /* The kind of list this is not — where "Move to …" sends one item. */
  const isPublic = detail.data?.list.visibility === "public";
  const other = isPublic ? "private" : "public";
  /* A merchant's name inside our sentence keeps its own direction. */
  const isolated = (text: string) => `\u2068${text}\u2069`;

  /*
   * One item to the shopper's other kind of list (made if there is none, under
   * the heart's own title) or to Saved items, on the owner's word: the whole
   * list could change kind, and no single item could.
   */
  const moveTo = (itemId: number, to: "public" | "private" | "saved") => {
    if (!rowGate(`move:${itemId}`)) return;
    move.mutate({ listId, itemId, to, title: t(to === "public" ? "wish.defaultPublic" : "wish.defaultPrivate") }, {
      onSuccess: answer => {
        void detail.refetch();
        void utils.wishlists.mine.invalidate();
        void utils.wishlists.wishedIds.invalidate();
        void utils.customer.saved.list.invalidate();
        toast.success(answer.to === "saved" ? t("wish.movedToSaved") : t("wish.movedTo", { list: answer.title ?? "" }));
      },
      onError: error => toast.error(tError(error.message)),
    });
  };

  /*
   * Saved is a list of ids, and so is the list. Both are read by id, in one
   * request — they were looked up in the newest hundred products, so anything
   * older showed its number where its name belonged.
   */
  const savedIds = trpc.customer.saved.list.useQuery();
  const items = detail.data?.items ?? [];
  const products = useProductsByIds([...items.map(item => item.productId), ...(savedIds.data ?? [])]);
  const savedProducts = (savedIds.data ?? []).flatMap(id => products.byId.get(id) ?? []);
  const nameOf = (productId: string) => products.byId.get(productId)?.title ?? (products.settled ? t("product.unavailable") : "");
  /* The list was read and the products on it were not: a sentence and Try
     again, never rows with no names under photos that wait for good. */
  const productsFailed = failedToLoad(products.query);
  const savedUnread = failedToLoad(savedIds);

  const onList = new Set(items.map(item => item.productId));

  return (
    <div className="space-y-5">
      <button onClick={onBack} className="glass pressable inline-flex items-center gap-1.5 rounded-full px-4 py-2 text-xs font-extrabold">
        <ArrowLeft className="size-3.5 rtl:-scale-x-100" aria-hidden />{t("wish.back")}
      </button>

      <QueryGate audience="shopper" queries={[detail]}>
        {() => (
          <>
            {/* What visitors see it under, and a note to whoever buys each
                thing, are a public list's alone, on the owner's word: nobody
                visits a private list. */}
            {isPublic ? <ShownAs listId={listId} current={detail.data?.list.ownerName ?? null} onSaved={() => void detail.refetch()} /> : null}

            <div className="rounded-[1.35rem] border border-[#d5dfeb] bg-white p-5">
              <h3 dir="auto" className="type-product text-lg text-[#0a285a]">{detail.data?.list.title}</h3>
              {productsFailed && items.length > 0 ? (
                <div role="alert" className="mt-3 flex flex-wrap items-center gap-3 rounded-xl border border-[#f2b69e] bg-white px-4 py-3 text-[13px] font-semibold text-[#a44a2b]">
                  <span>{t("account.sectionFailed")}</span>
                  <button type="button" onClick={() => void products.query.refetch()} className="inline-flex min-h-10 items-center rounded-full border border-[#0a285a]/25 bg-white px-4 text-[13px] font-bold text-[#0a285a] hover:bg-[#f0f2f5]">
                    {t("home.refreshCatalog")}
                  </button>
                </div>
              ) : null}
              {items.length === 0 ? (
                <p className="mt-2 text-sm ink-muted">{t("wish.listEmpty")}</p>
              ) : (
                <ul className="mt-3 divide-y divide-[#e7edf5]">
                  {items.map(item => {
                    const product = products.byId.get(item.productId) ?? null;
                    const href = product ? `/products/${encodeURIComponent(product.handle)}` : null;
                    return (
                      <li key={item.id} className="flex items-start gap-3 py-3">
                        <ItemPhoto product={product} href={href} waiting={!product && !products.settled && !productsFailed} />
                        <div className="min-w-0 flex-1">
                          {href ? (
                            <Link href={href} dir="auto" className="line-clamp-2 text-sm font-extrabold text-[#0a285a] hover:text-[#a44a2b]">
                              {product?.title}
                            </Link>
                          ) : (
                            <p className={`text-sm font-extrabold ${products.settled ? "ink-muted" : "text-[#0a285a]"}`}>{nameOf(item.productId) || "\u00a0"}</p>
                          )}
                          {product ? (
                            <p className="text-xs font-semibold text-[#0a285a]">{formatMoney(product.priceRange.min, { locale })}</p>
                          ) : null}
                          {/* Who a gift that has arrived is from, as its giver
                              chose (migration 0092) — never before it arrives. */}
                          {item.giftFrom ? (
                            <p className="mt-1.5 inline-flex items-center gap-1.5 rounded-xl bg-[#d8ead8] px-3 py-1.5 text-[12px] font-extrabold text-[#2f5d33]">
                              <Gift className="size-3.5 shrink-0" aria-hidden />
                              {item.giftFrom.name
                                ? t("wish.giftFrom", { name: isolated(item.giftFrom.name) })
                                : t("wish.giftFromSomeone")}
                            </p>
                          ) : null}
                          {!isPublic ? null : on ? (
                            <NoteField
                              listId={listId}
                              productId={item.productId}
                              current={item.note}
                              onSaved={() => void detail.refetch()}
                            />
                          ) : item.note ? <p dir="auto" className="mt-1 text-xs ink-muted">{item.note}</p> : null}
                          {on ? (
                            <div className="mt-2 flex flex-wrap gap-2">
                              <button
                                type="button"
                                disabled={move.isPending}
                                onClick={() => moveTo(item.id, other)}
                                aria-label={`${t(other === "public" ? "wish.moveToPublic" : "wish.moveToPrivate")}: ${nameOf(item.productId) || item.productId}`}
                                className="inline-flex min-h-10 items-center gap-1.5 rounded-full border border-[#d5dfeb] bg-white px-3 text-[12px] font-extrabold text-[#0a285a] hover:bg-[#f0f2f5] disabled:opacity-50 pointer-fine:min-h-8"
                              >
                                {other === "public" ? <Gift className="size-3.5" aria-hidden /> : <Lock className="size-3.5" aria-hidden />}
                                {t(other === "public" ? "wish.moveToPublic" : "wish.moveToPrivate")}
                              </button>
                              <button
                                type="button"
                                disabled={move.isPending}
                                onClick={() => moveTo(item.id, "saved")}
                                aria-label={`${t("wish.moveToSaved")}: ${nameOf(item.productId) || item.productId}`}
                                className="inline-flex min-h-10 items-center gap-1.5 rounded-full border border-[#d5dfeb] bg-white px-3 text-[12px] font-extrabold text-[#0a285a] hover:bg-[#f0f2f5] disabled:opacity-50 pointer-fine:min-h-8"
                              >
                                <Heart className="size-3.5" aria-hidden />
                                {t("wish.moveToSaved")}
                              </button>
                            </div>
                          ) : null}
                        </div>
                        <DiscButton
                          onClick={() => setRemoving({ id: item.id, name: nameOf(item.productId) || item.productId })}
                          aria-label={t("wish.removeItem", { name: nameOf(item.productId) || item.productId })}
                          className="-m-1.5"
                        >
                          <Trash2 className="size-3.5" aria-hidden />
                        </DiscButton>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>

            {on ? <div className="rounded-[1.35rem] border border-[#d5dfeb] bg-white p-5">
              <h3 className="text-sm font-extrabold text-[#0a285a]">{t("wish.addFromSaved")}</h3>
              <p className="mt-1 max-w-prose text-xs leading-5 ink-muted">{t("wish.addFromSavedNote")}</p>

              {savedUnread || (productsFailed && savedProducts.length === 0 && (savedIds.data ?? []).length > 0) ? (
                <div role="alert" className="mt-3 flex flex-wrap items-center gap-3 text-[13px] font-semibold text-[#a44a2b]">
                  <span>{t("account.sectionFailed")}</span>
                  <button
                    type="button"
                    onClick={() => void (savedUnread ? savedIds.refetch() : products.query.refetch())}
                    className="inline-flex min-h-10 items-center rounded-full border border-[#0a285a]/25 bg-white px-4 text-[13px] font-bold text-[#0a285a] hover:bg-[#f0f2f5]"
                  >
                    {t("home.refreshCatalog")}
                  </button>
                </div>
              ) : savedIds.isPending || (products.waiting && (savedIds.data ?? []).length > 0) ? (
                <div aria-hidden className="mt-3 grid gap-2 sm:grid-cols-2">
                  {[0, 1].map(index => <div key={index} className="h-[4.25rem] animate-pulse rounded-2xl bg-[#f3f5f9]" />)}
                </div>
              ) : savedProducts.length === 0 ? (
                <p className="mt-3 text-sm ink-muted">{t("wish.nothingSaved")}</p>
              ) : (
                <ul className="mt-3 grid gap-2 sm:grid-cols-2">
                  {savedProducts.map(product => {
                    const already = onList.has(product.id);
                    return (
                      <li key={product.id} className="flex min-w-0 items-center gap-3 rounded-2xl border border-[#e7edf5] p-2.5">
                        <div className="size-12 shrink-0 overflow-hidden rounded-xl bg-[#e7edf5]">
                          <Thumb
                            src={product.images[0]?.url}
                            alt={product.images[0]?.altText ?? product.title}
                            className="size-full bg-white object-contain"
                            icon={<ShoppingBag className="size-4" />}
                          />
                        </div>
                        <p dir="auto" className="min-w-0 flex-1 truncate text-sm font-extrabold text-[#0a285a]">{product.title}</p>
                        <button
                          onClick={() => { if (rowGate(`add:${product.id}`)) add.mutate({ listId, productId: product.id }, {
                            onSuccess: () => { void detail.refetch(); void utils.wishlists.wishedIds.invalidate(); toast.success(t("wish.added", { list: detail.data?.list.title ?? "" })); },
                            onError: error => toast.error(tError(error.message)),
                          }); }}
                          disabled={already || add.isPending}
                          aria-label={already ? undefined : `${t("wish.add")}: ${product.title}`}
                          className={`pressable inline-flex h-9 shrink-0 items-center gap-1 rounded-full px-3 text-[12px] font-extrabold ${already ? "bg-[#d8ead8] text-[#2f5d33]" : "glass disabled:opacity-50"}`}
                        >
                          {already ? <Check className="size-3.5" aria-hidden /> : <Plus className="size-3.5" aria-hidden />}
                          {t(already ? "wish.onList" : "wish.add")}
                        </button>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div> : null}
          </>
        )}
      </QueryGate>

      <ConfirmDialog
        open={removing !== null}
        tone="danger"
        title={t("wish.removeAsk")}
        body={t("wish.removeAskBody", { name: isolated(removing?.name ?? ""), list: isolated(detail.data?.list.title ?? "") })}
        confirmLabel={t("wish.removeConfirm")}
        pending={drop.isPending}
        onConfirm={() => {
          if (!removing) return;
          drop.mutate({ listId, itemId: removing.id }, {
            onSuccess: () => {
              setRemoving(null);
              void detail.refetch();
              void utils.wishlists.mine.invalidate();
              void utils.wishlists.wishedIds.invalidate();
              toast.success(t("wish.removed"));
            },
            onError: error => toast.error(tError(error.message)),
          });
        }}
        onClose={() => setRemoving(null)}
      />
    </div>
  );
}

/** The item's photo, opening its page; a quiet box while it is read or once it has gone. */
function ItemPhoto({ product, href, waiting }: { product: Product | null; href: string | null; waiting: boolean }) {
  const box = "size-12 shrink-0 overflow-hidden rounded-xl bg-[#e7edf5]";
  if (!product || !href) {
    return <div aria-hidden className={`${box} grid place-items-center text-[#8a9bb4] ${waiting ? "animate-pulse" : ""}`}>{waiting ? null : <ShoppingBag className="size-4" />}</div>;
  }
  /* The title is the link a screen reader hears; the photo is the same page for a finger. */
  return (
    <Link href={href} tabIndex={-1} aria-hidden className={box}>
      <Thumb
        src={product.images[0]?.url}
        alt={product.images[0]?.altText ?? product.title}
        className="size-full bg-white object-contain"
        icon={<ShoppingBag className="size-4" />}
      />
    </Link>
  );
}

/**
 * "The blue one, size 42."
 *
 * The note is the thing that makes a wishlist better than a list of links:
 * a product page cannot say which colour somebody meant, and a giver guessing
 * is how a present gets returned. It saves on blur rather than behind its own
 * button, because a save button per row on a list of twenty is a wall of
 * controls — the same argument the vendors page makes for splitting a row.
 */
function NoteField({ listId, productId, current, onSaved }: {
  listId: number; productId: string; current: string | null; onSaved: () => void;
}) {
  const { t, tError } = useTranslation();
  const [value, setValue] = useState(current ?? "");
  const save = trpc.wishlists.addItem.useMutation();

  const commit = () => {
    if (value.trim() === (current ?? "")) return;
    save.mutate({ listId, productId, note: value.trim() || null }, {
      /* Saved on leaving the box, so it says so — a field that saves with no
         word leaves somebody pressing around for a Save that is not there. */
      onSuccess: () => { onSaved(); toast.success(t("wish.savedToast")); },
      onError: error => toast.error(tError(error.message)),
    });
  };

  return (
    <label className="mt-1 block">
      <span className="sr-only">{t("wish.noteLabel")}</span>
      <input
        value={value}
        onChange={event => setValue(event.target.value)}
        onBlur={commit}
        onKeyDown={event => { if (event.key === "Enter") event.currentTarget.blur(); }}
        maxLength={280}
        dir="auto"
        placeholder={t("wish.notePlaceholder")}
        className="glass-field w-full rounded-full px-3 py-1.5 text-xs"
      />
    </label>
  );
}

/**
 * The name a stranger sees.
 *
 * Its own field rather than the account's display name, because those are two
 * different audiences: a gift list wants "Noura" and an invoice wants whatever
 * is on the card. Copying it onto the list is also what keeps the lookup from
 * ever having to join to `users`.
 */
function ShownAs({ listId, current, onSaved }: { listId: number; current: string | null; onSaved: () => void }) {
  const { t, tError } = useTranslation();
  const [value, setValue] = useState(current ?? "");
  const update = trpc.wishlists.update.useMutation();

  return (
    <form
      className="flex flex-wrap items-end gap-2 rounded-[1.35rem] border border-[#d5dfeb] bg-white p-5"
      onSubmit={event => {
        event.preventDefault();
        update.mutate({ listId, ownerName: value.trim() }, {
          onSuccess: () => { onSaved(); toast.success(t("wish.savedToast")); },
          onError: error => toast.error(tError(error.message)),
        });
      }}
    >
      <label className="min-w-0 flex-1">
        <span className="block text-[12px] font-semibold ink-muted">{t("wish.shownAs")}</span>
        <input
          value={value}
          onChange={event => setValue(event.target.value)}
          maxLength={120}
          dir="auto"
          placeholder={t("wish.shownAsPlaceholder")}
          className="glass-field mt-1 w-full rounded-full px-4 py-2.5 text-sm"
        />
        <span className="mt-1 block text-xs ink-muted">{t("wish.shownAsNote")}</span>
      </label>
      <button
        type="submit"
        disabled={update.isPending}
        className="glass glass-navy pressable rounded-full px-5 py-2.5 text-xs font-extrabold disabled:opacity-60"
      >
        {t("account.saveChanges")}
      </button>
    </form>
  );
}
