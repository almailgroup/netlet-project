/**
 * Runtime configuration. Every value is optional at boot — the server starts on
 * an empty environment — so each unset entry disables a feature rather than
 * preventing startup. See .env.example for what each one switches off.
 */
import { NETLET_CONTACT } from "../../../Shared/commerce/contact.js";

export const ENV = {
  /** Signs session cookies. Required before any sign-in can succeed. */
  cookieSecret: process.env.JWT_SECRET ?? "",
  databaseUrl: process.env.DATABASE_URL ?? "",
  /** Address granted the admin role when it registers. */
  ownerEmail: process.env.OWNER_EMAIL ?? "",
  isProduction: process.env.NODE_ENV === "production",
  /**
   * Where product imagery is served from, for the image CSP.
   *
   * Set it to the Cloudflare R2 / CDN host once uploads exist and the policy
   * narrows to that origin. Unset, any https image is allowed, because
   * vendors paste image URLs by hand and a policy that blocks them shows up
   * as products with no pictures and nothing in the log.
   */
  mediaHost: process.env.MEDIA_HOST ?? "",
  /* The AI gateway (`Backend/gateway/`): the Cloudflare Worker that holds
     the Gemini key and answers every model call NetLet makes, from a browser
     or from this server. Its address, and the secret this server signs
     tokens with — the same value the Worker holds. Either unset, or the
     secret under 32 characters, and nothing that uses the gateway is offered
     (`Backend/src/services/aiGateway.ts`). */
  aiGatewayUrl: (process.env.AI_GATEWAY_URL ?? "").trim().replace(/\/+$/, ""),
  aiGatewaySecret: process.env.AI_GATEWAY_SECRET ?? "",
  /* What the scheduler presents to run standing orders (3.1.19). Vercel Cron
     sends it as a bearer token. Unset, the endpoint answers 404 and no
     standing order runs on its own — an administrator can still run them
     from /admin/subscriptions. */
  cronSecret: process.env.CRON_SECRET ?? "",
  /* NetLet's own email (`Backend/src/core/email.ts`), through Resend. Both
     are needed: the API key, and the address mail comes from — on a domain
     verified in Resend, such as "NetLet <hello@netlet.net>". Unset, notices
     still land in the inbox on the site and nothing is emailed or queued. */
  resendApiKey: process.env.RESEND_API_KEY ?? "",
  notifyEmailFrom: process.env.NOTIFY_EMAIL_FROM ?? "",
  /* The site's canonical address, for links that leave the site — an email's
     button. A request knows its own origin; an email sent from the scheduler
     does not. Unset, Vercel's production address is used where there is one. */
  siteUrl: process.env.SITE_URL ?? "",
  /* Supabase Auth, where registered accounts live.
     All three must be set before it is used at all. The anon key is a public
     identifier and is only here rather than under a VITE_ name because the
     password check runs on the server; the service-role key is a full-power
     secret that bypasses row-level security and must never reach the client.
     They are kept as two values rather than one because they go to different
     endpoints — see Backend/src/core/supabaseAuth.ts. */
  supabaseUrl: process.env.SUPABASE_URL ?? "",
  supabaseAnonKey: process.env.SUPABASE_ANON_KEY ?? "",
  supabaseServiceRoleKey: process.env.SUPABASE_SERVICE_ROLE_KEY ?? "",
  /* Who issues NetLet's invoices (3.6.6). Unset, invoices are still issued and
     say plainly that the registration is not recorded — an invoice with a
     blank is better than none. Read when an invoice is issued and frozen into
     it, so changing these later does not rewrite what was already issued. */
  invoiceIssuerName: process.env.INVOICE_ISSUER_NAME ?? "",
  invoiceIssuerNameAr: process.env.INVOICE_ISSUER_NAME_AR ?? "",
  invoiceIssuerLicence: process.env.INVOICE_ISSUER_LICENCE ?? "",
  invoiceIssuerAddress: process.env.INVOICE_ISSUER_ADDRESS ?? "",
  /* NetLet's own WhatsApp and phone for support (3.5.1). Public numbers, and
     unset is no channel: the Help section draws only what is configured. */
  /* The phone, the email and the visiting address default to NetLet's own
     published ones (`NETLET_CONTACT`); a setting replaces one, and an empty
     setting removes it. Malformed is absent, never a link to nobody. */
  supportWhatsapp: process.env.SUPPORT_WHATSAPP ?? "",
  supportPhone: process.env.SUPPORT_PHONE ?? NETLET_CONTACT.phone,
  supportEmail: process.env.SUPPORT_EMAIL ?? NETLET_CONTACT.email,
  supportAddress: process.env.SUPPORT_ADDRESS ?? NETLET_CONTACT.address,
  supportAddressAr: process.env.SUPPORT_ADDRESS_AR ?? (process.env.SUPPORT_ADDRESS === undefined ? NETLET_CONTACT.addressAr : ""),
  social: {
    instagram: process.env.SOCIAL_INSTAGRAM ?? "",
    snapchat: process.env.SOCIAL_SNAPCHAT ?? "",
    tiktok: process.env.SOCIAL_TIKTOK ?? "",
    x: process.env.SOCIAL_X ?? "",
    youtube: process.env.SOCIAL_YOUTUBE ?? "",
    facebook: process.env.SOCIAL_FACEBOOK ?? "",
  },
  /* NetLet's own account, the one payouts leave (3.3.21). Only the ISO 20022
     bank file needs it — the CSV names only the people being paid — so unset
     is that one format unavailable, said on the page. The name falls back to
     the invoice issuer's, which is the same company. */
  payoutFromName: process.env.PAYOUT_FROM_NAME || process.env.INVOICE_ISSUER_NAME || "",
  payoutFromIban: process.env.PAYOUT_FROM_IBAN ?? "",
  payoutFromBic: process.env.PAYOUT_FROM_BIC ?? "",
  /* Google reCAPTCHA v2, the "I'm not a robot" box on Create account. Both
     from google.com/recaptcha/admin. The site key is public — the browser
     needs it to draw the box; the secret is how the server asks Google whether
     the box was really ticked. Unset, the box is not drawn and registration
     does not ask for it — see Backend/src/core/captcha.ts. */
  recaptchaSiteKey: process.env.RECAPTCHA_SITE_KEY ?? "",
  recaptchaSecretKey: process.env.RECAPTCHA_SECRET_KEY ?? "",
  /* The map behind "Drop a pin" (3.2.7). Google's is a browser key — public by
     design, and locked to NetLet's own addresses in the Google Cloud console.
     Apple's is either a ready-made MapKit JS token from the Apple Developer
     site, or the three values the server signs short-lived tokens with; the
     private key never reaches a browser. With neither set the picker falls
     back to OpenStreetMap — see Backend/src/core/maps.ts. */
  googleMapsKey: process.env.GOOGLE_MAPS_API_KEY ?? "",
  appleMapkitToken: process.env.APPLE_MAPKIT_TOKEN ?? "",
  /* Where a dropped pin's address is read (services/placeLookup.ts). Unset,
     OpenStreetMap's public Nominatim, which asks for light use; a shop that
     outgrows it runs its own and names it here. */
  nominatimUrl: process.env.NOMINATIM_URL ?? "",
  appleMapkitTeamId: process.env.APPLE_MAPKIT_TEAM_ID ?? "",
  appleMapkitKeyId: process.env.APPLE_MAPKIT_KEY_ID ?? "",
  appleMapkitPrivateKey: (process.env.APPLE_MAPKIT_PRIVATE_KEY ?? "").replace(/\\n/g, "\n"),
  /* Sign in with Apple (core/appleSignIn.ts). The Services ID is the
     website's client id — public, the page hands it to Apple's own script —
     and unset is no Apple button on the website; the app's button needs only
     Apple switched on in Supabase. The team, key id and the .p8 key's contents
     sign the request that unlinks NetLet from somebody's Apple ID when they
     delete their account; unset, the account is still deleted and the link is
     left for them to remove in their Apple ID settings. */
  appleSigninServicesId: (process.env.APPLE_SIGNIN_SERVICES_ID ?? "").trim(),
  appleSigninTeamId: (process.env.APPLE_SIGNIN_TEAM_ID || process.env.APPLE_MAPKIT_TEAM_ID || "").trim(),
  appleSigninKeyId: (process.env.APPLE_SIGNIN_KEY_ID ?? "").trim(),
  appleSigninPrivateKey: (process.env.APPLE_SIGNIN_PRIVATE_KEY ?? "").replace(/\\n/g, "\n"),
  /* Sign in with Google (core/googleSignIn.ts): the two OAuth client ids from
     Google Cloud's Google Auth Platform → Clients. Public — the page and the
     app hand them to Google — and each unset is no Google button there. Both
     also go in Supabase's Google provider as its Client IDs. */
  googleSigninWebClientId: (process.env.GOOGLE_SIGNIN_WEB_CLIENT_ID ?? "").trim(),
  googleSigninIosClientId: (process.env.GOOGLE_SIGNIN_IOS_CLIENT_ID ?? "").trim(),
  /* The Android client's id (package com.netlet.marketplace and the SHA-1 of
     the key the APK is signed with). The Android app never sends it — it asks
     Google for a token issued to the web client — but Google answers that app
     only once this client exists, so it set is what draws Android's button. */
  googleSigninAndroidClientId: (process.env.GOOGLE_SIGNIN_ANDROID_CLIENT_ID ?? "").trim(),
  /* Signing in with a phone number (core/smsHook.ts, core/sms.ts). The
     secret Supabase shows when its "Send SMS" hook is made, which signs every
     code it hands NetLet to text; unset, the hook answers nobody. SMS_LOG_ONLY
     writes texts to the log instead of sending them — development only, and
     ignored on Vercel's production deployment, where it would offer phone
     sign-in with every code readable by whoever reads the log. */
  smsHookSecret: (process.env.SMS_HOOK_SECRET ?? "").trim(),
  smsLogOnly: process.env.SMS_LOG_ONLY === "true" && process.env.VERCEL_ENV !== "production",
};
