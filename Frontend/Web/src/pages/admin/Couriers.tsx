/**
 * The delivery companies NetLet works with, and their drivers' logins.
 *
 * Requirement 2.2's missing party needs two things before it has an interface
 * at all: a record of the company, and a login for its people. This page is
 * both, and it is separate from the board for the reason `/admin/vendors` is
 * separate from everything a store does — one Save across a page writes a
 * suspension somebody made while fixing a phone number.
 *
 * **A company carries what NetLet needs to work with it** (migration 0097, on
 * the owner's word: "expand the options available for creating a delivery
 * company"): who NetLet deals with, its office, its papers, where and when it
 * delivers, what it drives, whether it takes cash and how much, where NetLet
 * would pay it, and NetLet's own notes, which the company never sees. Every
 * detail is optional; `Shared/inventory/courierProfile.ts` is the rule the form
 * and the server both ask. A company is changed with Edit details, in place.
 *
 * **A driver's login is made here and handed over** (on the owner's word:
 * "from there you should be able to create a new delivery account. And then
 * you give it to the delivery person for them to sign into it"): a name, the
 * email they sign in with and a password (typed, or suggested), and the page
 * shows what to give them — where to sign in, the email and the password,
 * with Copy and Share — once, from what was typed; NetLet keeps no copy it
 * could show again. Attaching an account that already exists stays, folded.
 *
 * **This does not replace a seller's own carrier name.** `vendors.delivery_provider`
 * is free text on purpose, because a fixed list would be this codebase
 * asserting which companies exist in Kuwait. What is recorded here is the
 * separate fact that NetLet has an arrangement with a named company and has
 * given its staff accounts.
 */
import { AdminShell } from "@/components/admin/AdminShell";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { QueryGate } from "@/components/ui/QueryGate";
import { Select } from "@/components/ui/Select";
import {
  buttonClass,
  EmptyState,
  Field,
  fieldClass,
  isolate,
  Notice,
  PageHeader,
  PasswordBox,
  Pill,
  ProblemLine,
  SkeletonCards,
  smallButtonClass,
  Toggle,
} from "@/components/admin/ui";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useFormProblems } from "@/hooks/useFormProblems";
import { emailProblem } from "@/components/admin/emailProblem";
import { accountName, accountProblem, contactLine, readableNumber } from "@/components/admin/account";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { useDateFormat } from "@/hooks/useDateFormat";
import { makePassword } from "@/lib/makePassword";
import { portalHref } from "@/lib/portalHost";
import { sendOnce } from "@/lib/pressGate";
import { trpc } from "@/lib/trpc";
import { checkPassword, MIN_PASSWORD_LENGTH } from "@shared/auth/passwordStrength";
import { zoneLabel } from "@shared/customer";
import { VEHICLES, type Vehicle } from "@shared/commerce/vehicle";
import {
  COURIER_LIMITS,
  courierDraftOf,
  courierProblems,
  EMPTY_COURIER,
  licenceState,
  WEEK_DAYS,
  type CourierDraft,
  type CourierField,
  type WeekDay,
} from "@shared/inventory/courierProfile";
import { GOVERNORATES, ibanReadAs } from "@shared/inventory/storeProfile";
import { kuwaitDay } from "@shared/kuwaitDay";
import type { MessageKey } from "@shared/i18n/dictionary";
import type { inferRouterOutputs } from "@trpc/server";
import type { AppRouter } from "../../../../../Backend/src/routes/index";
import {
  Banknote,
  Bike,
  Building2,
  Bus,
  Car,
  Check,
  Clock,
  Copy,
  FileBadge,
  KeyRound,
  Link2,
  LoaderCircle,
  MapPin,
  NotebookPen,
  Pencil,
  Plus,
  Share2,
  Trash2,
  Truck,
  UserMinus,
  UserPlus,
  Wand2,
  type LucideIcon,
} from "lucide-react";
import { useMemo, useState, type ReactNode } from "react";
import { toast } from "sonner";

type Company = inferRouterOutputs<AppRouter>["dispatch"]["couriers"]["details"]["companies"][number];

const VEHICLE_ICON: Record<Vehicle, LucideIcon> = { bike: Bike, car: Car, van: Bus, truck: Truck };
const VEHICLE_WORD: Record<Vehicle, MessageKey> = { bike: "vehicle.bike", car: "vehicle.car", van: "vehicle.van", truck: "vehicle.truck" };

/* The portal's button, allowed to wrap: its own is a fixed 44px tall, and
   "Attach an existing account" ran past a 320 phone in Arabic. */
const WRAPPING_BUTTON = "inline-flex min-h-11 max-w-full items-center justify-center gap-2 rounded-xl px-4 py-2 text-start text-[14px] font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#0a285a]";

/** Focus an element once, as it is drawn: a form a press just opened, the hand-over card. */
const focusOnce = (element: HTMLElement | null) => {
  if (element && !element.dataset.focused) {
    element.dataset.focused = "1";
    element.focus({ preventScroll: false });
  }
};

/** A week day's name in the page's language, from a known Sunday. */
function dayName(day: WeekDay, arabic: boolean, width: "short" | "long" = "short"): string {
  const index = WEEK_DAYS.indexOf(day);
  return new Date(Date.UTC(2024, 0, 7 + index, 12)).toLocaleDateString(arabic ? "ar-KW-u-nu-latn" : "en-GB", { weekday: width, timeZone: "UTC" });
}

export default function AdminCouriers() {
  usePortalTitle("admin.couriers");
  return <AdminShell need="delivery.assign">{() => <Couriers />}</AdminShell>;
}

