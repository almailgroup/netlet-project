/**
 * Somebody asking to sell on NetLet, and what has to be true before they can.
 *
 * Requirement 3.3.1: account → choose vendor → documents → contract → approval.
 * Until now a store could only exist because an administrator made it, which
 * meant every seller arrived through a conversation and nobody could start on
 * their own.
 *
 * Pure, because the two decisions here both cost something real: what is
 * refused at the door, and what is refused at approval. A rule you can only
 * exercise by filling a form in and waiting for somebody to press approve is
 * one nobody checks.
 *
 * ## Saving is easy and approving is strict
 *
 * An application is a draft somebody comes back to. Refusing to *save* it
 * because the trade licence is on a document nobody has scanned is the mistake
 * `missingStoreDetails` already avoids on the store record — so the form takes
 * what it is given and `missingFromApplication` reports the rest.
 *
 * **Approval is the guarded step**, because approving is what creates the
 * store: an approved application with no contact details and no licence is a
 * vendor row an administrator will have to go back and finish, which is the
 * arrangement where nobody does. `readyToApprove` names what is still needed,
 * so the refusal is a list rather than a shrug.
 *
 * One thing is refused even on a save: **an IBAN that fails the mod-97 check**.
 * A transposed pair of digits passes any length check and sends money to an
 * account that does not exist, and the applicant is the one person who can fix
 * it while they are still looking at it.
 *
 * ## Documents are uploads now; the links stay for the applications that have them
 *
 * An applicant uploads each paper as a file (`applicationDocuments.ts`), and
 * an administrator decides on each one. Before that there was nowhere to put
 * a file, so an applicant gave a link to one; an application that carries a
 * link keeps it, and what this still refuses is a link that is not `https`: a
 * document fetched over plain http on somebody's phone is a document read in
 * transit.
 *
 * ## The agreement is recorded with its version
 *
 * "They accepted the terms" means nothing without "which terms". `AGREEMENT_VERSION`
 * is frozen onto the application at the moment it is accepted, so a term added
 * next year does not retroactively become something last year's seller agreed
 * to — the same reason an order freezes its commission rate.
 */
import { DEFAULT_COMMISSION_PERCENT } from "./commission.js";
import { isValidIban, isValidKuwaitPhone, isGovernorate } from "./storeProfile.js";

/**
 * The seller agreement's version.
 *
 * A date rather than a number, because what an administrator needs to answer
 * is "which text did they see", and a date is the one identifier that can be
 * matched against a document without a lookup table.
 *
 * The text is `/seller-agreement` (`SELLER_TERMS` in the web app's
 * `content/legal.ts`). It was 2026-09-01 while there was no text to read, so
 * the first published text is a new version: an application that ticked the
 * old one ticked a sentence, and is asked again.
 */
export const AGREEMENT_VERSION = "2026-10-26";

/**
 * Where an application is. Five states, all stored: none is derived.
 *
 * `more_needed` is NetLet's other answer to a submitted application (3.3.1:
 * "requesting additional documents or … sending the final contract"). It was
 * once only "reject, saying why", which an applicant reads as a no; asking for
 * a paper is not a no, and the application goes back to them to add it and
 * send it again. The note rides in `rejection_reason`, which is NetLet's last
 * word to the applicant whichever answer it was.
 */
export const APPLICATION_STATES = ["draft", "submitted", "more_needed", "approved", "rejected"] as const;
export type ApplicationState = (typeof APPLICATION_STATES)[number];

/**
 * What the applications desk can show, in the order it offers them: what
 * waits on NetLet first, then what went back to the applicant, then what was
 * decided. A draft is the applicant's own unfinished work and is never shown.
 */
export const APPLICATION_DESK_VIEWS = ["submitted", "more_needed", "approved", "rejected"] as const satisfies readonly ApplicationState[];
export type ApplicationDeskView = (typeof APPLICATION_DESK_VIEWS)[number];

export type SellerApplication = {
  storeName: string;
  storeNameAr?: string | null;
  contactEmail?: string | null;
  contactPhone?: string | null;
  governorate?: string | null;
  addressLine?: string | null;
  licenceNumber?: string | null;
  licenceExpiresAt?: Date | string | null;
  /** Links from before uploads existed. See the note above. */
  licenceDocUrl?: string | null;
  identityDocUrl?: string | null;
  payoutIban?: string | null;
  /**
   * Whether they intend to trade under NetLet's own licence.
   *
   * Recorded rather than inferred from a blank licence number: a seller who
   * has not handed their paperwork in is not the same as one trading under
   * ours, and collapsing the two would put NetLet's name behind somebody who
   * never asked for it — the rule `/admin/vendors` already follows.
   */
  underPlatformLicence?: boolean;
  agreementVersion?: string | null;
  /**
   * A rate the applicant would like instead of the standard one (3.3.2), and
   * why. A *proposal*: commission is outside a vendor's control entirely, so
   * this is something an administrator reads at approval, never something the
   * store is charged because it was typed.
   */
  proposedCommissionPercent?: string | null;
  /** Or a fixed amount per sale instead of a percentage (3.3.2) — one or the other. */
  proposedCommissionFixed?: string | null;
  commissionNote?: string | null;
};

