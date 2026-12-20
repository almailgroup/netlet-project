/**
 * Who reaches the admin panel, and what they reach when they do.
 *
 * Two separate grants, deliberately not merged into one control:
 *
 * - **Administrator** is NetLet-wide. It clears every vendor, every product,
 *   commission, and this page.
 * - **Vendor membership** is one company, at one rank. A vendor owner runs
 *   their own team from Team; this page exists so an administrator can put
 *   the first person in a vendor, before there is an owner to do it.
 *
 * Everything here needs `platform.manageUsers`, which no vendor rank reaches
 * at any level — otherwise a vendor owner could promote themselves.
 */
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { useLinkedSearch } from "@/hooks/useLinkedSearch";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { AdminShell } from "@/components/admin/AdminShell";
import { QueryGate } from "@/components/ui/QueryGate";
import { Pager } from "@/components/ui/Pager";
import { buttonClass, Card, EmptyState, Field, fieldClass, isolate, PageHeader, Pill, SkeletonRows, smallButtonClass, SearchBox } from "@/components/admin/ui";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useConfirmRemoval } from "@/components/ui/ConfirmRemoval";
import { trpc } from "@/lib/trpc";
import { useTranslation } from "@/hooks/useTranslation";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useFormProblems } from "@/hooks/useFormProblems";
import { accountName, accountProblem, contactLine } from "@/components/admin/account";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { can, VENDOR_ROLES, type VendorRole } from "@shared/inventory/permissions";
import { Link } from "wouter";
import { KeyRound, ShieldCheck, ShieldOff, UserMinus, UserPlus, X } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Select } from "@/components/ui/Select";
import { failedToLoad } from "@/lib/queryState";

export default function AdminPeople() {
  usePortalTitle("admin.people");
  return (
    <AdminShell need={"stores.manage"}>
      {actor => <People selfId={actor.userId} full={can(actor, "platform.manageUsers")} team={can(actor, "team.manage")} />}
    </AdminShell>
  );
}

const ROLE_LABEL: Record<VendorRole, MessageKey> = {
  staff: "admin.roleStaff",
  manager: "admin.roleManager",
  owner: "admin.roleOwner",
};

function asIso(value: Date | string): string {
  const date = value instanceof Date ? value : new Date(value);
  return Number.isNaN(date.getTime()) ? "" : date.toISOString();
}

/* The two moves on this page that change who runs NetLet, or who may act for
   a store, each ask first: one press used to make somebody an administrator,
   which reaches every store, every payout and this page. */
type Pending =
  | { kind: "grant" | "revoke" | "resetTwoStep"; userId: number; name: string }
  | { kind: "remove"; userId: number; name: string; vendorId: number; vendor: string };

/**
 * `full` is a full administrator's: making somebody one and granting one
 * capability on its own, which no team role reaches. A member of NetLet's
 * team whose role opens Stores sees the list for putting people in stores,
 * and the way to the team page where their place on the team is decided.
 */