function Couriers() {
  const { t, tError } = useTranslation();
  const list = trpc.dispatch.couriers.details.useQuery();
  const utils = trpc.useUtils();
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<number | null>(null);
  const [suspending, setSuspending] = useState<{ id: number; name: string } | null>(null);

  const refresh = () => {
    void utils.dispatch.couriers.details.invalidate();
    void utils.dispatch.couriers.list.invalidate();
  };
  const refused = (error: { message: string }) => toast.error(tError(error.message));

  const create = trpc.dispatch.couriers.create.useMutation({
    onSuccess: () => {
      toast.success(t("dispatch.created"));
      setAdding(false);
      refresh();
    },
    onError: refused,
  });
  const update = trpc.dispatch.couriers.update.useMutation({
    onSuccess: () => {
      toast.success(t("courier.saved"));
      setEditing(null);
      refresh();
    },
    onError: refused,
  });
  const setStatus = trpc.dispatch.couriers.setStatus.useMutation({
    onSuccess: () => { setSuspending(null); refresh(); },
    onError: error => { setSuspending(null); refused(error); },
  });

  const companies = list.data?.companies ?? [];
  const ready = list.data?.ready ?? true;
  /* With no company yet, the form is the page: there is nothing else to do. */
  const formOpen = adding || (list.data !== undefined && companies.length === 0);

  return (
    <>
      <PageHeader
        title={t("admin.couriers")}
        description={t("admin.couriersNote")}
        actions={formOpen ? null : (
          <button type="button" onClick={() => setAdding(true)} className={buttonClass.primary}>
            <Plus className="size-4" aria-hidden />{t("courier.add")}
          </button>
        )}
      />

      {list.data && !ready ? <Notice tone="warning" className="mb-4">{t("courier.notOpen")}</Notice> : null}

      {formOpen ? (
        <div className="mb-6">
          <CompanyForm
            title={t("dispatch.newCourier")}
            initial={EMPTY_COURIER}
            ready={ready}
            idPrefix="courier-new"
            submitLabel={t("dispatch.create")}
            submitIcon={<Plus className="size-4" aria-hidden />}
            pending={create.isPending}
            onCancel={companies.length > 0 ? () => setAdding(false) : undefined}
            onSubmit={draft => create.mutate(apiOf(draft, ready))}
          />
        </div>
      ) : null}

      {list.isLoading ? (
        <SkeletonCards count={2} label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => companies.length === 0 ? (
            formOpen ? null : <EmptyState title={t("dispatch.noCompanies")} />
          ) : (
            <ul className="space-y-4">
              {companies.map(company => (
                <li key={company.id} className="rounded-3xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
                  <div className="p-4 sm:p-5">
                    <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-3">
                      <div className="flex min-w-0 flex-1 basis-64 items-center gap-3.5">
                        <span className="grid size-12 shrink-0 place-items-center rounded-2xl bg-[#e7edf5] text-[#0a285a]"><Building2 className="size-6" aria-hidden /></span>
                        <div className="min-w-0">
                          {/* A heading, so each company's drivers below sit under it. */}
                          <h2 className="text-[17px] font-bold leading-6 text-[#0a285a]">
                            <span dir="auto">{company.name}</span>
                            {company.nameAr ? <span className="font-semibold ink-muted" dir="auto"> · {company.nameAr}</span> : null}
                          </h2>
                          <ContactLine company={company} />
                        </div>
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <Pill tone={company.status === "active" ? "good" : "danger"}>
                          {t(company.status === "active" ? "dispatch.statusActive" : "dispatch.statusSuspended")}
                        </Pill>
                        {ready && editing !== company.id ? (
                          <button type="button" onClick={() => setEditing(company.id)} className={smallButtonClass.secondary}>
                            <Pencil className="size-3.5" aria-hidden />{t("courier.edit")}
                          </button>
                        ) : null}
                        <button
                          type="button"
                          disabled={setStatus.isPending}
                          onClick={() => company.status === "active"
                            ? setSuspending({ id: company.id, name: company.name })
                            : setStatus.mutate({ courierId: company.id, status: "active" })}
                          className={company.status === "active" ? smallButtonClass.quietDanger : smallButtonClass.secondary}
                        >
                          {t(company.status === "active" ? "dispatch.suspend" : "dispatch.restore")}
                        </button>
                      </div>
                    </div>

                    {editing === company.id ? (
                      <div className="mt-4">
                        <CompanyForm
                          title={t("courier.edit")}
                          initial={courierDraftOf(company)}
                          ready={ready}
                          idPrefix={`courier-${company.id}`}
                          submitLabel={t("courier.save")}
                          submitIcon={<Check className="size-4" aria-hidden />}
                          pending={update.isPending}
                          onCancel={() => setEditing(null)}
                          onSubmit={draft => update.mutate({ courierId: company.id, ...apiOf(draft, true) })}
                          embedded
                        />
                      </div>
                    ) : (
                      <Facts company={company} />
                    )}
                  </div>

                  <Drivers courierId={company.id} companyName={company.name} />
                </li>
              ))}
            </ul>
          )}
        </QueryGate>
      )}

      <ConfirmDialog
        open={suspending !== null}
        title={t("dispatch.suspendTitle", { name: isolate(suspending?.name ?? "") })}
        body={t("dispatch.suspendBody")}
        confirmLabel={t("dispatch.suspend")}
        tone="danger"
        pending={setStatus.isPending}
        onConfirm={() => suspending && setStatus.mutate({ courierId: suspending.id, status: "suspended" })}
        onClose={() => setSuspending(null)}
      />
    </>
  );
}

/**
 * The form's draft as the API takes it. Before 0097 only the four fields the
 * table had are sent, so a company is never refused for a detail the
 * database cannot hold yet.
 */
