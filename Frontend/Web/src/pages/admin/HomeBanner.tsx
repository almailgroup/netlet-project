/**
 * Home banner: the pictures in the big tile at the top of the home page, on
 * the owner's word ("remove the All departments text from the banner …
 * instead let the admin upload images or an image, customized banner";
 * `Shared/commerce/homeBanner.ts`).
 *
 * A list of up to `MAX_HOME_BANNERS` pictures, in the order they play: each
 * uploaded from the computer and cut to 16:10 in the browser
 * (`prepareHomeBanner`) before it is sent, shown as the tile will show it,
 * with where it opens and what it is called in each language, moved up and
 * down, and removed after a question. Nothing reaches the home page until
 * Save, which sends the whole list; the problems are said under their boxes
 * with Save, the first one focused, as the server would refuse them. With
 * none, the tile shows NetLet's own pictures.
 */
import { useState, type ChangeEvent, type FormEvent } from "react";
import { ArrowDown, ArrowUp, ImagePlus, LoaderCircle, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { AdminShell } from "@/components/admin/AdminShell";
import { buttonClass, Card, fieldClass, Field, Notice, PageHeader, smallButtonClass } from "@/components/admin/ui";
import { useConfirmRemoval } from "@/components/ui/ConfirmRemoval";
import { QueryGate } from "@/components/ui/QueryGate";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { useTranslation } from "@/hooks/useTranslation";
import { appPath } from "@/lib/basePath";
import { prepareHomeBanner } from "@/lib/prepareBanner";
import { trpc } from "@/lib/trpc";
import {
  HOME_BANNER_LINK_TYPED_MAX,
  HOME_BANNER_NAME_MAX,
  MAX_HOME_BANNERS,
  cleanBannerLink,
  cleanBannerName,
  homeBannerProblems,
  type HomeBanner,
} from "@shared/commerce/homeBanner";
import type { StoredType } from "@shared/commerce/media";
import type { MessageKey } from "@shared/i18n/dictionary";

export default function AdminHomeBanner() {
  usePortalTitle("homeBanner.title");
  return <AdminShell need="content.manage">{() => <Desk />}</AdminShell>;
}

/** One picture as the form holds it: the boxes as typed. */
type Row = { key: string; picture: string; link: string; nameEn: string; nameAr: string };

let made = 0;
const rowOf = (banner: HomeBanner): Row => ({
  key: `row-${(made += 1)}`,
  picture: banner.picture,
  link: banner.link ?? "",
  nameEn: banner.nameEn ?? "",
  nameAr: banner.nameAr ?? "",
});
const bannerOf = (row: Row): HomeBanner => ({
  picture: row.picture,
  link: cleanBannerLink(row.link),
  nameEn: cleanBannerName(row.nameEn),
  nameAr: cleanBannerName(row.nameAr),
});

async function uploadPicture(blob: Blob, type: StoredType): Promise<string> {
  const response = await fetch(appPath("/api/media"), { method: "POST", headers: { "Content-Type": type }, body: blob, credentials: "same-origin" });
  const body = (await response.json().catch(() => ({}))) as { url?: string; error?: string };
  if (!response.ok || !body.url) throw new Error(body.error ?? "media.failed");
  return body.url;
}

function Desk() {
  const { t } = useTranslation();
  const banners = trpc.homeBanner.list.useQuery();
  return (
    <>
      <PageHeader title={t("homeBanner.title")} description={t("homeBanner.intro")} />
      <QueryGate queries={[banners]}>
        {() => <Editor initial={banners.data ?? []} />}
      </QueryGate>
    </>
  );
}

function Editor({ initial }: { initial: HomeBanner[] }) {
  const { t, tError } = useTranslation();
  const ask = useConfirmRemoval();
  const utils = trpc.useUtils();
  const [rows, setRows] = useState<Row[]>(() => initial.map(rowOf));
  const [tried, setTried] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [changed, setChanged] = useState(false);
  const save = trpc.homeBanner.set.useMutation({
    onSuccess: saved => {
      utils.homeBanner.list.setData(undefined, saved);
      setRows(saved.map(rowOf));
      setTried(false);
      setChanged(false);
      toast.success(t("homeBanner.saved"));
    },
    onError: error => toast.error(tError(error.message)),
  });

  const edit = (next: Row[]) => { setRows(next); setChanged(true); };
  const update = (key: string, field: keyof Omit<Row, "key" | "picture">, value: string) =>
    edit(rows.map(row => (row.key === key ? { ...row, [field]: value } : row)));
  const move = (at: number, by: -1 | 1) => {
    const next = [...rows];
    const [row] = next.splice(at, 1);
    next.splice(at + by, 0, row);
    edit(next);
  };
  const remove = async (row: Row) => {
    const sure = await ask({ title: t("homeBanner.removeTitle"), body: t("homeBanner.removeBody"), confirmLabel: t("homeBanner.remove") });
    if (!sure) return;
    setRows(current => current.filter(other => other.key !== row.key));
    setChanged(true);
  };

  const add = async (event: ChangeEvent<HTMLInputElement>) => {
    const files = [...(event.target.files ?? [])].slice(0, MAX_HOME_BANNERS - rows.length);
    event.target.value = "";
    if (!files.length) return;
    setUploading(true);
    const added: Row[] = [];
    try {
      for (const file of files) {
        const prepared = await prepareHomeBanner(file);
        if (typeof prepared === "string") { toast.error(t(prepared as MessageKey)); continue; }
        try {
          const picture = await uploadPicture(prepared.blob, prepared.type);
          added.push(rowOf({ picture, link: null, nameEn: null, nameAr: null }));
        } catch (error) {
          const reason = error instanceof Error ? error.message : "media.failed";
          toast.error(t((reason.includes(".") ? reason : "media.failed") as MessageKey));
        }
      }
    } finally {
      setUploading(false);
    }
    if (!added.length) return;
    setRows(current => [...current, ...added].slice(0, MAX_HOME_BANNERS));
    setChanged(true);
  };

  const { list, each } = homeBannerProblems(rows.map(bannerOf));
  const problemOf = (at: number, field: "link" | "nameEn" | "nameAr"): string | undefined => {
    const problem = tried ? each[at]?.[field] : undefined;
    return problem ? t(problem) : undefined;
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setTried(true);
    const at = each.findIndex(problems => Object.keys(problems).length > 0);
    if (list || at >= 0) {
      const field = at >= 0 ? (["link", "nameEn", "nameAr"] as const).find(name => each[at][name]) : null;
      const target = field ? document.getElementById(`banner-${rows[at].key}-${field}`) : null;
      window.setTimeout(() => target?.focus(), 0);
      return;
    }
    if (save.isPending) return;
    save.mutate({ banners: rows.map(bannerOf) });
  };

  const full = rows.length >= MAX_HOME_BANNERS;
  return (
    <form noValidate onSubmit={submit} className="grid gap-5">
      <Notice>{t("homeBanner.shapeNote")}</Notice>

      <Card
        title={t("homeBanner.count", { count: rows.length, max: MAX_HOME_BANNERS })}
        action={
          <label className={`${smallButtonClass.secondary} cursor-pointer ${full || uploading ? "pointer-events-none opacity-60" : ""}`}>
            {uploading ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <ImagePlus className="size-4" aria-hidden />}
            {uploading ? t("homeBanner.uploading") : t("homeBanner.add")}
            <input
              type="file"
              accept="image/jpeg,image/png,image/webp"
              multiple
              disabled={full || uploading}
              onChange={event => void add(event)}
              className="sr-only"
              data-testid="home-banner-file"
            />
          </label>
        }
      >
        {rows.length === 0 ? (
          <p className="text-[14px] leading-6 ink-muted">{t("homeBanner.empty")}</p>
        ) : (
          <ol className="grid gap-4" data-testid="home-banner-list">
            {rows.map((row, at) => (
              <li key={row.key} className="grid gap-4 rounded-xl border border-[#e3e8f0] p-3 sm:grid-cols-[minmax(0,15rem)_minmax(0,1fr)] sm:p-4" data-testid="home-banner-row">
                <div className="min-w-0">
                  <p className="mb-2 text-[13px] font-semibold text-[#0a285a]">{t("homeBanner.item", { n: at + 1 })}</p>
                  {/* As the tile shows it: 16:10, filled. */}
                  <img src={appPath(row.picture)} alt="" loading="lazy" decoding="async" className="aspect-[16/10] w-full rounded-lg bg-[#0a285a] object-cover" />
                  <div className="mt-2 flex flex-wrap gap-2">
                    <button type="button" className={smallButtonClass.secondary} disabled={at === 0} onClick={() => move(at, -1)} aria-label={`${t("homeBanner.moveUp")}: ${t("homeBanner.item", { n: at + 1 })}`}>
                      <ArrowUp className="size-4" aria-hidden />{t("homeBanner.moveUp")}
                    </button>
                    <button type="button" className={smallButtonClass.secondary} disabled={at === rows.length - 1} onClick={() => move(at, 1)} aria-label={`${t("homeBanner.moveDown")}: ${t("homeBanner.item", { n: at + 1 })}`}>
                      <ArrowDown className="size-4" aria-hidden />{t("homeBanner.moveDown")}
                    </button>
                    <button type="button" className={smallButtonClass.quietDanger} onClick={() => void remove(row)} aria-label={`${t("homeBanner.remove")}: ${t("homeBanner.item", { n: at + 1 })}`}>
                      <Trash2 className="size-4" aria-hidden />{t("homeBanner.remove")}
                    </button>
                  </div>
                </div>
                <div className="grid min-w-0 content-start gap-3">
                  <Field label={t("homeBanner.link")} hint={t("homeBanner.linkHint")} error={problemOf(at, "link")} optional>
                    <input
                      id={`banner-${row.key}-link`}
                      className={fieldClass}
                      value={row.link}
                      maxLength={HOME_BANNER_LINK_TYPED_MAX}
                      dir="ltr"
                      inputMode="url"
                      placeholder="/categories"
                      onChange={event => update(row.key, "link", event.target.value)}
                    />
                  </Field>
                  <div className="grid gap-3 md:grid-cols-2">
                    <Field label={t("homeBanner.nameEn")} hint={t("homeBanner.nameHint")} error={problemOf(at, "nameEn")} optional>
                      <input id={`banner-${row.key}-nameEn`} className={fieldClass} value={row.nameEn} maxLength={HOME_BANNER_NAME_MAX} dir="ltr" onChange={event => update(row.key, "nameEn", event.target.value)} />
                    </Field>
                    <Field label={t("homeBanner.nameAr")} hint={t("homeBanner.nameHint")} error={problemOf(at, "nameAr")} optional>
                      <input id={`banner-${row.key}-nameAr`} className={fieldClass} value={row.nameAr} maxLength={HOME_BANNER_NAME_MAX} dir="rtl" lang="ar" onChange={event => update(row.key, "nameAr", event.target.value)} />
                    </Field>
                  </div>
                </div>
              </li>
            ))}
          </ol>
        )}
        {tried && list ? <p className="mt-3 text-[13px] font-semibold text-[#8c2f22]">{t(list)}</p> : null}
      </Card>

      <div className="flex flex-wrap items-center justify-end gap-3">
        {changed ? <p className="text-[13px] ink-muted">{t("homeBanner.unsaved")}</p> : null}
        <button type="submit" className={buttonClass.primary} disabled={save.isPending || uploading}>
          {save.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
          {t("homeBanner.save")}
        </button>
      </div>
    </form>
  );
}
