/**
 * The page's Content-Security-Policy, in one place for both ways a page reaches
 * a browser.
 *
 * **The server answers few pages.** On Vercel a product, a department, a store,
 * Categories and a guide are written by the function, which sends this policy
 * as a header through helmet (`security.ts`). Every other page — the home page,
 * checkout, the account, sign-in, and the whole of admin, vendor and delivery
 * — is the built `index.html`, which Vercel's CDN serves itself, so it carried
 * no policy at all: measured on the live site, admin.netlet.net and /checkout
 * answered with no CSP and no X-Frame-Options while /products/x had both. Any
 * site could frame the admin portal, and nothing limited where a script could
 * come from. Now the build writes the same policy into the page as a
 * `<meta http-equiv>` (`policyMeta`, by `Frontend/Web/vite.config.ts`) and
 * `vercel.json` sends what a meta cannot carry, framing above all
 * (`vercelHeaders.test.ts`). The build reads the same settings the function
 * does, which Vercel gives both from the project, so the two cannot differ.
 */
import { ENV } from "./env.js";
import { MAP_TILE_ORIGIN } from "../../../Shared/commerce/geo.js";
import { gatewayConfigured, gatewayOrigin } from "./aiGateway.js";

/**
 * Sources the storefront legitimately loads from.
 *
 * Kept explicit rather than permissive: the point of a CSP is that anything
 * not listed cannot run, so a script injected through a product title or a
 * review has nowhere to phone home. `'unsafe-inline'` is present for styles
 * only — React sets element styles directly for the gallery lens and the
 * card fade, and there is no nonce plumbing on a static index.html.
 */
/*
 * Google's "I'm not a robot" box on Create account, only while it is
 * configured: the script that draws it, and the frame it is drawn in. Unset, the
 * policy names nothing of Google's.
 */
const CAPTCHA_SCRIPTS = ENV.recaptchaSiteKey && ENV.recaptchaSecretKey
  ? ["https://www.google.com/recaptcha/", "https://www.gstatic.com/recaptcha/"]
  : [];
const CAPTCHA_FRAMES = CAPTCHA_SCRIPTS.length ? ["https://www.google.com/recaptcha/", "https://recaptcha.google.com/recaptcha/"] : [];

/*
 * Sign in with Apple on the website, only while a Services ID is set: Apple's
 * own script, and the page it opens. The page is a popup that hands the answer
 * back to this window, which needs the opener kept — see the opener policy
 * below.
 */
export const APPLE_WEB_SIGN_IN = Boolean(ENV.appleSigninServicesId);
const APPLE_SIGN_IN_SCRIPTS = APPLE_WEB_SIGN_IN ? ["https://appleid.cdn-apple.com"] : [];
const APPLE_SIGN_IN_FRAMES = APPLE_WEB_SIGN_IN ? ["https://appleid.apple.com"] : [];
/* Sign in with Google on the website is a popup onto Google's own page, which
   hands the token back to `/google-return.html` on this origin — nothing of
   Google's runs in this page, so the policy names nothing of Google's. */
export const GOOGLE_WEB_SIGN_IN = Boolean(ENV.googleSigninWebClientId);

/*
 * The pin picker's two maps (3.2.7), each only while its keys are set — the
 * hosts Google and Apple publish for their map scripts, tiles and data. Both
 * draw tiles in workers built from blobs.
 */
const GOOGLE_MAPS = Boolean(ENV.googleMapsKey);
const APPLE_MAPS = Boolean(ENV.appleMapkitToken || (ENV.appleMapkitTeamId && ENV.appleMapkitKeyId && ENV.appleMapkitPrivateKey));
const MAP_SCRIPTS = [
  ...(GOOGLE_MAPS ? ["https://*.googleapis.com", "https://*.gstatic.com", "https://*.google.com", "https://*.ggpht.com", "https://*.googleusercontent.com"] : []),
  ...(APPLE_MAPS ? ["https://cdn.apple-mapkit.com"] : []),
];
const MAP_CONNECT = [
  ...(GOOGLE_MAPS ? ["https://*.googleapis.com", "https://*.google.com", "https://*.gstatic.com"] : []),
  ...(APPLE_MAPS ? ["https://*.apple-mapkit.com", "https://*.ls.apple.com"] : []),
];
const MAP_IMAGES = [
  ...(GOOGLE_MAPS ? ["https://*.googleapis.com", "https://*.gstatic.com", "https://*.google.com", "https://*.googleusercontent.com"] : []),
  ...(APPLE_MAPS ? ["https://*.apple-mapkit.com", "https://*.ls.apple.com"] : []),
];
const MAP_FRAMES = GOOGLE_MAPS ? ["https://*.google.com"] : [];

/* The AI gateway (`Backend/gateway/`), which the browser streams the
   assistant's answers from — only while it is configured. */
const AI_GATEWAY = gatewayConfigured() ? [gatewayOrigin()!] : [];
const MAP_WORKERS = GOOGLE_MAPS || APPLE_MAPS ? ["blob:"] : [];