/** How long the reason for a proposed rate may be. */
export const MAX_COMMISSION_NOTE = 500;

/**
 * Whether a proposed rate is one worth reading: a percentage, and below the
 * standard rate. Proposing the standard rate or above it is proposing nothing,
 * and saying so beats storing a "proposal" an administrator then has to puzzle
 * over.
 */
export function proposalProblem(proposed: string | null | undefined): "application.badCommission" | "application.commissionNotLower" | null {
  const value = (proposed ?? "").trim();
  if (!value) return null;
  if (!/^\d{1,3}(\.\d{1,2})?$/.test(value) || Number.parseFloat(value) > 100) return "application.badCommission";
  if (Number.parseFloat(value) >= Number.parseFloat(DEFAULT_COMMISSION_PERCENT)) return "application.commissionNotLower";
  return null;
}

/** Whether a proposed fixed amount per sale is an amount at all. */
export function fixedProposalProblem(fixed: string | null | undefined): "application.badCommission" | null {
  const value = (fixed ?? "").trim();
  if (!value) return null;
  return /^\d{1,9}(\.\d{1,3})?$/.test(value) ? null : "application.badCommission";
}

export type ApplicationProblem =
  | "application.noName"
  | "application.oneProposal"
  | "application.badIban"
  | "application.badPhone"
  | "application.badGovernorate"
  | "application.insecureDocument"
  | "application.badCommission"
  | "application.commissionNotLower";

/**
 * What is wrong with an application *as typed*, which is a short list.
 *
 * Only the things that are actively wrong rather than absent: a name it cannot
 * be saved without, a figure that would send money astray, and a shape that
 * cannot be what it claims. Everything else is reported by
 * `missingFromApplication` and refused at approval.
 */
export function applicationProblems(application: SellerApplication): ApplicationProblem[] {
  const problems: ApplicationProblem[] = [];
  const given = (value: string | null | undefined) => (value ?? "").trim();

  if (!given(application.storeName)) problems.push("application.noName");
  if (given(application.payoutIban) && !isValidIban(application.payoutIban!)) problems.push("application.badIban");
  if (given(application.contactPhone) && !isValidKuwaitPhone(application.contactPhone!)) problems.push("application.badPhone");
  if (given(application.governorate) && !isGovernorate(given(application.governorate))) problems.push("application.badGovernorate");

  /* A document fetched over plain http on somebody's phone is a document read
     in transit, and this is the one place a seller hands over an identity
     paper. Absent is fine; insecure is not. */
  for (const link of [application.licenceDocUrl, application.identityDocUrl]) {
    const url = given(link);
    if (url && !/^https:\/\//i.test(url)) {
      problems.push("application.insecureDocument");
      break;
    }
  }

  const proposal = proposalProblem(application.proposedCommissionPercent) ?? fixedProposalProblem(application.proposedCommissionFixed);
  if (proposal) problems.push(proposal);
  /* A percentage or an amount: both is two proposals, and only half could be accepted. */
  if (given(application.proposedCommissionPercent) && given(application.proposedCommissionFixed)) problems.push("application.oneProposal");

  return problems;
}

/** The order the form asks for them in, so a list of gaps reads top to bottom. */
const REQUIRED_TO_APPROVE = [
  "contactEmail",
  "contactPhone",
  "governorate",
  "addressLine",
  "payoutIban",
] as const;

export type MissingField = (typeof REQUIRED_TO_APPROVE)[number] | "licenceNumber" | "agreement";

/**
 * What is still missing, reported rather than refused.
 *
 * The licence is conditional and that is the whole subtlety: a seller trading
 * under **NetLet's** licence has no number of their own to give, so demanding
 * one would make the platform-licence case impossible to fill in. Anybody
 * else needs theirs, because it is what the store will trade under.
 */
export function missingFromApplication(application: SellerApplication): MissingField[] {
  const blank = (value: string | null | undefined) => !value || value.trim() === "";
  const missing: MissingField[] = REQUIRED_TO_APPROVE.filter(field => blank(application[field]));

  if (!application.underPlatformLicence && blank(application.licenceNumber)) missing.push("licenceNumber");
  /* Accepted, and accepted to *this* version: a term added since is not
     something they agreed to. */
  if (application.agreementVersion !== AGREEMENT_VERSION) missing.push("agreement");

  return missing;
}

/**
 * Whether an administrator may approve this, and what is stopping them.
 *
 * Approving is what creates the store, so this is the strict end: an approved
 * application with no contact details is a vendor row somebody has to go back
 * and finish, which is the arrangement where nobody does.
 */
export function readyToApprove(
  application: SellerApplication,
): { ok: true } | { ok: false; missing: MissingField[]; problems: ApplicationProblem[] } {
  const problems = applicationProblems(application);
  const missing = missingFromApplication(application);
  return problems.length === 0 && missing.length === 0 ? { ok: true } : { ok: false, missing, problems };
}

/**
 * Whether this application may still be edited by the person who wrote it.
 *
 * An approved one is a store now and is edited on the store's own page; a
 * rejected one can be corrected and sent again, which is the point of saying
 * why it was rejected.
 */
export function editableByApplicant(state: ApplicationState): boolean {
  return state === "draft" || state === "rejected" || state === "more_needed";
}
