import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { readFileSync } from "node:fs";
import { config as loadDotenv } from "dotenv";
import path from "node:path";
import { defineConfig, type Plugin } from "vite";
import type { Rollup } from "vite";
import { routeTable, routesFromApp } from "./build/routePreloads";
import { portalDomain } from "../../Shared/portal";

/** The website's own folder, and the repository round it (`.env`, `Shared/`, `dist/`). */
const WEB = import.meta.dirname;
const ROOT = path.resolve(WEB, "..", "..");

/**
 * Each shopping address's code, fetched the moment the page arrives rather
 * than once the app has started (`Frontend/Web/build/routePreloads.ts` says
 * why). The build writes the table into the page as data, and
 * `public/route-preload.js` — a file, because the CSP allows no inline script
 * — preloads the one row the address matches. It replaced preloading the
 * product and department pages on every visit, which had every page download
 * two pages it was not.
 */
function routePreloads(): Plugin {
  let base = "/";
  return {
    name: "netlet-route-preloads",
    configResolved(config) { base = config.base; },
    transformIndexHtml: {
      order: "post",
      handler(_html, context) {
        const bundle = context.bundle as Rollup.OutputBundle | undefined;
        if (!bundle) return [];
        const chunks = Object.values(bundle).filter((item): item is Rollup.OutputChunk => item.type === "chunk");
        const routes = routesFromApp(readFileSync(path.resolve(WEB, "src", "App.tsx"), "utf8"));
        /* `lazyPage` fetches the shop's later words beside every page, so
           every page preloads them too. */
        const { table, unplaced } = routeTable(routes, chunks, base, ["/Shared/i18n/laterMessages.ts"]);
        if (unplaced.length) console.warn(`[route preloads] no chunk found for ${unplaced.join(", ")}`);
        return [
          /* `portal` is the domain the portals hang from (`Shared/portal.ts`), so
             the preloader reads `admin.netlet.net/orders` as the app's
             `/admin/orders`; null while the move is off. */
          { tag: "script", attrs: { type: "application/json", id: "netlet-routes" }, children: JSON.stringify({ ...table, portal: portalDomain(process.env.PORTAL_DOMAIN) }).replace(/</g, "\\u003c"), injectTo: "head-prepend" as const },
          { tag: "script", attrs: { src: `${base}route-preload.js`, async: true }, injectTo: "head-prepend" as const },
        ];
      },
    },
  };
}

/**
 * NetLet build configuration.
 *
 * Deliberately plain: the Manus editor runtime, its JSX source-location
 * annotator and its debug collector all used to sit in this pipeline, inlining
 * a second copy of React into every production page. None of them are here now.
 */
/*
 * The page's Content-Security-Policy, written into the built index.html as a
 * `<meta http-equiv>`: Vercel's CDN serves that file itself for every page the
 * function does not answer (the home page, checkout, the account, sign-in and
 * every portal page), and sent it with no policy at all.
 * `Backend/src/core/contentSecurity.ts` says why, and is where the policy is
 * made — the same function the server's helmet header reads, from the same
 * settings. Those are read from the environment when the page is built, which
 * on Vercel is the project's own; on a laptop `.env` is read first, as the
 * server reads it, so a local production build matches the local server.
 * Imported only here, after the settings are in place, because the policy's
 * module reads them as it loads. Builds only: the dev server sends no policy.
 */
function pagePolicy(): Plugin {
  return {
    name: "netlet-page-policy",
    apply: "build",
    transformIndexHtml: {
      order: "post",
      async handler(html) {
        loadDotenv({ path: path.resolve(ROOT, ".env"), quiet: true });
        const { metaPolicy, withPolicyMeta } = await import("../../Backend/src/core/contentSecurity");
        return withPolicyMeta(html, metaPolicy());
      },
    },
  };
}

export default defineConfig({
  // Sub-directory deployments (GitHub Pages serves from `/<repo-name>/`) set
  // VITE_BASE_PATH at build time. Unset — dev, and the Express server build —
  // keeps the app at the domain root.
  base: process.env.VITE_BASE_PATH || "/",
  plugins: [react(), tailwindcss(), routePreloads(), pagePolicy()],
  resolve: {
    alias: {
      "@": path.resolve(WEB, "src"),
      "@shared": path.resolve(ROOT, "Shared"),
    },
  },
  envDir: ROOT,
  // `PORTAL_DOMAIN` is the server's setting and the page's too: one value in
  // Vercel moves the portal to its own addresses (`Shared/portal.ts`).
  envPrefix: ["VITE_", "PORTAL_DOMAIN"],
  root: WEB,
  publicDir: path.resolve(WEB, "public"),
  build: {
    outDir: path.resolve(ROOT, "dist", "public"),
    emptyOutDir: true,
    rollupOptions: {
      output: {
        // React and the data layer change far less often than the storefront
        // does, so they are split into their own chunks: a deploy that only
        // touches NetLet code leaves them cached in every returning browser.
        // `react-dom/client` is named too: the package name alone matched only
        // `react-dom`'s small entry, so the renderer — the largest thing any
        // page downloads — sat in the main chunk and was fetched again after
        // every deploy. Its scheduler follows it in.
        manualChunks: {
          react: ["react", "react-dom", "react-dom/client"],
          data: ["@tanstack/react-query", "@trpc/client", "@trpc/react-query", "superjson"],
        },
      },
    },
  },
  server: {
    host: true,
    fs: {
      strict: true,
      deny: ["**/.*"],
    },
  },
});
