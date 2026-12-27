/**
 * The origin to write into `robots.txt` and `sitemap.xml`.
 *
 * `SITE_URL` wins where a canonical host has been decided — a site reachable
 * on both a Vercel domain and a custom one should name the custom one in every
 * sitemap, not whichever host the crawler happened to use. Unset, the request's
 * own host is right far more often than any value hard-coded at build time.
 *
 * `x-forwarded-proto` is trusted only because `applySecurity` sets
 * `trust proxy` to exactly one hop, so it is the tunnel or the platform
 * speaking, not the client.
 */
export function siteOrigin(req: { protocol: string; get(name: string): string | undefined }): string {
  const configured = process.env.SITE_URL?.trim();
  if (configured) return configured.replace(/\/+$/, "");
  return `${req.protocol}://${req.get("host") ?? "localhost"}`;
}
