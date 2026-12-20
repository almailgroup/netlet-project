/**
 * The words of an order's confirmation email, read from the order as it froze
 * itself — `core/orderEmail.ts` lays them out.
 *
 * It is the `order_placed` notice's email: written once, with that notice, and
 * sent inline the moment the order exists (`notifications.ts`), so it says what
 * was ordered. The figures are the order's own and the sum is the receipt's
 * rule (`receiptRows`), so the email, the PDF receipt and the order page never
 * say different totals. A retry the daily sweep sends later reads the order as
 * it stands then — a line cancelled in between is left off, as the receipt
 * leaves it.
 *
 * Read through the shopper's own scope (`getOrderForUser`), so an email is
 * only ever the account's own order. Null when the order cannot be read, and
 * the notice's one-line email goes in its place.
 */
import { eq } from "drizzle-orm";
import { users } from "../../database/schema.js";
import { greetingName } from "../../../Shared/ai/chatText.js";
import { displayNumber, contactEmail } from "../../../Shared/commerce/contact.js";
import { isDefaultVariantTitle } from "../../../Shared/commerce/fromInventory.js";
import { receiptContact, receiptPayment, receiptRows, type ReceiptRow } from "../../../Shared/commerce/orderReceipt.js";
import { supportNumber } from "../../../Shared/commerce/support.js";
import { rateLabel } from "../../../Shared/commerce/tax.js";
import { zoneLabel } from "../../../Shared/customer.js";
import { translate, type LocaleCode, type MessageKey } from "../../../Shared/i18n/dictionary.js";
import { toFils } from "../../../Shared/money.js";
import { emailMoney, siteOrigin, type Email } from "../core/email.js";
import { ENV } from "../core/env.js";
import { orderEmail, type OrderEmailLine, type OrderEmailRow } from "../core/orderEmail.js";
import { getDb } from "./db.js";
import { getOrderForUser } from "./orders.js";
import { orderTaxes } from "./tax.js";

/** When the order was placed, on Kuwait's clock, the way the order page writes it. */
function placedOn(locale: LocaleCode, at: Date): string {
  return new Intl.DateTimeFormat(locale === "ar" ? "ar-KW-u-nu-latn" : "en-GB", {
    timeZone: "Asia/Kuwait",
    day: "numeric",
    month: "long",
    year: "numeric",
    hour: "numeric",
    minute: "2-digit",
  }).format(at);
}

/** A photo's address an email can load: NetLet's own `/media` on the shop's address, else an https one. */
function photoUrl(origin: string, photo: string | null | undefined): string | null {
  if (!photo) return null;
  if (photo.startsWith("/")) return origin.startsWith("https://") ? `${origin}${photo}` : null;
  return /^https:\/\//.test(photo) ? photo : null;
}

/* A seller's or a shopper's words inside our sentence keep their own
   direction (first-strong), and a code or an address reads left to right —
   or a Latin name in an Arabic line takes the punctuation with it. */
const own = (text: string) => `\u2068${text}\u2069`;
const latin = (text: string) => `\u2066${text}\u2069`;

const ROW_KEY: Record<ReceiptRow["kind"], MessageKey> = {
  subtotal: "email.order.subtotal",
  delivery: "email.order.delivery",
  tax: "email.order.tax",
  discount: "email.order.discount",
  points: "email.order.points",
  giftCard: "email.order.giftCard",
  total: "email.order.total",
};

