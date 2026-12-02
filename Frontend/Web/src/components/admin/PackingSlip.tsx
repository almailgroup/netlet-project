/**
 * A packing slip for one order, printed from the orders desk.
 *
 * What a store packs and where it goes — the items, their options, SKUs and
 * how many, the extras to put in the box, the name, number and address, and
 * the day asked for — and **never a price**: a slip goes in the box, and the
 * box may be a present. A store's slip is its own lines (the desk already
 * hands it nothing else); NetLet's is every store's, each under its name, so
 * one printout can be cut between them. Cancelled and returned items are not
 * on it, having nothing to pack.
 *
 * It is portalled beside the app and shown only to the printer
 * (`body.printing-slip` in `index.css`), so the desk on screen is untouched
 * while the browser's print dialog is open.
 */
import { createPortal } from "react-dom";
import { useEffect, useState } from "react";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { useSlotWords } from "@/hooks/useSlotWords";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";
import { displayNumber } from "@shared/commerce/contact";
import { isolate } from "@/lib/isolate";

export type SlipLine = {
  id: number;
  productTitle: string;
  variantTitle: string | null;
  sku: string | null;
  quantity: number;
  fulfilment: string;
  vendorId: number | null;
  vendorName: string | null;
  addons: { id: number; label: string }[];
  destination: { label: string; addressLine?: string | null } | null;
};

export type SlipOrder = {
  reference: string;
  placedAt: Date | string;
  contactName: string | null;
  /** Dialable digits, or null when the reader is not given the number. */
  phone: string | null;
  addressLine: string | null;
  addressNotes: string | null;
};

type Slot = { vendorId: number | null; date: string; window: string };

/** The lines a slip lists: what is still to be packed or has been, never a cancelled or returned one. */
export function slipLines<T extends { fulfilment: string }>(lines: readonly T[]): T[] {
  return lines.filter(line => line.fulfilment !== "cancelled" && line.fulfilment !== "returned");
}

/**
 * Prints the slip: draws it, opens the browser's print dialog once it is in
 * the page, and takes it away again when the dialog closes.
 */
export function usePrintSlip(): { printing: boolean; print: () => void } {
  const [printing, setPrinting] = useState(false);
  useEffect(() => {
    if (!printing) return;
    document.body.classList.add("printing-slip");
    const done = () => setPrinting(false);
    window.addEventListener("afterprint", done);
    /* A frame after the slip is drawn, so the dialog prints it rather than
       an empty page. */
    const frame = requestAnimationFrame(() => {
      window.print();
    });
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener("afterprint", done);
      document.body.classList.remove("printing-slip");
    };
  }, [printing]);
  return { printing, print: () => setPrinting(true) };
}

export function PackingSlip({ order, lines, slots }: { order: SlipOrder; lines: readonly SlipLine[]; slots: readonly Slot[] }) {
  const { t, locale } = useTranslation();
  const formatDate = useDateFormat();
  const slotWords = useSlotWords();
  const shown = slipLines(lines);
  const stores = [...new Map(shown.map(line => [line.vendorId ?? 0, line.vendorName ?? ""])).entries()];
  const pieces = shown.reduce((sum, line) => sum + line.quantity, 0);

  return createPortal(
    <section className="packing-slip bg-white p-8 text-[#0a285a]" dir={locale === "ar" ? "rtl" : "ltr"} lang={locale} aria-label={t("admin.packingSlip")}>
      <header className="flex items-start justify-between gap-6 border-b-2 border-[#0a285a] pb-4">
        <div>
          <p className="text-[22px] font-extrabold">NetLet</p>
          <p className="mt-1 text-[15px] font-bold">{t("admin.packingSlip")}</p>
        </div>
        <div className="text-end">
          <p className="text-[18px] font-extrabold">{t("admin.slipOrder", { reference: isolate(order.reference) })}</p>
          <p className="mt-1 text-[13px]">{t("admin.slipPlaced", { date: formatDate(order.placedAt) })}</p>
        </div>
      </header>

      <div className="mt-5">
        <p className="text-[12px] font-bold">{t("admin.orderDeliverTo")}</p>
        <p className="mt-1 text-[15px] leading-6">
          <span dir="auto" className="font-bold">{order.contactName ?? t("admin.orderNoName")}</span>
          {order.phone ? <><br /><bdi dir="ltr">{displayNumber(order.phone)}</bdi></> : null}
          <br />
          <span dir="auto">{order.addressLine ?? t("admin.orderNoAddress")}</span>
          {order.addressNotes ? <><br /><span dir="auto">{order.addressNotes}</span></> : null}
        </p>
      </div>

      {stores.map(([vendorId, vendorName]) => {
        const own = shown.filter(line => (line.vendorId ?? 0) === vendorId);
        const slot = slots.find(entry => (entry.vendorId ?? 0) === vendorId);
        return (
          <div key={vendorId} className="mt-6 break-inside-avoid">
            {vendorName ? <p className="text-[14px] font-bold">{t("admin.slipSoldBy", { store: isolate(vendorName) })}</p> : null}
            {slot ? <p className="mt-0.5 text-[13px]">{t("storeDelivery.preferred", { slot: slotWords.slot(slot) })}</p> : null}
            <table className="mt-2 w-full border-collapse text-[14px]">
              <thead>
                <tr className="border-b border-[#0a285a] text-start text-[12px] font-bold">
                  <th scope="col" className="py-2 text-start">{t("admin.slipItem")}</th>
                  <th scope="col" className="py-2 text-start">{t("admin.slipSku")}</th>
                  <th scope="col" className="py-2 text-end">{t("admin.slipQuantity")}</th>
                  <th scope="col" className="w-20 py-2 text-end">{t("admin.slipPacked")}</th>
                </tr>
              </thead>
              <tbody>
                {own.map(line => (
                  <tr key={line.id} className="border-b border-[#cfd9e6] align-top">
                    <td className="py-2.5 pe-3">
                      <span dir="auto" className="font-semibold">{line.productTitle}</span>
                      {line.variantTitle && !isDefaultVariantTitle(line.variantTitle) ? <span dir="auto"> · {line.variantTitle}</span> : null}
                      {line.addons.map(addon => <span key={addon.id} dir="auto" className="block text-[13px]">+ {addon.label}</span>)}
                      {line.destination ? (
                        <span dir="auto" className="block text-[13px] font-semibold">
                          {t("address.lineWent", { label: line.destination.label })}
                          {line.destination.addressLine ? ` · ${line.destination.addressLine}` : ""}
                        </span>
                      ) : null}
                    </td>
                    <td className="py-2.5 pe-3"><bdi dir="ltr">{line.sku ?? ""}</bdi></td>
                    <td className="py-2.5 text-end text-[16px] font-extrabold tabular-nums">{line.quantity}</td>
                    <td className="py-2.5 text-end"><span aria-hidden className="inline-block size-5 rounded border-2 border-[#0a285a]" /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        );
      })}

      <p className="mt-5 text-end text-[14px] font-bold">{t("admin.slipPieces", { count: pieces })}</p>
    </section>,
    document.body,
  );
}
