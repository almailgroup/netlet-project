# Security at NetLet

How to report a problem, what protects shoppers and stores today, and what
to do, in order, when something goes wrong.

## Reporting a problem

Write to **support@netlet.net** with "Security" in the subject: what you
found, where, and how to see it again. Please do not test against other
people's accounts or orders, and give us time to fix it before telling
anyone else. We answer within two working days.

## What is in place

Each of these is described in full in `CLAUDE.md`, beside the code it is.

**Signing in**

- Passwords live in Supabase Auth; NetLet's own session is an httpOnly,
  signed cookie the page's scripts cannot read.
- Every sign-in is a session the account can see and end
  ("Where you're signed in" on Your profile). Signing out ends it for good,
  and a changed password signs every other device out.
- Two-step sign-in with an authenticator app, and ten backup codes.
  Required for NetLet's administrators and team and for a store's owners
  and managers; optional for everyone else.
- NetLet Admin opens only on a device the owner has authorised.
- Failed sign-ins are limited per account and per address, counted in the
  database every server shares. A spike across the shop alerts NetLet's
  administrators.

**Money**

- Tries sent at the same moment are counted one by one, under a lock, so a
  ceiling cannot be passed by sending a hundred guesses together
  (`Backend/src/services/heldTries.ts`).
- Every page says which of the device's abilities it may ask for: the camera,
  microphone and location for NetLet's own pages, and nothing else.
- An order is placed only at the total the shopper was shown, and twice
  pressed it is placed once.
- A store's payout account is changed only by NetLet's staff, who confirm
  with their password or an authenticator code. The store's owners are
  emailed, and payouts to that store wait 72 hours.
- Card numbers never reach NetLet. When the payment gateway is connected,
  the card is typed into the gateway's own fields.

**The site**

- Every page carries a content security policy and refuses to be shown
  inside another site.
- Known-vulnerable libraries are kept at none (`pnpm audit`); Dependabot
  opens a pull request when one appears.
- CodeQL reads the code each week and on every push. The workflows' actions
  are pinned by commit, and each workflow may only read the repository
  unless it says otherwise.
- GitHub's secret scanning and push protection are on, so a key pushed by
  mistake is refused or reported.
- The Supabase Data API is off, so its public key reaches no table.

**The apps**

- The iPhone and Android apps carry no launch switches in a release, keep
  secrets off the clipboard's preview and out of screenshots, and talk only
  to netlet.net over TLS.
- The Android app keeps its session sealed with AES-256-GCM under a key held
  in the phone's Android Keystore, so its storage alone signs nobody in. The
  iPhone keeps it in the system's own cookie store.

## When something goes wrong

Work down this list. Each step is safe to take on its own.

1. **Write down what you know**: the time, what was seen, who saw it. Keep
   screenshots. Do not delete anything yet: it is evidence.
2. **Stop it spreading.**
   - **Sign one person out everywhere**: on their account, "Where you're
     signed in" → Sign out everywhere else (or a full administrator's
     "Reset two-step sign-in" on People, which also signs them out).
   - **Sign everybody out**: paste this into Supabase's SQL editor. Every
     session ends, shoppers' included, and everybody signs in again:

     ```sql
     insert into session_resets (user_id, at) select id, now() from users
       on conflict (user_id) do update set at = excluded.at;
     update user_sessions set ended_at = now() where ended_at is null;
     ```

   - **`JWT_SECRET` itself leaked** (somebody could make their own sign-in
     cookie): in Vercel → Settings → Environment Variables give it a new
     value and redeploy. This signs everybody out too, and stops every
     authenticator app's codes working: backup codes still work, a full
     administrator resets the others on People, and the owner can set
     `TWO_STEP=off` for as long as it takes to set theirs up again.
   - **A leaked Supabase key**: make new keys in Supabase → Project
     Settings → API, and put them in `SUPABASE_ANON_KEY` and
     `SUPABASE_SERVICE_ROLE_KEY`.
   - **Another leaked key** (Resend, Apple, Google, the AI gateway): make a
     new one at its provider and replace it in Vercel or Cloudflare.