function People({ selfId, full, team }: { selfId: number; full: boolean; team: boolean }) {
  const { t } = useTranslation();
  const ask = useConfirmRemoval();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  /* A link from the portal's search brings the account's address or number. */
  const [query, setQuery] = useLinkedSearch();
  /* Asked once typing pauses, not on every letter. */
  const asked = usePausedSearch(query);
  const [page, setPage] = useState(1);
  const [asking, setAsking] = useState<Pending | null>(null);
  /*
   * This list is everyone with an account, shoppers included, so it is the one
   * that outgrew its old ceiling of a hundred first — and choosing who
   * administers NetLet from the hundred newest registrations is not a choice.
   */
  const people = trpc.inventory.people.list.useQuery(
    { query: asked || undefined, page },
    { placeholderData: previous => previous },
  );
  // The picker wants every store, not a page of them.
  const vendors = trpc.inventory.vendors.list.useQuery({ pageSize: 200 });

  const refresh = () => void utils.inventory.people.list.invalidate();
  /*
   * The server sends a message key for the refusals a person can act on —
   * "no such account", "you cannot demote yourself", "this is the last
   * administrator", "the store's only owner". Anything else is a fault, and
   * gets the generic line rather than a raw error string in front of a user.
   */
  const fail = (error: { message: string }) =>
    toast.error(isMessageKey(error.message) ? t(error.message) : t("admin.saveFailed"));
  const settle = { onSuccess: () => { setAsking(null); refresh(); toast.success(t("admin.saved")); }, onError: (error: { message: string }) => { setAsking(null); fail(error); } };

  const setAdmin = trpc.inventory.people.setAdmin.useMutation(settle);
  const addToVendor = trpc.inventory.people.addToVendor.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  const removeFromVendor = trpc.inventory.people.removeFromVendor.useMutation(settle);
  /* Two-step sign-in cleared for somebody who lost their phone: said as
     what happened, since an account with none had nothing to reset. */
  const resetTwoStep = trpc.inventory.people.resetTwoStep.useMutation({
    onSuccess: answer => { setAsking(null); toast.success(t(answer.reset ? "people.resetTwoStepDone" : "people.resetTwoStepNone")); },
    onError: error => { setAsking(null); fail(error); },
  });
  const setGrant = trpc.inventory.people.setGrant.useMutation({
    onSuccess: (_reply, input) => { refresh(); toast.success(t(input.granted ? "grants.granted" : "grants.revoked")); },
    onError: fail,
  });

  const rows = people.data?.rows ?? [];
  const vendorRows = vendors.data?.rows ?? [];
  const busy = setAdmin.isPending || removeFromVendor.isPending || resetTwoStep.isPending;

  return (
    <>
      <PageHeader
        title={t("admin.people")}
        description={t("admin.adminNote")}
        /* The count's line is kept while the list is read, or the
           description under it dropped 26px when it arrived. */
        meta={people.data
          ? <span className="font-semibold text-[#3d5376]">{t("admin.peopleCount", { count: people.data.total })}</span>
          : people.isLoading ? <span aria-hidden className="invisible">&nbsp;</span> : null}
      />

      <AddToVendor
        vendors={vendorRows}
        loading={vendors.isLoading}
        pending={addToVendor.isPending}
        onAdd={(vendorId, account, role) => addToVendor.mutate({ vendorId, account, role })}
      />

      {/* What it finds is a line under the box: in the placeholder it was cut at 320. */}
      <SearchBox
        className="mt-6 max-w-md"
        dir="auto"
        value={query}
        onChange={value => { setQuery(value); setPage(1); }}
        label={t("admin.searchPeopleShort")}
        hint={t("admin.searchPeopleHintNumber")}
      />

      <div className="mt-4">
        {people.isLoading ? (
          <SkeletonRows label={t("admin.loading")} />
        ) : failedToLoad(people) ? (
          <QueryGate queries={[people]}>{() => null}</QueryGate>
        ) : rows.length === 0 ? (
          <EmptyState title={t("admin.noPeople")} />
        ) : (
          <>
            <ul className="divide-y divide-[#eef1f5] overflow-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
              {rows.map(person => {
                const name = accountName(person);
                const self = person.id === selfId;
                return (
                  <li key={person.id} className="p-4 sm:px-5">
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="flex flex-wrap items-center gap-2 text-[15px] font-bold text-[#0a285a]">
                          <bdi>{name}</bdi>
                          {person.role === "admin" ? <Pill tone="navy">{t("admin.isAdmin")}</Pill> : null}
                          {person.owner ? <Pill tone="navy">{t("admin.ownerBadge")}</Pill> : null}
                          {self ? <span className="text-[12px] font-semibold ink-muted">{t("admin.you")}</span> : null}
                        </p>
                        {/* An address is an address in any language — isolated so it
                            reads left-to-right, inside a line that still takes the
                            page's side. */}
                        {contactLine(person) ? <p className="mt-0.5 truncate text-[13px] ink-muted"><bdi dir="ltr">{contactLine(person)}</bdi></p> : null}
                        {/* When an account appeared, and whether it is in use. An
                            administrator granting access wants to know they are looking
                            at the colleague who just registered, not a dormant account
                            with a similar name. */}
                        <p className="mt-1 flex flex-wrap gap-x-4 text-[12px] ink-muted">
                          <span>{t("admin.joined")} <time dateTime={asIso(person.createdAt)}>{formatDate(person.createdAt)}</time></span>
                          <span>{t("admin.lastSeen")} <time dateTime={asIso(person.lastSignedIn)}>{formatDate(person.lastSignedIn)}</time></span>
                        </p>
                      </div>

                      <div className="flex flex-wrap items-start gap-2">
                      {person.owner ? (
                        /* The shop's owner stays an administrator: no button the
                           server would refuse, a line saying why instead. */
                        <p className="max-w-[16rem] text-[13px] leading-5 ink-muted">{t("admin.ownerStays")}</p>
                      ) : !full ? (
                        person.role === "admin" && team ? (
                          <Link href="/admin/staff" className={smallButtonClass.secondary}>{t("team.manageLink")}</Link>
                        ) : null
                      ) : person.role === "admin" ? (
                        <button
                          type="button"
                          onClick={() => setAsking({ kind: "revoke", userId: person.id, name })}
                          disabled={busy}
                          className={smallButtonClass.quietDanger}
                        >
                          <ShieldOff className="size-4" aria-hidden />{t("admin.revokeAdmin")}
                        </button>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setAsking({ kind: "grant", userId: person.id, name })}
                          disabled={busy}
                          className={smallButtonClass.secondary}
                        >
                          <ShieldCheck className="size-4" aria-hidden />{t("admin.makeAdmin")}
                        </button>
                      )}
                      {/* For a phone that is lost with its backup codes: never
                          on the reader's own row or the owner's, which the
                          server refuses too. */}
                      {full && !person.owner && person.id !== selfId ? (
                        <button
                          type="button"
                          onClick={() => setAsking({ kind: "resetTwoStep", userId: person.id, name })}
                          disabled={busy}
                          className={smallButtonClass.secondary}
                        >
                          <KeyRound className="size-4" aria-hidden />{t("people.resetTwoStep")}
                        </button>
                      ) : null}
                      </div>
                    </div>

                    {/* One permission on its own (3.3.9): setting commission,
                        without being an administrator. The trail then names who
                        granted it beside every rate this person sets. */}
                    {person.role !== "admin" && full ? (
                      <label className="mt-3 flex items-start gap-2.5 text-[13px] text-[#0a285a]">
                        <input
                          type="checkbox"
                          checked={person.grants.includes("vendor.setCommission")}
                          disabled={setGrant.isPending}
                          onChange={event => {
                            const granted = event.target.checked;
                            /* Giving it is one press; taking it back asks first. */
                            if (granted) return setGrant.mutate({ userId: person.id, capability: "vendor.setCommission", granted });
                            void ask({ title: t("remove.grantTitle", { name: isolate(name) }), body: t("remove.grantBody"), confirmLabel: t("remove.grantConfirm") })
                              .then(sure => { if (sure) setGrant.mutate({ userId: person.id, capability: "vendor.setCommission", granted: false }); });
                          }}
                          className="mt-0.5 size-4 shrink-0 accent-[#0a285a]"
                        />
                        <span>
                          <span className="font-semibold">{t("grants.setCommission")}</span>
                          <span className="block text-[12px] ink-muted">{t("grants.setCommissionNote")}</span>
                        </span>
                      </label>
                    ) : null}

                    <div className="mt-3 flex flex-wrap items-center gap-2">
                      <span className="text-[13px] font-semibold text-[#536b8c]">{t("admin.memberOf")}</span>
                      {person.vendors.length === 0 ? (
                        <span className="text-[13px] ink-muted">{t("admin.noVendorMemberships")}</span>
                      ) : (
                        person.vendors.map(membership => (
                          <span
                            key={`${membership.vendorId}-${person.id}`}
                            className="inline-flex items-center gap-1.5 rounded-lg border border-[#e1e7ef] bg-[#f7f9fc] py-1 ps-2.5 pe-1 text-[13px] text-[#0a285a]"
                          >
                            <bdi className="font-semibold">{membership.vendorName}</bdi>
                            <span className="text-[#536b8c]">· {t(ROLE_LABEL[membership.role as VendorRole])}</span>
                            <button
                              type="button"
                              onClick={() => setAsking({ kind: "remove", userId: person.id, name, vendorId: membership.vendorId, vendor: membership.vendorName })}
                              aria-label={t("admin.removeFrom", { vendor: isolate(membership.vendorName) })}
                              disabled={busy}
                              className="grid size-7 place-items-center rounded-md text-[#536b8c] hover:bg-[#fdeceb] hover:text-[#8c2f22]"
                            >
                              <X className="size-3.5" aria-hidden />
                            </button>
                          </span>
                        ))
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
            {people.data ? <Pager page={people.data} onPage={setPage} /> : null}
          </>
        )}
      </div>

      <ConfirmDialog
        open={asking !== null}
        title={
          asking?.kind === "grant" ? t("admin.makeAdminTitle", { name: isolate(asking.name) })
            : asking?.kind === "revoke" ? t("admin.revokeAdminTitle", { name: isolate(asking.name) })
            : asking?.kind === "remove" ? t("admin.removeFromTitle", { name: isolate(asking.name), vendor: isolate(asking.vendor) })
            : asking?.kind === "resetTwoStep" ? t("people.resetTwoStepTitle", { name: isolate(asking.name) })
            : ""
        }
        body={
          asking?.kind === "grant" ? t("admin.makeAdminBody")
            : asking?.kind === "revoke" ? t("admin.revokeAdminBody")
            : asking?.kind === "resetTwoStep" ? t("people.resetTwoStepBody")
            : t("admin.removeMemberBody")
        }
        confirmLabel={
          asking?.kind === "grant" ? t("admin.makeAdmin")
            : asking?.kind === "revoke" ? t("admin.revokeAdmin")
            : asking?.kind === "resetTwoStep" ? t("people.resetTwoStep")
            : t("admin.removeMember")
        }
        tone={asking?.kind === "grant" ? "normal" : "danger"}
        icon={asking?.kind === "grant" ? <ShieldCheck className="size-5" aria-hidden /> : asking?.kind === "revoke" ? <ShieldOff className="size-5" aria-hidden /> : asking?.kind === "resetTwoStep" ? <KeyRound className="size-5" aria-hidden /> : <UserMinus className="size-5" aria-hidden />}
        pending={busy}
        onConfirm={() => {
          if (!asking) return;
          if (asking.kind === "remove") removeFromVendor.mutate({ vendorId: asking.vendorId, userId: asking.userId });
          else if (asking.kind === "resetTwoStep") resetTwoStep.mutate({ userId: asking.userId });
          else setAdmin.mutate({ userId: asking.userId, isAdmin: asking.kind === "grant" });
        }}
        onClose={() => setAsking(null)}
      />
    </>
  );
}

/**
 * Add by email rather than by picking from the list above.
 *
 * The person you are adding is usually somebody who just registered and whom
 * you have not scrolled to — you know their address because they gave it to
 * you. An unknown address is refused rather than creating an account, since
 * an account with no password is one nobody can sign in to.
 */
function AddToVendor({ vendors, loading, pending, onAdd }: {
  vendors: { id: number; name: string }[];
  /** The stores are still being read: the form is drawn, with none to choose
   *  yet, or it arrived with them and pushed the list of people 245px down. */
  loading: boolean;
  pending: boolean;
  onAdd: (vendorId: number, account: string, role: VendorRole) => void;
}) {
  const { t } = useTranslation();
  const [account, setAccount] = useState("");
  const [vendorId, setVendorId] = useState("");
  const [role, setRole] = useState<VendorRole>("staff");
  const check = useFormProblems(
    { account: accountProblem(account), store: vendorId ? null : "admin.formNeedStore" },
    { account: "add-to-store-account", store: "add-to-store-store" },
  );

  if (!vendors.length && !loading) return null;

  return (
    <form noValidate onSubmit={event => { event.preventDefault(); if (check.passes()) onAdd(Number(vendorId), account.trim(), role); }}>
      <Card
        title={t("admin.addToVendor")}
        footer={
          <button type="submit" disabled={pending} className={buttonClass.primary}>
            <UserPlus className="size-4" aria-hidden />{t("admin.addMember")}
          </button>
        }
      >
        <div className="grid gap-4 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_10rem]">
          <Field label={t("admin.accountField")} error={check.shown("account") ? t(check.shown("account")!) : undefined}>
            <input id="add-to-store-account" dir="ltr" type="text" inputMode="email" autoComplete="off" autoCapitalize="none" spellCheck={false} value={account} onChange={event => setAccount(event.target.value)} className={fieldClass} />
          </Field>
          <Field label={t("admin.newStore")} error={check.shown("store") ? t(check.shown("store")!) : undefined}>
            <Select id="add-to-store-store" value={vendorId} onChange={event => setVendorId(event.target.value)} className={fieldClass}>
              <option value="" disabled>{t("admin.chooseStore")}</option>
              {vendors.map(vendor => <option key={vendor.id} value={vendor.id}>{vendor.name}</option>)}
            </Select>
          </Field>
          <Field label={t("admin.memberRole")}>
            <Select value={role} onChange={event => setRole(event.target.value as VendorRole)} className={fieldClass}>
              {VENDOR_ROLES.map(entry => <option key={entry} value={entry}>{t(ROLE_LABEL[entry])}</option>)}
            </Select>
          </Field>
        </div>
      </Card>
    </form>
  );
}
