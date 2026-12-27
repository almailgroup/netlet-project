/**
 * The Express app, without deciding how it is served.
 *
 * A long-lived process listens on a port; a serverless platform hands the same
 * app one request at a time and does the listening itself. Both want exactly
 * these routes and exactly this security, so the routes live here and the two
 * entry points differ only in what they do with the result:
 *
 *   Backend/src/core/index.ts — adds Vite or static files, then listens
 *   api/index.ts          — exports it as a Vercel function
 *
 * Static files are deliberately not here. Where this runs behind a CDN, the CDN
 * serves them and the function should never be woken to hand back a .js file.
 */
import { handleSmsHook } from "./smsHook.js";
/* Every word beside the first download's, so anything the server says in
   words can say any of them (`Shared/i18n/laterMessages.ts`, `portalMessages.ts`). */
import "../../../Shared/i18n/laterMessages.js";
import "../../../Shared/i18n/portalMessages.js";
import express, { type Express } from "express";
import { createExpressMiddleware } from "@trpc/server/adapters/express";
import { appRouter } from "../routes/index.js";
import { createContext } from "./context.js";
import { applySecurity, apiRateLimit, credentialCeilings } from "./security.js";
import { appleMapToken } from "./maps.js";
import { sql } from "drizzle-orm";
import { waitUntil } from "@vercel/functions";
import { describeError } from "./describeError.js";
import { remindAbandonedBags, sendDueEmails } from "../services/notifications.js";
import { DrawingRefused, cleanUpPhoto, drawingStatus, squareProductPhoto } from "../services/aiImages.js";
import { databaseRegionOf, getDb } from "../services/db.js";
import { holdUntilConnectionsIdle } from "./connectionRelease.js";
import { sitemapEntries } from "../services/sitemap.js";
import { portalRobotsTxt, robotsTxt, sitemapXml } from "../../../Shared/sitemap.js";
import { portalDomain, portalSideOfHost } from "../../../Shared/portal.js";
import { timingSafeEqual } from "node:crypto";
import { ENV } from "./env.js";
import { siteOrigin } from "./siteOrigin.js";
import { gatewayNamed } from "./paymentGateways.js";
import { hearNotice, sweepSoon, sweepUnpaid } from "../services/onlineOrders.js";
import { runDueSubscriptions } from "../services/subscriptions.js";
import { runDueAutoPurchases } from "../services/autoPurchase.js";
import { MediaError, readMedia, saveReviewPhoto, saveUpload } from "../services/media.js";
import { ProfilePhotoError, readProfilePhoto, setProfilePhoto } from "../services/profilePhoto.js";
import { attachContract, DocumentRefused, readDocument, uploadDocument } from "../services/applicationDocuments.js";
import { readStoreDocument, storeOfDocument, StoreDocumentRefused, uploadStoreDocument } from "../services/storeDocuments.js";
import {
  appendCataloguePart,
  CatalogueRefused,
  catalogueRefusalStatus,
  readCatalogue,
  startCatalogueUpload,
  storeOfCatalogue,
  storeOfProduct,
} from "../services/productCatalogues.js";
import { can } from "../../../Shared/inventory/permissions.js";
import { DOCUMENT_KINDS, DOCUMENT_TYPES, type DocumentKind } from "../../../Shared/inventory/applicationDocuments.js";
import { fetchManufacturerImage, ImportRefused } from "../services/manufacturerImages.js";
import { copyPhoto, fetchPhotoToCopy, PhotoCopyRefused, assertSquarable, replaceGalleryPhoto } from "../services/photoCopies.js";
import { authenticateRequest } from "./auth.js";
import { resolveActor } from "../services/inventory.js";

export { siteOrigin };