function apiOf(draft: CourierDraft, ready: boolean) {
  const basic = {
    name: draft.name.trim(),
    nameAr: draft.nameAr.trim() || null,
    contactPhone: draft.contactPhone.trim() || null,
    contactEmail: draft.contactEmail.trim() || null,
  };
  if (!ready) return basic;
  return {
    ...basic,
    contactName: draft.contactName.trim() || null,
    addressLine: draft.addressLine.trim() || null,
    governorate: draft.governorate || null,
    commercialRegistration: draft.commercialRegistration.trim() || null,
    tradeLicence: draft.tradeLicence.trim() || null,
    licenceExpiresOn: draft.licenceExpiresOn || null,
    areas: draft.areas,
    vehicles: draft.vehicles,
    workDays: draft.workDays,
    worksFrom: draft.worksFrom || null,
    worksUntil: draft.worksUntil || null,
    collectsCash: draft.collectsCash,
    cashLimit: draft.collectsCash ? draft.cashLimit.trim() || null : null,
    payoutIban: draft.payoutIban.trim() || null,
    payoutAccountName: draft.payoutAccountName.trim() || null,
    notes: draft.notes.trim() || null,
  };
}

/** Who to call there: the contact person, the phone and the email, each isolated. */
function ContactLine({ company }: { company: Company }) {
  const parts = [company.contactName, company.contactPhone ? readableNumber(company.contactPhone) : null, company.contactEmail].filter((part): part is string => Boolean(part));
  if (parts.length === 0) return null;
  return (
    <p className="mt-0.5 text-[13px] text-[#536b8c]">
      {parts.map((part, index) => (
        <span key={index}>
          {index > 0 ? " · " : null}
          {/* Latin values on an Arabic page: isolated, never given the block a
              direction of their own. */}
          <bdi>{part}</bdi>
        </span>
      ))}
    </p>
  );
}

/** What the company does, as a row of facts with their icons. */
function Facts({ company }: { company: Company }) {
  const { t, isArabic } = useTranslation();
  const money = useMoney();
  const date = useDateFormat();
  const today = kuwaitDay(new Date());
  const facts: { icon: LucideIcon; text: string; tone?: "warning" | "danger" }[] = [];
  const office = zoneLabel(company.governorate, isArabic);
  if (office) facts.push({ icon: MapPin, text: t("courier.factOffice", { area: office }) });
  if (company.areas && company.areas.length > 0 && company.areas.length < GOVERNORATES.length) {
    facts.push({ icon: MapPin, text: t("courier.factCovers", { areas: company.areas.map(area => zoneLabel(area, isArabic) ?? area).join(isArabic ? "، " : ", ") }) });
  } else if (company.areas !== null || company.vehicles || company.workDays) {
    facts.push({ icon: MapPin, text: t("courier.factCoversAll") });
  }
  const days = WEEK_DAYS.filter(day => company.workDays?.includes(day)).map(day => dayName(day, isArabic)).join(isArabic ? "، " : ", ");
  const hours = company.worksFrom && company.worksUntil ? `${company.worksFrom.slice(0, 5)}–${company.worksUntil.slice(0, 5)}` : "";
  if (days || hours) facts.push({ icon: Clock, text: [days, hours].filter(Boolean).join(" ") });
  if (company.collectsCash === false) facts.push({ icon: Banknote, text: t("courier.factNoCash") });
  else if (company.cashLimit) facts.push({ icon: Banknote, text: t("courier.factCashUpTo", { amount: money({ amount: company.cashLimit, currencyCode: "KWD" }) }) });
  if (company.commercialRegistration) facts.push({ icon: FileBadge, text: t("courier.factCr", { number: company.commercialRegistration }) });
  const licence = licenceState(company.licenceExpiresOn, today);
  if (licence !== "none" && company.licenceExpiresOn) {
    const shown = date(`${company.licenceExpiresOn}T12:00:00+03:00`);
    facts.push({
      icon: FileBadge,
      text: t(licence === "expired" ? "courier.licenceExpired" : licence === "soon" ? "courier.licenceSoon" : "courier.licenceValid", { date: shown }),
      tone: licence === "expired" ? "danger" : licence === "soon" ? "warning" : undefined,
    });
  }
  if (company.payoutIban) facts.push({ icon: Banknote, text: t("courier.factPayout", { iban: `${company.payoutIban.slice(0, 4)} •••• ${company.payoutIban.slice(-4)}` }) });
  const vehicles = (company.vehicles ?? []).filter((vehicle): vehicle is Vehicle => (VEHICLES as readonly string[]).includes(vehicle));

  if (facts.length === 0 && vehicles.length === 0 && !company.addressLine && !company.notes) return null;
  return (
    <div className="mt-4 space-y-3">
      {vehicles.length > 0 ? (
        <ul className="flex flex-wrap gap-2" aria-label={t("courier.sectionVehicles")}>
          {vehicles.map(vehicle => {
            const Icon = VEHICLE_ICON[vehicle];
            return (
              <li key={vehicle} className="inline-flex items-center gap-2 rounded-xl bg-[#eef2f9] px-3 py-2 text-[13px] font-semibold text-[#0a285a]">
                <Icon className="size-5" aria-hidden />{t(VEHICLE_WORD[vehicle])}
              </li>
            );
          })}
        </ul>
      ) : null}
      {facts.length > 0 ? (
        <ul className="flex flex-wrap gap-x-4 gap-y-2 text-[13px]">
          {facts.map((fact, index) => {
            const Icon = fact.icon;
            return (
              <li key={index} className={`inline-flex items-center gap-1.5 ${fact.tone === "danger" ? "font-bold text-[#8c2f22]" : fact.tone === "warning" ? "font-bold text-[#7a4b06]" : "text-[#3d5376]"}`}>
                <Icon className="size-4 shrink-0" aria-hidden /><span><bdi>{fact.text}</bdi></span>
              </li>
            );
          })}
        </ul>
      ) : null}
      {company.addressLine ? <p className="text-[13px] text-[#3d5376]" dir="auto">{company.addressLine}</p> : null}
      {company.notes ? (
        <div className="rounded-xl bg-[#f4f6fb] px-3.5 py-2.5 text-[13px] leading-5 text-[#3d5376]">
          <p className="flex items-center gap-1.5 text-[12px] font-bold text-[#0a285a]"><NotebookPen className="size-4" aria-hidden />{t("courier.notesTitle")}</p>
          <p className="mt-0.5 whitespace-pre-line" dir="auto">{company.notes}</p>
        </div>
      ) : null}
    </div>
  );
}

