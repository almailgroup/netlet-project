import { describe, expect, it } from "vitest";
import { deskCsv, deskCsvName, kuwaitStamp, type DeskCsvWords } from "./deskCsv";

const words = (withStore: boolean): DeskCsvWords => ({
  headers: withStore ? ["Order", "Placed", "Stage", "Payment", "Item", "Option", "SKU", "Quantity", "Total", "Status", "Store"] : ["Order", "Placed", "Stage", "Payment", "Item", "Option", "SKU", "Quantity", "Total", "Status"],
  stage: stage => `stage:${stage}`,
  payment: order => `${order.paymentMethod}/${order.status}`,
  fulfilment: state => `state:${state}`,
  withStore,
});

const order = {
  reference: "NL-20261201-AAAAA",
  placedAt: "2026-12-01T22:30:00.000Z",
  status: "pending_payment",
  paymentMethod: "cod",
  stage: "toDo",
  lines: [
    { productTitle: "Desk lamp", variantTitle: "Brass", sku: "LAMP-1", quantity: 2, lineTotal: "25.000", fulfilment: "pending", vendorName: "Acme" },
    { productTitle: "=HYPERLINK(\"x\")", variantTitle: null, sku: null, quantity: 1, lineTotal: "3.500", fulfilment: "shipped", vendorName: "Other, Co" },
  ],
};

describe("the desk's CSV", () => {
  it("is one row per item, the order's facts on each, after a byte-order mark", () => {
    const file = deskCsv([order], words(false));
    expect(file.startsWith("\uFEFF")).toBe(true);
    const rows = file.slice(1).split("\r\n");
    expect(rows).toHaveLength(4);
    expect(rows[3]).toBe("");
    expect(rows[1]).toBe('"NL-20261201-AAAAA","2026-12-02 01:30","stage:toDo","cod/pending_payment","Desk lamp","Brass","LAMP-1","2","25.000","state:pending"');
  });

  it("leaves a lone Default option out, as every page does", () => {
    const plain = { ...order, lines: [{ ...order.lines[0], variantTitle: "Default" }] };
    expect(deskCsv([plain], words(false)).split("\r\n")[1]).toContain('"Desk lamp","","LAMP-1"');
  });

  it("keeps a name from being read as a formula, and a comma inside its field", () => {
    const rows = deskCsv([order], words(true)).slice(1).split("\r\n");
    expect(rows[2]).toContain('"\'=HYPERLINK(""x"")"');
    expect(rows[2].endsWith('"Other, Co"')).toBe(true);
    expect(rows[0].split(",")).toHaveLength(11);
  });

  it("reads the time on Kuwait's clock, and names the file by Kuwait's day", () => {
    expect(kuwaitStamp("2026-12-01T21:00:00.000Z")).toBe("2026-12-02 00:00");
    expect(deskCsvName(new Date("2026-12-01T21:00:00.000Z"))).toBe("netlet-orders-2026-12-02.csv");
  });
});
