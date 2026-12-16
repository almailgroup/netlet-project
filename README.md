# NetLet

A Kuwait-first marketplace: one storefront, many vendors, English and Arabic.

React 19 + Vite on the client, Express + tRPC on the server, Postgres
(Supabase) for the catalog, the cart and accounts, and Supabase Auth for the
passwords — so a registration appears under Authentication in the same project.
Vercel runs it.

## Getting started

```bash
pnpm install
pnpm setup:env        # writes .env from .env.example
pnpm preflight        # says, by name, what is still unset
pnpm db:push          # schema
pnpm db:seed          # departments and the house vendor — no invented catalog
pnpm dev              # http://localhost:3000
```

Nothing throws at boot on a missing value: an unset variable turns a feature
off rather than preventing startup, so `pnpm dev` works before any of the
third-party accounts exist. `pnpm preflight` is what tells you which features
are currently dark.

Setting up a database from the Supabase dashboard with nothing installed
locally: paste `docs/supabase-bootstrap.sql`. It is idempotent, so the answer
to "my database is behind" is always to run it again.

## Checks

```bash
pnpm check     # tsc --noEmit
pnpm test      # vitest — data-layer tests run a real Postgres via PGlite
pnpm build     # client bundle + server bundle
pnpm smoke     # serves the Vercel function with no node_modules in reach
```

CI runs all four on every push. The fourth is the one the others cannot
replace: `check`, `test` and `build` all resolve imports more generously than
plain Node does, and all three have passed green on a function that could not
boot.

## Layout

Everything lives in a folder by what it is for; the root holds only what a
tool insists on finding there.

```
Frontend/
  Web/                 React app — Vite, wouter, Tailwind v4
    src/pages/         one file per route, admin/ for the portal
    src/components/    the views a page is built from; admin/ and browse/ have several
    src/hooks/         state a view reads: useAuth, useAIChat, useCatalog…
    src/contexts/      app-wide state: the cart, the customer
    src/lib/           services and utilities: the tRPC client, storage, formatting
    src/assets/        pictures and sounds the build fingerprints
    public/            files served as they are
    build/             the build's own code: each page's preload table
    patches/           the one patch on a dependency (wouter)
    vite.config.ts     the website's build
  iOS/                 the native iPhone app — SwiftUI, MVVM; see Frontend/iOS/README.md
    NetLet/            Models, Services, ViewModels, Views, Utilities, Resources
    NetLetShared/      what the app and its widgets both draw
    NetLetWidgets/     the home screen widgets and the Lock Screen order
    NetLetTests/       unit tests, NetLetUITests/ the UI tests, run on macOS by CI
    scripts/           exports Shared/ to the app, and the Swift source checks
  Android/             the native Android app — Kotlin, Jetpack Compose; see Frontend/Android/README.md
Backend/
  src/core/            configuration and infrastructure: app, auth, env, security, tRPC, entry points
  src/routes/          the API — one tRPC router per surface; index.ts is the app router
  src/services/        the data layer — inventory, orders, catalog, profile — with its tests
  database/            the models (schema.ts), the migrations and drizzle.config.ts
  gateway/             the AI gateway, a Cloudflare Worker deployed on its own
  scripts/             setup, seed, preflight, bootstrap and smoke
Shared/                imported by both sides, and pure
  commerce/            the Product shape, browse logic, order arithmetic
  inventory/           permissions, commission, vendor health
  i18n/                one dictionary, English and Arabic
  auth/                password rules, rate-limit policy
  ai/                  the AI gateway's contract: tokens, requests, the stream
api/                   the Vercel entry point — a two-line stub over the bundled function
docs/                  setup guides, the database files to paste, the requirements and the changelog
.github/workflows/     CI, the iPhone and Android builds, TestFlight, and the live checks
.claude/skills/        the skills Claude Code uses on this repository
```

What stays at the root, and why each must:

| File | Why it is at the root |
|---|---|
| `package.json`, `pnpm-lock.yaml` | pnpm installs from the folder that holds them |
| `vercel.json`, `api/` | Vercel only looks for them at the project root |
| `tsconfig.json` | one type check across all three folders; editors find it by walking up |
| `vitest.config.ts` | one test run across all three folders |
| `.env.example` | `pnpm setup:env` writes `.env` beside it, where the server reads it |
| `.gitignore`, `README.md`, `CLAUDE.md` | Git, GitHub and Claude Code read them there |

**`Shared/` is pure on purpose.** Permissions, commission, the order
arithmetic, the password floor — each decides something that costs money or
access, and a rule you can only exercise by running the whole stack is a rule
nobody checks. The server imports the same function the client does, so the UI
cannot offer what the API refuses.

**Guards sit beside the query they protect**, in the data layer, not in the
router alone. A router-level check is one that a second caller added later
skips silently.

## Documentation

| | |
|---|---|
| [`docs/VERCEL.md`](docs/VERCEL.md) | Deploying — the supported target |
| [`docs/SUPABASE.md`](docs/SUPABASE.md) | Database setup |
| [`docs/SUPABASE-AUTH.md`](docs/SUPABASE-AUTH.md) | Authentication setup — where registered accounts live |
| [`docs/SELF-HOSTING.md`](docs/SELF-HOSTING.md) | Running it on your own hardware |
| [`Backend/gateway/README.md`](Backend/gateway/README.md) | The AI gateway — the Cloudflare Worker every Gemini call goes through |
| [`Frontend/iOS/README.md`](Frontend/iOS/README.md) | The iOS app — running it, its demo mode, and what it copies from `Shared/` |
| [`Frontend/Android/README.md`](Frontend/Android/README.md) | The Android app — building it, its tests, and what it reads from the iPhone app's exports |
| [`docs/MAPS.md`](docs/MAPS.md) | The Google and Apple map keys |
| [`docs/ANDROID-SIGNING.md`](docs/ANDROID-SIGNING.md) | The Android app's signing key |
| [`docs/Netlet-Requirements.pdf`](docs/Netlet-Requirements.pdf) | What was asked for — the owner's requirements document (11 August 2026) |
| [`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md) | Each of those requirements against the code |
| [`CLAUDE.md`](CLAUDE.md) | Why the code is the way it is — read this before changing it |
| [`docs/CHANGELOG.md`](docs/CHANGELOG.md) | What changed, round by round |

`CLAUDE.md` is the architecture document. It records the decisions and, more
usefully, the ones that were wrong the first time.

## Status

The storefront, the catalog, the vendor model, the admin portal and accounts
all work against a real database. **Nothing can be bought yet**: orders exist,
payments do not, so checkout stops at an order in `pending_payment`. That is
the current phase of work rather than an oversight — an order has to exist
before a payment can reference it.
