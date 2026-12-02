/**
 * The orders desk's download as a CSV file: one row per item, the order's
 * reference, when it was placed, its stage and how it is paid repeated on
 * each of its rows, so a spreadsheet can filter and add up by any of them.
 *
 * Pure: the page hands it the server's orders (`orders.deskExport`, which
 * carries no shopper's details) and the words for its headers and states in
 * the page's language. A lone "Default" option is left out, as every page
 * leaves it. Each cell goes through `csvCell`, the payout file's,
 * which quotes it and keeps a store's or a product's name from being read as
 * a formula. A byte-order mark leads, so a spreadsheet opens Arabic as Arabic.
 */
import { csvCell } from "@shared/commerce/payoutFile";
import { KUWAIT_OFFSET_MS, kuwaitDay } from "@shared/kuwaitDay";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";

export type DeskCsvOrder = {
  reference: string;
  placedAt: Date | string;
  status: string;
  paymentMethod: string | null;
  stage: string;
  lines: {
    productTitle: string;
    variantTitle: string | null;
    sku: string | null;
    quantity: number;
    lineTotal: string;
    fulfilment: string;
    vendorName: string | null;
  }[];
};

export type DeskCsvWords = {
  /** The column headings, in order, the store's last when `withStore`. */
  headers: readonly string[];
  stage: (stage: string) => string;
  payment: (order: Pick<DeskCsvOrder, "status" | "paymentMethod">) => string;
  fulfilment: (state: string) => string;
  /** Whether a column names each item's store: NetLet's file, never a store's own. */
  withStore: boolean;
};

/** When an order was placed, on Kuwait's clock, in a form a spreadsheet sorts: "2026-12-01 13:10". */
export function kuwaitStamp(when: Date | string): string {
  const at = new Date(new Date(when).getTime() + KUWAIT_OFFSET_MS);
  return at.toISOString().slice(0, 16).replace("T", " ");
}

export function deskCsv(orders: readonly DeskCsvOrder[], words: DeskCsvWords): string {
  const rows: string[][] = [[...words.headers]];
  for (const order of orders) {
    const head = [order.reference, kuwaitStamp(order.placedAt), words.stage(order.stage), words.payment(order)];
    const lines = order.lines.length ? order.lines : [null];
    for (const line of lines) {
      const item = line
        ? [line.productTitle, line.variantTitle && !isDefaultVariantTitle(line.variantTitle) ? line.variantTitle : "", line.sku ?? "", String(line.quantity), line.lineTotal, words.fulfilment(line.fulfilment)]
        : ["", "", "", "", "", ""];
      rows.push(words.withStore ? [...head, ...item, line?.vendorName ?? ""] : [...head, ...item]);
    }
  }
  return `\uFEFF${rows.map(row => row.map(csvCell).join(",")).join("\r\n")}\r\n`;
}

/** The file's name: the shop, what it holds and the Kuwaiti day it was made. */
export function deskCsvName(now: Date = new Date()): string {
  return `netlet-orders-${kuwaitDay(now)}.csv`;
}
