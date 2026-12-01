/**
 * One product: its details, its variants, its stock, and whether it is live.
 *
 * The publish control says what will actually happen rather than what was
 * asked for. A vendor without `autoPublish` pressing Publish sends the product
 * for review, and the page says so — a button labelled "Publish" that quietly
 * produces "In review" is the kind of small dishonesty that makes people
 * distrust a tool.
 *
 * Stock is adjusted by a delta, never typed as a new total. "We received 12"
 * is what happened; setting the box to 47 loses why it changed and races with
 * anyone else editing.
 */
import { ShowMe } from "@/components/admin/tutorials/TutorialPlayer";
import { ProductViewsCard } from "@/components/admin/ProductViews";
import { ProductTaxCard } from "@/components/admin/ProductTaxCard";
import { STOCK_REASONS, stockMoveProblem } from "@shared/inventory/stockMoves";
import { SizeChartEditor } from "@/components/admin/SizeChartEditor";
import { AdminShell } from "@/components/admin/AdminShell";
import { Thumb } from "@/components/product/Thumb";
import { QueryGate } from "@/components/ui/QueryGate";
import { StatusPill } from "@/components/admin/StatusPill";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { AddonsEditor, addonsToSend, editorAddons, firstAddonProblem, type EditorAddon } from "@/components/admin/AddonsEditor";
import { MAX_AFFILIATE_PERCENT, storeAffiliateRate } from "@shared/commerce/affiliate";
import { MAX_PROPOSAL_REASON, proposalFigureProblem } from "@shared/inventory/commissionProposals";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { usePressGate } from "@/hooks/usePressGate";
import { listText } from "@/lib/listText";
import { memberPriceProblem } from "@shared/commerce/membership";
import { isValidMeasure, SELL_UNITS, unitPrice, type SellUnit } from "@shared/commerce/units";
import { DELIVERY_SPEEDS, type DeliverySpeed } from "@shared/commerce/deliverySpeed";
import { SIZE_CLASSES, vehicleFor, type SizeClass } from "@shared/commerce/vehicle";
import { fieldsFor, freeFormRows, mergeAttributes, shownOption } from "@shared/commerce/attributeSchema";
import { useFormProblems } from "@/hooks/useFormProblems";
import { usePageMeta } from "@/hooks/usePageMeta";
import { privatePageMeta } from "@shared/seo";
import { can, type Actor } from "@shared/inventory/permissions";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { ArrowLeft, ArrowLeftRight, ExternalLink, Info, LoaderCircle, Minus, Play, Plus, Save, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { Link, useLocation, useRoute } from "wouter";
import { rowIdFromAddress } from "@shared/rowId";
import { toast } from "sonner";
import { CatalogueEditor } from "@/components/admin/CatalogueEditor";
import { PhotoUpload } from "@/components/admin/PhotoUpload";
import { DeleteProductDialog } from "@/components/admin/DeleteProductDialog";
import { Card, PageHeader, ProblemLine, buttonClass, fieldClass, isolate } from "@/components/admin/ui";
import { ConditionChoice } from "@/components/admin/ConditionChoice";
import { conditionOf } from "@shared/commerce/condition";
import { StoreAvatar } from "@/components/admin/StoreAvatar";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { Select } from "@/components/ui/Select";
import { OPTION_NAME_MAX, OPTION_VALUE_MAX, optionPairs, optionPairsProblem, optionsDistinguish, optionsRecord, varyingOptionNames, type OptionPair } from "@shared/inventory/variantOptions";
import { shopHref } from "@/lib/portalHost";
import { MAX_DESCRIPTION, MAX_PHOTOS, MAX_SKU, MAX_TAG, MAX_TAGS, MAX_TITLE, galleryProblems, tagsProblem, variantProblems, warrantyRequired, type VariantField } from "@shared/inventory/productDraft";
import { merchantWarranty } from "@shared/commerce/productDetail";
import { useConfirmRemoval } from "@/components/ui/ConfirmRemoval";
import { commissionPercentProblem } from "@/components/admin/commissionPercent";

const REASONS = STOCK_REASONS;

export default function AdminProductEditor() {
  usePageMeta(privatePageMeta("Product"));
  const [, params] = useRoute("/admin/products/:id");
  /* An address that cannot name a row names none: 0, which the editor reads as "not found" without asking. */
  const id = rowIdFromAddress(params?.id) ?? 0;
  return <AdminShell need="product.view">{actor => <Editor actor={actor} productId={id} />}</AdminShell>;
}

/* The portal's one field style (`ui.tsx`), under the name this file has
   always used for it. */
const inputClass = fieldClass;

function Editor({ actor, productId }: { actor: Actor; productId: number }) {
  const { t, locale } = useTranslation();
  const ask = useConfirmRemoval();
  const utils = trpc.useUtils();
  const [, navigate] = useLocation();
  const [deleting, setDeleting] = useState(false);
  /* Moving a product to another store (admin only): the store chosen, and
     whether the confirmation is open. */
  const [moveTo, setMoveTo] = useState("");
  const [confirmMove, setConfirmMove] = useState(false);
  const mayMove = can(actor, "product.reassign");
  const stores = trpc.inventory.vendors.list.useQuery({ pageSize: 200 }, { enabled: mayMove });
  const product = trpc.inventory.products.get.useQuery({ id: productId }, { enabled: productId > 0 });
  const categories = trpc.inventory.categories.useQuery();

  const [specs, setSpecs] = useState<Record<string, string>>({});
  const [draft, setDraft] = useState({ title: "", titleAr: "", description: "", descriptionAr: "", categoryId: "", tags: "" });
  /* Save pressed on the details with no name: said under the box, where the
     button greyed out with no sentence beside it. */
  const [detailsTried, setDetailsTried] = useState(false);
  const [images, setImages] = useState<{ url: string; altText: string; kind: "image" | "video"; posterUrl: string }[]>([]);
  /* Save pressed on the gallery: each row's problem is said under its box. */
  const [imagesTried, setImagesTried] = useState(false);
  const gallery = galleryProblems(images);
  /* The rows past the ceiling, which the count's sentence is about. */
  const pastCeiling = new Set(images.map((image, i) => (image.url.trim() ? i : -1)).filter(i => i >= 0).slice(MAX_PHOTOS));
  /* The optional extras this product offers (3.1.2), edited as a whole list
     for the reason the images are: they are read as a set. */
  const [addons, setAddons] = useState<EditorAddon[]>([]);
  const [addonsAttempted, setAddonsAttempted] = useState(false);
  useEffect(() => {
    if (!product.data) return;
    setDraft({
      title: product.data.title,
      titleAr: product.data.titleAr ?? "",
      description: product.data.description ?? "",
      descriptionAr: product.data.descriptionAr ?? "",
      categoryId: product.data.categoryId ? String(product.data.categoryId) : "",
      tags: product.data.tags.join(", "),
    });
    /* Seed the specification form from what the product already holds, keyed
       the way the schema keys it — so a second save replaces rather than
       duplicating. */
    setSpecs(Object.fromEntries(
      (product.data.attributes ?? [])
        .filter(row => row.namespace === "spec")
        .map(row => [row.key, row.value]),
    ));
    // The raw rows carry `kind` and `posterUrl`, so a video already on the
    // product comes back as a video rather than being silently rewritten to a
    // photograph on the next save.
    setImages(product.data.images.map(item => ({
      url: item.url,
      altText: item.altText ?? "",
      kind: item.kind,
      posterUrl: item.posterUrl ?? "",
    })));
    setAddons(editorAddons(product.data.addons ?? []));
    setAddonsAttempted(false);
  }, [product.data?.id]);

  const refresh = () => {
    void utils.inventory.products.get.invalidate({ id: productId });
    void utils.inventory.products.list.invalidate();
  };
  /*
   * The server's own refusal, when it wrote one.
   *
   * This used to read any message containing a dot as a permission error, so
   * every named refusal came out as "You do not have permission to do that" —
   * including "set a price before publishing", which is not a permission
   * problem and sent whoever read it looking for the wrong thing.
   */
  const fail = (error: { message: string }) =>
    toast.error(isMessageKey(error.message) ? t(error.message) : t("admin.saveFailed"));

  const save = trpc.inventory.products.update.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  const saveSpecs = trpc.inventory.products.setAttributes.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  const setSize = trpc.inventory.products.setSizeClass.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  /* New or refurbished: which shop it is on, saved as it changes (`ConditionChoice`). */
  const setCondition = trpc.inventory.products.setCondition.useMutation({
    onSuccess: answer => {
      refresh();
      toast.success(t(answer.condition === "refurbished" ? "refurbished.movedToRefurbished" : "refurbished.movedToNew"));
    },
    onError: fail,
  });
  const setSpeed = trpc.inventory.products.setDeliverySpeed.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  const setOffers = trpc.offers.setProductOpen.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  const setStatus = trpc.inventory.products.setStatus.useMutation({
    onSuccess: status => {
      refresh();
      /* Live, and the was-price withheld for want of a permit: said with the
         confirmation, because it is the one thing about this publish the
         seller would otherwise find out from their own shop. */
      const hidden = status !== "draft" ? product.data?.offerHidden : null;
      toast.success(
        t(status === "pending_review" ? "admin.sentForReview" : status === "published" ? "admin.nowLive" : "admin.saved"),
        hidden ? { description: t(hidden === "expired" ? "admin.offerHiddenExpired" : "admin.offerHiddenMissing") } : undefined,
      );
    },
    onError: fail,
  });
  const saveImages = trpc.inventory.products.setImages.useMutation({
    onSuccess: () => { setImagesTried(false); refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });
  const saveAddons = trpc.inventory.products.setAddons.useMutation({
    onSuccess: saved => {
      /* The rows as stored, ids and all, so the next save updates them where
         they stand and a shopper's ticked fitting stays in their bag. */
      setAddons(editorAddons(saved?.addons ?? []));
      setAddonsAttempted(false);
      refresh();
      toast.success(t("admin.saved"));
    },
    /* The form asks the same rule first, so this is a row the server saw
       differently; the boxes say which. */
    onError: error => (error.message === "ADDON_NOT_SELLABLE" ? (setAddonsAttempted(true), toast.error(t("admin.addonsFix"))) : fail(error)),
  });
  const submitAddons = () => {
    const wrong = firstAddonProblem(addons, "editor-addon");
    if (wrong) {
      setAddonsAttempted(true);
      requestAnimationFrame(() => document.getElementById(wrong)?.focus());
      return;
    }
    saveAddons.mutate({ id: productId, addons: addonsToSend(addons) });
  };
  const saveVariant = trpc.inventory.variants.save.useMutation({ onSuccess: () => { refresh(); toast.success(t("admin.saved")); }, onError: fail });
  /* "Add a variant" had no guard: two clicks made two blank variants at nothing. */
  const gate = usePressGate();
  const adjust = trpc.inventory.variants.adjustStock.useMutation({
    onSuccess: count => { refresh(); toast.success(t("admin.stockUpdated", { count })); },
    onError: fail,
  });
  const move = trpc.inventory.products.move.useMutation({
    onSuccess: result => {
      refresh();
      setConfirmMove(false);
      setMoveTo("");
      void utils.inventory.vendors.list.invalidate();
      toast.success(
        t("admin.moved", { store: isolate(result.to.name) }),
        result.bundlesWithdrawn > 0 ? { description: t("admin.movedBundles", { count: result.bundlesWithdrawn }) } : undefined,
      );
    },
    onError: error => { setConfirmMove(false); fail(error); },
  });
  const setCommission = trpc.inventory.products.setCommission.useMutation({
    onSuccess: () => { refresh(); toast.success(t("admin.saved")); },
    onError: fail,
  });

  if (product.isLoading || product.isError) return <QueryGate queries={[product]}>{() => null}</QueryGate>;
  /* A heading and a way back, not a bare sentence: a deleted product's
     address is somewhere people land from an old link or the audit trail. */
  if (!product.data) return (
    <>
      <PageHeader title={t("product.notFound")} />
      <Link href="/admin/products" className={buttonClass.secondary}>
        <ArrowLeft className="size-4 rtl:-scale-x-100" aria-hidden />{t("admin.products")}
      </Link>
    </>
  );

  const row = product.data;
  const mayEdit = can(actor, "product.edit", row.vendorId);
  /* Derived from the class the seller picked, so the two cannot disagree. */
  const needsVehicle = vehicleFor({ sizeClass: row.sizeClass });
  /*
   * Which specification rows this department expects (3.1.7). Resolved from
   * the category's slug rather than its name, because the name is what a
   * merchant reads and the slug is what code groups on — the same split the
   * attribute keys themselves exist to make.
   */
  const departmentSlug = (categories.data ?? []).find(c => String(c.id) === String(row.categoryId))?.slug ?? null;
  const schemaFields = fieldsFor(departmentSlug);
  const extraRows = freeFormRows(row.attributes ?? [], departmentSlug);
  const mayPublish = can(actor, "product.publish", row.vendorId);
  const mayStock = can(actor, "stock.adjust", row.vendorId);
  /* No vendor rank reaches this, so the whole panel is absent for one rather
     than shown disabled — a greyed-out commission box invites the question of
     how to enable it. */
  const mayPrice = can(actor, "vendor.setCommission");
  /* A store asks NetLet for a rate; NetLet's own people set one or do
     not, so the proposal is a store's alone — a team role that edits
     products but not commission (Catalogue) was offered it and refused. */
  const proposes = actor.kind === "vendor" && !mayPrice && mayEdit;
  const mayDelete = can(actor, "product.delete", row.vendorId);
  /* What Publish would be refused for, said before it is pressed — the
     server's own two rules (`assertPriced`, `assertWarrantyStated`), as the
     new-product form says them while it is filled in. The sweep found an
     electronics product's Publish answering only with a toast after the press. */
  const publishBlockers: MessageKey[] = mayPublish && row.status !== "published"
    ? [
        ...(row.variants.length === 0 || row.variants.some(variant => Number.parseFloat(String(variant.price)) <= 0) ? ["admin.unpriced" as const] : []),
        ...(warrantyRequired(departmentSlug) && !merchantWarranty(row.attributes ?? []) ? ["admin.needsWarranty" as const] : []),
      ]
    : [];
  const variantRecords = row.variants.map(variant => variant.options ?? {});
  const knownOptionNames = Array.from(new Set(variantRecords.flatMap(options => Object.keys(options))));

  /* The sections, in the order a listing is finished: what it is, what it
     looks like, what it costs, then the rest. The jump list is drawn from the
     same array so a section cannot be added without a way to reach it. */
  const sections: { id: string; label: MessageKey }[] = [
    { id: "details", label: "admin.sectionDetails" },
    { id: "condition", label: "refurbished.conditionLabel" },
    /* How many opened it, in the app or on the website, and what came of it (0084). */
    { id: "views", label: "views.cardTitle" },
    { id: "photos", label: "admin.images" },
    ...(mayEdit ? [{ id: "catalogues", label: "catalogue.heading" as MessageKey }] : []),
    { id: "variants", label: "admin.variants" },
    { id: "shipping", label: "admin.sectionShipping" },
    { id: "sizes", label: "admin.sectionSizes" },
    { id: "extras", label: "admin.addons" },
    /* Tax at checkout (0087): read by every rank, changed by NetLet alone. */
    { id: "tax", label: "tax.editorTitle" },
    ...(mayEdit ? [{ id: "affiliates", label: "admin.productAffiliates" as MessageKey }] : []),
    ...(mayPrice ? [{ id: "commission", label: "admin.productCommission" as MessageKey }] : []),
    ...(proposes ? [{ id: "propose", label: "commission.proposeTitle" as MessageKey }] : []),
    ...(mayMove ? [{ id: "store", label: "admin.sectionStore" as MessageKey }] : []),
    ...(mayDelete ? [{ id: "delete", label: "admin.deleteProduct" as MessageKey }] : []),
  ];
  /* No flag to grey it out by: a section says its problems under their boxes
     when Save is pressed, never a dead button. */
  const saveButton = (pending: boolean, onClick: () => void) => (
    <button type="button" onClick={onClick} disabled={pending} className={buttonClass.primary}>
      {pending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Save className="size-4" aria-hidden />}
      {t(pending ? "admin.saving" : "admin.save")}
    </button>
  );

  return (
    <>
      <PageHeader
        title={row.title}
        actions={
          <>
            <StatusPill status={row.status} />
            {row.status === "published" ? (
              <a href={shopHref(`/products/${encodeURIComponent(row.handle)}`)} target="_blank" rel="noreferrer" className={buttonClass.secondary}>
                <ExternalLink className="size-4" aria-hidden />{t("admin.viewInShop")}
              </a>
            ) : null}
            {mayPublish ? (
              row.status === "published" ? (
                <button type="button" onClick={() => sendOnce(setStatus, { id: row.id, status: "draft" })} disabled={setStatus.isPending} className={buttonClass.secondary}>
                  {t("admin.unpublish")}
                </button>
              ) : (
                <button type="button" onClick={() => sendOnce(setStatus, { id: row.id, status: "published" })} disabled={setStatus.isPending} className={buttonClass.primary}>
                  {setStatus.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
                  {t("admin.publish")}
                </button>
              )
            ) : null}
          </>
        }
      >
        <Link href="/admin/products" className="mb-3 inline-flex items-center gap-1.5 text-[13px] font-semibold text-[#536b8c] hover:text-[#0a285a]">
          <ArrowLeft className="size-4 rtl:-scale-x-100" aria-hidden />{t("admin.products")}
        </Link>
      </PageHeader>

      {/* The shop is selling this at its price and not showing the saving,
          because the store's discount permit is missing or out of date. Said
          for as long as it is true, not only in the toast after Publish. */}
      {publishBlockers.length ? (
        <div role="note" className="-mt-2 mb-5 flex items-start gap-3 rounded-xl border border-[#ecd49a] bg-[#fff8e6] px-4 py-3 text-[14px] leading-6 text-[#5c3f0c]">
          <Info className="mt-1 size-4 shrink-0" aria-hidden />
          <ul className="grid min-w-0 flex-1 gap-1">
            {publishBlockers.map(key => <li key={key}>{t(key)}</li>)}
          </ul>
        </div>
      ) : null}

      {row.offerHidden ? (
        <div role="note" className="-mt-2 mb-5 flex flex-wrap items-start gap-x-3 gap-y-2 rounded-xl border border-[#ecd49a] bg-[#fff8e6] px-4 py-3 text-[14px] leading-6 text-[#5c3f0c]">
          <Info className="mt-1 size-4 shrink-0" aria-hidden />
          <p className="min-w-0 flex-1">{t(row.offerHidden === "expired" ? "admin.offerHiddenExpired" : "admin.offerHiddenMissing")}</p>
          {can(actor, "stores.view") ? (
            <Link href={`/admin/vendors/${row.vendorId}`} className="font-semibold whitespace-nowrap underline underline-offset-2 hover:text-[#0a285a]">
              {t("admin.offerHiddenLink")}
            </Link>
          ) : null}
        </div>
      ) : null}

      {/* An admin's verdict is written back here, so a rejected vendor sees why
          without being told separately. */}
      {row.reviewNote ? (
        <p dir="auto" className="-mt-2 mb-5 rounded-xl border border-[#f2b69e] bg-[#fdeceb] px-4 py-3 text-[14px] text-[#8c2f22]">{row.reviewNote}</p>
      ) : null}

      <div className="grid gap-6 xl:grid-cols-[200px_minmax(0,1fr)] xl:items-start">
        {/* Eight sections is a long page, and it was one with no way to move
            through it but scrolling. A list of anchors, beside the form where
            there is room and across the top where there is not. */}
        <nav aria-label={t("admin.onThisPage")} className="min-w-0 xl:sticky xl:top-24">
          <p className="hidden text-[12px] font-semibold ink-muted xl:block">{t("admin.onThisPage")}</p>
          <ul className="hide-scrollbar -mx-1 flex gap-1 overflow-x-auto overflow-y-hidden px-1 pb-1 xl:mx-0 xl:mt-2 xl:flex-col xl:overflow-visible xl:px-0">
            {sections.map(section => (
              <li key={section.id} className="shrink-0">
                <a
                  href={`#${section.id}`}
                  className={`block rounded-lg px-3 py-2 text-[13px] font-semibold whitespace-nowrap transition hover:bg-[#0a285a]/[.06] hover:text-[#0a285a] ${section.id === "delete" ? "text-[#8c2f22]" : "text-[#536b8c]"}`}
                >
                  {t(section.label)}
                </a>
              </li>
            ))}
          </ul>
        </nav>

        <div className="min-w-0 space-y-5">
          <Card
            id="details"
            title={t("admin.sectionDetails")}
            footer={mayEdit ? saveButton(save.isPending, () => {
              if (!draft.title.trim() || tagsProblem(draft.tags)) {
                setDetailsTried(true);
                document.getElementById(!draft.title.trim() ? "editor-title" : "editor-tags")?.focus();
                return;
              }
              setDetailsTried(false);
              save.mutate({
                id: row.id,
                title: draft.title,
                titleAr: draft.titleAr || null,
                description: draft.description || null,
                descriptionAr: draft.descriptionAr || null,
                categoryId: draft.categoryId ? Number(draft.categoryId) : null,
                tags: draft.tags.split(",").map(tag => tag.trim()).filter(Boolean),
              });
            }) : null}
          >
            <div className="grid gap-4 sm:grid-cols-2">
              <Labelled label={t("admin.fieldTitle")}>
                <input
                  id="editor-title"
                  dir="auto"
                  value={draft.title}
                  maxLength={MAX_TITLE}
                  disabled={!mayEdit}
                  onChange={e => setDraft({ ...draft, title: e.target.value })}
                  aria-invalid={detailsTried && !draft.title.trim() ? true : undefined}
                  aria-describedby={detailsTried && !draft.title.trim() ? "editor-title-problem" : undefined}
                  className={inputClass}
                />
                {detailsTried && !draft.title.trim() ? <ProblemLine id="editor-title-problem" className="mt-1.5">{t("admin.newTitleRequired")}</ProblemLine> : null}
              </Labelled>
              <Labelled label={t("admin.fieldTitleAr")}>
                <input dir="rtl" lang="ar" value={draft.titleAr} maxLength={MAX_TITLE} disabled={!mayEdit} onChange={e => setDraft({ ...draft, titleAr: e.target.value })} className={inputClass} />
              </Labelled>
              <Labelled label={t("admin.fieldCategory")} className="sm:col-span-2">
                <Select value={draft.categoryId} disabled={!mayEdit} onChange={e => setDraft({ ...draft, categoryId: e.target.value })} className={inputClass}>
                  <option value="">{t("admin.fieldNoCategory")}</option>
                  {(categories.data ?? []).map(category => (
                    <option key={category.id} value={category.id}>{locale === "ar" ? category.nameAr || category.name : category.name}</option>
                  ))}
                </Select>
              </Labelled>
              <Labelled label={t("admin.fieldDescription")} className="sm:col-span-2">
                <textarea dir="auto" value={draft.description} maxLength={MAX_DESCRIPTION} disabled={!mayEdit} onChange={e => setDraft({ ...draft, description: e.target.value })} rows={6} className={`${inputClass} h-auto min-h-36 py-2.5 leading-6`} />
              </Labelled>
              <Labelled label={t("admin.fieldDescriptionAr")} hint={t("admin.fieldDescriptionArHint")} className="sm:col-span-2">
                <textarea dir="rtl" lang="ar" value={draft.descriptionAr} maxLength={MAX_DESCRIPTION} disabled={!mayEdit} onChange={e => setDraft({ ...draft, descriptionAr: e.target.value })} rows={4} className={`${inputClass} h-auto min-h-28 py-2.5 leading-6`} />
              </Labelled>
              <Labelled label={t("admin.fieldTags")} hint={t("admin.tagsHint")} className="sm:col-span-2">
                <input
                  id="editor-tags"
                  dir="auto"
                  value={draft.tags}
                  disabled={!mayEdit}
                  onChange={e => setDraft({ ...draft, tags: e.target.value })}
                  aria-invalid={detailsTried && tagsProblem(draft.tags) ? true : undefined}
                  aria-describedby={detailsTried && tagsProblem(draft.tags) ? "editor-tags-problem" : undefined}
                  className={inputClass}
                />
                {detailsTried && tagsProblem(draft.tags) ? (
                  <ProblemLine id="editor-tags-problem" className="mt-1.5">
                    {t(tagsProblem(draft.tags)!, { max: tagsProblem(draft.tags) === "admin.tooManyTags" ? MAX_TAGS : MAX_TAG })}
                  </ProblemLine>
                ) : null}
              </Labelled>
            </div>
          </Card>

          {/* New or refurbished: the refurbished section is a shop of its own. */}
          <Card id="condition" title={t("refurbished.conditionLabel")} description={t("refurbished.conditionNote")}>
            <ConditionChoice
              value={setCondition.isPending && setCondition.variables ? setCondition.variables.condition : conditionOf(row.attributes)}
              onChange={next => setCondition.mutate({ productId: row.id, condition: next })}
              disabled={!mayEdit || setCondition.isPending}
              name="editor-condition"
              hideLegend
            />
          </Card>

          {/* How many opened it, where, and what came of it — for every rank that reads the shelf. */}
          <ProductViewsCard productId={row.id} published={row.status === "published"} />

          {/* Images are saved as a whole list, in order, so removing the third
              and adding a fourth are the same operation. Position is the array
              index — reordering is a save, not a separate protocol. */}
          <Card
            id="photos"
            title={t("admin.images")}
            description={t("admin.imagesHint")}
            footer={mayEdit ? (
              <>
                <button
                  type="button"
                  onClick={() => setImages([...images, { url: "", altText: "", kind: "image" as const, posterUrl: "" }])}
                  className={`${buttonClass.secondary} me-auto`}
                >
                  <Plus className="size-4" aria-hidden />{t("admin.addImage")}
                </button>
                {saveButton(saveImages.isPending, () => {
                  /* Asked before sending: the server holds the same lines
                     and refused them as one "not in the shape we expected". */
                  const found = galleryProblems(images);
                  const wrong = images.findIndex((_, i) => found.url[i] || found.poster[i]);
                  const extra = images.map((image, i) => (image.url.trim() ? i : -1)).filter(i => i >= 0)[MAX_PHOTOS];
                  if (wrong >= 0 || found.count) {
                    setImagesTried(true);
                    const id = wrong >= 0 ? (found.url[wrong] ? `editor-image-${wrong}` : `editor-poster-${wrong}`) : `editor-image-${extra}`;
                    document.getElementById(id)?.focus();
                    return;
                  }
                  saveImages.mutate({
                  id: row.id,
                  /* A row left blank is an abandoned edit, not an image. The
                     kind and the poster travel too: without them every save
                     turned a product's video back into a "photo" of an .mp4. */
                  images: images
                    .filter(image => image.url.trim())
                    .map(image => ({
                      url: image.url.trim(),
                      altText: image.altText.trim() || null,
                      kind: image.kind,
                      posterUrl: image.kind === "video" ? image.posterUrl.trim() || null : null,
                    })),
                  });
                })}
              </>
            ) : null}
          >
            {images.length === 0 ? (
              <p className="rounded-xl border border-dashed border-[#cfd9e6] bg-[#fafbfd] px-4 py-6 text-center text-[13px] ink-muted">{t("admin.noImages")}</p>
            ) : (
              <ul className="space-y-3">
                {images.map((image, index) => {
                  const urlProblem = imagesTried ? gallery.url[index] : null;
                  const posterProblem = imagesTried ? gallery.poster[index] : null;
                  const tooMany = imagesTried && gallery.count !== null && pastCeiling.has(index);
                  return (
                  <li key={index} className="flex items-start gap-3 rounded-xl border border-[#e1e7ef] p-3">
                    {/* A live preview is the only way to tell a good URL from a
                        typo before the product is on the shelf. A video previews
                        from its poster: loading the clip to draw a 64px square
                        would cost the vendor a download per row. */}
                    <div className={`size-16 shrink-0 overflow-hidden rounded-lg bg-[#f4f6f9] ${index === 0 ? "ring-2 ring-[#0a285a]/30" : ""}`}>
                      <Thumb
                        src={image.kind === "video" ? (image.posterUrl || undefined) : image.url}
                        alt=""
                        className="size-full object-cover"
                        icon={image.kind === "video" ? <Play className="size-5 text-[#536b8c]" /> : undefined}
                      />
                    </div>
                    <div className="grid min-w-0 flex-1 gap-2">
                      <input
                        id={`editor-image-${index}`}
                        dir="ltr"
                        value={image.url}
                        disabled={!mayEdit}
                        placeholder={t("admin.imageUrl")}
                        aria-label={t("admin.imageUrl")}
                        aria-invalid={urlProblem || tooMany ? true : undefined}
                        aria-describedby={urlProblem ? `editor-image-${index}-problem` : tooMany ? "editor-gallery-count" : undefined}
                        onChange={e => setImages(images.map((entry, i) => i === index ? { ...entry, url: e.target.value } : entry))}
                        className={inputClass}
                      />
                      {urlProblem ? <ProblemLine id={`editor-image-${index}-problem`}>{t(urlProblem, { scheme: "https://" })}</ProblemLine> : null}
                      <div className="grid gap-2 sm:grid-cols-[minmax(0,1fr)_150px]">
                        <input
                          dir="auto"
                          value={image.altText}
                          maxLength={255}
                          disabled={!mayEdit}
                          placeholder={t("admin.imageAlt")}
                          aria-label={t("admin.imageAlt")}
                          onChange={e => setImages(images.map((entry, i) => i === index ? { ...entry, altText: e.target.value } : entry))}
                          className={inputClass}
                        />
                        <Select
                          value={image.kind}
                          disabled={!mayEdit}
                          aria-label={t("admin.mediaKind")}
                          onChange={e => setImages(images.map((entry, i) => i === index ? { ...entry, kind: e.target.value as "image" | "video" } : entry))}
                          className={inputClass}
                        >
                          <option value="image">{t("admin.mediaImage")}</option>
                          <option value="video">{t("admin.mediaVideo")}</option>
                        </Select>
                      </div>
                      {image.kind === "video" ? (
                        <>
                          <input
                            id={`editor-poster-${index}`}
                            dir="ltr"
                            value={image.posterUrl}
                            disabled={!mayEdit}
                            placeholder={t("admin.mediaPoster")}
                            aria-label={t("admin.mediaPoster")}
                            aria-invalid={posterProblem ? true : undefined}
                            aria-describedby={posterProblem ? `editor-poster-${index}-problem poster-hint-${index}` : `poster-hint-${index}`}
                            onChange={e => setImages(images.map((entry, i) => i === index ? { ...entry, posterUrl: e.target.value } : entry))}
                            className={inputClass}
                          />
                          {posterProblem ? <ProblemLine id={`editor-poster-${index}-problem`}>{t(posterProblem, { scheme: "https://" })}</ProblemLine> : null}
                          <p id={`poster-hint-${index}`} className="text-[12px] ink-muted">{t("admin.mediaPosterHint")}</p>
                        </>
                      ) : null}
                    </div>
                    {mayEdit ? (
                      <button
                        type="button"
                        onClick={() => void ask({ title: t("remove.formTitle"), body: t("remove.formBody") }).then(sure => { if (sure) setImages(images.filter((_, i) => i !== index)); })}
                        aria-label={t("admin.removeImage")}
                        title={t("admin.removeImage")}
                        className="grid size-10 shrink-0 place-items-center rounded-lg text-[#536b8c] hover:bg-[#fdeceb] hover:text-[#8c2f22]"
                      >
                        <Trash2 className="size-4" aria-hidden />
                      </button>
                    ) : null}
                  </li>
                  );
                })}
              </ul>
            )}
            {imagesTried && gallery.count ? (
              <ProblemLine id="editor-gallery-count" className="mt-3">
                {t(gallery.count, { max: MAX_PHOTOS, extra: images.filter(image => image.url.trim()).length - MAX_PHOTOS })}
              </ProblemLine>
            ) : null}
            {/* A photo from the seller's own device, fixed on the way in (3.3.4).
                It joins the list like a pasted URL and is saved with the rest. */}
            {mayEdit ? (
              <div className="mt-4 flex flex-wrap gap-2">
                <PhotoUpload productName={draft.title} onUploaded={url => setImages(current => [...current, { url, altText: "", kind: "image" as const, posterUrl: "" }])} />
              </div>
            ) : null}
            {/* Said before another is added, rather than after its Save. */}
            {mayEdit && !(imagesTried && gallery.count) && images.filter(image => image.url.trim()).length >= MAX_PHOTOS ? (
              <p className="mt-2 text-[12px] leading-5 ink-muted">{t("admin.galleryFull", { max: MAX_PHOTOS })}</p>
            ) : null}
          </Card>

          {/* The product's catalogues: PDFs listed under it on its page. */}
          {mayEdit ? <CatalogueEditor productId={row.id} /> : null}

          <Card
            id="variants"
            title={t("admin.variants")}
            action={mayEdit ? <ShowMe tutorial="variants" /> : undefined}
            footer={mayEdit ? (
              <button
                type="button"
                onClick={() => { if (gate(saveVariant.isPending)) saveVariant.mutate({ productId: row.id, title: t("admin.addVariant"), price: "0.000" }); }}
                disabled={saveVariant.isPending}
                className={`${buttonClass.secondary} me-auto`}
              >
                <Plus className="size-4" aria-hidden />{t("admin.addVariant")}
              </button>
            ) : null}
          >
            {/* Whether the options tell the variants apart is the rule the
                product page draws by, so this says what the shopper will see. */}
            {row.variants.length > 1 ? (
              <p className="mb-4 flex items-start gap-2 rounded-xl bg-[#f3f6fa] px-3 py-2.5 text-[13px] leading-5 text-[#0a285a]">
                <Info className="mt-0.5 size-4 shrink-0 ink-muted" aria-hidden />
                {optionsDistinguish(variantRecords)
                  ? t("admin.variantsByOptions", { names: varyingOptionNames(variantRecords).join(locale === "ar" ? "، " : ", ") })
                  : t("admin.variantsByName")}
              </p>
            ) : null}
            <div className="space-y-4">
              {row.variants.map(variant => (
                <VariantRow
                  key={variant.id}
                  variant={variant}
                  knownNames={knownOptionNames}
                  mayEdit={mayEdit}
                  /* NetLet's shelf is counted by NetLet (4.2); the server refuses a
                     seller's adjustment there, so the control is not offered. */
                  mayStock={mayStock && (variant.centreId == null || actor.kind === "admin")}
                  onSave={values => saveVariant.mutate({ id: variant.id, productId: row.id, ...values })}
                  onAdjust={(delta, reason) => adjust.mutate({ variantId: variant.id, delta, reason })}
                  pending={saveVariant.isPending || adjust.isPending}
                />
              ))}
            </div>
          </Card>

          {/* Each control saves on its own, like every section of a store's
              page: one Save across the page writes a change somebody made while
              editing something else entirely. Three states, not a checkbox —
              "always", "never" and "follow the store" are different
              instructions and a boolean would have lost the third, exactly as
              the per-product commission rate does. */}
          <Card id="shipping" title={t("admin.sectionShipping")}>
            <div className="grid gap-4 sm:grid-cols-2">
              {/* This product's own band, overriding the store's (3.2.5). A sofa
                  built to order and a cable off the shelf leave the same
                  warehouse. */}
              <Labelled label={t("admin.fieldDeliverySpeedProduct")}>
                <Select
                  value={row.deliverySpeed ?? ""}
                  disabled={!mayEdit || setSpeed.isPending}
                  onChange={e => setSpeed.mutate({ productId: row.id, speed: e.target.value === "" ? null : (e.target.value as DeliverySpeed) })}
                  className={inputClass}
                >
                  <option value="">{t("admin.speedInherit")}</option>
                  {DELIVERY_SPEEDS.map(speed => (
                    <option key={speed} value={speed}>{t(`speed.${speed}` as MessageKey)}</option>
                  ))}
                </Select>
              </Labelled>
              {/* How big it is, and what that means for dispatch (3.4.14). The
                  vehicle is derived rather than a second dropdown: two fields
                  that must agree eventually do not. */}
              <Labelled label={t("admin.fieldSizeClass")} hint={needsVehicle ? t("admin.needsVehicle", { vehicle: t(`vehicle.${needsVehicle}` as MessageKey) }) : undefined}>
                <Select
                  value={row.sizeClass ?? ""}
                  disabled={!mayEdit || setSize.isPending}
                  onChange={e => setSize.mutate({ productId: row.id, sizeClass: e.target.value === "" ? null : (e.target.value as SizeClass) })}
                  className={inputClass}
                >
                  <option value="">{t("admin.sizeUnset")}</option>
                  {SIZE_CLASSES.map(size => (
                    <option key={size} value={size}>{t(`size.${size}` as MessageKey)}</option>
                  ))}
                </Select>
              </Labelled>
              <Labelled label={t("admin.offersProductOpen")} className="sm:col-span-2">
                <Select
                  value={row.acceptsOffers === null || row.acceptsOffers === undefined ? "" : String(row.acceptsOffers)}
                  disabled={!mayEdit || setOffers.isPending}
                  onChange={e => setOffers.mutate({
                    productId: row.id,
                    accepts: e.target.value === "" ? null : e.target.value === "true",
                  })}
                  className={inputClass}
                >
                  <option value="">{t("admin.offersProductInherit")}</option>
                  <option value="true">{t("admin.offersProductYes")}</option>
                  <option value="false">{t("admin.offersProductNo")}</option>
                </Select>
              </Labelled>
            </div>

            {/* The rows this department expects (3.1.7). The schema *offers*
                rows rather than restricting them: anything a seller typed that
                it does not know about is listed below, untouched, because a
                schema that deletes merchant data on first save is one nobody
                uses twice. */}
            {schemaFields.length ? (
              <div className="mt-6 border-t border-[#eef1f5] pt-5">
                <h3 className="text-[14px] font-bold text-[#0a285a]">{t("admin.specifications")}</h3>
                <div className="mt-3 grid gap-4 sm:grid-cols-2">
                  {schemaFields.map(spec => (
                    <Labelled
                      key={spec.key}
                      label={locale === "ar" ? spec.labelAr : spec.label}
                      hint={spec.unit ?? undefined}
                    >
                      {spec.options ? (
                        <Select
                          value={specs[spec.key] ?? ""}
                          disabled={!mayEdit}
                          onChange={e => setSpecs(map => ({ ...map, [spec.key]: e.target.value }))}
                          className={inputClass}
                        >
                          <option value="">{t("admin.sizeUnset")}</option>
                          {spec.options.map(option => <option key={option} value={option}>{shownOption(spec, option, locale === "ar")}</option>)}
                        </Select>
                      ) : (
                        <input
                          dir="auto"
                          value={specs[spec.key] ?? ""}
                          maxLength={500}
                          disabled={!mayEdit}
                          onChange={e => setSpecs(map => ({ ...map, [spec.key]: e.target.value }))}
                          className={inputClass}
                        />
                      )}
                    </Labelled>
                  ))}
                </div>
                {extraRows.length ? (
                  <p className="mt-3 text-[12px] ink-muted">
                    {t("admin.specificationsKept", { rows: listText(extraRows.map(r => r.label), locale) })}
                  </p>
                ) : null}
                {mayEdit ? (
                  <div className="mt-4 flex justify-end">
                    {saveButton(saveSpecs.isPending, () => saveSpecs.mutate({ id: row.id, attributes: mergeAttributes(row.attributes ?? [], departmentSlug, specs) }))}
                  </div>
                ) : null}
              </div>
            ) : null}
          </Card>

          {/* The size chart (3.1.20): the sizes start from this product's own. */}
          <div id="sizes" className="scroll-mt-24">
            <SizeChartEditor
              productId={row.id}
              chart={row.sizeChart ?? null}
              variantOptions={row.variants.map(variant => variant.options ?? {})}
              mayEdit={mayEdit}
            />
          </div>

          {/* Warranty and installation (3.1.2): a fact about the product
              rather than about one size of it — a fitting is the same visit
              whichever colour was picked. */}
          <Card
            id="extras"
            title={t("admin.addons")}
            description={t("admin.addonsNote")}
            footer={mayEdit ? saveButton(saveAddons.isPending, submitAddons) : null}
          >
            <AddonsEditor rows={addons} onChange={setAddons} disabled={!mayEdit} attempted={addonsAttempted} idPrefix="editor-addon" />
          </Card>

          <ProductTaxCard productId={row.id} />

          {/* Offered to affiliates at a rate the store funds (3.7.1). */}
          {mayEdit ? <AffiliatePanel productId={row.id} percent={row.affiliatePercent ?? null} /> : null}

          {/* A store asking for a rate of its own (3.3.2): for this product,
              or — an owner — for the whole store. NetLet decides. */}
          {proposes ? (
            <ProposeCommission vendorId={row.vendorId} productId={row.id} mayStoreWide={can(actor, "vendor.editProfile", row.vendorId)} />
          ) : null}

          {mayPrice ? (
            <CommissionPanel
              percent={row.commissionPercent}
              fixed={row.commissionFixed}
              pending={setCommission.isPending}
              onSave={rule => setCommission.mutate({ id: row.id, ...rule })}
            />
          ) : null}

          {/* Which store sells it, and handing it to another (admin only).
              `Backend/src/services/productMove.ts` decides what follows the product and
              what stays with the store that sold it; the dialog says so
              before anybody confirms. */}
          {mayMove ? (() => {
            const current = (stores.data?.rows ?? []).find(store => store.id === row.vendorId);
            const others = (stores.data?.rows ?? []).filter(store => store.id !== row.vendorId);
            const target = others.find(store => String(store.id) === moveTo);
            const currentName = current?.name ?? `#${row.vendorId}`;
            return (
              <Card id="store" title={t("admin.sectionStore")} description={t("admin.sectionStoreNote")}>
                <div className="flex flex-wrap items-center gap-3">
                  <StoreAvatar name={currentName} logoUrl={current?.logoUrl} />
                  <div className="min-w-0 flex-1">
                    <p dir="auto" className="truncate text-[15px] font-bold text-[#0a285a]">{currentName}</p>
                    <Link href={`/admin/vendors/${row.vendorId}`} className="text-[13px] font-semibold text-[#536b8c] hover:text-[#0a285a] hover:underline">
                      {t("admin.storeLink")}
                    </Link>
                  </div>
                </div>
                {others.length ? (
                  <div className="mt-4 flex flex-wrap items-end gap-3 border-t border-[#eef1f5] pt-4">
                    <label className="block min-w-0 flex-1 basis-60">
                      <span className="block text-[13px] leading-5 font-semibold text-[#0a285a]">{t("admin.moveTo")}</span>
                      <Select value={moveTo} onChange={event => setMoveTo(event.target.value)} className={`${inputClass} mt-1.5`}>
                        <option value="">—</option>
                        {others.map(store => (
                          <option key={store.id} value={store.id}>
                            {store.name}{store.status !== "approved" ? ` — ${t(`vendorStatus.${store.status}` as MessageKey)}` : ""}
                          </option>
                        ))}
                      </Select>
                    </label>
                    <button type="button" onClick={() => setConfirmMove(true)} disabled={!target || move.isPending} className={buttonClass.secondary}>
                      <ArrowLeftRight className="size-4" aria-hidden />{t("admin.moveButton")}
                    </button>
                  </div>
                ) : null}
                <ConfirmDialog
                  open={confirmMove && Boolean(target)}
                  title={t("admin.moveTitle", { title: isolate(row.title), store: isolate(target?.name ?? "") })}
                  body={t("admin.moveBody", { from: isolate(currentName), store: isolate(target?.name ?? "") })}
                  confirmLabel={t("admin.moveButton")}
                  pending={move.isPending}
                  icon={<ArrowLeftRight className="size-5" aria-hidden />}
                  onConfirm={() => target && move.mutate({ id: row.id, vendorId: target.id })}
                  onClose={() => setConfirmMove(false)}
                />
              </Card>
            );
          })() : null}

          {/* Last, apart, and in red: the one act on this page that cannot be
              taken back. The dialog asks for the name. */}
          {mayDelete ? (
            <Card id="delete" tone="danger" title={t("admin.deleteProduct")} description={t("admin.deleteSectionNote")}>
              <button type="button" onClick={() => setDeleting(true)} className={buttonClass.quietDanger}>
                <Trash2 className="size-4" aria-hidden />{t("admin.deleteProduct")}
              </button>
            </Card>
          ) : null}
        </div>
      </div>

      <DeleteProductDialog
        product={deleting ? { id: row.id, title: row.title } : null}
        onClose={() => setDeleting(false)}
        onDeleted={() => navigate("/admin/products")}
      />
    </>
  );
}

/**
 * The per-product override of the vendor's rate — **a percentage alone, on
 * the owner's word** ("keep only percentage"). It had a fixed amount per sale
 * beside it; saving now sends no fixed amount, so a product that had one
 * keeps the percentage only, and the card says so before the press.
 *
 * Empty means "no override" and falls back to the vendor, which is why the
 * box clears to null rather than to zero: a zero here is a deliberate
 * commission-free product, and the two have to stay tellable apart. The
 * percentage is held to the server's own shape (`percentSchema`) under the
 * box when Save is pressed, rather than a refusal in a toast.
 */
function CommissionPanel({
  percent,
  fixed,
  pending,
  onSave,
}: {
  percent: string | null;
  fixed: string | null;
  pending: boolean;
  onSave: (rule: { percent: string | null; fixed: null }) => void;
}) {
  const { t } = useTranslation();
  const money = useMoney();
  const [draft, setDraft] = useState(percent ?? "");
  const [tried, setTried] = useState(false);
  useEffect(() => { setDraft(percent ?? ""); setTried(false); }, [percent]);
  const problem = tried ? commissionPercentProblem(draft) : null;

  return (
    <Card
      id="commission"
      title={t("admin.productCommission")}
      description={t("admin.productCommissionNote")}
      footer={
        <button
          type="button"
          onClick={() => {
            if (commissionPercentProblem(draft)) {
              setTried(true);
              document.getElementById("editor-commission-percent")?.focus();
              return;
            }
            setTried(false);
            onSave({ percent: draft.trim() || null, fixed: null });
          }}
          disabled={pending}
          className={buttonClass.primary}
        >
          {pending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Save className="size-4" aria-hidden />}
          {t("admin.save")}
        </button>
      }
    >
      <div className="max-w-sm">
        {/* The ceiling is on the label, because the API refuses above it and a
            form that does not say so leaves an admin typing 500 and reading
            "Could not save". */}
        <Labelled label={t("admin.commissionPercent")} hint={t("admin.commissionPercentHint")}>
          <input
            id="editor-commission-percent"
            dir="ltr"
            inputMode="decimal"
            value={draft}
            maxLength={6}
            onChange={event => setDraft(event.target.value)}
            aria-invalid={problem ? true : undefined}
            aria-describedby={problem ? "editor-commission-problem" : undefined}
            className={inputClass}
          />
          {problem ? <ProblemLine id="editor-commission-problem" className="mt-1.5">{t(problem)}</ProblemLine> : null}
        </Labelled>
      </div>
      {/* A fixed amount set before the card was a percentage alone. */}
      {fixed !== null && Number.parseFloat(fixed) > 0 ? (
        <p className="mt-3 text-[13px] leading-5 ink-muted">{t("admin.commissionFixedGoes", { amount: money({ amount: fixed, currencyCode: "KWD" }) })}</p>
      ) : null}
    </Card>
  );
}

/**
 * A store's commission proposals (3.3.2), from the product it is about. The
 * open one is shown with Withdraw; otherwise the last answer, and a form —
 * this product or the whole store, a percentage or a fixed amount per sale,
 * and why. Nothing here changes a rate: NetLet's desk decides.
 */
function ProposeCommission({ vendorId, productId, mayStoreWide }: { vendorId: number; productId: number; mayStoreWide: boolean }) {
  const { t, tError } = useTranslation();
  const ask = useConfirmRemoval();
  const money = useMoney();
  const utils = trpc.useUtils();
  const proposals = trpc.commission.list.useQuery({ vendorId });
  const [scope, setScope] = useState<"product" | "store">("product");
  const [kind, setKind] = useState<"percent" | "fixed">("percent");
  const [value, setValue] = useState("");
  const [reason, setReason] = useState("");
  const refresh = () => void utils.commission.list.invalidate();
  const propose = trpc.commission.propose.useMutation({
    onSuccess: () => { toast.success(t("commission.proposed")); setValue(""); setReason(""); check.reset(); refresh(); },
    onError: error => toast.error(tError(error.message)),
  });
  const withdraw = trpc.commission.withdraw.useMutation({
    onSuccess: () => { toast.success(t("commission.withdrawn")); refresh(); },
    onError: error => toast.error(tError(error.message)),
  });
  const figure = { percent: kind === "percent" ? value : null, fixed: kind === "fixed" ? value : null };
  /* A figure being typed is judged as it is typed; an empty box only once
     Send is pressed — it greyed Send out with no sentence before. */
  const figureId = `proposal-figure-${productId}`;
  const check = useFormProblems({ figure: proposalFigureProblem(figure) }, { figure: figureId });
  const problem = value.trim() ? proposalFigureProblem(figure) : check.shown("figure");
  const mine = (proposals.data?.rows ?? []).filter(row => (scope === "product" ? row.productId === productId : row.productId === null));
  const open = mine.find(row => row.status === "pending");
  const last = mine.find(row => row.status === "accepted" || row.status === "declined");
  const describe = (row: { percent: string | null; fixed: string | null }) =>
    row.percent !== null ? t("commission.figurePercent", { rate: String(Number(row.percent)) }) : t("commission.figureFixed", { amount: money({ amount: row.fixed ?? "0", currencyCode: "KWD" }) });

  return (
    <Card id="propose" title={t("commission.proposeTitle")} description={t("commission.proposeNote")}>
      {mayStoreWide ? (
        <fieldset className="mb-4">
          <legend className="text-[13px] font-semibold text-[#0a285a]">{t("commission.scope")}</legend>
          <div className="mt-2 flex flex-wrap gap-2">
            {(["product", "store"] as const).map(option => (
              <label key={option} className="flex items-center gap-2 rounded-lg border border-[#cfd9e6] px-3 py-2 text-[13px] text-[#0a285a]">
                <input type="radio" name="proposal-scope" checked={scope === option} onChange={() => setScope(option)} className="size-4 accent-[#0a285a]" />
                {t(option === "product" ? "commission.scopeProduct" : "commission.scopeStore")}
              </label>
            ))}
          </div>
        </fieldset>
      ) : null}
      {open ? (
        <div className="rounded-xl border border-[#ecd49a] bg-[#fff8e6] p-3 text-[13px] text-[#5c3f0c]">
          <p className="font-semibold">{t("commission.waiting", { figure: describe(open) })}</p>
          {open.reason ? <p dir="auto" className="mt-1">“{open.reason}”</p> : null}
          <button type="button" onClick={() => void ask({ title: t("remove.proposalTitle"), body: t("remove.proposalBody"), confirmLabel: t("commission.withdraw") }).then(sure => { if (sure) withdraw.mutate({ proposalId: open.id }); })} disabled={withdraw.isPending} className={`${buttonClass.secondary} mt-3`}>
            {t("commission.withdraw")}
          </button>
        </div>
      ) : (
        <form
          noValidate
          onSubmit={event => {
            event.preventDefault();
            if (check.passes()) propose.mutate({ vendorId, productId: scope === "product" ? productId : null, ...figure, reason: reason.trim() || null });
          }}
        >
          {last ? (
            <p className={`mb-3 text-[13px] ${last.status === "accepted" ? "text-[#2f5d33]" : "text-[#8c2f22]"}`}>
              {t(last.status === "accepted" ? "commission.lastAccepted" : "commission.lastDeclined", { figure: describe(last) })}
              {last.decisionNote ? <span dir="auto"> “{last.decisionNote}”</span> : null}
            </p>
          ) : null}
          <div className="flex flex-wrap gap-2">
            {(["percent", "fixed"] as const).map(option => (
              <label key={option} className="flex items-center gap-2 rounded-lg border border-[#cfd9e6] px-3 py-2 text-[13px] text-[#0a285a]">
                <input type="radio" name="proposal-kind" checked={kind === option} onChange={() => setKind(option)} className="size-4 accent-[#0a285a]" />
                {t(option === "percent" ? "sell.commissionKindPercent" : "sell.commissionKindFixed")}
              </label>
            ))}
          </div>
          <div className="mt-3 grid gap-4 sm:grid-cols-[180px_1fr]">
            <div>
              <Labelled label={t(kind === "percent" ? "sell.commissionRate" : "sell.commissionFixed")}>
                <input
                  id={figureId}
                  dir="ltr"
                  inputMode="decimal"
                  value={value}
                  onChange={event => setValue(event.target.value)}
                  aria-invalid={problem ? true : undefined}
                  aria-describedby={problem ? `${figureId}-problem` : undefined}
                  className={inputClass}
                />
              </Labelled>
              {problem ? <ProblemLine id={`${figureId}-problem`} className="mt-1.5">{t(problem)}</ProblemLine> : null}
            </div>
            <Labelled label={t("sell.commissionWhy")}>
              <input dir="auto" maxLength={MAX_PROPOSAL_REASON} value={reason} onChange={event => setReason(event.target.value)} className={inputClass} />
            </Labelled>
          </div>
          <button type="submit" disabled={propose.isPending} className={`${buttonClass.primary} mt-4`}>
            {propose.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
            {t("commission.send")}
          </button>
        </form>
      )}
    </Card>
  );
}

/**
 * Offering this product to affiliates (3.7.1). The store sets the rate and
 * funds it: on a sale an affiliate's link brings, that share of the line comes
 * off what the store nets and goes to the affiliate, and NetLet adds nothing.
 * Off is the default — a store's margin is its own to spend.
 */
function AffiliatePanel({ productId, percent }: { productId: number; percent: string | null }) {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const [offered, setOffered] = useState(percent !== null);
  const [rate, setRate] = useState(percent ?? "");
  useEffect(() => { setOffered(percent !== null); setRate(percent ?? ""); }, [percent]);
  const normalised = storeAffiliateRate(rate);
  const save = trpc.affiliates.setProduct.useMutation({
    onSuccess: reply => {
      toast.success(t(reply.percent ? "admin.affiliateOffered" : "admin.affiliateWithdrawn"));
      void utils.inventory.products.get.invalidate({ id: productId });
    },
    onError: error => toast.error(tError(error.message)),
  });
  const next = offered ? normalised : null;
  const changed = offered ? normalised !== null && normalised !== percent : percent !== null;

  return (
    <Card
      id="affiliates"
      title={t("admin.productAffiliates")}
      description={t("admin.productAffiliatesNote")}
      footer={
        <button type="button" onClick={() => sendOnce(save, { productId, percent: next })} disabled={save.isPending || !changed} className={buttonClass.primary}>
          {save.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Save className="size-4" aria-hidden />}
          {t("admin.save")}
        </button>
      }
    >
      <label className="flex items-start gap-2.5 text-[14px] font-semibold text-[#0a285a]">
        <input type="checkbox" checked={offered} onChange={event => setOffered(event.target.checked)} className="mt-0.5 size-4 shrink-0 accent-[#0a285a]" />
        {t("admin.affiliateOffer")}
      </label>
      {offered ? (
        <div className="mt-4 max-w-xs">
          <Labelled
            label={t("admin.affiliateStoreRate")}
            hint={rate.trim() && !normalised ? t("affiliate.badRate") : t("admin.affiliateStoreRateHint", { ceiling: String(MAX_AFFILIATE_PERCENT) })}
          >
            <input dir="ltr" inputMode="decimal" value={rate} onChange={event => setRate(event.target.value)} aria-invalid={rate.trim() && !normalised ? true : undefined} className={inputClass} />
          </Labelled>
        </div>
      ) : null}
    </Card>
  );
}

/**
 * A label wrapped round its control, with the hint under the box.
 *
 * Wrapping rather than `htmlFor`, because several of these hold a composite
 * control (a stepper, a value and its note) and a wrapping label names the
 * first field inside it without an id to keep in step.
 */
function Labelled({ label, hint, className = "", children }: { label: string; hint?: string; className?: string; children: React.ReactNode }) {
  return (
    <label className={`block ${className}`}>
      <span className="block text-[13px] leading-5 font-semibold text-[#0a285a]">{label}</span>
      <span className="mt-1.5 block">{children}</span>
      {hint ? <span className="mt-1.5 block text-[12px] leading-5 ink-muted">{hint}</span> : null}
    </label>
  );
}

function VariantRow({ variant, knownNames, mayEdit, mayStock, onSave, onAdjust, pending }: {
  variant: { id: number; title: string; sku: string | null; price: string; compareAtPrice: string | null; stock: number; unit?: string | null; stepAmount?: string | number | null; preorderStock?: number | null; preorderReleaseAt?: string | Date | null; centreId?: number | null; memberPrice?: string | null; options?: Record<string, string> | null };
  /** Option names any variant of this product uses, so a new row starts on one. */
  knownNames: string[];
  mayEdit: boolean;
  mayStock: boolean;
  onSave: (values: { title: string; sku: string | null; price: string; compareAtPrice: string | null; unit: SellUnit; stepAmount: number; preorderStock: number; preorderReleaseAt: Date | null; memberPrice: string | null; options: Record<string, string> }) => void;
  onAdjust: (delta: number, reason: (typeof REASONS)[number]) => void;
  pending: boolean;
}) {
  const { t } = useTranslation();
  const ask = useConfirmRemoval();
  const [values, setValues] = useState({
    title: variant.title,
    sku: variant.sku ?? "",
    price: variant.price,
    compareAtPrice: variant.compareAtPrice ?? "",
    unit: (variant.unit ?? "each") as SellUnit,
    stepAmount: String(variant.stepAmount ?? 1),
    preorderStock: String(variant.preorderStock ?? 0),
    memberPrice: variant.memberPrice ?? "",
    // <input type="date"> speaks yyyy-mm-dd and nothing else.
    preorderReleaseAt: variant.preorderReleaseAt
      ? new Date(variant.preorderReleaseAt).toISOString().slice(0, 10)
      : "",
  });

  const measure = { unit: values.unit, stepAmount: Number(values.stepAmount) };
  /*
   * The *same* predicate the server refuses with, so the form cannot save a
   * measure the API would reject — the arrangement the password floor uses.
   * A half-gram step is what puts floating point back into the arithmetic.
   */
  const measureOk = isValidMeasure(measure);
  /*
   * Same shape as the measure check: the form refuses what the server refuses,
   * so Save is never a button that produces an error. A fractional or negative
   * allowance is not a number of parcels.
   */
  const preorderAllowance = Number(values.preorderStock);
  /* A pre-order is a promise about units nobody holds; NetLet's shelf holds
     only what it counted (4.2) — `variantProblems` says both on Save. */
  const held = variant.centreId != null;
  const memberTyped = values.memberPrice.trim();
  const memberProblem = memberTyped === "" ? null : /^\d{1,9}(\.\d{1,3})?$/.test(memberTyped) && /^\d{1,9}(\.\d{1,3})?$/.test(values.price) ? memberPriceProblem(values.price, memberTyped) : "membership.priceInvalid";
  const perUnit = measureOk ? unitPrice(values.price || "0", measure) : null;
  /* Colour: Black, Storage: 256 GB — the rows the product page draws as choices. */
  const [pairs, setPairs] = useState<OptionPair[]>(() => optionPairs(variant.options));
  const optionProblem = optionPairsProblem(pairs);
  const setPair = (index: number, change: Partial<OptionPair>) =>
    setPairs(current => current.map((pair, at) => (at === index ? { ...pair, ...change } : pair)));
  const addPair = () => setPairs(current => {
    const used = new Set(current.map(pair => pair.name.trim().toLocaleLowerCase()));
    const next = knownNames.find(name => !used.has(name.toLocaleLowerCase())) ?? "";
    return [...current, { name: next, value: "" }];
  });
  /* Save pressed: each box's problem is said under it, the first focused. */
  const [tried, setTried] = useState(false);
  const found = variantProblems({ ...values, held });
  const said = (field: VariantField) => (tried && found[field] ? found[field] : null);
  const idOf = (field: string) => `variant-${variant.id}-${field}`;
  const problemLine = (field: VariantField) => said(field) ? <ProblemLine id={`${idOf(field)}-problem`} className="mt-1.5">{t(said(field)!)}</ProblemLine> : null;
  const invalid = (field: VariantField) => (said(field) ? { "aria-invalid": true as const, "aria-describedby": `${idOf(field)}-problem` } : {});
  const [delta, setDelta] = useState(1);
  const [reason, setReason] = useState<(typeof REASONS)[number]>("received");
  /* The server's own rule, asked before the press. */
  const moveProblem = stockMoveProblem(delta, reason);

  return (
    <div className="rounded-xl border border-[#e1e7ef] bg-[#fafbfd] p-4">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <Labelled label={t("admin.variantTitle")}>
          <input id={idOf("title")} dir="auto" value={values.title} maxLength={255} disabled={!mayEdit} onChange={e => setValues({ ...values, title: e.target.value })} {...invalid("title")} className={inputClass} />
          {problemLine("title")}
        </Labelled>
        <Labelled label={t("admin.variantSku")}>
          <input id={idOf("sku")} dir="ltr" value={values.sku} maxLength={MAX_SKU} disabled={!mayEdit} onChange={e => setValues({ ...values, sku: e.target.value })} {...invalid("sku")} className={inputClass} />
          {problemLine("sku")}
        </Labelled>
        <Labelled label={t("admin.variantPrice")} hint={t("admin.priceHint")}>
          <input id={idOf("price")} dir="ltr" inputMode="decimal" value={values.price} disabled={!mayEdit} onChange={e => setValues({ ...values, price: e.target.value })} {...invalid("price")} className={inputClass} />
          {problemLine("price")}
        </Labelled>
        <Labelled label={t("admin.variantCompareAt")}>
          <input id={idOf("compareAtPrice")} dir="ltr" inputMode="decimal" value={values.compareAtPrice} disabled={!mayEdit} onChange={e => setValues({ ...values, compareAtPrice: e.target.value })} {...invalid("compareAtPrice")} className={inputClass} />
          {problemLine("compareAtPrice")}
        </Labelled>
        {/* What a NetLet member pays (4.1); blank is none. Checked by the rule the server applies. */}
        <Labelled label={t("membership.memberPriceLabel")} hint={memberProblem ? t(memberProblem) : t("membership.memberPriceHint")}>
          <input id={idOf("member")} dir="ltr" inputMode="decimal" value={values.memberPrice} disabled={!mayEdit} aria-invalid={Boolean(memberProblem)} onChange={e => setValues({ ...values, memberPrice: e.target.value })} className={inputClass} />
        </Labelled>
      </div>

      {/*
        The grocery shelf. Left alone, a variant is `each` × 1 and behaves as
        every product in the shop does today — so this row costs a vendor who
        sells kettles nothing but two defaults they never touch.
      */}
      <div className="mt-4 grid gap-4 sm:grid-cols-3">
        <Labelled label={t("admin.variantUnit")} hint={t("admin.variantUnitHint")}>
          <Select
            value={values.unit}
            disabled={!mayEdit}
            onChange={e => setValues({ ...values, unit: e.target.value as SellUnit, stepAmount: e.target.value === "each" ? "1" : values.stepAmount })}
            className={inputClass}
          >
            {SELL_UNITS.map(unit => <option key={unit} value={unit}>{t(`unit.${unit}` as MessageKey)}</option>)}
          </Select>
        </Labelled>
        <Labelled label={t("admin.variantStep")} hint={t("admin.variantStepHint")}>
          <input
            id={idOf("step")}
            dir="ltr" inputMode="decimal" value={values.stepAmount}
            disabled={!mayEdit || values.unit === "each"}
            onChange={e => setValues({ ...values, stepAmount: e.target.value })}
            aria-invalid={!measureOk}
            className={inputClass}
          />
        </Labelled>
        <Labelled label={t("admin.variantUnitPrice")}>
          {/* Read-only and derived: the figure the shopper will compare on,
              shown to the vendor before they save rather than after. */}
          <p className="flex h-11 items-center px-1 text-[14px] font-bold text-[#0a285a]">
            {perUnit
              ? t("unit.perUnit", { price: perUnit.amount, unit: t(`unit.${perUnit.unit}` as MessageKey) })
              : "—"}
          </p>
        </Labelled>
      </div>
      {!measureOk ? <p className="mt-1.5 text-[12px] font-semibold text-[#8c2f22]">{t("admin.variantStepInvalid")}</p> : null}

      <fieldset className="mt-4" aria-describedby={`options-hint-${variant.id}`}>
        <legend className="text-[13px] leading-5 font-semibold text-[#0a285a]">{t("admin.variantOptions")}</legend>
        <p id={`options-hint-${variant.id}`} className="mt-0.5 text-[12px] leading-5 ink-muted">{t("admin.variantOptionsHint")} {t("admin.variantPhotoHint")}</p>
        {pairs.length ? (
          <ul className="mt-2 space-y-2">
            {pairs.map((pair, index) => (
              <li key={index} className="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] items-center gap-2">
                <input
                  dir="auto"
                  value={pair.name}
                  maxLength={OPTION_NAME_MAX}
                  disabled={!mayEdit}
                  onChange={event => setPair(index, { name: event.target.value })}
                  aria-label={t("admin.optionName")}
                  placeholder={t("admin.optionName")}
                  className={inputClass}
                />
                <input
                  dir="auto"
                  value={pair.value}
                  maxLength={OPTION_VALUE_MAX}
                  disabled={!mayEdit}
                  onChange={event => setPair(index, { value: event.target.value })}
                  aria-label={pair.name.trim() ? `${t("admin.optionValue")}: ${pair.name.trim()}` : t("admin.optionValue")}
                  placeholder={t("admin.optionValue")}
                  className={inputClass}
                />
                {mayEdit ? (
                  <button
                    type="button"
                    onClick={() => void ask({ title: t("remove.formTitle"), body: t("remove.formBody") }).then(sure => { if (sure) setPairs(current => current.filter((_, at) => at !== index)); })}
                    aria-label={t("admin.removeOption")}
                    title={t("admin.removeOption")}
                    className="grid size-11 place-items-center rounded-xl border border-[#cfd9e6] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"
                  >
                    <Trash2 className="size-4" aria-hidden />
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        ) : null}
        {mayEdit ? (
          <button type="button" onClick={addPair} className={`${buttonClass.secondary} mt-2`}>
            <Plus className="size-4" aria-hidden />{t("admin.addOption")}
          </button>
        ) : null}
        {optionProblem ? <p role="alert" className="mt-1.5 text-[12px] font-semibold text-[#8c2f22]">{t(optionProblem)}</p> : null}
      </fieldset>

      {/* Pre-order: a second, bounded pool the vendor chooses the size of.
          Beside the stock figure rather than in a panel of its own, because the
          question it answers — how many may I sell — is the same question. */}
      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <Labelled label={t("admin.preorderStock")}>
          <input
            id={idOf("preorderStock")}
            type="number"
            min={0}
            step={1}
            value={values.preorderStock}
            onChange={event => setValues(v => ({ ...v, preorderStock: event.target.value }))}
            disabled={!mayEdit}
            aria-invalid={said("preorderStock") ? true : undefined}
            aria-describedby={said("preorderStock") ? `${idOf("preorderStock")}-problem preorder-hint-${variant.id}` : `preorder-hint-${variant.id}`}
            className={inputClass}
          />
          {problemLine("preorderStock")}
          <p id={`preorder-hint-${variant.id}`} className="mt-1.5 text-[12px] leading-5 ink-muted">{t("admin.preorderStockHint")}</p>
        </Labelled>
        <Labelled label={t("admin.preorderReleaseAt")}>
          <input
            type="date"
            value={values.preorderReleaseAt}
            onChange={event => setValues(v => ({ ...v, preorderReleaseAt: event.target.value }))}
            disabled={!mayEdit || preorderAllowance <= 0}
            aria-describedby={`release-hint-${variant.id}`}
            className={inputClass}
          />
          <p id={`release-hint-${variant.id}`} className="mt-1.5 text-[12px] leading-5 ink-muted">{t("admin.preorderReleaseHint")}</p>
        </Labelled>
      </div>

      <div className="mt-4 flex flex-wrap items-center justify-between gap-3">
        <p className="text-[14px] font-semibold text-[#536b8c]">
          {t("admin.variantStock")}: <strong className={variant.stock === 0 ? "text-[#b3261e]" : "text-[#0a285a]"}>{variant.stock}</strong>
          {held ? <span className="ms-2 inline-flex items-center gap-1 rounded-full bg-[#e7edf5] px-2 py-0.5 text-[12px] font-semibold text-[#0a285a]">{t("fulfilment.heldBadge")}</span> : null}
        </p>
        {mayEdit ? (
          <button
            onClick={() => {
              /* Every problem in the order the boxes are drawn; the measure,
                 the member price and the options say theirs as typed. */
              const first = (["title", "sku", "price", "compareAtPrice"] as const).find(field => found[field])
                ?? (memberProblem ? "member" : !measureOk ? "step" : found.preorderStock ? "preorderStock" : null);
              if (first || optionProblem !== null) {
                setTried(true);
                const box = first ? document.getElementById(idOf(first)) : document.querySelector<HTMLElement>(`#options-hint-${variant.id} ~ ul input`);
                box?.focus();
                return;
              }
              setTried(false);
              onSave({
                title: values.title, sku: values.sku || null, price: values.price.trim(),
                compareAtPrice: values.compareAtPrice.trim() || null,
                unit: measure.unit, stepAmount: measure.stepAmount,
                preorderStock: preorderAllowance,
                preorderReleaseAt: values.preorderReleaseAt ? new Date(values.preorderReleaseAt) : null,
                memberPrice: memberTyped || null,
                options: optionsRecord(pairs),
              });
            }}
            disabled={pending}
            className={buttonClass.secondary}
          >
            <Save className="size-4" aria-hidden />{t("admin.save")}
          </button>
        ) : null}
      </div>

      {/* Staff reach this and nothing else on the row, which is the whole point
          of the rank: count the boxes without touching the price. */}
      {mayStock ? (
        <div className="mt-4 flex flex-wrap items-end gap-3 border-t border-[#e1e7ef] pt-4">
          {/* A group, not a label: a label wrapped round this would name the
              minus button first, and pressing the words would take one off. */}
          <div role="group" aria-labelledby={`adjust-${variant.id}`}>
            <span id={`adjust-${variant.id}`} className="block text-[13px] leading-5 font-semibold text-[#0a285a]">{t("admin.adjustBy")}</span>
            <div className="mt-1.5 inline-flex items-center gap-1">
              <button type="button" onClick={() => setDelta(d => d - 1)} aria-label={t("product.decreaseQuantity")} className="grid size-11 place-items-center rounded-xl border border-[#cfd9e6] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"><Minus className="size-4" aria-hidden /></button>
              <input dir="ltr" inputMode="numeric" value={delta} onChange={e => setDelta(Number(e.target.value) || 0)} className={`${inputClass} w-20 text-center`} aria-label={t("admin.adjustBy")} />
              <button type="button" onClick={() => setDelta(d => d + 1)} aria-label={t("product.increaseQuantity")} className="grid size-11 place-items-center rounded-xl border border-[#cfd9e6] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"><Plus className="size-4" aria-hidden /></button>
            </div>
          </div>
          <Labelled label={t("admin.reason")}>
            <Select value={reason} onChange={e => setReason(e.target.value as (typeof REASONS)[number])} className={inputClass}>
              {REASONS.map(entry => <option key={entry} value={entry}>{t(`reason.${entry}` as MessageKey)}</option>)}
            </Select>
          </Labelled>
          <button
            onClick={() => onAdjust(delta, reason)}
            disabled={pending || moveProblem !== null}
            aria-describedby={moveProblem ? `adjust-problem-${variant.id}` : undefined}
            className={buttonClass.primary}
          >
            {t("admin.adjustStock")}
          </button>
          {moveProblem === "stock.wrongDirection" ? (
            <p id={`adjust-problem-${variant.id}`} className="basis-full text-[12px] leading-5 font-semibold text-[#8c2f22]">{t(moveProblem)}</p>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}
