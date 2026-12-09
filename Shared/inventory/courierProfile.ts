/**
 * A delivery company's details (migration 0097, on the owner's word: "expand
 * the options available for creating a delivery company"), and the rule both
 * the form and the server hold them to.
 *
 * Every detail is optional, as a store's are: a company recorded today whose
 * papers arrive next week is a real case, and refusing to record it would put
 * NetLet's paperwork in the way of its deliveries. What is checked is what
 * would be wrong rather than missing: a phone that is not a Kuwaiti number, an
 * IBAN whose check digits do not add up (a payment would leave for an account
 * that does not exist), hours that end before they start, a cash limit that is
 * not an amount.
 *
 * The problems are codes, not message keys, so this file adds nothing to the
 * shop's first download: the portal's page turns a code into its words
 * (`courier.problem.<code>`, in the portal's own file).
 */
import { GOVERNORATES, isValidIban, isValidKuwaitPhone, normaliseIban, type Governorate } from "./storeProfile.js";
import { VEHICLES, type Vehicle } from "../commerce/vehicle.js";

export const WEEK_DAYS = ["sun", "mon", "tue", "wed", "thu", "fri", "sat"] as const;
export type WeekDay = (typeof WEEK_DAYS)[number];

/** The column lengths, so a box never takes more than the server keeps. */
export const COURIER_LIMITS = {
  name: 160,
  nameAr: 160,
  contactName: 120,
  contactPhone: 40,
  contactEmail: 320,
  addressLine: 300,
  commercialRegistration: 60,
  tradeLicence: 60,
  payoutAccountName: 160,
  notes: 1000,
} as const;

/** What a company's form holds, every box as typed. */
export type CourierDraft = {
  name: string;
  nameAr: string;
  contactName: string;
  contactPhone: string;
  contactEmail: string;
  addressLine: string;
  governorate: Governorate | "";
  commercialRegistration: string;
  tradeLicence: string;
  /** `yyyy-mm-dd`, the date box's own value, or empty. */
  licenceExpiresOn: string;
  areas: Governorate[];
  vehicles: Vehicle[];
  workDays: WeekDay[];
  /** `hh:mm`, the time box's own value, or empty. */
  worksFrom: string;
  worksUntil: string;
  collectsCash: boolean;
  cashLimit: string;
  payoutIban: string;
  payoutAccountName: string;
  notes: string;
};

export const EMPTY_COURIER: CourierDraft = {
  name: "",
  nameAr: "",
  contactName: "",
  contactPhone: "",
  contactEmail: "",
  addressLine: "",
  governorate: "",
  commercialRegistration: "",
  tradeLicence: "",
  licenceExpiresOn: "",
  areas: [],
  vehicles: [],
  workDays: [],
  worksFrom: "",
  worksUntil: "",
  collectsCash: true,
  cashLimit: "",
  payoutIban: "",
  payoutAccountName: "",
  notes: "",
};

export type CourierProblem =
  | "nameNeeded"
  | "phoneShape"
  | "emailShape"
  | "ibanInvalid"
  | "dayInvalid"
  | "hoursBoth"
  | "hoursOrder"
  | "cashLimitShape";

export type CourierField = keyof CourierDraft;

const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const TIME_SHAPE = /^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$/;
const MONEY_SHAPE = /^\d{1,9}(\.\d{1,3})?$/;

/** Arabic-Indic digits read as digits, the shop's rule for every number typed. */
function latinDigits(value: string): string {
  return value.replace(/[٠-٩]/g, digit => String(digit.charCodeAt(0) - 0x0660)).replace(/[۰-۹]/g, digit => String(digit.charCodeAt(0) - 0x06f0)).replace(/٫/g, ".");
}

/** A real calendar day written `yyyy-mm-dd`. */
export function isCalendarDay(value: string): boolean {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) return false;
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(Date.UTC(year, month - 1, day));
  return year >= 1900 && year <= 2200 && date.getUTCMonth() === month - 1 && date.getUTCDate() === day;
}

/** Minutes after midnight of `hh:mm`, or null for anything else. */
function minutesOf(value: string): number | null {
  if (!TIME_SHAPE.test(value)) return null;
  const [hours, minutes] = value.split(":").map(Number);
  return hours * 60 + minutes;
}

/** A cash limit as typed, or null when it is not an amount above nothing. */
export function readCashLimit(value: string): string | null {
  const typed = latinDigits(value.trim());
  if (!MONEY_SHAPE.test(typed) || Number(typed) <= 0) return null;
  return typed;
}

/**
 * What is wrong with the form, field by field, in the order the form draws
 * them. An empty answer is a company the server will take.
 */
