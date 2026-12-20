/**
 * The order confirmation as an email (on the owner's word: "there should be an
 * email sent to the user once they order something from NetLet") — the order's
 * number, what was ordered, the sum, how it is paid and where it goes, with a
 * button to the order.
 *
 * Pure: every word arrives already written in the shopper's language
 * (`services/orderConfirmation.ts` writes them), so this lays them out and
 * escapes them and decides nothing. Tables and inline styles alone, because a
 * mail client drops a stylesheet; one column 600 wide, which a phone shrinks
 * to fit; the Arabic one laid out right to left. A seller's words — a product's
 * name, a store's, a note — take their own direction (`dir="auto"`), the site's
 * rule for anything a merchant typed.
 */
import type { Email } from "./email.js";

export type OrderEmailLine = {
  title: string;
  /** Under the name: the option, how many, who sells it — each its own piece. */
  details: string[];
  /** A line's own code, a pre-order, where it goes — said under the details. */
  notes: string[];
  amount: string;
  /** An https address of the product's photo, or nothing. */
  photo: string | null;
};

export type OrderEmailRow = { label: string; value: string; strong?: boolean };

export type OrderEmailInput = {
  to: string;
  arabic: boolean;
  subject: string;
  /** Read in the inbox's list beside the subject, never shown in the body. */
  preview: string;
  title: string;
  intro: string;
  facts: OrderEmailRow[];
  itemsHeading: string;
  lines: OrderEmailLine[];
  totals: OrderEmailRow[];
  deliverHeading: string;
  deliverLines: string[];
  action: string;
  link: string | null;
  next: string;
  help: string | null;
  footer: string;
  /** NetLet's logo, an https address, or nothing for the name in words. */
  logo: string | null;
};

const escapeHtml = (text: string) =>
  text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;");

