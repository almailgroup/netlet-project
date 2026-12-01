import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* "Notify me" says whether the reminder will be emailed (`StockReminders`'
   `byEmail`, from `customer.follows.reach`), so it never promises an email
   that will not come. The app read it once per sign-in, and turning email
   off on the notifications page left it promising one for the rest of the
   session — the website's fault for five minutes (`emailReach.test.ts`). */
const IOS = path.resolve(import.meta.dirname, "..");
const read = (file: string) => readFileSync(path.join(IOS, file), "utf8");

describe("the app's email switch", () => {
  it("has the reminders read again how they reach the shopper", () => {
    const reminders = read("NetLet/ViewModels/StockReminders.swift");
    const start = reminders.indexOf("func readReach()");
    expect(start).toBeGreaterThan(-1);
    expect(reminders.slice(start, reminders.indexOf("\n    }", start))).toContain("API.followReach");

    const page = read("NetLet/Views/Account/NotificationsView.swift");
    const toggle = page.indexOf("try await model.setEmail(on)");
    expect(toggle).toBeGreaterThan(-1);
    expect(page.slice(toggle, page.indexOf("\n", toggle))).toContain("app.reminders.readReach()");
  });
});
