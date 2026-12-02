import { readStored, removeStored, writeStored } from "@/lib/browserStore";
import { appPath } from "@/lib/basePath";
import { navigateWhenReady } from "@/lib/readyNavigation";
import { trpc } from "@/lib/trpc";
import { TRPCClientError } from "@trpc/client";
import { applyBagOp, ghostLine, realLineId, withChoice, type BagOp } from "@/lib/bagOps";
import { chooseLines, chooseOnly as onlyThese, MAX_SKIPPED_LINES, pruneSkip, skipAfterMerge } from "@shared/commerce/cartChoice";
import { useAuth } from "@/hooks/useAuth";
import { useTranslation } from "@/hooks/useTranslation";
import { toast } from "sonner";
import type { Cart, Product } from "@shared/commerce/types";

/** What one press on a store's delivery changes (`commerce.cart.setStoreDelivery`). */
export type StoreDeliveryChange = {
  choice?: "regular" | "fast";
  addressId?: number | null;
  slot?: { date: string; window: "morning" | "afternoon" | "evening" } | null;
};
import {
  createContext,
  ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from "react";

/**
 * Storefront cart context.
 *
 * - Talks ONLY to backend-agnostic `commerce.*` tRPC procedures.
 * - Persists the cart id in localStorage and rehydrates on mount, and mirrors
 *   it onto the account so a bag survives moving to another device.
 * - Exposes a tiny imperative surface to UI: addItem, updateQuantity,
 *   removeItem, openCart, proceedToCheckout. Everything is typed against
 *   `Shared/commerce/types` — which store is behind it is invisible.
 *
 * **A press changes the bag at once; the server's answer settles it.** Every
 * change goes into one queue and is sent in order, one at a time, so two fast
 * presses on plus cannot land the wrong way round; the bag drawn is the
 * server's last answer with every press still waiting applied over it
 * (`lib/bagOps.ts`). A refusal drops that press and reads the bag again, and
 * the promise each change returns still rejects, so the caller's toast is
 * unchanged. Presses on plus that have not been sent yet are folded into one.
 *
 * **What the shopper left out of this checkout is kept here too**
 * (`Shared/commerce/cartChoice.ts`, on the owner's word): a list of line ids
 * stored with the bag's id on this device and sent with every read and write
 * of the bag, so each answer's totals, delivery and cash rule are already of
 * the chosen lines; a circle pressed is drawn at once (`withChoice`) and the
 * bag read again with it. Buy now chooses its own line alone, and an order
 * placed forgets the list, so what is left in the bag is chosen again.
 */

const CART_STORAGE_KEY = "commerce:cart-id";

/* Through `lib/browserStore`, because a browser with site data blocked throws
   on the getter rather than answering null — and a guest cart that cannot be
   remembered is a cart to rebuild, not a page to crash. */
const readStoredCartId = () => readStored(CART_STORAGE_KEY);

/* What is left out of this bag's checkout, with the bag it is about, so a
   list kept for one bag is never read as another's. */
const SKIP_STORAGE_KEY = "commerce:cart-skip";

function readStoredSkip(cartId: string | null): string[] {
  if (!cartId) return [];
  try {
    const stored = JSON.parse(readStored(SKIP_STORAGE_KEY) ?? "null") as { cartId?: unknown; skip?: unknown } | null;
    if (!stored || stored.cartId !== cartId || !Array.isArray(stored.skip)) return [];
    return stored.skip.filter((id): id is string => typeof id === "string").slice(0, MAX_SKIPPED_LINES);
  } catch {
    return [];
  }
}

function writeStoredSkip(cartId: string | null, skip: string[]) {
  if (cartId && skip.length) writeStored(SKIP_STORAGE_KEY, JSON.stringify({ cartId, skip }));
  else removeStored(SKIP_STORAGE_KEY);
}

function writeStoredCartId(value: string | null) {
  if (value) writeStored(CART_STORAGE_KEY, value);
  else removeStored(CART_STORAGE_KEY);
}

type AddOptions = {
  /**
   * Whether the drawer opens on top. It does by default, because on a product
   * page the drawer *is* the confirmation. On the gift list it is not:
   * somebody choosing three presents for one person would have to dismiss the
   * whole bag between each, so that page passes false and confirms with a
   * toast instead.
   */
  reveal?: boolean;
  /**
   * The optional extras the shopper ticked (3.1.2). Ids only: the price is the
   * catalog's, and anything a browser says about money is discarded
   * server-side.
   */
  addonIds?: string[];
  bundleId?: number;
  /**
   * The product the press was on, so its plain line can be drawn in the bag
   * before the server has made it. Without it the count still moves at once
   * and the line appears with the answer.
   */
  product?: Product;
};

/** A change waiting its turn: one of the bag's presses, a line's door, or a fresh read. */
type Change =
  | BagOp
  | { kind: "destination"; lineId: string; addressId: number | null }
  | { kind: "speed"; lineId: string; choice: "regular" | "fast" }
  /* One store's delivery at once (0085): the trip, the door, the day. */
  | { kind: "store"; vendorId: number; change: StoreDeliveryChange }
  /* A line's own discount code (0074); `answer` carries the refusal back. */
  | { kind: "code"; lineId: string; code: string | null; answer: { reason: string | null } }
  /* The lines chosen for checkout changed: the bag is read again with them. */
  | { kind: "choose" }
  | { kind: "refresh" };

type Entry = { change: Change; sent: boolean; done: Promise<void>; resolve: () => void; reject: (error: unknown) => void };

function entryFor(change: Change): Entry {
  let resolve!: () => void;
  let reject!: (error: unknown) => void;
  const done = new Promise<void>((yes, no) => { resolve = yes; reject = no; });
  /* Nobody awaiting a refresh should see an unhandled rejection. */
  done.catch(() => undefined);
  return { change, sent: false, done, resolve, reject };
}

type CartContextValue = {
  cart: Cart | null;
  /**
   * The bag's id as this device holds it, known on the first render — before
   * the bag itself has been read. Null until a first add makes one.
   */
  cartId: string | null;
  isOpen: boolean;
  /** A read or a change is with the server. */
  loading: boolean;
  /**
   * The bag drawn includes presses the server has not answered yet, so the
   * delivery and the total are the last ones it gave. The summary draws them
   * as updating, and checkout waits for it to clear before an order is placed.
   */
  syncing: boolean;
  /**
   * The bag is on its way and its contents are not known yet — a stored bag
   * still loading, or the first item being added. The drawer said "your bag is
   * empty" in that gap, which is the one thing a shopper who just pressed Add
   * cannot be told.
   */
  settling: boolean;
  /**
   * The stored bag could not be read — a timeout, a dropped connection, the
   * server down — so what is in it is not known. Not empty: the bag pages say
   * it could not be loaded and offer `readAgain`, never "your cart is empty".
   */
  unread: boolean;
  /** Ask for the stored bag again after a read that failed. */
  readAgain: () => void;
  /**
   * The bag's total as the server last answered it, word for word — what
   * checkout sends back with the order (`expectTotal`), so one whose total has
   * moved since is refused for the shopper to see the new one. Never the bag
   * drawn here: with lines left out of checkout the total on screen is worked
   * out again from the lines (`withChoice`), which agrees with the server's
   * and is still not the server's.
   */
  quotedTotal: string | null;
  itemCount: number;
  openCart: () => void;
  closeCart: () => void;
  /** Add a line to the bag. Resolves when the server has it; the bag shows it at once. */
  addItem: (variantId: string, quantity?: number, options?: AddOptions) => Promise<void>;
  updateQuantity: (lineId: string, quantity: number) => Promise<void>;
  removeItem: (lineId: string) => Promise<void>;
  /** Where this line goes (3.2.6). Null puts it back on the order's address. */
  setDestination: (lineId: string, addressId: number | null) => Promise<void>;
  /** Fast or regular for this line (3.2.5); the quote moves with it. */
  setDeliveryChoice: (lineId: string, choice: "regular" | "fast") => Promise<void>;
  /**
   * One store's delivery at once (migration 0085): Standard or Express for
   * every one of its lines, one door, and the day and time of day. Rejects
   * with the server's refusal, a message key.
   */
  setStoreDelivery: (vendorId: number, change: StoreDeliveryChange) => Promise<void>;
  /**
   * A store's or a product's discount code on this line alone (migration
   * 0074), or `null` to take it off. Answers null when it went on, or the
   * reason it does not fit, as a message key.
   */
  setLineCode: (lineId: string, code: string | null) => Promise<string | null>;
  /** The bag's lines left out of this checkout (`cartChoice.ts`), as sent with every call. */
  skip: string[];
  /** Choose these lines for checkout, or leave them out; a set moves whole. */
  choose: (lineIds: string[], chosen: boolean) => void;
  /**
   * Only these lines chosen — and the plain line of `variantId`, which a Buy
   * now press may be about to add to — everything else left out.
   */
  chooseOnly: (lineIds: string[], variantId?: string) => void;
  /**
   * Everything in the bag chosen again — after an order, and as the cart page
   * and the drawer open, which draw no circles, so only Buy now ever leaves a
   * line out, and only for the checkout it opens.
   */
  forgetChoice: () => void;
  clearCart: () => void;
  /**
   * Read the bag again from the server. The context holds its own copy, so
   * invalidating the query cache does not reach it: after an order was placed
   * the header went on saying "Cart (1)" and the drawer held what had just
   * been bought, until a reload.
   */
  refreshCart: () => Promise<void>;
  /**
   * Take up a bag the server filled — an order's "Buy again" — as this
   * device's and the account's, and read it.
   */
  adoptCart: (id: string) => Promise<void>;
  proceedToCheckout: () => void;
};

const CartContext = createContext<CartContextValue | null>(null);

/** The server refused the request itself (a 4xx): asking again gives the same answer. */
function isRefusal(error: unknown): boolean {
  const status = error instanceof TRPCClientError ? (error.data as { httpStatus?: number } | undefined)?.httpStatus : undefined;
  return typeof status === "number" && status >= 400 && status < 500;
}

export function CartProvider({ children }: { children: ReactNode }) {
  const [cartId, setCartIdState] = useState<string | null>(() => readStoredCartId());
  /* The bag as the server last answered it; what is drawn adds the presses still waiting. */
  const [serverCart, setServerCartState] = useState<Cart | null>(null);
  const [waiting, setWaiting] = useState<Change[]>([]);
  const [skip, setSkipState] = useState<string[]>(() => readStoredSkip(readStoredCartId()));
  const [isOpen, setIsOpen] = useState(false);
  /* A stored bag still on its way from the server: not empty, not yet known. */
  const [hydrating, setHydrating] = useState(() => readStoredCartId() !== null);
  /* The stored bag's last read failed, and the tries since (`readAgain`). */
  const [unread, setUnread] = useState(false);
  const [readTries, setReadTries] = useState(0);

  const utils = trpc.useUtils();
  const { isAuthenticated } = useAuth();
  const { t } = useTranslation();
  const accountProfile = trpc.customer.profile.get.useQuery(undefined, { enabled: isAuthenticated });
  const updateProfile = trpc.customer.profile.update.useMutation();
  const accountCartHydrated = useRef(false);

  /* What the queue reads when a change is sent, which may be long after it was pressed. */
  const cartIdRef = useRef(cartId);
  const serverCartRef = useRef<Cart | null>(null);
  const skipRef = useRef(skip);
  const signedInRef = useRef(isAuthenticated);
  signedInRef.current = isAuthenticated;
  const updateProfileRef = useRef(updateProfile);
  updateProfileRef.current = updateProfile;
  const queue = useRef<Entry[]>([]);
  const pumping = useRef(false);
  /* Changes wait for a stored bag to be read, or the first Add would start a second bag. */
  const hydration = useRef<Promise<void>>(Promise.resolve());

  const setSkip = useCallback((value: string[]) => {
    skipRef.current = value;
    writeStoredSkip(cartIdRef.current, value);
    setSkipState(value);
  }, []);
  const setCartId = useCallback((value: string | null) => {
    const changed = value !== cartIdRef.current;
    cartIdRef.current = value;
    writeStoredCartId(value);
    setCartIdState(value);
    /* Another bag: its own list, or none. */
    if (changed) {
      const kept = readStoredSkip(value);
      skipRef.current = kept;
      setSkipState(kept);
    }
  }, []);
  const setServerCart = useCallback((value: Cart | null) => {
    serverCartRef.current = value;
    setServerCartState(value);
    if (value) setUnread(false);
  }, []);

  /* Whether this tab has seen a signed-in shopper, so a sign-out can be told
     apart from a guest who never signed in. */
  const wasSignedIn = useRef(false);

  /** Send one change and answer with the bag the server now has. */
  const send = useCallback(async (change: Change): Promise<Cart | null> => {
    const id = cartIdRef.current;
    const current = serverCartRef.current;
    const client = utils.client.commerce.cart;
    /* What is left out, as the bag the server has knows its lines. */
    const skip = skipRef.current;
    switch (change.kind) {
      case "add": {
        const lines = [{ variantId: change.variantId, quantity: change.quantity, addonIds: change.addonIds, bundleId: change.bundleId }];
        const updated = id ? await client.addLines.mutate({ cartId: id, lines, skip }) : null;
        if (updated) return updated;
        /* No bag yet, or the stored one has gone: this press starts one. */
        const created = await client.create.mutate({ lines });
        if (!created) return current;
        serverCartRef.current = created;
        setCartId(created.id);
        if (signedInRef.current) updateProfileRef.current.mutate({ cartId: created.id });
        return created;
      }
      case "set":
      case "remove": {
        const lineId = realLineId(current, change.lineId);
        if (!id || !lineId) return current;
        const updated = change.kind === "set"
          ? await client.updateLines.mutate({ cartId: id, lines: [{ lineId, quantity: change.quantity }], skip })
          : await client.removeLines.mutate({ cartId: id, lineIds: [lineId], skip });
        return updated ?? current;
      }
      case "destination": {
        const lineId = realLineId(current, change.lineId);
        if (!id || !lineId) return current;
        return (await client.setDestination.mutate({ cartId: id, lineId, addressId: change.addressId, skip })) ?? current;
      }
      case "speed": {
        const lineId = realLineId(current, change.lineId);
        if (!id || !lineId) return current;
        return (await client.setDeliveryChoice.mutate({ cartId: id, lineId, choice: change.choice, skip })) ?? current;
      }
      case "store": {
        if (!id) return current;
        return (await client.setStoreDelivery.mutate({ cartId: id, vendorId: change.vendorId, ...change.change, skip })) ?? current;
      }
      case "code": {
        const lineId = realLineId(current, change.lineId);
        if (!id || !lineId) return current;
        if (change.code === null) return (await client.clearLineCode.mutate({ cartId: id, lineId, skip })) ?? current;
        const answer = await client.setLineCode.mutate({ cartId: id, lineId, code: change.code, skip });
        if (answer.ok) return answer.cart;
        change.answer.reason = answer.reason;
        return current;
      }
      case "choose":
        if (!id) return current;
        return (await client.get.query({ cartId: id, skip })) ?? current;
      case "refresh": {
        if (!id) return current;
        return (await utils.commerce.cart.get.fetch({ cartId: id, skip }, { staleTime: 0 }).catch(() => null)) ?? current;
      }
    }
  }, [setCartId, utils]);

  /** Send what is waiting, one change at a time, in the order pressed. */
  const pump = useCallback(async () => {
    if (pumping.current) return;
    pumping.current = true;
    let refused = false;
    while (queue.current.length) {
      const entry = queue.current[0];
      entry.sent = true;
      try {
        await hydration.current;
        const next = await send(entry.change);
        queue.current.shift();
        setServerCart(next);
        /* A line that has left the bag leaves the list too. */
        if (next) {
          const pruned = pruneSkip(next.items, skipRef.current);
          if (pruned.length !== skipRef.current.length) setSkip(pruned);
        }
        setWaiting(queue.current.map(waitingEntry => waitingEntry.change));
        entry.resolve();
      } catch (error) {
        queue.current.shift();
        setWaiting(queue.current.map(waitingEntry => waitingEntry.change));
        refused = true;
        entry.reject(error);
      }
    }
    pumping.current = false;
    /* A refusal may have been half done — a dropped connection after the
       server wrote — so the bag is read again rather than assumed. */
    if (refused && cartIdRef.current) {
      const fresh = await utils.commerce.cart.get.fetch({ cartId: cartIdRef.current, skip: skipRef.current }, { staleTime: 0 }).catch(() => null);
      if (fresh && !queue.current.length) setServerCart(fresh);
    }
  }, [send, setServerCart, setSkip, utils.commerce.cart.get]);

  const enqueue = useCallback((change: Change): Promise<void> => {
    /* Presses on one line's stepper that have not gone yet are one change. */
    const last = queue.current.at(-1);
    /* Circles pressed before the bag was read again are one read. */
    if (last && !last.sent && last.change.kind === "choose" && change.kind === "choose") return last.done;
    if (last && !last.sent && last.change.kind === "set" && (change.kind === "set" || change.kind === "remove") && last.change.lineId === change.lineId) {
      last.change = change;
      setWaiting(queue.current.map(entry => entry.change));
      return last.done;
    }
    const entry = entryFor(change);
    queue.current.push(entry);
    setWaiting(queue.current.map(waitingEntry => waitingEntry.change));
    void pump();
    return entry.done;
  }, [pump]);

  useEffect(() => {
    if (!isAuthenticated) {
      accountCartHydrated.current = false;
      /*
       * Signing out leaves the bag with the account, not on the device. It
       * stayed in this browser, so whoever used it next saw the last shopper's
       * bag — with their agreed and member prices on it — and signing in as
       * somebody else pointed that account at it. The account keeps the bag
       * and hands it back at the next sign-in.
       */
      if (wasSignedIn.current) {
        wasSignedIn.current = false;
        setCartId(null);
        setServerCart(null);
      }
      return;
    }
    wasSignedIn.current = true;
    if (!accountProfile.data || accountCartHydrated.current) return;
    accountCartHydrated.current = true;
    // The bag filled before signing in joins the one the account already has
    // (`cartMerge.ts`, on the owner's word), or becomes it when there is
    // none. The server refuses one that is somebody else's, and answers with
    // the bag the account has either way.
    if (cartId) {
      const guestSkip = skipRef.current;
      /* Presses wait for the merge, or one sent to the guest's bag after it
         had gone would start a new bag and point the account at that. */
      hydration.current = updateProfile.mutateAsync({ cartId }).then(profile => {
        const kept = profile?.cartId ?? null;
        const merged = profile?.merged ?? null;
        if (merged && merged.cartId === kept) {
          /* The guest's lines keep their choice, and a checkout in progress
             is not added to (`skipAfterMerge`). */
          const atCheckout = /\/checkout\/?$/.test(window.location.pathname);
          writeStoredSkip(kept, skipAfterMerge(merged, guestSkip, atCheckout));
          /* The account had lines of its own: say why the bag grew. */
          if (merged.all.length > merged.lines.filter(line => line.from === line.to).length) {
            toast(t(atCheckout ? "cart.mergedAside" : "cart.mergedIn"), { duration: 6000 });
          }
        }
        if (kept !== cartId) setCartId(kept);
        /* Claimed: read it again, so prices that follow the shopper —
           an agreed price, a member's — appear in the bag now. */
        else void enqueue({ kind: "refresh" });
      }).catch(() => undefined);
    } else if (accountProfile.data.cartId) {
      setCartId(accountProfile.data.cartId);
    }
  }, [accountProfile.data, cartId, enqueue, isAuthenticated, setCartId, setServerCart, t, updateProfile]);

  // Re-hydrate cart on mount or whenever cartId changes.
  useEffect(() => {
    if (!cartId) {
      setServerCart(null);
      setHydrating(false);
      setUnread(false);
      return;
    }
    /* The bag this tab just made is already the one drawn. */
    if (serverCartRef.current?.id === cartId) {
      setHydrating(false);
      return;
    }
    let cancelled = false;
    setHydrating(true);
    const read = utils.commerce.cart.get
      .fetch({ cartId, skip: skipRef.current })
      .then(c => {
        if (cancelled) return;
        setUnread(false);
        if (c) setServerCart(c);
        // Stored cart id no longer valid — drop it.
        else setCartId(null);
      })
      .catch(error => {
        if (cancelled) return;
        /*
         * Only the server saying this is not a bag drops the id: the answer
         * null above, or a refusal of the request itself (a 4xx). A read that
         * failed — a timeout, a dropped connection, a 503 — said nothing about
         * the bag, and the id is a guest's only key to it, so dropping it
         * there lost the whole bag to one bad moment on a phone's connection.
         * It is kept, and the bag is asked for again.
         */
        if (isRefusal(error)) setCartId(null);
        else setUnread(true);
      })
      .finally(() => {
        if (!cancelled) setHydrating(false);
      });
    hydration.current = read;
    return () => {
      cancelled = true;
    };
  }, [cartId, setCartId, setServerCart, utils.commerce.cart.get, readTries]);

  const readAgain = useCallback(() => setReadTries(tries => tries + 1), []);
  /* Back online, or back to the tab: ask again for a bag that could not be read. */
  useEffect(() => {
    if (!unread) return;
    const again = () => { if (document.visibilityState !== "hidden") readAgain(); };
    window.addEventListener("online", again);
    document.addEventListener("visibilitychange", again);
    return () => {
      window.removeEventListener("online", again);
      document.removeEventListener("visibilitychange", again);
    };
  }, [unread, readAgain]);

  const cart = useMemo(() => {
    const drawn = waiting.reduce<Cart | null>((bag, change) => (change.kind === "destination" || change.kind === "speed" || change.kind === "store" || change.kind === "code" || change.kind === "choose" || change.kind === "refresh" ? bag : applyBagOp(bag, change)), serverCart);
    /* The circles as pressed, before the server has read the bag with them —
       and after, which agrees, and the demo's, which knows no choice. */
    return waiting.length || skip.length ? withChoice(drawn, skip) : drawn;
  }, [serverCart, waiting, skip]);
  const itemCount = cart?.itemCount ?? 0;
  const syncing = waiting.some(change => change.kind !== "refresh");
  const loading = hydrating || waiting.length > 0;

  const openCart = useCallback(() => setIsOpen(true), []);
  const closeCart = useCallback(() => setIsOpen(false), []);

  const addItem = useCallback(
    (variantId: string, quantity: number = 1, { reveal = true, addonIds = [], bundleId, product }: AddOptions = {}) => {
      /* Only the plain line can be drawn ahead: an extra or a set is priced by the server. */
      const ghost = product && !addonIds.length && bundleId === undefined ? ghostLine(product, variantId, quantity) : null;
      const done = enqueue({ kind: "add", variantId, quantity, ghost, addonIds, bundleId });
      if (reveal) setIsOpen(true);
      return done;
    },
    [enqueue]
  );

  const updateQuantity = useCallback(
    (lineId: string, quantity: number) => (quantity <= 0 ? enqueue({ kind: "remove", lineId }) : enqueue({ kind: "set", lineId, quantity })),
    [enqueue]
  );

  const removeItem = useCallback((lineId: string) => enqueue({ kind: "remove", lineId }), [enqueue]);

  /**
   * Send one line to a different door (3.2.6).
   *
   * Through the same queue as every other line change, so the bag the whole
   * app reads is the one that came back — the delivery quote moves when a line
   * moves, since a parcel is a seller *and* a destination, and a page holding
   * a stale quote would show a total the bill then disagrees with.
   */
  const setDestination = useCallback(
    (lineId: string, addressId: number | null) => enqueue({ kind: "destination", lineId, addressId }),
    [enqueue]
  );

  /* Through the queue for `setDestination`'s reason: the delivery quote moves with it. */
  const setDeliveryChoice = useCallback(
    (lineId: string, choice: "regular" | "fast") => enqueue({ kind: "speed", lineId, choice }),
    [enqueue]
  );

  /* Through the queue for `setDestination`'s reason: the fee, free delivery and the total move with it. */
  const setStoreDelivery = useCallback(
    (vendorId: number, change: StoreDeliveryChange) => enqueue({ kind: "store", vendorId, change }),
    [enqueue]
  );

  /* Through the queue for the same reason: the line's price and the total move with it. */
  const setLineCode = useCallback(async (lineId: string, code: string | null) => {
    const change: Change = { kind: "code", lineId, code, answer: { reason: null } };
    await enqueue(change);
    return change.kind === "code" ? change.answer.reason : null;
  }, [enqueue]);

  /* The lines a choice is about, as the server has them: a line drawn ahead
     of its answer follows to the real one, or waits for it. */
  const realIds = useCallback((lineIds: string[]) => lineIds
    .map(lineId => realLineId(serverCartRef.current, lineId))
    .filter((lineId): lineId is string => lineId !== null), []);

  const choose = useCallback((lineIds: string[], chosen: boolean) => {
    const lines = serverCartRef.current?.items ?? [];
    setSkip(chooseLines(lines, skipRef.current, realIds(lineIds), chosen));
    void enqueue({ kind: "choose" }).catch(() => undefined);
  }, [enqueue, realIds, setSkip]);

  const chooseOnly = useCallback((lineIds: string[], variantId?: string) => {
    const lines = serverCartRef.current?.items ?? [];
    /* The plain line Buy now adds to, when there is one already. */
    const plain = variantId ? lines.filter(line => line.variantId === variantId && !line.addons?.length && !line.bundleId && !line.bundleName).map(line => line.lineId) : [];
    setSkip(onlyThese(lines, [...realIds(lineIds), ...plain]));
    void enqueue({ kind: "choose" }).catch(() => undefined);
  }, [enqueue, realIds, setSkip]);

  /* Every line chosen again, and the bag read again for the totals of all of
     it — the cart page and the drawer do this as they open, since they draw no
     circles to bring back a line Buy now left out. */
  const forgetChoice = useCallback(() => {
    if (!skipRef.current.length) return;
    setSkip([]);
    void enqueue({ kind: "choose" }).catch(() => undefined);
  }, [enqueue, setSkip]);

  /* In the queue, so a read cannot overtake a change still on its way. */
  const refreshCart = useCallback(() => enqueue({ kind: "refresh" }).catch(() => undefined), [enqueue]);
  const adoptCart = useCallback(async (id: string) => {
    if (id !== cartIdRef.current) {
      setCartId(id);
      if (signedInRef.current) updateProfileRef.current.mutate({ cartId: id });
    }
    await enqueue({ kind: "refresh" }).catch(() => undefined);
  }, [enqueue, setCartId]);

  const clearCart = useCallback(() => {
    setCartId(null);
    setServerCart(null);
    if (isAuthenticated) updateProfile.mutate({ cartId: null });
  }, [isAuthenticated, setCartId, setServerCart, updateProfile]);

  // Checkout is a NetLet page now, not an external host, so this navigates
  // in place rather than opening a tab. The drawer closes first: coming back
  // from checkout to a drawer still hanging open is disorienting.
  /*
   * In-app, not a reload: `window.location.assign` threw the whole app away
   * and fetched it again on the press that leads to paying — the fault Buy now
   * had. This provider sits outside the router (it wraps it), so it navigates
   * the browser's own history with the base path on, which the router then
   * reads like any other move — waiting for checkout's code first, as every
   * link does (`readyNavigation`), so the bag never gives way to a blank.
   * Presses still on their way go with it: checkout draws the same bag and
   * waits for them before it lets an order be placed.
   */
  const proceedToCheckout = useCallback(() => {
    /* Nothing chosen is said where Checkout is; there is nothing to go to. */
    if (!cart?.items.length || (cart.chosenCount ?? cart.itemCount) === 0) return;
    setIsOpen(false);
    navigateWhenReady(appPath(cart.checkoutUrl));
  }, [cart]);

  const settling = hydrating || (syncing && !cart?.items.length);
  const quotedTotal = serverCart?.total.amount ?? null;

  const value = useMemo<CartContextValue>(
    () => ({
      cart,
      cartId,
      isOpen,
      loading,
      syncing,
      settling,
      unread,
      readAgain,
      quotedTotal,
      itemCount,
      openCart,
      closeCart,
      addItem,
      updateQuantity,
      removeItem,
      setDestination,
      setDeliveryChoice,
      setStoreDelivery,
      setLineCode,
      skip,
      choose,
      chooseOnly,
      forgetChoice,
      clearCart,
      refreshCart,
      adoptCart,
      proceedToCheckout,
    }),
    [
      cart,
      cartId,
      isOpen,
      loading,
      syncing,
      settling,
      unread,
      readAgain,
      quotedTotal,
      itemCount,
      openCart,
      closeCart,
      addItem,
      updateQuantity,
      removeItem,
      setDestination,
      setDeliveryChoice,
      setStoreDelivery,
      setLineCode,
      skip,
      choose,
      chooseOnly,
      forgetChoice,
      clearCart,
      refreshCart,
      adoptCart,
      proceedToCheckout,
    ]
  );

  return <CartContext.Provider value={value}>{children}</CartContext.Provider>;
}

export function useCart() {
  const ctx = useContext(CartContext);
  if (!ctx) throw new Error("useCart must be used inside CartProvider");
  return ctx;
}
