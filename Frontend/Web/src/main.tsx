import { loadAnalytics } from "@/lib/analytics";
import { DEMO_MODE } from "@/lib/demoMode";
import { trpc } from "@/lib/trpc";
import { UNAUTHED_ERR_MSG } from "@shared/const";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { httpBatchLink, httpBatchStreamLink, splitLink, TRPCClientError, type TRPCLink } from "@trpc/client";
import { observable } from "@trpc/server/observable";
import type { AppRouter } from "../../../Backend/src/routes";
import { createRoot } from "react-dom/client";
import { startFocusRescue } from "@/lib/focusRescue";
import { startTypedDigits } from "@/lib/typedDigits";
import superjson from "superjson";
import App, { preloadFirstPage } from "./App";
import { storedLocale } from "@/contexts/CustomerContext";
import { prefetchRouteData } from "@/lib/routeData";
import { PORTAL_SIDE } from "@/lib/portalHost";
import { rememberShelves, restoreShelves } from "@/lib/shelfMemory";
import { catchEmailReturn } from "@/lib/emailReturn";
import { catchPortalPass } from "@/lib/portalPass";
import { catchHandoverToken } from "@/lib/handoverScan";
import { installHistoryDepth } from "@/lib/inAppBack";
import "./index.css";

/**
 * How queries fail.
 *
 * React Query's default is three retries with a growing pause, which is right
 * for a flaky network and wrong for a refusal: a 403, a 404 or "this column
 * does not exist" is the same answer the fourth time, and a page asking four
 * times reads as a page stuck on "Loading…" for the best part of a minute.
 * A client error is final; anything else is asked once more.
 */
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (failureCount, error) => {
        const status = error instanceof TRPCClientError ? (error.data as { httpStatus?: number } | undefined)?.httpStatus : undefined;
        if (typeof status === "number" && status >= 400 && status < 500) return false;
        return failureCount < 1;
      },
      retryDelay: 1_500,
    },
  },
});

/**
 * No request waits forever. A function that never answers — a cold start
 * behind a slow database, a platform timeout that drops the connection rather
 * than closing it — used to leave every section that asked spinning; after
 * this long it is an error the section can say and offer to retry.
 */
const REQUEST_TIMEOUT_MS = 25_000;

function withDeadline(signal: AbortSignal | null | undefined): AbortSignal {
  const deadline = new AbortController();
  const timer = setTimeout(() => deadline.abort(new DOMException("The request took too long", "TimeoutError")), REQUEST_TIMEOUT_MS);
  const stop = () => clearTimeout(timer);
  if (signal) {
    if (signal.aborted) deadline.abort(signal.reason);
    else signal.addEventListener("abort", () => { stop(); deadline.abort(signal.reason); }, { once: true });
  }
  deadline.signal.addEventListener("abort", stop, { once: true });
  return deadline.signal;
}

const fetchWithCredentials: typeof globalThis.fetch = (input, init) =>
  globalThis.fetch(input, {
    ...(init ?? {}),
    credentials: "include",
    signal: withDeadline(init?.signal),
  });

/**
 * An expired or missing session surfaces as UNAUTHED_ERR_MSG. There is no portal
 * to bounce to now that sign-in is in-app, so the cached user is simply cleared
 * and the UI falls back to its signed-out state.
 */
const clearSessionIfUnauthorized = (error: unknown) => {
  if (!(error instanceof TRPCClientError)) return;
  if (error.message !== UNAUTHED_ERR_MSG) return;
  queryClient.setQueryData([["auth", "me"], { type: "query" }], null);
};

/* "Signed out" is an answer, not a fault: the account's reads are asked with
   the session check (`routeData`), and for a guest each is refused that way.
   Logged, they were a dozen console errors on every guest's account page. */
const signedOutRefusal = (error: unknown) => error instanceof TRPCClientError && error.message === UNAUTHED_ERR_MSG;

queryClient.getQueryCache().subscribe(event => {
  if (event.type === "updated" && event.action.type === "error") {
    const error = event.query.state.error;
    clearSessionIfUnauthorized(error);
    if (!signedOutRefusal(error)) console.error("[API Query Error]", error);
  }
});

queryClient.getMutationCache().subscribe(event => {
  if (event.type === "updated" && event.action.type === "error") {
    const error = event.mutation.state.error;
    clearSessionIfUnauthorized(error);
    console.error("[API Mutation Error]", error);
  }
});

