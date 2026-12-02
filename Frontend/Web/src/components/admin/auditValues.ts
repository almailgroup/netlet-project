/**
 * A value on the audit trail as the page says it.
 *
 * The trail stores what changed as the code wrote it — "draft",
 * "pending_review", "admin", "12.50" — and the page printed those, so the
 * Arabic trail read "draft → published" in English, a role as "user", and a
 * price with as many decimals as somebody typed. A status is said as its own
 * desk says it (`statusKey`), a role by the rank's name, a price in full and
 * a rate with its percent sign. A value with no word of its own is shown as
 * it is: the trail is evidence, and a value it cannot name is still worth
 * reading.
 */
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";

type Words = {
  t: (key: MessageKey) => string;
  /** The dinar in full, a document's figure ("KWD 12.500"). */
  money: (amount: string) => string;
};

const ROLES: Record<string, MessageKey> = {
  admin: "admin.roleAdmin",
  owner: "admin.roleOwner",
  manager: "admin.roleManager",
  staff: "admin.roleStaff",
  user: "admin.auditRoleShopper",
};

/** What a row is about, for which words its status takes. */
type About = { action: string; subjectType?: string | null };

const capitalised = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

/*
 * A status is said by the words its own desk uses: a catalogue's, a
 * sponsorship's, an affiliate's, a commission proposal's, a damage claim's,
 * an occasion's — each by the act's prefix — and a store's by the store's.
 */
const STATUS_WORDS: [prefix: string, key: (status: string) => string][] = [
  ["product.catalogue.", status => `catalogue.status${capitalised(status)}`],
  ["sponsor.", status => `sponsor.state${capitalised(status)}`],
  ["affiliate.", status => `affiliate.status${capitalised(status)}`],
  ["commission.", status => `commission.status${capitalised(status)}`],
  ["delivery.", status => `claims.status${capitalised(status)}`],
  ["occasion.", status => `occasions.status.${status}`],
];

function statusKey(status: string, about: About): string | null {
  const candidates = [
    ...STATUS_WORDS.filter(([prefix]) => about.action.startsWith(prefix)).map(([, key]) => key(status)),
    ...(about.subjectType === "vendor" ? [`vendorStatus.${status}`] : []),
    `status.${status}`,
    /* "Approved" and "Awaiting approval" are the words for any approval —
       a banner's included. */
    `vendorStatus.${status}`,
  ];
  return candidates.find(candidate => isMessageKey(candidate)) ?? null;
}

export function shownAuditValue(field: string, value: unknown, about: About, { t, money }: Words): string {
  if (value === null || value === undefined || value === "") return "—";
  const raw = String(value);
  if (field === "status") {
    const key = statusKey(raw, about);
    return key ? t(key as MessageKey) : raw;
  }
  if (field === "role") return ROLES[raw] ? t(ROLES[raw]) : raw;
  if (field === "price" || field === "commissionFixed") {
    return Number.isFinite(Number(raw)) ? money(raw) : raw;
  }
  if (field === "commissionPercent") {
    const percent = Number(raw);
    return Number.isFinite(percent) ? `${percent}%` : raw;
  }
  return raw;
}