/** Only an https address goes into a `src` or an `href`: nothing a seller typed can be a script. */
const safeUrl = (url: string | null): string | null => (url && /^https:\/\/[^\s"'<>]+$/.test(url) ? url : null);

const NAVY = "#0a285a";
const INK = "#1f2a44";
const MUTED = "#536b8c";
const LINE = "#e6e9ef";
const GROUND = "#f3f2ed";
const FONT = "Arial,Helvetica,sans-serif";

export function orderEmail(input: OrderEmailInput): Email {
  const dir = input.arabic ? "rtl" : "ltr";
  const start = input.arabic ? "right" : "left";
  const end = input.arabic ? "left" : "right";
  const logo = safeUrl(input.logo);
  const link = safeUrl(input.link);

  const header = logo
    ? `<img src="${escapeHtml(logo)}" width="112" alt="NetLet" style="display:block;width:112px;max-width:112px;height:auto;border:0">`
    : `<span style="color:${NAVY};font-size:22px;font-weight:800">NetLet</span>`;

  const facts = input.facts
    .map(
      row =>
        `<tr><td style="padding:6px 0;padding-${end}:16px;color:${MUTED};font-size:13px;text-align:${start};vertical-align:top;white-space:nowrap">${escapeHtml(row.label)}</td>` +
        `<td style="padding:6px 0;color:${INK};font-size:14px;font-weight:700;text-align:${end};vertical-align:top" dir="auto">${escapeHtml(row.value)}</td></tr>`,
    )
    .join("");

  const photoCell = (photo: string | null) => {
    const src = safeUrl(photo);
    return src
      ? `<img src="${escapeHtml(src)}" width="56" height="56" alt="" style="display:block;width:56px;height:56px;border:1px solid ${LINE};border-radius:10px;object-fit:contain;background:#ffffff">`
      : `<div style="width:56px;height:56px;border-radius:10px;background:${GROUND}"></div>`;
  };

  const lines = input.lines
    .map(line => {
      const details = line.details.length
        ? `<div style="color:${MUTED};font-size:13px;line-height:1.5;margin-top:2px">${line.details.map(piece => `<span dir="auto">${escapeHtml(piece)}</span>`).join(" · ")}</div>`
        : "";
      const notes = line.notes
        .map(note => `<div style="color:#2f5d33;font-size:13px;line-height:1.5;margin-top:2px" dir="auto">${escapeHtml(note)}</div>`)
        .join("");
      return (
        `<tr><td style="padding:12px 0;border-top:1px solid ${LINE};width:56px;vertical-align:top">${photoCell(line.photo)}</td>` +
        `<td style="padding:12px 12px;border-top:1px solid ${LINE};vertical-align:top;text-align:${start}">` +
        `<div style="color:${INK};font-size:15px;font-weight:700;line-height:1.4" dir="auto">${escapeHtml(line.title)}</div>${details}${notes}</td>` +
        `<td style="padding:12px 0;border-top:1px solid ${LINE};vertical-align:top;text-align:${end};white-space:nowrap;color:${INK};font-size:14px;font-weight:700" dir="${dir}">${escapeHtml(line.amount)}</td></tr>`
      );
    })
    .join("");

  const totals = input.totals
    .map(row => {
      const size = row.strong ? "17px" : "14px";
      const weight = row.strong ? "800" : "400";
      const color = row.strong ? NAVY : INK;
      const rule = row.strong ? `border-top:1px solid ${LINE};padding-top:12px;` : "";
      return (
        `<tr><td style="${rule}padding-bottom:6px;color:${row.strong ? NAVY : MUTED};font-size:${size};font-weight:${weight};text-align:${start}" dir="auto">${escapeHtml(row.label)}</td>` +
        `<td style="${rule}padding-bottom:6px;color:${color};font-size:${size};font-weight:${row.strong ? "800" : "700"};text-align:${end};white-space:nowrap" dir="${dir}">${escapeHtml(row.value)}</td></tr>`
      );
    })
    .join("");

  const deliver = input.deliverLines
    .map(line => `<div style="color:${INK};font-size:14px;line-height:1.6" dir="auto">${escapeHtml(line)}</div>`)
    .join("");

  const button = link
    ? `<tr><td align="center" style="padding:8px 28px 4px"><a href="${escapeHtml(link)}" style="display:inline-block;background:${NAVY};color:#ffffff;text-decoration:none;font-weight:700;font-size:15px;padding:14px 28px;border-radius:999px">${escapeHtml(input.action)}</a></td></tr>`
    : "";

  const section = (heading: string) =>
    `<tr><td style="padding:24px 28px 4px;color:${NAVY};font-size:16px;font-weight:800;text-align:${start}">${escapeHtml(heading)}</td></tr>`;

  const html = `<!doctype html><html lang="${input.arabic ? "ar" : "en"}" dir="${dir}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${escapeHtml(input.subject)}</title></head>
<body style="margin:0;padding:0;background:${GROUND};font-family:${FONT}">
<div style="display:none;max-height:0;overflow:hidden;opacity:0">${escapeHtml(input.preview)}</div>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:${GROUND}"><tr><td align="center" style="padding:24px 12px">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:600px;background:#ffffff;border-radius:18px;font-family:${FONT}" dir="${dir}">
<tr><td style="padding:28px 28px 0;text-align:${start}">${header}</td></tr>
<tr><td style="padding:20px 28px 0;color:${NAVY};font-size:24px;font-weight:800;line-height:1.3;text-align:${start}">${escapeHtml(input.title)}</td></tr>
<tr><td style="padding:8px 28px 0;color:${INK};font-size:15px;line-height:1.6;text-align:${start}">${escapeHtml(input.intro)}</td></tr>
<tr><td style="padding:20px 28px 0"><table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:${GROUND};border-radius:12px"><tr><td style="padding:10px 16px"><table role="presentation" width="100%" cellpadding="0" cellspacing="0">${facts}</table></td></tr></table></td></tr>
${section(input.itemsHeading)}
<tr><td style="padding:4px 28px 0"><table role="presentation" width="100%" cellpadding="0" cellspacing="0">${lines}</table></td></tr>
<tr><td style="padding:8px 28px 0"><table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="border-top:1px solid ${LINE};padding-top:12px">${totals}</table></td></tr>
${section(input.deliverHeading)}
<tr><td style="padding:4px 28px 0;text-align:${start}">${deliver}</td></tr>
<tr><td style="padding:24px 0 0"></td></tr>
${button}
<tr><td style="padding:16px 28px 0;color:${INK};font-size:14px;line-height:1.6;text-align:${start}">${escapeHtml(input.next)}</td></tr>
${input.help ? `<tr><td style="padding:8px 28px 0;color:${INK};font-size:14px;line-height:1.6;text-align:${start}" dir="${dir}">${escapeHtml(input.help)}</td></tr>` : ""}
<tr><td style="padding:24px 28px 24px"><div style="border-top:1px solid ${LINE};padding-top:16px;color:${MUTED};font-size:12px;line-height:1.6;text-align:${start}">${escapeHtml(input.footer)}</div></td></tr>
</table></td></tr></table></body></html>`;

  const text = [
    input.title,
    "",
    input.intro,
    "",
    ...input.facts.map(row => `${row.label}: ${row.value}`),
    "",
    input.itemsHeading,
    ...input.lines.map(line => [`- ${line.title} — ${line.amount}`, ...[...line.details, ...line.notes].map(piece => `  ${piece}`)].join("\n")),
    "",
    ...input.totals.map(row => `${row.label}: ${row.value}`),
    "",
    input.deliverHeading,
    ...input.deliverLines,
    "",
    link ? `${input.action}: ${link}` : "",
    input.next,
    input.help ?? "",
    "",
    input.footer,
  ]
    .filter((line, index, all) => !(line === "" && all[index - 1] === ""))
    .join("\n")
    .trim();

  return { to: input.to, subject: input.subject, html, text };
}
