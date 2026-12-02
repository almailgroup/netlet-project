/**
 * A parcel's store and where it goes are each isolated in its heading.
 *
 * "{seller} ← {where}" on the Arabic board, with a Latin store and a Latin
 * address label ("Acme Home ← Home"), ran together as one left-to-right run,
 * so the arrow pointed from the address to the store. Found by reading the
 * Arabic portal for Latin runs outside an isolate. The app's board is held to
 * the same (`firstStrong`).
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const web = readFileSync(new URL("./Dispatch.tsx", import.meta.url), "utf8");
const app = readFileSync(new URL("../../../../iOS/NetLet/Views/Portal/PortalDeliveryViews.swift", import.meta.url), "utf8");

describe("a parcel's heading on the dispatch board", () => {
  it("isolates the store and the address label on the web", () => {
    expect(web).toMatch(/seller: isolate\(parcel\.vendorName/);
    expect(web).toMatch(/where: parcel\.destination\?\.label \? isolate\(parcel\.destination\.label\)/);
  });

  it("isolates them in the app", () => {
    expect(app).toMatch(/"seller": firstStrong\(parcel\.vendorName/);
    expect(app).toMatch(/"where": parcel\.destination\?\.label\.map\(firstStrong\)/);
  });

  /* "يحمله Swift Delivery": the company's Latin name in an Arabic sentence,
     found by the same reading, as the driver. */
  it("isolates the company carrying it, on both", () => {
    expect(web).toMatch(/t\("dispatch\.assignedTo", \{ name: isolate\(parcel\.courierName\) \}\)/);
    expect(app).toMatch(/l\.t\("dispatch\.assignedTo", \["name": firstStrong\(\$0\)\]\)/);
  });
});