export const CONTENT_SECURITY_POLICY = {
  defaultSrc: ["'self'"],
  scriptSrc: ["'self'", ...CAPTCHA_SCRIPTS, ...MAP_SCRIPTS, ...APPLE_SIGN_IN_SCRIPTS],
  frameSrc: ["'self'", ...CAPTCHA_FRAMES, ...MAP_FRAMES, ...APPLE_SIGN_IN_FRAMES],
  workerSrc: ["'self'", ...MAP_WORKERS],
  styleSrc: ["'self'", "'unsafe-inline'", "https://fonts.googleapis.com"],
  fontSrc: ["'self'", "https://fonts.gstatic.com", "data:"],
  // Product imagery: whatever MEDIA_HOST names, or any https origin while
  // that is unset — see ENV.mediaHost. The demo catalog draws its own
  // artwork as inline SVG data URIs.
  // The map picker's tiles (3.2.7) come from one named host, which has to be
  // listed once MEDIA_HOST narrows the rest.
  imgSrc: ["'self'", "data:", "blob:", ...(ENV.mediaHost ? [ENV.mediaHost, MAP_TILE_ORIGIN, ...MAP_IMAGES] : ["https:"])],
  // The catalog, the cart and checkout are all NetLet's own API; off-origin
  // is only the maps and the AI gateway, each while it is configured.
  connectSrc: ["'self'", ...MAP_CONNECT, ...AI_GATEWAY, ...APPLE_SIGN_IN_FRAMES],
  formAction: ["'self'"],
  frameAncestors: ["'none'"],
  objectSrc: ["'none'"],
  scriptSrcAttr: ["'none'"],
  baseUri: ["'self'"],
  upgradeInsecureRequests: [],
} as const;

/** What a policy directive is called in the header: `scriptSrcAttr` → `script-src-attr`. */
function directiveName(key: string): string {
  return key.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`);
}

/**
 * The policy as a header value, directives in the object's order. A directive
 * with no values (`upgrade-insecure-requests`) is its name alone.
 */
export function policyText(
  policy: Record<string, readonly string[]> = CONTENT_SECURITY_POLICY,
  leaveOut: readonly string[] = [],
): string {
  return Object.entries(policy)
    .filter(([key]) => !leaveOut.includes(directiveName(key)))
    .map(([key, values]) => [directiveName(key), ...values].join(" "))
    .join("; ");
}

/**
 * Directives a `<meta http-equiv>` policy may not carry: a browser ignores them
 * there and says so in the console. Framing goes in a response header instead
 * (`vercel.json`, and helmet on the function's answers).
 */
export const HEADER_ONLY_DIRECTIVES = ["frame-ancestors", "report-uri", "report-to", "sandbox"] as const;

/** The policy for the page's own `<meta http-equiv="Content-Security-Policy">`. */
export function metaPolicy(policy: Record<string, readonly string[]> = CONTENT_SECURITY_POLICY): string {
  return policyText(policy, HEADER_ONLY_DIRECTIVES);
}

/**
 * Puts the policy first in the page's head, after the charset, which has to
 * stay in the first bytes: a policy takes effect only for what comes after it,
 * and the build prepends its own scripts to the head. HTML-escaped, though a
 * policy holds no quote or angle bracket a setting could put there.
 */
export function withPolicyMeta(html: string, policy: string): string {
  const escaped = policy.replace(/&/g, "&amp;").replace(/"/g, "&quot;").replace(/</g, "&lt;");
  const charset = /<meta charset="[^"]*"\s*\/?>\s*/i;
  const found = html.match(charset);
  const withoutCharset = found ? html.replace(charset, "") : html;
  const head = `<head>\n    ${found ? found[0].trim() : '<meta charset="UTF-8" />'}\n    <meta http-equiv="Content-Security-Policy" content="${escaped}" />`;
  if (!/<head>/i.test(withoutCharset)) throw new Error("The page has no <head> to put its policy in.");
  return withoutCharset.replace(/<head>/i, head);
}

/**
 * What a page may ask of the device. The first list is what NetLet uses or will
 * — the camera reads the code at the door, the microphone is voice search, the
 * location a pin on the map and a driver's position, payment the phone's own
 * wallet — and only its own pages may ask, never something drawn inside one.
 * The rest NetLet never asks for, so nothing running in a page may either: a
 * script that got in could not turn on a sensor or reach a device plugged in.
 */
const DEVICE_OWN = ["autoplay", "camera", "fullscreen", "geolocation", "microphone", "payment"];
const DEVICE_OFF = [
  "accelerometer", "browsing-topics", "display-capture", "gyroscope", "hid", "idle-detection",
  "local-fonts", "magnetometer", "midi", "screen-wake-lock", "serial", "usb", "window-management", "xr-spatial-tracking",
];

/** The `Permissions-Policy` header, on the function's answers and on every page `vercel.json` serves. */
export const PERMISSIONS_POLICY = [...DEVICE_OWN.map(name => `${name}=(self)`), ...DEVICE_OFF.map(name => `${name}=()`)].join(", ");

/** https only, for two years, on every address under the domain (helmet's shape). */
export const STRICT_TRANSPORT = { maxAge: 63_072_000, includeSubDomains: true };
/** The same as the header's own words, for `vercel.json`. */
export const STRICT_TRANSPORT_HEADER = `max-age=${STRICT_TRANSPORT.maxAge}; includeSubDomains`;