/**
 * A company's details, for a new company and for changing one: grouped by
 * what they are for, every box held to `courierProblems` with its problem
 * said under it on Save and the first one focused. Before 0097 it is the four
 * fields the table had.
 */
function CompanyForm({ title, initial, ready, idPrefix, submitLabel, submitIcon, pending, onSubmit, onCancel, embedded = false }: {
  title: string;
  initial: CourierDraft;
  ready: boolean;
  idPrefix: string;
  submitLabel: string;
  submitIcon: ReactNode;
  pending: boolean;
  onSubmit: (draft: CourierDraft) => void;
  onCancel?: () => void;
  embedded?: boolean;
}) {
  const { t, isArabic } = useTranslation();
  const [draft, setDraft] = useState<CourierDraft>(initial);
  const set = <K extends keyof CourierDraft>(key: K, value: CourierDraft[K]) => setDraft(current => ({ ...current, [key]: value }));
  const problems = courierProblems(draft);
  const keys: Record<string, MessageKey> = {
    nameNeeded: "courier.problem.nameNeeded",
    phoneShape: "courier.problem.phoneShape",
    emailShape: "courier.problem.emailShape",
    ibanInvalid: "courier.problem.ibanInvalid",
    dayInvalid: "courier.problem.dayInvalid",
    hoursBoth: "courier.problem.hoursBoth",
    hoursOrder: "courier.problem.hoursOrder",
    cashLimitShape: "courier.problem.cashLimitShape",
  };
  const fields: CourierField[] = ready
    ? ["name", "contactPhone", "contactEmail", "licenceExpiresOn", "worksFrom", "worksUntil", "cashLimit", "payoutIban"]
    : ["name", "contactPhone", "contactEmail"];
  const check = useFormProblems(
    Object.fromEntries(fields.map(field => [field, problems[field] ? keys[problems[field]!] : null])) as Record<CourierField, MessageKey | null>,
    Object.fromEntries(fields.map(field => [field, `${idPrefix}-${field}`])) as Record<CourierField, string>,
  );
  const error = (field: CourierField) => {
    const key = check.shown(field);
    return key ? t(key) : undefined;
  };
  const id = (field: CourierField) => `${idPrefix}-${field}`;
  const ibanSaved = draft.payoutIban.trim() && !problems.payoutIban ? ibanReadAs(draft.payoutIban) : null;
  const toggle = <T extends string>(list: T[], value: T) => (list.includes(value) ? list.filter(entry => entry !== value) : [...list, value]);

  return (
    <form
      noValidate
      onSubmit={event => {
        event.preventDefault();
        if (check.passes()) onSubmit(draft);
      }}
      className={embedded ? "rounded-2xl border border-[#e1e7ef] bg-[#fafbfd] p-4" : "rounded-3xl border border-[#e3e8f0] bg-white p-4 shadow-[0_1px_2px_rgba(10,40,90,0.05)] sm:p-5"}
    >
      <h2 className="text-[17px] font-bold text-[#0a285a]">{title}</h2>

      <Section title={t("courier.sectionCompany")} icon={Building2}>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label={t("dispatch.companyName")} error={error("name")}>
            <input id={id("name")} dir="auto" value={draft.name} maxLength={COURIER_LIMITS.name} onChange={e => set("name", e.target.value)} className={fieldClass} />
          </Field>
          <Field label={t("dispatch.companyNameAr")} optional>
            <input dir="rtl" lang="ar" value={draft.nameAr} maxLength={COURIER_LIMITS.nameAr} onChange={e => set("nameAr", e.target.value)} className={fieldClass} />
          </Field>
          {ready ? (
            <Field label={t("courier.contactName")} optional>
              <input dir="auto" value={draft.contactName} maxLength={COURIER_LIMITS.contactName} onChange={e => set("contactName", e.target.value)} className={fieldClass} />
            </Field>
          ) : null}
          <Field label={t("dispatch.companyPhone")} optional error={error("contactPhone")}>
            <input id={id("contactPhone")} value={draft.contactPhone} maxLength={COURIER_LIMITS.contactPhone} dir="ltr" inputMode="tel" type="tel" autoComplete="off" onChange={e => set("contactPhone", e.target.value)} className={fieldClass} />
          </Field>
          <Field label={t("dispatch.companyEmail")} optional error={error("contactEmail")} className={ready ? "sm:col-span-2" : ""}>
            <input id={id("contactEmail")} value={draft.contactEmail} maxLength={COURIER_LIMITS.contactEmail} dir="ltr" type="email" autoComplete="off" onChange={e => set("contactEmail", e.target.value)} className={fieldClass} />
          </Field>
        </div>
      </Section>

      {ready ? (
        <>
          <Section title={t("courier.sectionOffice")} icon={MapPin}>
            <div className="grid gap-4 sm:grid-cols-[2fr_1fr]">
              <Field label={t("courier.addressLine")} optional>
                <input dir="auto" value={draft.addressLine} maxLength={COURIER_LIMITS.addressLine} onChange={e => set("addressLine", e.target.value)} className={fieldClass} />
              </Field>
              <Field label={t("courier.governorate")} optional>
                <Select value={draft.governorate} onChange={e => set("governorate", e.target.value as CourierDraft["governorate"])} className={fieldClass}>
                  <option value="">{t("courier.chooseGovernorate")}</option>
                  {GOVERNORATES.map(area => <option key={area} value={area}>{zoneLabel(area, isArabic)}</option>)}
                </Select>
              </Field>
            </div>
          </Section>

          <Section title={t("courier.sectionPapers")} icon={FileBadge}>
            <div className="grid gap-4 sm:grid-cols-3">
              <Field label={t("courier.commercialRegistration")} optional>
                <input dir="ltr" value={draft.commercialRegistration} maxLength={COURIER_LIMITS.commercialRegistration} onChange={e => set("commercialRegistration", e.target.value)} className={fieldClass} />
              </Field>
              <Field label={t("courier.tradeLicence")} optional>
                <input dir="ltr" value={draft.tradeLicence} maxLength={COURIER_LIMITS.tradeLicence} onChange={e => set("tradeLicence", e.target.value)} className={fieldClass} />
              </Field>
              <Field label={t("courier.licenceExpiresOn")} optional error={error("licenceExpiresOn")}>
                <input id={id("licenceExpiresOn")} type="date" value={draft.licenceExpiresOn} onChange={e => set("licenceExpiresOn", e.target.value)} className={fieldClass} />
              </Field>
            </div>
          </Section>

          <Section title={t("courier.sectionWork")} icon={Clock}>
            <Chips
              legend={t("courier.areas")}
              hint={t("courier.areasHint")}
              options={GOVERNORATES.map(area => ({ value: area, label: zoneLabel(area, isArabic) ?? area }))}
              chosen={draft.areas}
              onToggle={area => set("areas", toggle(draft.areas, area))}
            />
            <Chips
              legend={t("courier.workDays")}
              options={WEEK_DAYS.map(day => ({ value: day, label: dayName(day, isArabic, "long") }))}
              chosen={draft.workDays}
              onToggle={day => set("workDays", toggle(draft.workDays, day))}
            />
            <fieldset className="grid max-w-md grid-cols-2 gap-4">
              <legend className="col-span-2 mb-1 text-[13px] font-semibold text-[#0a285a]">{t("courier.workingHours")}</legend>
              <Field label={t("courier.worksFrom")} optional error={error("worksFrom")}>
                <input id={id("worksFrom")} type="time" value={draft.worksFrom} onChange={e => set("worksFrom", e.target.value)} className={fieldClass} />
              </Field>
              <Field label={t("courier.worksUntil")} optional error={error("worksUntil")}>
                <input id={id("worksUntil")} type="time" value={draft.worksUntil} onChange={e => set("worksUntil", e.target.value)} className={fieldClass} />
              </Field>
            </fieldset>
          </Section>

          <Section title={t("courier.sectionVehicles")} icon={Truck}>
            <fieldset>
              <legend className="sr-only">{t("courier.sectionVehicles")}</legend>
              <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
                {VEHICLES.map(vehicle => {
                  const Icon = VEHICLE_ICON[vehicle];
                  const on = draft.vehicles.includes(vehicle);
                  return (
                    <label key={vehicle} className={`flex cursor-pointer flex-col items-center gap-1.5 rounded-2xl border-2 px-2 py-3 text-[13px] font-bold ${on ? "border-[#0a285a] bg-[#eef2f9] text-[#0a285a]" : "border-[#e1e7ef] bg-white text-[#3d5376] hover:bg-[#f0f2f5]"}`}>
                      <input type="checkbox" checked={on} onChange={() => set("vehicles", toggle(draft.vehicles, vehicle))} className="sr-only" />
                      <Icon className="size-7" aria-hidden />
                      {t(VEHICLE_WORD[vehicle])}
                      {on ? <Check className="size-4" aria-hidden /> : <span className="size-4" aria-hidden />}
                    </label>
                  );
                })}
              </div>
            </fieldset>
          </Section>

          <Section title={t("courier.sectionCash")} icon={Banknote}>
            <Toggle checked={draft.collectsCash} onChange={value => set("collectsCash", value)} label={t("courier.collectsCash")} />
            {draft.collectsCash ? (
              <Field label={t("courier.cashLimit")} optional hint={t("courier.cashLimitHint")} error={error("cashLimit")} className="max-w-xs">
                <input id={id("cashLimit")} dir="ltr" inputMode="decimal" value={draft.cashLimit} maxLength={20} onChange={e => set("cashLimit", e.target.value)} className={fieldClass} />
              </Field>
            ) : null}
          </Section>

          <Section title={t("courier.sectionPayout")} icon={Banknote}>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label={t("courier.payoutIban")} optional error={error("payoutIban")} hint={ibanSaved ? t("admin.ibanReadAs", { iban: ibanSaved }) : undefined}>
                <input id={id("payoutIban")} dir="ltr" value={draft.payoutIban} maxLength={42} autoCapitalize="characters" spellCheck={false} onChange={e => set("payoutIban", e.target.value)} className={fieldClass} />
              </Field>
              <Field label={t("courier.payoutAccountName")} optional>
                <input dir="auto" value={draft.payoutAccountName} maxLength={COURIER_LIMITS.payoutAccountName} onChange={e => set("payoutAccountName", e.target.value)} className={fieldClass} />
              </Field>
            </div>
          </Section>

          <Section title={t("courier.notes")} icon={NotebookPen}>
            <Field label={t("courier.notes")} optional hint={t("courier.notesHint")}>
              <textarea dir="auto" rows={3} value={draft.notes} maxLength={COURIER_LIMITS.notes} onChange={e => set("notes", e.target.value)} className={`${fieldClass} h-auto py-2.5`} />
            </Field>
          </Section>
        </>
      ) : null}

      <div className="mt-6 flex flex-wrap justify-end gap-2 border-t border-[#eef1f5] pt-4">
        {onCancel ? <button type="button" onClick={onCancel} className={buttonClass.secondary}>{t("common.cancel")}</button> : null}
        <button type="submit" disabled={pending} className={buttonClass.primary}>
          {pending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : submitIcon}{submitLabel}
        </button>
      </div>
    </form>
  );
}