export function createApp(): Express {
  const app = express();

  // Before any route, so a blocked request never reaches application code.
  applySecurity(app);

  // Every request: stay awake long enough to close idle database connections
  // before Vercel freezes the instance (`connectionRelease.ts`).
  app.use((_req, res, next) => {
    holdUntilConnectionsIdle(res);
    next();
  });

  // 50mb was inherited from a template that proxied file uploads. Nothing here
  // accepts a file: the largest body the API sees is a cart mutation. Leaving
  // it meant any unauthenticated caller could make the process buffer 50MB per
  // request. 256kb is generous for JSON and bounded.
  /*
   * Supabase's "Send SMS" hook (`core/smsHook.ts`): before the JSON parser,
   * because its signature is over the body exactly as it was sent.
   */
  app.post("/api/sms-hook", express.raw({ type: "*/*", limit: "16kb" }), async (req, res) => {
    try {
      const raw = Buffer.isBuffer(req.body) ? req.body.toString("utf8") : "";
      const answer = await handleSmsHook(req.headers, raw);
      res.status(answer.status).json(answer.body);
    } catch (error) {
      console.error(`[sms] hook failed: ${describeError(error)}`);
      res.status(500).json({ error: { http_code: 500, message: "hook failed" } });
    }
  });

  /**
   * The payment gateway's own message about a payment (`paymentGateways.ts`):
   * before the JSON parser for the same reason. A gateway that is not
   * connected is a 404, and a message that does not prove itself a 401. One
   * that does is still only a reason to ask the gateway, so a repeat of it
   * does nothing. An answer other than 2xx is how a gateway knows to send it
   * again.
   */
  app.post("/api/payments/notice/:provider", express.raw({ type: "*/*", limit: "64kb" }), async (req, res) => {
    const gateway = gatewayNamed(req.params.provider);
    if (!gateway?.notice) {
      res.status(404).type("text/plain").send("Not found");
      return;
    }
    try {
      const rawBody = Buffer.isBuffer(req.body) ? req.body.toString("utf8") : "";
      const notice = gateway.notice({ rawBody, headers: req.headers });
      if (!notice) {
        res.status(401).type("text/plain").send("Not accepted");
        return;
      }
      await hearNotice(gateway.provider, notice);
      res.status(200).json({ received: true });
    } catch (error) {
      console.error(`[payments] a notice was not handled: ${describeError(error)}`);
      res.status(500).type("text/plain").send("Try again");
    }
  });

  /**
   * Where a gateway sends the shopper back, by a link or by posting a form.
   * What it says is not read: the page it goes on to asks the gateway. 303, so
   * a posted return becomes an ordinary page.
   */
  app.all("/api/payments/return/:reference", (req, res) => {
    const reference = String(req.params.reference);
    res.set("Cache-Control", "no-store").redirect(303, /^[A-Za-z0-9-]{1,64}$/.test(reference) ? `/pay/${reference}?back=1` : "/account/orders");
  });

  app.use(express.json({ limit: "256kb" }));
  app.use(express.urlencoded({ limit: "256kb", extended: true }));

  /*
   * Some platforms rewrite `/api/trpc/x` onto a function mounted at `/api` and
   * hand the app the rewritten path rather than the original. The router below
   * is mounted at `/api/trpc`, so on those platforms nothing would match and
   * every call would 404 — with no error to read, because a 404 is a valid
   * reply.
   *
   * Putting the prefix back costs one string comparison per request and makes
   * the app indifferent to which behaviour it gets.
   */
  app.use((req, _res, next) => {
    if (req.url.startsWith("/trpc")) req.url = `/api${req.url}`;
    next();
  });

  // Liveness. Any uptime monitor needs one URL that answers without touching
  // the database, so a red check means this process is down rather than a
  // dependency being slow.
  app.get(["/healthz", "/api/healthz"], (_req, res) => {
    res.json({ status: "ok", uptime: Math.round(process.uptime()) });
  });

  /**
   * Is the database actually reachable?
   *
   * Deliberately separate from `/healthz`, which must answer even when every
   * dependency is down — that is what makes a red check mean "this process is
   * gone" rather than "something it talks to is slow".
   *
   * It reports a verdict and never the reason. Connection strings, hostnames
   * and driver messages are not for an unauthenticated caller; the reason goes
   * to the log, where the operator can read it.
   */
  app.get(["/readyz", "/api/readyz"], async (_req, res) => {
    if (!process.env.DATABASE_URL) {
      res.status(503).json({ database: "not configured" });
      return;
    }
    try {
      const db = await getDb();
      if (!db) throw new Error("no client");
      await db.execute(sql`select 1`);
      /* Where the function runs, where the database is and what one round
         trip between them costs, read on a connection already open: a
         function far from its database pays that on every query, and every
         page asks several in a row. Region names only, never the address. */
      const trips: number[] = [];
      for (let i = 0; i < 3; i++) {
        const started = performance.now();
        await db.execute(sql`select 1`);
        trips.push(performance.now() - started);
      }
      trips.sort((a, b) => a - b);
      res.json({
        database: "ok",
        functionRegion: process.env.VERCEL_REGION ?? null,
        databaseRegion: databaseRegionOf(process.env.DATABASE_URL),
        roundTripMs: Math.round(trips[1]),
      });
    } catch (error) {
      console.error(`[readyz] database unreachable: ${describeError(error)}`);
      res.status(503).json({ database: "unreachable" });
    }
  });

  /**
   * `robots.txt` and `sitemap.xml`, generated rather than committed.
   *
   * Both were static files, and both had gone stale the way static files do:
   * `robots.txt` pointed crawlers at a sitemap that did not exist, on a host
   * spelled with a repository name the project had already renamed away from.
   * Serving them from the app means the origin is whatever origin actually
   * answered the request, so a Vercel preview, the production domain and a
   * laptop each name themselves correctly with nothing to configure.
   */
  /* A portal's own address (`Shared/portal.ts`) is kept out of every index. */
  const onPortal = (req: { hostname: string }) => portalSideOfHost(req.hostname, portalDomain(process.env.PORTAL_DOMAIN)) !== null;

  app.get("/robots.txt", (req, res) => {
    res.type("text/plain").send(onPortal(req) ? portalRobotsTxt() : robotsTxt(siteOrigin(req)));
  });

  app.get("/sitemap.xml", async (req, res) => {
    if (onPortal(req)) {
      res.status(404).type("text/plain").send("Not found");
      return;
    }
    try {
      res.type("application/xml").send(sitemapXml(siteOrigin(req), await sitemapEntries()));
    } catch (error) {
      console.error(`[sitemap] could not be built: ${describeError(error)}`);
      res.status(503).type("text/plain").send("sitemap unavailable");
    }
  });

  /**
   * Uploaded product photos (3.3.4).
   *
   * A route of its own rather than a tRPC procedure, because a photo is bytes
   * and the API's JSON limit is 256 KB on purpose. Only the two image types it
   * stores are parsed at all; anything else never reaches the handler. The
   * session cookie is SameSite=Lax and the body's type is not one an HTML form
   * can send, so a page on another site cannot post here as somebody signed in.
   */
  app.post("/api/media", express.raw({ type: ["image/webp", "image/jpeg"], limit: "1600kb" }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      const source = req.headers["x-netlet-source"];
      const saved = await saveUpload(await resolveActor(user), new Uint8Array(req.body), req.headers["content-type"] ?? "", typeof source === "string" ? source : null);
      res.status(201).json(saved);
    } catch (error) {
      if (error instanceof MediaError) {
        res.status(error.reason === "media.notAllowed" ? 403 : error.reason === "media.tooMany" ? 429 : 400).json({ error: error.reason });
        return;
      }
      console.error(`[media] upload failed: ${describeError(error)}`);
      res.status(500).json({ error: "media.failed" });
    }
  });

  /**
   * A shopper's photo for a review — the upload above's rules, for somebody
   * who has had something delivered (`saveReviewPhoto`). The review that
   * names it is checked before it is shown.
   */
  app.post("/api/media/review", express.raw({ type: ["image/webp", "image/jpeg"], limit: "1600kb" }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      res.status(201).json(await saveReviewPhoto(user.id, new Uint8Array(req.body), req.headers["content-type"] ?? ""));
    } catch (error) {
      if (error instanceof MediaError) {
        res.status(error.reason === "media.notAllowed" ? 403 : error.reason === "media.tooMany" ? 429 : 400).json({ error: error.reason });
        return;
      }
      console.error(`[media] review photo failed: ${describeError(error)}`);
      res.status(500).json({ error: "media.failed" });
    }
  });

  /**
   * A shopper's profile photo (`Shared/commerce/profilePhoto.ts`): a square
   * the device cropped, checked again here, kept as the account's one photo.
   * Never under `/media` — it is read back only by the account it belongs to.
   */
  const profileBody = express.raw({ type: ["image/webp", "image/jpeg"], limit: "450kb" });
  app.post("/api/media/profile", (req, res, next) => profileBody(req, res, error => {
    if (error) { res.status(413).json({ error: "media.tooLarge" }); return; }
    next();
  }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "profilePhoto.signIn" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      res.status(201).json(await setProfilePhoto(user.id, new Uint8Array(req.body), req.headers["content-type"] ?? ""));
    } catch (error) {
      if (error instanceof ProfilePhotoError) {
        res.status(error.reason === "media.tooMany" ? 429 : error.reason === "profilePhoto.unavailable" ? 503 : 400).json({ error: error.reason });
        return;
      }
      console.error(`[media] profile photo failed: ${describeError(error)}`);
      res.status(500).json({ error: "media.failed" });
    }
  });

  /**
   * The photo, to the account it belongs to and nobody else — anybody else,
   * signed out or another account, gets the same 404 as an account with none.
   * `private, no-cache` with the version as the ETag: the browser keeps a copy
   * but asks each time, so the cookie is checked on every use and a device's
   * next person never sees the last one's photo, while a revisit costs a 304.
   */
  app.get("/api/profile/photo/:userId", async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user || String(user.id) !== req.params.userId) { res.status(404).type("text/plain").send("Not found"); return; }
      const found = await readProfilePhoto(user.id);
      if (!found) { res.status(404).type("text/plain").send("Not found"); return; }
      const tag = `"p${found.version}"`;
      res.set({ "Cache-Control": "private, no-cache", ETag: tag, Vary: "Cookie" });
      if (req.headers["if-none-match"] === tag) { res.status(304).end(); return; }
      res.set({ "Content-Type": found.contentType, "Content-Length": String(found.bytes.length), "X-Content-Type-Options": "nosniff" });
      res.end(Buffer.from(found.bytes));
    } catch (error) {
      console.error(`[media] profile photo read failed: ${describeError(error)}`);
      res.status(503).type("text/plain").send("Unavailable");
    }
  });

  /**
   * A seller's photo cleaned up by the drawing model (3.3.4): the photo as
   * taken in, the model's picture out, for the seller's browser to prepare
   * and offer beside the others. Nothing is stored — the seller uploads the
   * one they chose through the route above. The same body types and cookie
   * rule as the upload, so another site cannot ask for one as somebody.
   */
  app.post("/api/media/ai-clean", express.raw({ type: ["image/webp", "image/jpeg"], limit: "1100kb" }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      const drawn = await cleanUpPhoto(await resolveActor(user), new Uint8Array(req.body));
      res.set({
        "Content-Type": drawn.type,
        "Content-Length": String(drawn.bytes.length),
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
      });
      res.end(drawn.bytes);
    } catch (error) {
      if (error instanceof DrawingRefused) {
        res.status(drawingStatus(error.reason)).json({ error: error.reason });
        return;
      }
      console.error(`[media] clean-up failed: ${describeError(error)}`);
      res.status(500).json({ error: "drawing.failed" });
    }
  });

  /**
   * One image from a manufacturer's page (3.1.10), fetched by NetLet's server
   * for the seller's browser to prepare like an upload. Nothing is stored
   * here: what is kept is what the seller then chooses to upload.
   *
   * A JSON body, which an HTML form on another site cannot send, and a
   * SameSite=Lax cookie a cross-site request does not carry. The bytes are
   * only ever one of the image types `sniffRemoteImage` recognised, served
   * under that type with `nosniff` and a sandbox, never cached.
   */
  app.post("/api/media/remote", async (req, res) => {
    try {
      if (!req.is("application/json")) { res.status(415).json({ error: "manufacturer.badUrl" }); return; }
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      const url = typeof req.body?.url === "string" ? req.body.url : "";
      const image = await fetchManufacturerImage(await resolveActor(user), url);
      res.set({
        "Content-Type": image.type,
        "Content-Length": String(image.bytes.length),
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
      });
      res.end(image.bytes);
    } catch (error) {
      if (error instanceof ImportRefused) {
        res.status(error.reason === "media.notAllowed" ? 403 : error.reason === "manufacturer.tooMany" ? 429 : 400).json({ error: error.reason });
        return;
      }
      console.error(`[media] remote fetch failed: ${describeError(error)}`);
      res.status(502).json({ error: "manufacturer.unreachable" });
    }
  });

  /**
   * A product's photo copied onto NetLet from the site its gallery points at
   * (`photoCopies.ts`): the original fetched by the server for the browser to
   * shrink, then the shrunk copy stored and put in the gallery in its place.
   * Both name the gallery photo by its id and never take an address, so
   * neither is a way to make the server fetch something a caller typed. The
   * first takes JSON and the second an image body, neither of which an HTML
   * form on another site can send, under the Lax session cookie.
   */
  const photoCopyStatus = (reason: string) =>
    reason === "media.notAllowed" ? 403 : reason === "media.copyTooMany" ? 429 : reason === "media.copyGone" ? 409 : reason === "manufacturer.unreachable" ? 502 : 400;
  app.post("/api/media/copy/fetch", async (req, res) => {
    try {
      if (!req.is("application/json")) { res.status(415).json({ error: "media.copyGone" }); return; }
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      const imageId = Number(req.body?.imageId);
      if (!Number.isInteger(imageId) || imageId < 1 || imageId > 2_147_483_647) { res.status(400).json({ error: "media.copyGone" }); return; }
      const image = await fetchPhotoToCopy(await resolveActor(user), imageId);
      res.set({
        "Content-Type": image.type,
        "Content-Length": String(image.bytes.length),
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
      });
      res.end(image.bytes);
    } catch (error) {
      if (error instanceof PhotoCopyRefused) { res.status(photoCopyStatus(error.reason)).json({ error: error.reason }); return; }
      console.error(`[media] photo copy fetch failed: ${describeError(error)}`);
      res.status(502).json({ error: "manufacturer.unreachable" });
    }
  });
  app.post("/api/media/copy/:imageId", express.raw({ type: ["image/webp", "image/jpeg"], limit: "1600kb" }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      if (!/^\d{1,9}$/.test(req.params.imageId)) { res.status(400).json({ error: "media.copyGone" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      const saved = await copyPhoto(await resolveActor(user), Number(req.params.imageId), new Uint8Array(req.body), req.headers["content-type"] ?? "");
      res.status(201).json(saved);
    } catch (error) {
      if (error instanceof PhotoCopyRefused) { res.status(photoCopyStatus(error.reason)).json({ error: error.reason }); return; }
      console.error(`[media] photo copy failed: ${describeError(error)}`);
      res.status(500).json({ error: "media.failed" });
    }
  });

  /**
   * A gallery photo made square by NetLet AI with nothing cut off, on the
   * owner's word (`photoCopies.ts`, `squareProductPhoto`): the first takes
   * the photo as the browser read and shrank it and answers with the square
   * picture, the second stores the prepared square picture in the photo's
   * place, naming the address it squared (`X-NetLet-Was`, URI-encoded) so a
   * photo changed meanwhile is left alone. Both name the gallery photo by its
   * id, take an image body no form on another site can send, and ask whether
   * the actor may edit that product before anything is counted or drawn.
   */
  app.post("/api/media/square/draw/:imageId", express.raw({ type: ["image/webp", "image/jpeg"], limit: "1100kb" }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      if (!/^\d{1,9}$/.test(req.params.imageId)) { res.status(400).json({ error: "media.copyGone" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      const actor = await resolveActor(user);
      await assertSquarable(actor, Number(req.params.imageId));
      const drawn = await squareProductPhoto(actor, new Uint8Array(req.body));
      res.set({
        "Content-Type": drawn.type,
        "Content-Length": String(drawn.bytes.length),
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
      });
      res.end(drawn.bytes);
    } catch (error) {
      if (error instanceof PhotoCopyRefused) { res.status(photoCopyStatus(error.reason)).json({ error: error.reason }); return; }
      if (error instanceof DrawingRefused) {
        res.status(drawingStatus(error.reason)).json({ error: error.reason });
        return;
      }
      console.error(`[media] square draw failed: ${describeError(error)}`);
      res.status(500).json({ error: "drawing.failed" });
    }
  });
  app.post("/api/media/square/:imageId", express.raw({ type: ["image/webp", "image/jpeg"], limit: "1600kb" }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "media.notAllowed" }); return; }
      if (!/^\d{1,9}$/.test(req.params.imageId)) { res.status(400).json({ error: "media.copyGone" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "media.notAnImage" }); return; }
      let was = "";
      try { was = decodeURIComponent(String(req.headers["x-netlet-was"] ?? "")); } catch { was = ""; }
      if (!was) { res.status(400).json({ error: "media.copyGone" }); return; }
      const saved = await replaceGalleryPhoto(await resolveActor(user), Number(req.params.imageId), new Uint8Array(req.body), req.headers["content-type"] ?? "", was);
      res.status(201).json(saved);
    } catch (error) {
      if (error instanceof PhotoCopyRefused) { res.status(photoCopyStatus(error.reason)).json({ error: error.reason }); return; }
      console.error(`[media] square store failed: ${describeError(error)}`);
      res.status(500).json({ error: "media.failed" });
    }
  });

  /**
   * A seller application document (3.3.1): a licence, a civil ID, a bank
   * letter. The body is the file; its kind and name ride in headers, the name
   * URI-encoded. The same reasons the photo upload above is safe from another
   * site hold — no HTML form can send a PDF or image body type, and the
   * cookie is Lax — and the bytes, not the header, decide what it is.
   */
  const documentBody = express.raw({ type: [...DOCUMENT_TYPES], limit: "4100kb" });
  app.post("/api/applications/documents", (req, res, next) => documentBody(req, res, error => {
    /* An oversized body is refused by the parser before the handler runs; said as a key, not a bare 413. */
    if (error) { res.status(413).json({ error: "documents.tooLarge" }); return; }
    next();
  }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "documents.notFound" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "documents.notAccepted" }); return; }
      const kind = String(req.headers["x-netlet-document-kind"] ?? "");
      if (!(DOCUMENT_KINDS as readonly string[]).includes(kind)) { res.status(400).json({ error: "documents.notAccepted" }); return; }
      let fileName: string | null = null;
      try { fileName = decodeURIComponent(String(req.headers["x-netlet-file-name"] ?? "")) || null; } catch { fileName = null; }
      /* NetLet attaching the final contract to somebody's application (3.3.1):
         an administrator, naming the application. Refused for anybody else by
         the service, which asks `stores.manage`. */
      if (kind === "contract") {
        const applicationId = String(req.headers["x-netlet-application-id"] ?? "");
        if (!/^\d{1,9}$/.test(applicationId)) { res.status(400).json({ error: "documents.notFound" }); return; }
        const actor = await resolveActor(user);
        if (!can(actor, "stores.manage")) { res.status(403).json({ error: "documents.notFound" }); return; }
        const attached = await attachContract(actor, Number(applicationId), { fileName, declaredType: req.headers["content-type"] ?? "", bytes: new Uint8Array(req.body) });
        res.status(201).json(attached);
        return;
      }
      const saved = await uploadDocument(user.id, { kind: kind as DocumentKind, fileName, declaredType: req.headers["content-type"] ?? "", bytes: new Uint8Array(req.body) });
      res.status(201).json(saved);
    } catch (error) {
      if (error instanceof DocumentRefused) {
        res.status(error.reason === "documents.tooMany" ? 429 : error.reason === "documents.locked" ? 409 : 400).json({ error: error.reason });
        return;
      }
      console.error(`[documents] upload failed: ${describeError(error)}`);
      res.status(500).json({ error: "documents.failed" });
    }
  });

  /**
   * One application document, to the applicant or an administrator only, and
   * always as a download: `attachment`, `nosniff` and a sandbox, so even a
   * file that got past the checks cannot run as a page on NetLet's origin.
   * Never cached anywhere but the reader's own browser session.
   */
  app.get("/api/applications/documents/:id", async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      const id = Number(req.params.id);
      const found = user && /^\d{1,9}$/.test(req.params.id) ? await readDocument(await resolveActor(user), id) : null;
      if (!found) { res.status(404).type("text/plain").send("Not found"); return; }
      const ascii = found.fileName.replace(/[^\x20-\x7e]/g, "_").replace(/["\\]/g, "_");
      res.set({
        "Content-Type": found.contentType,
        "Content-Length": String(found.bytes.length),
        "Content-Disposition": `attachment; filename="${ascii}"; filename*=UTF-8''${encodeURIComponent(found.fileName)}`,
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
        "Cache-Control": "private, no-store",
      });
      res.end(Buffer.from(found.bytes));
    } catch (error) {
      console.error(`[documents] read failed: ${describeError(error)}`);
      res.status(503).type("text/plain").send("Unavailable");
    }
  });

  /**
   * A store's own document (`Shared/inventory/storeDocuments.ts`): the file
   * is the body, and what it is — its kind, its name, a title, its last day
   * and, from NetLet, "only NetLet sees this" — rides in headers, the words
   * URI-encoded. The application documents' rules, for their reasons: no HTML
   * form can send this body type, the cookie is Lax, and the bytes decide
   * what the file is. Who may add to which store is the service's question.
   */
  app.post("/api/vendors/:vendorId/documents", (req, res, next) => documentBody(req, res, error => {
    if (error) { res.status(413).json({ error: "documents.tooLarge" }); return; }
    next();
  }), async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "documents.notFound" }); return; }
      if (!/^\d{1,9}$/.test(req.params.vendorId)) { res.status(404).json({ error: "documents.notFound" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "documents.notAccepted" }); return; }
      const vendorId = Number(req.params.vendorId);
      const actor = await resolveActor(user, vendorId);
      /* Another store's number and a store that does not exist are one answer. */
      if (!can(actor, "vendor.editProfile", vendorId)) { res.status(404).json({ error: "documents.notFound" }); return; }
      const words = (name: string) => {
        try { return decodeURIComponent(String(req.headers[name] ?? "")) || null; } catch { return null; }
      };
      const saved = await uploadStoreDocument(actor, vendorId, {
        kind: String(req.headers["x-netlet-document-kind"] ?? ""),
        title: words("x-netlet-document-title"),
        expiresOn: String(req.headers["x-netlet-document-expires"] ?? "") || null,
        netletOnly: req.headers["x-netlet-only"] === "1",
        fileName: words("x-netlet-file-name"),
        declaredType: req.headers["content-type"] ?? "",
        bytes: new Uint8Array(req.body),
      });
      res.status(201).json(saved);
    } catch (error) {
      if (error instanceof StoreDocumentRefused) {
        const status = error.reason === "documents.tooMany" ? 429 : error.reason === "documents.notFound" ? 404 : error.reason === "storeDocs.unavailable" ? 503 : 400;
        res.status(status).json({ error: error.reason });
        return;
      }
      console.error(`[store documents] upload failed: ${describeError(error)}`);
      res.status(500).json({ error: "documents.failed" });
    }
  });

  /**
   * One store document, to NetLet or to the owner of the store it belongs
   * to, and always as a download — `attachment`, `nosniff` and a sandbox.
   * Anybody else, a file kept for NetLet alone and a number that names
   * nothing all get the same 404.
   */
  app.get("/api/vendors/documents/:id", async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      const id = Number(req.params.id);
      const vendorId = user && /^\d{1,9}$/.test(req.params.id) ? await storeOfDocument(id) : null;
      const found = user && vendorId !== null ? await readStoreDocument(await resolveActor(user, vendorId), id) : null;
      if (!found) { res.status(404).type("text/plain").send("Not found"); return; }
      const ascii = found.fileName.replace(/[^\x20-\x7e]/g, "_").replace(/["\\]/g, "_");
      res.set({
        "Content-Type": found.contentType,
        "Content-Length": String(found.bytes.length),
        "Content-Disposition": `attachment; filename="${ascii}"; filename*=UTF-8''${encodeURIComponent(found.fileName)}`,
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
        "Cache-Control": "private, no-store",
      });
      res.end(Buffer.from(found.bytes));
    } catch (error) {
      console.error(`[store documents] read failed: ${describeError(error)}`);
      res.status(503).type("text/plain").send("Unavailable");
    }
  });

  /**
   * A product's catalogue (`Shared/inventory/productCatalogues.ts`), in parts:
   * a Vercel function takes at most about 4.5 MB in a body, so the first part
   * makes the row and names the whole file's size, its name and its titles in
   * headers (the words URI-encoded), and each part after it names where it
   * starts. The store documents' reasons hold — no HTML form can send these
   * body types, the cookie is Lax, the bytes decide what the file is — and
   * who may add to which product is the service's question.
   */
  const catalogueBody = express.raw({ type: ["application/pdf", "application/octet-stream"], limit: "3000kb" });
  const catalogueParts = (req: express.Request, res: express.Response, next: express.NextFunction) => catalogueBody(req, res, error => {
    if (error) { res.status(413).json({ error: "catalogue.tooLarge" }); return; }
    next();
  });
  const catalogueRefusal = (res: express.Response, error: unknown, what: string) => {
    if (error instanceof CatalogueRefused) { res.status(catalogueRefusalStatus(error.reason)).json({ error: error.reason }); return; }
    console.error(`[catalogues] ${what} failed: ${describeError(error)}`);
    res.status(500).json({ error: "catalogue.failed" });
  };
  app.post("/api/products/:productId/catalogues", catalogueParts, async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "catalogue.notFound" }); return; }
      if (!/^\d{1,9}$/.test(req.params.productId)) { res.status(404).json({ error: "catalogue.notFound" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "catalogue.notPdf" }); return; }
      const productId = Number(req.params.productId);
      const actor = await resolveActor(user, (await storeOfProduct(productId)) ?? undefined);
      const words = (name: string) => {
        try { return decodeURIComponent(String(req.headers[name] ?? "")) || null; } catch { return null; }
      };
      const size = String(req.headers["x-netlet-size"] ?? "");
      const progress = await startCatalogueUpload(actor, productId, {
        sizeBytes: /^\d{1,9}$/.test(size) ? Number(size) : 0,
        fileName: words("x-netlet-file-name"),
        title: words("x-netlet-title"),
        titleAr: words("x-netlet-title-ar"),
        declaredType: req.headers["content-type"] ?? "",
        bytes: new Uint8Array(req.body),
      });
      res.status(201).json(progress);
    } catch (error) {
      catalogueRefusal(res, error, "upload");
    }
  });
  app.post("/api/catalogues/:id/parts", catalogueParts, async (req, res) => {
    try {
      const user = await authenticateRequest(req).catch(() => null);
      if (!user) { res.status(401).json({ error: "catalogue.notFound" }); return; }
      if (!/^\d{1,9}$/.test(req.params.id)) { res.status(404).json({ error: "catalogue.notFound" }); return; }
      if (!Buffer.isBuffer(req.body)) { res.status(415).json({ error: "catalogue.partMismatch" }); return; }
      const id = Number(req.params.id);
      const offset = String(req.headers["x-netlet-offset"] ?? "");
      if (!/^\d{1,9}$/.test(offset)) { res.status(400).json({ error: "catalogue.partMismatch" }); return; }
      const actor = await resolveActor(user, (await storeOfCatalogue(id)) ?? undefined);
      res.json(await appendCataloguePart(actor, id, { offset: Number(offset), bytes: new Uint8Array(req.body) }));
    } catch (error) {
      catalogueRefusal(res, error, "part");
    }
  });

  /**
   * One catalogue: in the browser's own PDF viewer (`inline`), or to keep
   * (`?download=1`), or one part of it (`?part=N`) for a file too large to be
   * handed over whole. A live one on a product the shop shows is anybody's,
   * kept five minutes by a cache; any other only the product's store's and
   * NetLet's, never kept. The page's CSP is left off this answer, since it
   * forbids the plugins a browser draws a PDF with; `nosniff` and the bytes
   * being checked as a PDF on the way in are what keep it a PDF.
   */
  app.get("/api/catalogues/:id", async (req, res) => {
    try {
      if (!/^\d{1,9}$/.test(req.params.id)) { res.status(404).type("text/plain").send("Not found"); return; }
      const id = Number(req.params.id);
      const partText = typeof req.query.part === "string" ? req.query.part : null;
      if (partText !== null && !/^\d{1,3}$/.test(partText)) { res.status(404).type("text/plain").send("Not found"); return; }
      const user = await authenticateRequest(req).catch(() => null);
      const vendorId = user ? await storeOfCatalogue(id) : null;
      const actor = user ? await resolveActor(user, vendorId ?? undefined) : null;
      const found = await readCatalogue(actor, id, partText === null ? null : Number(partText));
      if (!found) { res.status(404).type("text/plain").send("Not found"); return; }
      const ascii = found.fileName.replace(/[^\x20-\x7e]/g, "_").replace(/["\\]/g, "_");
      res.removeHeader("Content-Security-Policy");
      res.set({
        "Content-Type": partText === null ? "application/pdf" : "application/octet-stream",
        "Content-Length": String(found.bytes.length),
        "X-Content-Type-Options": "nosniff",
        "X-NetLet-Size": String(found.sizeBytes),
        "Cache-Control": found.public ? "public, max-age=300, s-maxage=300" : "private, no-store",
        ...(partText === null
          ? { "Content-Disposition": `${req.query.download === "1" ? "attachment" : "inline"}; filename="${ascii}"; filename*=UTF-8''${encodeURIComponent(found.fileName)}` }
          : {}),
      });
      /* Written a megabyte at a time, so a platform that streams an answer
         never holds the whole file at once. */
      const bytes = Buffer.from(found.bytes);
      for (let at = 0; at < bytes.length; at += 1024 * 1024) res.write(bytes.subarray(at, at + 1024 * 1024));
      res.end();
    } catch (error) {
      console.error(`[catalogues] read failed: ${describeError(error)}`);
      res.status(503).type("text/plain").send("Unavailable");
    }
  });

  /** A stored photo, cached for a year: an id is never reused for different bytes. */
  app.get("/media/:file", async (req, res) => {
    try {
      const found = await readMedia(req.params.file);
      if (!found) { res.status(404).type("text/plain").send("Not found"); return; }
      res.set({
        "Content-Type": found.contentType,
        /* A year in the browser, and a day in Vercel's CDN (`s-maxage`, which
           is the only thing it reads): without it every new visitor's photos
           were read out of Postgres by the function. A day, not a year, so a
           photo taken back — a review's, a deleted product's — stops being
           served within one. */
        "Cache-Control": "public, max-age=31536000, s-maxage=86400, immutable",
        "Content-Length": String(found.bytes.length),
      });
      res.end(Buffer.from(found.bytes));
    } catch (error) {
      console.error(`[media] read failed: ${describeError(error)}`);
      res.status(503).type("text/plain").send("Unavailable");
    }
  });

  /**
   * The scheduler's door (3.1.19): place every standing order that has come
   * due. Vercel Cron calls it daily with `Authorization: Bearer $CRON_SECRET`;
   * anything else gets the same 404 an unknown path does, so the endpoint does
   * not confirm it exists. Unset secret, unset feature — the rule every value
   * in `.env.example` follows.
   */
  /* Whether a request carries the scheduler's secret. */
  const fromScheduler = (req: express.Request): boolean => {
    const expected = Buffer.from(ENV.cronSecret);
    const offered = Buffer.from((req.headers.authorization ?? "").replace(/^Bearer\s+/i, ""));
    /* Lengths in bytes, not characters: `timingSafeEqual` throws on buffers of
       different sizes, and a header as many characters long as the secret in
       wider ones reached it — an unhandled rejection in an Express 4 handler,
       which hung the request and could take the process with it. */
    return expected.length > 0 && offered.length === expected.length
      && timingSafeEqual(offered, expected);
  };

  app.get("/api/cron/subscriptions", async (req, res) => {
    if (!fromScheduler(req)) {
      res.status(404).type("text/plain").send("Not found");
      return;
    }
    try {
      const standing = await runDueSubscriptions();
      /* Vercel's one daily call is also auto purchase's backstop: a plan whose
         hour came while the hourly scheduler was not calling is placed here,
         once, rather than never. */
      const auto = await runDueAutoPurchases();
      res.json({ ...standing, autoPurchase: auto, unpaid: await sweepUnpaid(new Date(), 200, true) });
    } catch (error) {
      console.error(`[cron] subscriptions failed: ${describeError(error)}`);
      res.status(500).json({ error: "run failed" });
    }
  });

  /**
   * Auto purchase's hour (migration 0095): place every plan whose hour has
   * come. The AI gateway's Cloudflare Worker calls it a few minutes past
   * every hour with the same secret (`NETLET_CRON_SECRET` there), because
   * Vercel's own scheduler runs once a day on this plan. Each call is noted,
   * so the features page can say whether it is calling.
   */
  app.get("/api/cron/auto-purchase", async (req, res) => {
    if (!fromScheduler(req)) {
      res.status(404).type("text/plain").send("Not found");
      return;
    }
    try {
      const placed = await runDueAutoPurchases(new Date(), 200, { tick: true });
      /* Orders nobody paid for, in an hour with no shopper to notice them. */
      res.json({ ...placed, unpaid: await sweepUnpaid(new Date(), 200, true) });
    } catch (error) {
      console.error(`[cron] auto purchase failed: ${describeError(error)}`);
      res.status(500).json({ error: "run failed" });
    }
  });

  /**
   * The inbox's daily round: a reminder for each basket an account left
   * (3.1.17), and another try at any email that did not go. The same door
   * and the same secret as the standing orders.
   */
  app.get("/api/cron/notifications", async (req, res) => {
    if (!fromScheduler(req)) {
      res.status(404).type("text/plain").send("Not found");
      return;
    }
    try {
      const reminded = await remindAbandonedBags();
      const emails = await sendDueEmails(200);
      res.json({ reminded, ...emails });
    } catch (error) {
      console.error(`[cron] notifications failed: ${describeError(error)}`);
      res.status(500).json({ error: "run failed" });
    }
  });

  /**
   * A MapKit JS token for Apple's map in the pin picker (3.2.7), signed here
   * so Apple's private key never reaches a browser. Bound to the origin that
   * asked, and half an hour long. 404 while Apple's map is off — the same
   * answer an unknown path gets.
   */
  app.get("/api/maps/apple-token", apiRateLimit, async (req, res) => {
    try {
      const token = await appleMapToken(`${req.protocol}://${req.get("host")}`);
      if (!token) {
        res.status(404).type("text/plain").send("Not found");
        return;
      }
      res.set("Cache-Control", "private, no-store").type("text/plain").send(token);
    } catch (error) {
      console.error(`[maps] could not sign an Apple Maps token: ${describeError(error)}`);
      res.status(500).type("text/plain").send("Token unavailable");
    }
  });

  /* By the procedures a request names, not its path: see `credentialCeilings`. */
  app.use("/api/trpc", credentialCeilings);
  app.use("/api/trpc", apiRateLimit);
  /* Orders whose fifteen minutes ran out are let go by whoever is shopping:
     at most once a minute an instance, after the answer, and the instance kept
     awake for it. */
  app.use("/api/trpc", (_req, res, next) => {
    const swept = new Promise<unknown>(done => res.once("close", () => done(sweepSoon())));
    if (process.env.VERCEL) waitUntil(swept);
    next();
  });
  /**
   * Server errors are logged, not just returned.
   *
   * tRPC catches a thrown error and answers 500 with a sanitised message, so
   * without this the platform log records an empty line and the real cause —
   * a Postgres failure, a bad credential — is visible nowhere. That turns any
   * production problem into a guessing game, which is exactly how this cost a
   * day.
   *
   * INTERNAL_SERVER_ERROR only: a 403 or a NOT_FOUND is the system working,
   * and logging those would bury the ones that are not.
   */
  app.use(
    "/api/trpc",
    createExpressMiddleware({
      router: appRouter,
      createContext,
      /* No page batches more than fifty calls (the site's links and the app's
         reads both stop there), and a longer batch is only a way to make one
         request do a great deal of work. */
      maxBatchSize: 50,
      onError({ error, path, type }) {
        if (error.code !== "INTERNAL_SERVER_ERROR") return;
        console.error(`[trpc] ${type} ${path ?? "<no path>"} failed: ${describeError(error)}`);
      },
    }),
  );

  return app;
}