3. **Close what is being misused**: switch the feature off on NetLet Admin
   → Features. A switch closes the door without stranding orders already
   under way.
4. **Find out what happened**: NetLet Admin → Audit trail (who changed
   what, and who authorised them), the sign-ins on the Devices page,
   Fraud watch, and Vercel's function logs.
5. **Put things right**: undo what the audit trail shows, and restore data
   from a Supabase backup if any was lost (see Backups).
6. **Tell the people affected.** Kuwait's CITRA data-privacy rules expect
   CITRA and the people whose data was reached to be told of a breach.
   Check the deadline and the wording with your lawyer as soon as you know
   personal data was reached.
7. **Write it up**: what happened, why, and what changed so it cannot
   happen again.

### Locked out

- **The owner lost their phone**: sign in with a backup code. If those are
  gone too, set `TWO_STEP=off` in Vercel, sign in, set two-step up again,
  then remove `TWO_STEP`.
- **The owner cannot reach NetLet Admin from any device**: set
  `ADMIN_DEVICES=off` in Vercel, sign in, authorise the device, then remove
  it.
- **Somebody else lost their phone**: a full administrator presses
  "Reset two-step sign-in" on their row in NetLet Admin → People, after
  checking it is really them.

## Backups

Turn on **Point-in-Time Recovery** in Supabase → Database → Backups, so the
database can be put back to any minute of the last days. Supabase's daily
backups alone can lose up to a day of orders. Once a quarter, restore a
backup into a spare project to check it works.

## Before the payment gateway goes live

The gateway is to be Tahseel. What is already built, so the gateway plugs
into rules that are tested:

- **Paying is limited** (`Shared/commerce/paymentSettlement.ts`): an account
  may start 10 payments an hour, an address 30 across its accounts, and an
  account whose payments failed or were backed out 5 times may start no more
  that hour. A card form is how stolen cards are tested, and this is what
  stops it. Past a ceiling the press says "Too many payments have been
  tried" and suggests cash on delivery.
- **One check settles a payment** (`settlementProblem`): the same gateway and
  payment reference it was started with, the same order, in Kuwaiti dinars,
  for exactly the amount it was started at, and paid. Anything else is
  refused by name and the order stays unpaid.
- **A gateway's notice is checked by its signature first**
  (`Backend/src/core/paymentWebhook.ts`): an HMAC-SHA256 of the body exactly
  as it arrived, compared in constant time, within five minutes where a
  timestamp is signed. Even a notice that passes is only a reason to ask the
  gateway; it never marks an order paid by itself.
- **One paid payment per order** is held by the database (migration 0086's
  unique index), so two notices or two tabs cannot pay an order twice.
- **The order waits, not the store** (migration 0099): an order placed to be
  paid online is seen by nobody until it is paid, holds its goods for 15
  minutes and is then let go. The gateway is asked before it is, and money that
  arrives too late is sent straight back.
- **Only NetLet's server settles a payment**, by asking the gateway with
  NetLet's own key. The shopper coming back and the gateway's notices only say
  which payment to look at, and each notice is recorded once.
- **Refunds are never sent twice**: each has a key of its own, a cancelled
  item's is sent by itself and a returned one's by a person, and both are on
  the audit trail. One with no answer waits for a person rather than being
  asked again.
- **No card number and no raw message from the gateway is ever stored or
  written to the log.**

What waits for Tahseel's developer documents and test keys, all of it in one
file (`Backend/src/core/paymentGateways.ts`):

- Its payment page, where the card or KNET details are typed and never on
  NetLet's, which keeps NetLet's card-security checklist to the shortest one
  (PCI DSS SAQ A).
- How its server answers about a payment, takes a refund, and signs its
  notices, with the notice address given to it:
  `https://netlet.net/api/payments/notice/tahseel`.
- Its name in the privacy policy.
- Test and live keys kept apart, live keys only in Vercel.
- A person who runs penetration tests checks the checkout and the portal
  before launch, and once a year after.