/** One group of the form, under its icon and name. */
function Section({ title, icon: Icon, children }: { title: string; icon: LucideIcon; children: ReactNode }) {
  return (
    <section className="mt-6 space-y-4 border-t border-[#eef1f5] pt-5 first-of-type:mt-4 first-of-type:border-t-0 first-of-type:pt-0">
      <h3 className="flex items-center gap-2.5 text-[15px] font-bold text-[#0a285a]">
        <span aria-hidden className="grid size-9 place-items-center rounded-xl bg-[#eef2f9]"><Icon className="size-5" /></span>
        {title}
      </h3>
      {children}
    </section>
  );
}

/** A choice of several, as chips that are checkboxes. */
function Chips<T extends string>({ legend, hint, options, chosen, onToggle }: {
  legend: string;
  hint?: string;
  options: { value: T; label: string }[];
  chosen: T[];
  onToggle: (value: T) => void;
}) {
  return (
    <fieldset>
      <legend className="text-[13px] font-semibold text-[#0a285a]">{legend}</legend>
      {hint ? <p className="mt-0.5 text-[12px] ink-muted">{hint}</p> : null}
      <div className="mt-2 flex flex-wrap gap-2">
        {options.map(option => {
          const on = chosen.includes(option.value);
          return (
            <label key={option.value} className={`inline-flex min-h-10 cursor-pointer items-center gap-1.5 rounded-full border px-3.5 text-[13px] font-semibold ${on ? "border-[#0a285a] bg-[#0a285a] text-white" : "border-[#cfd9e6] bg-white text-[#3d5376] hover:bg-[#f0f2f5]"}`}>
              <input type="checkbox" checked={on} onChange={() => onToggle(option.value)} className="sr-only" />
              {on ? <Check className="size-4" aria-hidden /> : null}
              {option.label}
            </label>
          );
        })}
      </div>
    </fieldset>
  );
}