/**
 * The demo build's fixtures, fetched on the first request rather than shipped
 * in every build. They were imported at the top of this file, so a real
 * deployment — which never answers from fixtures — carried the invented
 * catalogue in the bundle every shopper downloads first.
 */
const lazyDemoLink: TRPCLink<AppRouter> = runtime => {
  const link = import("@/lib/demoLink").then(module => module.demoLink(runtime));
  return ({ op, next }) => observable(observer => {
    let stop: (() => void) | undefined;
    let cancelled = false;
    void link.then(operation => {
      if (cancelled) return;
      const subscription = operation({ op, next }).subscribe(observer);
      stop = () => subscription.unsubscribe();
    });
    return () => { cancelled = true; stop?.(); };
  });
};

const trpcClient = trpc.createClient({
  links: [
    // The static demo build has no `/api/trpc` to talk to, so a local link
    // resolves every procedure from fixtures instead. See lib/demoLink.ts.
    //
    // Queries stream: a page's queries still go as one request, but each answer
    // arrives as soon as its procedure finishes. The account page asks nineteen
    // things at once, and as one ordinary batch the response waited for the
    // slowest — one slow or failing procedure held Orders, Messages, Reviews
    // and the rest on "Loading…" together. Mutations stay on the ordinary batch,
    // because signing in sets a cookie, and a header cannot be set once a
    // stream has started.
    DEMO_MODE
      ? lazyDemoLink
      : splitLink({
          condition: op => op.type === "query",
          /* A page's reads in one request where it fits: the portal's overview
             asks some thirty things, and split in two they were two requests
             at once, each of which can land on a server just starting. The
             answers still stream back one by one. The address is held under
             what a server and a proxy reliably take. */
          true: httpBatchStreamLink({ url: "/api/trpc", transformer: superjson, fetch: fetchWithCredentials, maxItems: 50, maxURLLength: 7000 }),
          false: httpBatchLink({ url: "/api/trpc", transformer: superjson, fetch: fetchWithCredentials, maxItems: 50 }),
        }),
  ],
});

loadAnalytics();

/*
 * Before the first page draws: today's remembered shelves into the cache, so a
 * returning shopper opens on products (`shelfMemory`), and the address's own
 * data asked for now, beside the page's code rather than after it
 * (`routeData`), as is the page's own code (`preloadFirstPage`). The demo
 * answers from fixtures and needs neither of the first two.
 */
/* Before anything reads the address: a link in Supabase's own email comes back
   with a token in it, which is taken out at once and the page made /signin. */
/* And on a portal's address, a pass the shop handed on is taken out of it the
   same way, before anything else reads it (`portalPass`). */
catchPortalPass();
catchEmailReturn();
/* And a shopper's QR, scanned by a driver's camera, carries its token to the
   scan page in the fragment, taken out the same way (`handoverScan`). */
catchHandoverToken();
/* Every history entry from here on knows how deep into the visit it is, so a
   page's own way back can go back rather than forward (`inAppBack`). */
installHistoryDepth();
/* A portal's own address is kept out of every index (`portalHost`); the
   server says so too, in robots.txt and a header. */
if (PORTAL_SIDE) {
  const robots = document.createElement("meta");
  robots.name = "robots";
  robots.content = "noindex, nofollow";
  document.head.appendChild(robots);
}
const firstPage = preloadFirstPage();
if (!DEMO_MODE) {
  restoreShelves(queryClient);
  rememberShelves(queryClient);
  prefetchRouteData(trpcClient, queryClient, storedLocale());
}

/*
 * The first draw waits a moment for the first page's code. Drawn without it,
 * the page suspends and React shows the outline — and then holds the outline
 * for about 300ms after the code lands, by design — so a page whose code was
 * a few milliseconds away (preloaded with the HTML, or simply small) still
 * spent a third of a second as grey boxes. Waiting up to `FIRST_PAGE_WAIT_MS`
 * draws it whole instead; past that the outline is the better answer, since
 * the frame round it is worth showing while a slow connection catches up.
 */
const FIRST_PAGE_WAIT_MS = 400;
/* The keyboard is never left on <body> because its control left the page:
   a removed cart line or saved product hands it to what took its place. */
startFocusRescue();
startTypedDigits();
const draw = () => createRoot(document.getElementById("root")!).render(
  <trpc.Provider client={trpcClient} queryClient={queryClient}>
    <QueryClientProvider client={queryClient}>
      <App />
    </QueryClientProvider>
  </trpc.Provider>
);
void Promise.race([firstPage, new Promise(resolve => window.setTimeout(resolve, FIRST_PAGE_WAIT_MS))]).then(draw);