export function courierProblems(draft: CourierDraft): Partial<Record<CourierField, CourierProblem>> {
  const problems: Partial<Record<CourierField, CourierProblem>> = {};
  if (!draft.name.trim()) problems.name = "nameNeeded";
  if (draft.contactPhone.trim() && !isValidKuwaitPhone(latinDigits(draft.contactPhone))) problems.contactPhone = "phoneShape";
  if (draft.contactEmail.trim() && !EMAIL_SHAPE.test(draft.contactEmail.trim())) problems.contactEmail = "emailShape";
  if (draft.licenceExpiresOn && !isCalendarDay(draft.licenceExpiresOn)) problems.licenceExpiresOn = "dayInvalid";
  const from = draft.worksFrom ? minutesOf(draft.worksFrom) : null;
  const until = draft.worksUntil ? minutesOf(draft.worksUntil) : null;
  if (Boolean(draft.worksFrom) !== Boolean(draft.worksUntil) || (draft.worksFrom && from === null) || (draft.worksUntil && until === null)) {
    problems.worksFrom = "hoursBoth";
  } else if (from !== null && until !== null && until <= from) {
    problems.worksUntil = "hoursOrder";
  }
  if (draft.collectsCash && draft.cashLimit.trim() && readCashLimit(draft.cashLimit) === null) problems.cashLimit = "cashLimitShape";
  if (draft.payoutIban.trim() && !isValidIban(draft.payoutIban)) problems.payoutIban = "ibanInvalid";
  return problems;
}

/** The details as the server stores them: blanks as null, the IBAN in its saved form. */
export function courierColumns(draft: CourierDraft) {
  const text = (value: string) => value.trim() || null;
  return {
    name: draft.name.trim(),
    nameAr: text(draft.nameAr),
    contactName: text(draft.contactName),
    contactPhone: text(latinDigits(draft.contactPhone)),
    contactEmail: draft.contactEmail.trim().toLowerCase() || null,
    addressLine: text(draft.addressLine),
    governorate: draft.governorate || null,
    commercialRegistration: text(draft.commercialRegistration),
    tradeLicence: text(draft.tradeLicence),
    licenceExpiresOn: draft.licenceExpiresOn || null,
    /* All six is the same as saying nothing, so it is stored as nothing. */
    areas: draft.areas.length === 0 || draft.areas.length === GOVERNORATES.length ? null : GOVERNORATES.filter(area => draft.areas.includes(area)),
    vehicles: draft.vehicles.length ? VEHICLES.filter(vehicle => draft.vehicles.includes(vehicle)) : null,
    workDays: draft.workDays.length ? WEEK_DAYS.filter(day => draft.workDays.includes(day)) : null,
    worksFrom: draft.worksFrom ? draft.worksFrom.slice(0, 5) : null,
    worksUntil: draft.worksUntil ? draft.worksUntil.slice(0, 5) : null,
    collectsCash: draft.collectsCash,
    cashLimit: draft.collectsCash ? readCashLimit(draft.cashLimit) : null,
    payoutIban: draft.payoutIban.trim() ? normaliseIban(draft.payoutIban) : null,
    payoutAccountName: text(draft.payoutAccountName),
    notes: text(draft.notes),
  };
}

/** A stored company back into the form's shape, for editing. */
export function courierDraftOf(row: {
  name: string;
  nameAr: string | null;
  contactName: string | null;
  contactPhone: string | null;
  contactEmail: string | null;
  addressLine: string | null;
  governorate: string | null;
  commercialRegistration: string | null;
  tradeLicence: string | null;
  licenceExpiresOn: string | null;
  areas: string[] | null;
  vehicles: string[] | null;
  workDays: string[] | null;
  worksFrom: string | null;
  worksUntil: string | null;
  collectsCash: boolean;
  cashLimit: string | null;
  payoutIban: string | null;
  payoutAccountName: string | null;
  notes: string | null;
}): CourierDraft {
  return {
    name: row.name,
    nameAr: row.nameAr ?? "",
    contactName: row.contactName ?? "",
    contactPhone: row.contactPhone ?? "",
    contactEmail: row.contactEmail ?? "",
    addressLine: row.addressLine ?? "",
    governorate: GOVERNORATES.find(area => area === row.governorate) ?? "",
    commercialRegistration: row.commercialRegistration ?? "",
    tradeLicence: row.tradeLicence ?? "",
    licenceExpiresOn: row.licenceExpiresOn ?? "",
    areas: GOVERNORATES.filter(area => row.areas?.includes(area)),
    vehicles: VEHICLES.filter(vehicle => row.vehicles?.includes(vehicle)),
    workDays: WEEK_DAYS.filter(day => row.workDays?.includes(day)),
    worksFrom: row.worksFrom?.slice(0, 5) ?? "",
    worksUntil: row.worksUntil?.slice(0, 5) ?? "",
    collectsCash: row.collectsCash,
    cashLimit: row.cashLimit ? String(Number(row.cashLimit)) : "",
    payoutIban: row.payoutIban ?? "",
    payoutAccountName: row.payoutAccountName ?? "",
    notes: row.notes ?? "",
  };
}

/**
 * Whether a licence's last day has passed on Kuwait's calendar, or ends
 * within a month — the store documents' rule, so the two say the same.
 */
export function licenceState(expiresOn: string | null, today: string): "none" | "expired" | "soon" | "valid" {
  if (!expiresOn) return "none";
  if (expiresOn < today) return "expired";
  const soon = new Date(`${today}T00:00:00Z`);
  soon.setUTCDate(soon.getUTCDate() + 30);
  return expiresOn <= soon.toISOString().slice(0, 10) ? "soon" : "valid";
}