/**
 * A company's drivers: who has a login, a new login made and handed over, and
 * an account that already exists attached, folded under the rest.
 */
function Drivers({ courierId, companyName }: { courierId: number; companyName: string }) {
  const { t, tError, locale } = useTranslation();
  const members = trpc.dispatch.couriers.members.useQuery({ courierId });
  const utils = trpc.useUtils();
  const [removing, setRemoving] = useState<{ userId: number; name: string } | null>(null);
  const [handOver, setHandOver] = useState<{ name: string; email: string; password: string } | null>(null);
  const [open, setOpen] = useState<"new" | "existing" | null>(null);

  const refresh = () => {
    void utils.dispatch.couriers.members.invalidate({ courierId });
    void utils.dispatch.couriers.details.invalidate();
  };
  const refused = (error: { message: string }) => toast.error(tError(error.message));
  const remove = trpc.dispatch.couriers.removeMember.useMutation({
    onSuccess: () => { setRemoving(null); toast.success(t("dispatch.memberRemoved")); refresh(); },
    onError: error => { setRemoving(null); refused(error); },
  });
  const sendReset = trpc.dispatch.couriers.sendDriverReset.useMutation({
    onSuccess: result => toast[result.sent ? "success" : "error"](result.sent ? t("admin.resetSentTo", { email: result.email }) : t("admin.resetNotConfigured")),
    onError: refused,
  });

  const rows = members.data ?? [];
  /* Where a driver signs in: the delivery portal's own address, as this
     page's own scheme and port reach it (`portalHref`). */
  const { url, host } = useMemo(() => {
    const href = portalHref("delivery");
    try {
      const parsed = new URL(href, window.location.origin);
      return parsed.host.startsWith("delivery.") ? { url: parsed.origin, host: parsed.host } : { url: "https://delivery.netlet.net", host: "delivery.netlet.net" };
    } catch {
      return { url: "https://delivery.netlet.net", host: "delivery.netlet.net" };
    }
  }, []);

  return (
    <div className="border-t border-[#eef1f5] bg-[#fafbfd] p-4 sm:p-5">
      <h3 className="flex items-center gap-2.5 text-[15px] font-bold text-[#0a285a]">
        <span aria-hidden className="grid size-9 place-items-center rounded-xl bg-white text-[#0a285a] ring-1 ring-[#e3e8f0]"><Truck className="size-5" /></span>
        {t("courier.drivers")}
      </h3>
      {rows.length === 0 ? (
        <p className="mt-2 text-[13px] ink-muted">{t("courier.noDrivers")}</p>
      ) : (
        <ul className="mt-3 divide-y divide-[#eef1f5] rounded-2xl border border-[#e1e7ef] bg-white">
          {rows.map(row => (
            <li key={row.id} className="flex flex-wrap items-center gap-3 px-3.5 py-3">
              <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-full bg-[#ffab85] text-[15px] font-extrabold text-[#0a1f45]">
                {[...(row.name || row.email || "·").trim()][0]?.toLocaleUpperCase()}
              </span>
              <div className="min-w-0 flex-1 basis-40">
                {row.name ? <p dir="auto" className="truncate text-[14px] font-semibold text-[#0a285a]">{row.name}</p> : null}
                {contactLine(row) ? <p className="truncate text-[13px] ink-muted"><bdi dir="ltr">{contactLine(row)}</bdi></p> : null}
              </div>
              <div className="flex flex-wrap gap-2">
                {row.email ? (
                  <button type="button" disabled={sendReset.isPending} onClick={() => sendOnce(sendReset, { courierId, userId: row.userId, locale })} className={smallButtonClass.secondary}>
                    <KeyRound className="size-3.5" aria-hidden />{t("courier.sendReset")}
                  </button>
                ) : null}
                <button
                  type="button"
                  aria-label={t("dispatch.removeMember", { id: isolate(accountName(row)) })}
                  disabled={remove.isPending}
                  onClick={() => setRemoving({ userId: row.userId, name: accountName(row) })}
                  className={`${smallButtonClass.quietDanger} w-9 px-0`}
                >
                  <Trash2 className="size-4" aria-hidden />
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}

      {handOver ? (
        <HandOver {...handOver} url={url} host={host} onDone={() => setHandOver(null)} />
      ) : open === "new" ? (
        <NewDriver courierId={courierId} host={host} companyName={companyName} onCancel={() => setOpen(null)} onMade={made => { setOpen(null); setHandOver(made); refresh(); }} />
      ) : open === "existing" ? (
        <AttachExisting courierId={courierId} onCancel={() => setOpen(null)} onAttached={() => { setOpen(null); refresh(); }} />
      ) : (
        /* The two ways to give a driver a login, each one press away, so a
           page of companies is not a page of forms. */
        <div className="mt-3 flex flex-wrap gap-2">
          <button type="button" onClick={() => setOpen("new")} className={`${WRAPPING_BUTTON} bg-[#0a285a] text-white hover:bg-[#0d3372]`}>
            <UserPlus className="size-4" aria-hidden />{t("courier.newDriver")}
          </button>
          <button type="button" onClick={() => setOpen("existing")} className={`${WRAPPING_BUTTON} border border-[#cfd9e6] bg-white text-[#0a285a] hover:bg-[#f0f2f5]`}>
            <Link2 className="size-4" aria-hidden />{t("courier.attachExisting")}
          </button>
        </div>
      )}

      <ConfirmDialog
        open={removing !== null}
        title={t("dispatch.removeMemberTitle", { name: isolate(removing?.name ?? "") })}
        body={t("dispatch.removeMemberBody")}
        confirmLabel={t("admin.removeMember")}
        tone="danger"
        icon={<UserMinus className="size-5" aria-hidden />}
        pending={remove.isPending}
        onConfirm={() => removing && remove.mutate({ courierId, userId: removing.userId })}
        onClose={() => setRemoving(null)}
      />
    </div>
  );
}

/** A driver's login, made in one step: their name, the email they sign in with, a password. */
function NewDriver({ courierId, host, companyName, onMade, onCancel }: {
  courierId: number;
  host: string;
  companyName: string;
  onMade: (made: { name: string; email: string; password: string }) => void;
  onCancel: () => void;
}) {
  const { t, tError } = useTranslation();
  const [fresh, setFresh] = useState({ name: "", email: "", password: "" });
  const prefix = `courier-${courierId}-driver`;
  const check = useFormProblems({
    name: fresh.name.trim() ? null : "courier.driverNameNeeded",
    email: emailProblem(fresh.email),
    password: checkPassword(fresh.password).acceptable ? null : "admin.formNeedPassword",
  }, { name: `${prefix}-name`, email: `${prefix}-email`, password: `${prefix}-password` });
  const add = trpc.dispatch.couriers.addNewDriver.useMutation({
    onSuccess: (_answer, variables) => {
      toast.success(t("courier.driverCreated"));
      onMade({ name: variables.name, email: variables.email, password: variables.password });
      setFresh({ name: "", email: "", password: "" });
      check.reset();
    },
    onError: error => toast.error(tError(error.message)),
  });
  const shown = (key: "name" | "email" | "password") => {
    const problem = check.shown(key);
    return problem ? t(problem, { min: MIN_PASSWORD_LENGTH }) : undefined;
  };

  return (
    <form
      noValidate
      onSubmit={event => {
        event.preventDefault();
        if (check.passes()) sendOnce(add, { courierId, name: fresh.name.trim(), email: fresh.email.trim(), password: fresh.password });
      }}
      className="mt-4 rounded-2xl border border-[#e1e7ef] bg-white p-4"
      aria-label={`${t("courier.newDriver")}, ${companyName}`}
    >
      <p className="flex items-center gap-2 text-[15px] font-bold text-[#0a285a]"><UserPlus className="size-5" aria-hidden />{t("courier.newDriver")}</p>
      <p className="mt-0.5 text-[13px] ink-muted">{t("courier.newDriverNote", { host })}</p>
      <div className="mt-3 grid gap-4 md:grid-cols-3">
        <Field label={t("courier.driverName")} error={shown("name")}>
          <input id={`${prefix}-name`} ref={focusOnce} dir="auto" autoComplete="off" value={fresh.name} maxLength={255} onChange={e => setFresh({ ...fresh, name: e.target.value })} className={fieldClass} />
        </Field>
        <Field label={t("courier.driverEmail")} error={shown("email")}>
          <input id={`${prefix}-email`} dir="ltr" type="email" autoComplete="off" autoCapitalize="none" spellCheck={false} value={fresh.email} maxLength={320} onChange={e => setFresh({ ...fresh, email: e.target.value })} className={fieldClass} />
        </Field>
        <Field label={t("courier.driverPassword")} error={shown("password")}>
          <PasswordBox id={`${prefix}-password`} value={fresh.password} onChange={password => setFresh({ ...fresh, password })} />
        </Field>
      </div>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <button type="submit" disabled={add.isPending} className={buttonClass.primary}>
          {add.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <UserPlus className="size-4" aria-hidden />}
          {t("courier.createDriver")}
        </button>
        <button type="button" onClick={() => setFresh({ ...fresh, password: makePassword() })} className={buttonClass.secondary}>
          <Wand2 className="size-4" aria-hidden />{t("courier.suggestPassword")}
        </button>
        <button type="button" onClick={onCancel} className={buttonClass.secondary}>{t("common.cancel")}</button>
      </div>
    </form>
  );
}

/**
 * What to give the driver, once: where to sign in, the email and the
 * password, with Copy and Share. It is drawn from what was typed on this page
 * and nothing else; going away from it loses the password for good.
 */
function HandOver({ name, email, password, url, host, onDone }: { name: string; email: string; password: string; url: string; host: string; onDone: () => void }) {
  const { t } = useTranslation();
  const [copied, setCopied] = useState(false);
  const text = t("courier.handText", { url, email, password });
  const canShare = typeof navigator !== "undefined" && typeof navigator.share === "function";
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error(t("error.serverProblem"));
    }
  };
  return (
    <section ref={focusOnce} tabIndex={-1} aria-labelledby={`hand-${email}`} className="mt-4 rounded-2xl border-2 border-[#0a285a] bg-white p-4 outline-none">
      <h4 id={`hand-${email}`} className="flex items-center gap-2 text-[16px] font-bold text-[#0a285a]">
        <span aria-hidden className="grid size-9 place-items-center rounded-xl bg-[#e6f4ea] text-[#1f6a35]"><Check className="size-5" /></span>
        <span>{t("courier.handTitle", { name: isolate(name) })}</span>
      </h4>
      <dl className="mt-3 grid gap-2 text-[14px]">
        {[
          [t("courier.handWhere"), host],
          [t("courier.handEmail"), email],
          [t("courier.handPassword"), password],
        ].map(([label, value]) => (
          <div key={label} className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5 rounded-xl bg-[#f4f6fb] px-3.5 py-2.5">
            <dt className="text-[12px] font-bold ink-muted">{label}</dt>
            <dd className="min-w-0 font-mono text-[15px] font-bold text-[#0a285a]"><bdi dir="ltr">{value}</bdi></dd>
          </div>
        ))}
      </dl>
      <p className="mt-2 text-[12px] leading-5 ink-muted">{t("courier.handOnce")}</p>
      <div className="mt-3 flex flex-wrap gap-2">
        <button type="button" onClick={() => void copy()} className={buttonClass.secondary}>
          {copied ? <Check className="size-4" aria-hidden /> : <Copy className="size-4" aria-hidden />}
          {t(copied ? "courier.handCopied" : "courier.handCopy")}
        </button>
        {canShare ? (
          <button type="button" onClick={() => void navigator.share({ text }).catch(() => undefined)} className={buttonClass.secondary}>
            <Share2 className="size-4" aria-hidden />{t("courier.handShare")}
          </button>
        ) : null}
        <button type="button" onClick={onDone} className={buttonClass.primary}>{t("courier.handDone")}</button>
      </div>
      <span role="status" className="sr-only">{copied ? t("courier.handCopied") : ""}</span>
    </section>
  );
}

/** An account the driver made on the shop themselves, attached by its email or number. */
function AttachExisting({ courierId, onAttached, onCancel }: { courierId: number; onAttached: () => void; onCancel: () => void }) {
  const { t, tError } = useTranslation();
  const [account, setAccount] = useState("");
  const inputId = `courier-${courierId}-account`;
  const memberCheck = useFormProblems({ account: accountProblem(account) }, { account: inputId });
  const accountShown = memberCheck.shown("account");
  const add = trpc.dispatch.couriers.addMember.useMutation({
    onSuccess: () => { toast.success(t("dispatch.memberAdded")); setAccount(""); memberCheck.reset(); onAttached(); },
    onError: error => toast.error(tError(error.message)),
  });
  return (
    <div className="mt-4 rounded-2xl border border-[#e1e7ef] bg-white">
      <p className="flex items-center gap-2 px-4 pt-4 text-[15px] font-bold text-[#0a285a]"><Link2 className="size-5" aria-hidden />{t("courier.attachExisting")}</p>
      <form
        noValidate
        onSubmit={event => {
          event.preventDefault();
          if (memberCheck.passes()) add.mutate({ courierId, account: account.trim() });
        }}
        className="flex flex-wrap items-end gap-2 p-4"
      >
        <div className="min-w-0 flex-1 basis-56">
          <label htmlFor={inputId} className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.accountField")}</label>
          <input
            id={inputId}
            ref={focusOnce}
            type="text"
            inputMode="email"
            autoComplete="off"
            autoCapitalize="none"
            spellCheck={false}
            value={account}
            dir="ltr"
            aria-invalid={accountShown ? true : undefined}
            aria-describedby={accountShown ? `${inputId}-problem ${inputId}-hint` : `${inputId}-hint`}
            onChange={event => setAccount(event.target.value)}
            className={`${fieldClass} mt-1.5`}
          />
        </div>
        <button type="submit" disabled={add.isPending} className={buttonClass.primary}>
          <UserPlus className="size-4" aria-hidden />{t("dispatch.addMember")}
        </button>
        <button type="button" onClick={onCancel} className={buttonClass.secondary}>{t("common.cancel")}</button>
        {accountShown ? <ProblemLine id={`${inputId}-problem`} className="basis-full">{t(accountShown)}</ProblemLine> : null}
        <p id={`${inputId}-hint`} className="basis-full text-[12px] ink-muted">{t("dispatch.addMemberNoteNumber")}</p>
      </form>
    </div>
  );
}