export async function orderConfirmationEmail(userId: number, reference: string, to: string, locale: LocaleCode): Promise<Email | null> {
  const db = await getDb();
  if (!db) return null;
  const found = await getOrderForUser(userId, reference);
  if (!found) return null;
  const { order } = found;
  const arabic = locale === "ar";
  const t = (key: MessageKey, values?: Record<string, string | number>) => translate(locale, key, values);
  const money = (amount: string) => emailMoney(locale, amount);
  const origin = siteOrigin();

  const [account] = await db.select({ name: users.name }).from(users).where(eq(users.id, userId)).limit(1);
  const name = greetingName(account?.name) ?? greetingName(order.contactName);
  const tax = (await orderTaxes(db, [order.id])).get(order.id) ?? null;

  /* What is still coming. A line cancelled before the email went is left off,
     as the receipt and the driver's sheet leave it. */
  const shown = found.lines.filter(line => line.fulfilment !== "cancelled");
  const lines: OrderEmailLine[] = shown.map(line => {
    const details: string[] = [];
    if (line.variantTitle && !isDefaultVariantTitle(line.variantTitle)) details.push(line.variantTitle);
    details.push(t("email.order.quantity", { quantity: line.quantity }));
    if (line.vendorName) details.push(t("email.order.soldBy", { store: own(line.vendorName) }));
    const notes: string[] = [];
    if (line.discountCode && toFils(line.discountAmount ?? "0") > 0n) {
      notes.push(t("email.order.lineCode", { amount: money(line.discountAmount ?? "0"), code: latin(line.discountCode) }));
    }
    if (line.preordered) notes.push(t("email.order.preorder"));
    const ownPlace = line.destination?.label?.trim() || line.destination?.addressLine?.trim();
    if (ownPlace) notes.push(t("email.order.goingTo", { place: own(ownPlace) }));
    return { title: line.productTitle, details, notes, amount: money(line.lineTotal), photo: photoUrl(origin, line.photo) };
  });

  const totals: OrderEmailRow[] = receiptRows(order, tax).map(row => {
    const params: Record<string, string> = { ...(row.params ?? {}) };
    if (row.kind === "tax" && params.rate) params.rate = rateLabel(params.rate);
    if (params.code) params.code = latin(params.code);
    const value = row.free ? t("email.order.free") : row.minus ? `−${money(row.amount)}` : money(row.amount);
    return { label: t(ROW_KEY[row.kind], params), value, strong: row.strong };
  });

  const payment = receiptPayment(order, found.owed?.owed ?? order.grandTotal);
  const paymentWords =
    payment.kind === "onDelivery" ? t("email.order.payAtDoor", { amount: money(payment.amount) })
      : payment.kind === "paidOnline" ? t("email.order.paidOnline")
        : payment.kind === "paid" ? t("email.order.paid")
          : t("email.order.nothingDue");

  const deliverLines = [
    receiptContact(order.contactName, order.contactPhone),
    order.addressLine?.trim() ?? "",
    zoneLabel(order.deliveryZoneId, arabic) ?? "",
    order.addressNotes?.trim() ? t("email.order.notes", { notes: own(order.addressNotes.trim()) }) : "",
  ].filter(Boolean);

  const supportEmail = contactEmail(ENV.supportEmail);
  const phoneDigits = supportNumber(ENV.supportPhone);
  /* Kept on one line: a number broken across two is read as two. */
  const phone = phoneDigits ? latin(displayNumber(phoneDigits).replace(/ /g, "\u00a0")) : null;
  const help = supportEmail && phone ? t("email.order.help", { email: latin(supportEmail), phone })
    : supportEmail ? t("email.order.helpEmail", { email: latin(supportEmail) })
      : phone ? t("email.order.helpPhone", { phone })
        : null;

    return orderEmail({
    to,
    arabic,
    subject: t("email.order.subject", { reference: order.reference }),
    preview: t("email.order.preview", { total: money(order.grandTotal) }),
    title: t("email.order.title"),
    intro: name ? t("email.order.introNamed", { name: own(name) }) : t("email.order.intro"),
    facts: [
      { label: t("email.order.number"), value: latin(order.reference) },
      { label: t("email.order.placed"), value: placedOn(locale, order.placedAt) },
      { label: t("email.order.payment"), value: paymentWords },
    ],
    itemsHeading: t("email.order.items"),
    lines,
    totals,
    deliverHeading: t("email.order.deliverTo"),
    deliverLines,
    action: t("email.order.view"),
    link: origin ? `${origin}/account/orders?order=${encodeURIComponent(order.reference)}` : null,
    next: t("email.order.next"),
    help,
    footer: t("email.order.footer"),
    logo: origin.startsWith("https://") ? `${origin}/brand/netlet-logo.png` : null,
  });
}
