/**
 * Authorised devices for NetLet Admin, through the router, against a real
 * Postgres (`Shared/auth/adminDevice.ts`).
 *
 * What must hold, on the owner's word ("only authorised devices get access to
 * the admin panel … under my control"): an administrator's rights — and an
 * employee's grant — hold only on a device the owner authorised, on every
 * address; a password alone opens nothing; the owner's first device gets in
 * by the emailed code; only the owner, on an authorised device, decides any
 * device; taking one off ends its rights on the next request; a device that
 * is blocked cannot keep asking, and one removed from the list is forgotten
 * and asks afresh; and with the table missing nothing is authorised.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { and, eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { adminDevices, auditLog, authAttempts, notifications, staffGrants, users, type User } from "../../database/schema.js";
import type { TrpcContext } from "../core/context.js";
import { DEVICE_COOKIE, DEVICE_HEADER } from "../../../Shared/auth/adminDevice.js";
import { can } from "../../../Shared/inventory/permissions.js";
import { portalSideFor } from "../../../Shared/portal.js";

let db: ReturnType<typeof drizzle>;
let appRouter: any;
let gate: typeof import("../services/adminDevices.js");
let actorOf: typeof import("../services/inventory.js")["resolveActor"];
let env: typeof import("../core/env.js")["ENV"];
const PASSWORD = "a-long-enough-password";
let serial = 0;

type Cookie = { name: string; value: string };

/** One browser or app install: its address, what it says it is, and the cookies it was handed. */
function deviceAt(host: string, options: { header?: string; ua?: string } = {}) {
  const cookies: Cookie[] = [];
  return {
    cookies,
    secret: () => cookies.filter(cookie => cookie.name === DEVICE_COOKIE).at(-1)?.value ?? options.header ?? null,
    req(): TrpcContext["req"] {
      const jar = cookies.map(cookie => `${cookie.name}=${cookie.value}`).join("; ");
      return {
        protocol: "https",
        hostname: host,
        ip: "10.9.0.1",
        headers: {
          host,
          "user-agent": options.ua ?? "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36",
          ...(jar ? { cookie: jar } : {}),
          ...(options.header ? { [DEVICE_HEADER]: options.header } : {}),
        },
      } as unknown as TrpcContext["req"];
    },
    res(): TrpcContext["res"] {
      return { cookie: (name: string, value: string) => { cookies.push({ name, value }); }, clearCookie: () => {} } as unknown as TrpcContext["res"];
    },
  };
}

type Device = ReturnType<typeof deviceAt>;

/** What a request from this device makes of this account — `authenticateRequest`'s gate. */
async function asSeenFrom(device: Device, user: User) {
  return gate.gateAdminRights(user, device.req() as never);
}

async function callerFrom(device: Device, user: User | null) {
  const seen = user ? await asSeenFrom(device, user) : null;
  return appRouter.createCaller({ user: seen, req: device.req(), res: device.res() });
}

async function account(role: "user" | "admin" = "user", email?: string): Promise<User> {
  const { hashPassword } = await import("../core/password.js");
  serial += 1;
  const [row] = await db
    .insert(users)
    .values({ email: email ?? `device${serial}@example.com`, passwordHash: await hashPassword(PASSWORD), name: `Person ${serial}`, role })
    .returning();
  return row as User;
}

/** The code the owner is emailed, read off the log where no mail service is configured. */
async function emailedCode(send: () => Promise<unknown>): Promise<string> {
  const said: string[] = [];
  const spy = vi.spyOn(console, "info").mockImplementation((line: unknown) => { said.push(String(line)); });
  try {
    await send();
  } finally {
    spy.mockRestore();
  }
  const code = /admin-device code for .* is (\d{6})/.exec(said.join("\n"))?.[1];
  if (!code) throw new Error(`no code was written: ${said.join(" | ")}`);
  return code;
}

let owner: User;

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("../services/db", async importOriginal => {
    const actual = await importOriginal<typeof import("../services/db")>();
    return { ...actual, getDb: async () => db, touchLastSignedIn: async () => {} };
  });
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
  ({ appRouter } = await import("./index.js"));
  gate = await import("../services/adminDevices.js");
  ({ resolveActor: actorOf } = await import("../services/inventory.js"));
  ({ ENV: env } = await import("../core/env.js"));
  env.ownerEmail = "owner@netlet.test";
  owner = await account("admin", "owner@netlet.test");
}, 60_000);

afterEach(async () => {
  /* Every test that needs the owner on a device has a code emailed, and the
     ceiling on those is counted per address: it is not what is being tested
     here, so each test starts with none sent. */
  await db.delete(authAttempts);
  vi.unstubAllEnvs();
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
});

/** The owner, on a device of their own authorised by the emailed code. */
async function ownersDevice(): Promise<Device> {
  const device = deviceAt("admin.netlet.test");
  await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: owner.email, password: PASSWORD });
  const caller = await callerFrom(device, owner);
  const code = await emailedCode(() => caller.devices.codeStart());
  expect(await caller.devices.codeVerify({ code })).toEqual({ access: "trusted" });
  return device;
}

describe("an administrator's rights hold only on an authorised device", () => {
  it("reads an administrator on any other device as a shopper", async () => {
    const admin = await account("admin");
    const shop = deviceAt("netlet.test");
    const seen = await asSeenFrom(shop, admin);
    expect(seen.role).toBe("user");
    const actor = await actorOf(seen);
    expect(actor).toMatchObject({ kind: "customer", adminLocked: true });
    expect(can(actor, "finance.view")).toBe(false);
    // Still belongs on the admin portal, which is where the device is authorised.
    expect(portalSideFor(actor)).toBe("admin");
    await expect((await callerFrom(shop, admin)).devices.desk()).rejects.toMatchObject({ code: "FORBIDDEN" });
  });

  it("asks for the device at sign-in on the admin portal, keeps its secret and tells the owner", async () => {
    const admin = await account("admin");
    const laptop = deviceAt("admin.netlet.test");
    await appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: admin.email, password: PASSWORD });
    expect(laptop.secret()).toMatch(/^[A-Za-z0-9_-]{43}$/);
    const access = await (await callerFrom(laptop, admin)).devices.access();
    expect(access).toMatchObject({ signedIn: true, applies: true, access: "pending", owner: false, deviceName: "Chrome on Windows" });
    // Still a shopper while it waits.
    expect((await asSeenFrom(laptop, admin)).role).toBe("user");
    const told = await db.select().from(notifications).where(and(eq(notifications.userId, owner.id), eq(notifications.kind, "staff_device_request")));
    expect(told.some(notice => notice.params.account === admin.email)).toBe(true);
    const [trail] = await db.select().from(auditLog).where(and(eq(auditLog.action, "admin.signIn"), eq(auditLog.actorId, admin.id)));
    expect(trail.after).toMatchObject({ deviceAccess: "pending", device: "Chrome on Windows" });
    // Signing in again on the same device asks nothing new.
    await appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: admin.email, password: PASSWORD });
    expect(await db.select().from(adminDevices).where(eq(adminDevices.userId, admin.id))).toHaveLength(1);
  });

  it("turns an administrator away from the shop's website, keeping no secret and asking nothing", async () => {
    const admin = await account("admin");
    const shop = deviceAt("netlet.test");
    await expect(appRouter.createCaller({ user: null, req: shop.req(), res: shop.res() }).auth.login({ email: admin.email, password: PASSWORD }))
      .rejects.toThrow("auth.adminSignsInOnPortal");
    expect(shop.cookies).toEqual([]);
    expect(await db.select().from(adminDevices).where(eq(adminDevices.userId, admin.id))).toHaveLength(0);
  });

  it("tells a browser on the shop from the portal and from the app", () => {
    const browser = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1";
    const app = "NetLet/186 CFNetwork/3826.500.111 Darwin/25.0.0";
    const at = (hostname: string, ua: string) => ({ hostname, headers: { host: hostname, "user-agent": ua } });
    expect(gate.browserOnShop(at("netlet.net", browser))).toBe(true);
    expect(gate.browserOnShop(at("www.netlet.net", browser))).toBe(true);
    expect(gate.browserOnShop(at("admin.netlet.net", browser))).toBe(false);
    expect(gate.browserOnShop(at("vendor.netlet.net", browser))).toBe(false);
    expect(gate.browserOnShop(at("netlet.net", app))).toBe(false);
    expect(gate.browserOnShop({ hostname: "netlet.net", headers: { host: "netlet.net" } })).toBe(false);
  });

  it("takes the app's own secret from its header, and sets no cookie", async () => {
    const admin = await account("admin");
    const secret = "A".repeat(20) + "b".repeat(23);
    const phone = deviceAt("netlet.test", { header: secret, ua: "NetLet/40 CFNetwork/1568 Darwin/25.0.0" });
    await appRouter.createCaller({ user: null, req: phone.req(), res: phone.res() }).auth.login({ email: admin.email, password: PASSWORD });
    expect(phone.cookies.some(cookie => cookie.name === DEVICE_COOKIE)).toBe(false);
    const [row] = await db.select().from(adminDevices).where(eq(adminDevices.userId, admin.id));
    expect(row).toMatchObject({ tokenHash: gate.hashDeviceToken(secret), status: "pending", name: "NetLet app on iPhone" });
  });
});

describe("the owner decides", () => {
  it("lets the owner's first device in with the emailed code, and no other way", async () => {
    const device = deviceAt("admin.netlet.test");
    await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: owner.email, password: PASSWORD });
    const caller = await callerFrom(device, owner);
    expect(await caller.devices.access()).toMatchObject({ access: "pending", owner: true });
    // Not the desk: on a device not yet authorised the owner is a shopper too.
    await expect(caller.devices.desk()).rejects.toMatchObject({ code: "FORBIDDEN" });
    await expect(caller.devices.codeVerify({ code: "000000" })).rejects.toMatchObject({ message: "auth.codeWrong" });
    const code = await emailedCode(() => caller.devices.codeStart());
    await caller.devices.codeVerify({ code });
    const seen = await asSeenFrom(device, owner);
    expect(seen.role).toBe("admin");
    expect(await actorOf(seen)).toEqual({ kind: "admin", userId: owner.id, owner: true });
    const desk = await (await callerFrom(device, owner)).devices.desk();
    expect(desk.devices.find((row: { current: boolean }) => row.current)).toMatchObject({ status: "approved", approvedHow: "email-code", owner: true });
  });

  it("will not email a code to anybody but the owner", async () => {
    const admin = await account("admin");
    const laptop = deviceAt("admin.netlet.test");
    await appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: admin.email, password: PASSWORD });
    const caller = await callerFrom(laptop, admin);
    await expect(caller.devices.codeStart()).rejects.toMatchObject({ code: "FORBIDDEN" });
    await expect(caller.devices.codeVerify({ code: "123456" })).rejects.toMatchObject({ code: "FORBIDDEN" });
  });

  it("approves, and later removes, another administrator's device", async () => {
    const ownerDevice = await ownersDevice();
    const admin = await account("admin");
    const laptop = deviceAt("admin.netlet.test");
    await appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: admin.email, password: PASSWORD });
    const desk = await (await callerFrom(ownerDevice, owner)).devices.desk();
    const waiting = desk.devices.find((row: { userId: number; status: string }) => row.userId === admin.id && row.status === "pending");
    expect(waiting).toMatchObject({ account: admin.email, name: "Chrome on Windows", requestedIp: "10.9.0.1" });

    await (await callerFrom(ownerDevice, owner)).devices.decide({ id: waiting.id, decision: "approve" });
    const seen = await asSeenFrom(laptop, admin);
    expect(seen.role).toBe("admin");
    expect(can(await actorOf(seen), "finance.view")).toBe(true);
    // An administrator who is not the owner never reaches the desk.
    await expect((await callerFrom(laptop, admin)).devices.desk()).rejects.toMatchObject({ code: "FORBIDDEN" });

    await (await callerFrom(ownerDevice, owner)).devices.rename({ id: waiting.id, name: "  Office   PC " });
    await (await callerFrom(ownerDevice, owner)).devices.decide({ id: waiting.id, decision: "revoke" });
    expect((await asSeenFrom(laptop, admin)).role).toBe("user");
    expect(await (await callerFrom(laptop, admin)).devices.access()).toMatchObject({ access: "revoked", deviceName: "Office PC" });
    const actions = (await db.select({ action: auditLog.action }).from(auditLog).where(eq(auditLog.subjectId, waiting.id))).map(row => row.action);
    // `revoke` is what blocking an authorised device was called, and still is to an earlier build of the app.
    expect(actions).toEqual(expect.arrayContaining(["device.request", "device.approve", "device.rename", "device.block"]));
    // Twice is refused rather than written twice.
    await expect((await callerFrom(ownerDevice, owner)).devices.decide({ id: waiting.id, decision: "revoke" })).rejects.toMatchObject({ code: "CONFLICT" });
  });

  it("keeps a device it turned down from asking again until it is allowed", async () => {
    const ownerDevice = await ownersDevice();
    const admin = await account("admin");
    const laptop = deviceAt("admin.netlet.test");
    const signIn = () => appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: admin.email, password: PASSWORD });
    await signIn();
    const [row] = await db.select().from(adminDevices).where(eq(adminDevices.userId, admin.id));
    await (await callerFrom(ownerDevice, owner)).devices.decide({ id: row.id, decision: "deny" });
    const before = await db.select().from(notifications).where(eq(notifications.kind, "staff_device_request"));
    await signIn();
    await (await callerFrom(laptop, admin)).devices.request();
    expect(await (await callerFrom(laptop, admin)).devices.access()).toMatchObject({ access: "denied" });
    expect(await db.select().from(notifications).where(eq(notifications.kind, "staff_device_request"))).toHaveLength(before.length);
    // The owner can allow it again.
    await (await callerFrom(ownerDevice, owner)).devices.decide({ id: row.id, decision: "approve" });
    expect((await asSeenFrom(laptop, admin)).role).toBe("admin");
  });
});

describe("taking a device off is the owner's choice of two", () => {
  /** An administrator's laptop, signed in on the admin portal and so asking. */
  async function asking() {
    const admin = await account("admin");
    const laptop = deviceAt("admin.netlet.test");
    const signIn = () => appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: admin.email, password: PASSWORD });
    await signIn();
    const row = async () => (await db.select().from(adminDevices).where(eq(adminDevices.userId, admin.id)))[0];
    return { admin, laptop, signIn, row };
  }
  const requests = async () => (await db.select().from(notifications).where(eq(notifications.kind, "staff_device_request"))).length;
  const trail = async (id: number) => (await db.select({ action: auditLog.action }).from(auditLog).where(and(eq(auditLog.subjectType, "device"), eq(auditLog.subjectId, id)))).map(entry => entry.action);

  it("forgets a device removed from the list, which then asks afresh", async () => {
    const desk = await callerFrom(await ownersDevice(), owner);
    const { admin, laptop, signIn, row } = await asking();
    const first = await row();
    await desk.devices.decide({ id: first.id, decision: "approve" });
    expect((await asSeenFrom(laptop, admin)).role).toBe("admin");

    expect(await desk.devices.decide({ id: first.id, decision: "remove" })).toEqual({ id: first.id, status: "removed" });
    expect(await row()).toBeUndefined();
    // Its rights are gone on the next request, and it is a device nobody knows.
    expect((await asSeenFrom(laptop, admin)).role).toBe("user");
    expect(await (await callerFrom(laptop, admin)).devices.access()).toMatchObject({ access: "none" });
    expect(await trail(first.id)).toEqual(expect.arrayContaining(["device.remove"]));
    expect((await desk.devices.desk()).devices.some((device: { id: number }) => device.id === first.id)).toBe(false);

    // Signing in there again asks the owner again, as a new device would.
    const told = await requests();
    await signIn();
    const again = await row();
    expect(again).toMatchObject({ status: "pending" });
    expect(again.id).not.toBe(first.id);
    expect(await requests()).toBe(told + 1);
    // Removing what is gone is refused, not written.
    await expect(desk.devices.decide({ id: first.id, decision: "remove" })).rejects.toMatchObject({ code: "NOT_FOUND" });
  });

  it("declines a device that waits without blocking it", async () => {
    const desk = await callerFrom(await ownersDevice(), owner);
    const { admin, laptop, row } = await asking();
    const first = await row();
    await desk.devices.decide({ id: first.id, decision: "remove" });
    expect(await trail(first.id)).toEqual(expect.arrayContaining(["device.decline"]));
    expect(await row()).toBeUndefined();
    await (await callerFrom(laptop, admin)).devices.request();
    expect(await row()).toMatchObject({ status: "pending" });
  });

  it("blocks a device for good, until the owner unblocks it", async () => {
    const desk = await callerFrom(await ownersDevice(), owner);
    const { admin, laptop, signIn, row } = await asking();
    const first = await row();
    await desk.devices.decide({ id: first.id, decision: "approve" });
    expect(await desk.devices.decide({ id: first.id, decision: "block" })).toEqual({ id: first.id, status: "revoked" });
    expect((await asSeenFrom(laptop, admin)).role).toBe("user");
    expect(await (await callerFrom(laptop, admin)).devices.access()).toMatchObject({ access: "revoked" });

    // It cannot ask again: signing in and asking make nothing and tell nobody.
    const told = await requests();
    await signIn();
    await (await callerFrom(laptop, admin)).devices.request();
    expect(await row()).toMatchObject({ id: first.id, status: "revoked" });
    expect(await requests()).toBe(told);
    const listed = (await desk.devices.desk()).devices.find((device: { id: number }) => device.id === first.id);
    expect(listed).toMatchObject({ status: "revoked", warnings: [] });
    expect((await desk.devices.desk()).blockedTotal).toBeGreaterThan(0);
    // Blocked already: blocking again is refused.
    await expect(desk.devices.decide({ id: first.id, decision: "block" })).rejects.toMatchObject({ code: "CONFLICT" });

    // Unblocking is removing the block: the device is forgotten, and may ask.
    expect(await desk.devices.decide({ id: first.id, decision: "remove" })).toEqual({ id: first.id, status: "removed" });
    expect(await trail(first.id)).toEqual(expect.arrayContaining(["device.block", "device.unblock"]));
    expect(await (await callerFrom(laptop, admin)).devices.access()).toMatchObject({ access: "none" });
    await signIn();
    expect(await row()).toMatchObject({ status: "pending" });
    expect(await requests()).toBe(told + 1);
  });

  it("blocks a device that waits, and authorises a blocked one outright", async () => {
    const desk = await callerFrom(await ownersDevice(), owner);
    const { admin, laptop, row } = await asking();
    const first = await row();
    expect(await desk.devices.decide({ id: first.id, decision: "block" })).toEqual({ id: first.id, status: "denied" });
    expect(await (await callerFrom(laptop, admin)).devices.access()).toMatchObject({ access: "denied" });
    expect(await desk.devices.decide({ id: first.id, decision: "approve" })).toEqual({ id: first.id, status: "approved" });
    expect((await asSeenFrom(laptop, admin)).role).toBe("admin");
  });

  it("marks a request whose account or address already has a blocked device", async () => {
    const desk = await callerFrom(await ownersDevice(), owner);
    const { admin, row } = await asking();
    await desk.devices.decide({ id: (await row()).id, decision: "block" });
    // The same person, from a browser with nothing remembered.
    const wiped = deviceAt("admin.netlet.test");
    await appRouter.createCaller({ user: null, req: wiped.req(), res: wiped.res() }).auth.login({ email: admin.email, password: PASSWORD });
    const listed = (await desk.devices.desk()).devices.filter((device: { userId: number; status: string }) => device.userId === admin.id && device.status === "pending");
    expect(listed).toHaveLength(1);
    expect(listed[0].warnings).toEqual(["accountBlocked", "addressBlocked"]);
    // Somebody else at that address is marked for the address alone.
    const other = await asking();
    const theirs = (await desk.devices.desk()).devices.find((device: { userId: number }) => device.userId === other.admin.id);
    expect(theirs.warnings).toEqual(["addressBlocked"]);
  });

  it("will not block the device the owner is on, and removes it", async () => {
    const device = await ownersDevice();
    const desk = await callerFrom(device, owner);
    const mine = (await desk.devices.desk()).devices.find((row: { current: boolean }) => row.current);
    expect(mine).toMatchObject({ userId: owner.id, status: "approved" });
    // The device being read on leads the authorised list.
    expect((await desk.devices.desk()).devices.filter((row: { status: string }) => row.status === "approved")[0].id).toBe(mine.id);
    await expect(desk.devices.decide({ id: mine.id, decision: "block" })).rejects.toMatchObject({ code: "BAD_REQUEST", message: "devices.blockCurrent" });
    expect((await asSeenFrom(device, owner)).role).toBe("admin");

    await desk.devices.decide({ id: mine.id, decision: "remove" });
    expect((await asSeenFrom(device, owner)).role).toBe("user");
    // The owner comes back the way the first device got in: signing in, then the emailed code.
    await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: owner.email, password: PASSWORD });
    const back = await callerFrom(device, owner);
    const code = await emailedCode(() => back.devices.codeStart());
    expect(await back.devices.codeVerify({ code })).toEqual({ access: "trusted" });
  });

  it("removes every other authorised device at once, and keeps this one", async () => {
    const device = await ownersDevice();
    const desk = await callerFrom(device, owner);
    const first = await asking();
    const second = await asking();
    const waits = await asking();
    const barred = await asking();
    await desk.devices.decide({ id: (await first.row()).id, decision: "approve" });
    await desk.devices.decide({ id: (await second.row()).id, decision: "approve" });
    await desk.devices.decide({ id: (await barred.row()).id, decision: "block" });
    // Only the owner, on an authorised device, has the lever.
    await expect((await callerFrom(first.laptop, first.admin)).devices.removeOthers()).rejects.toMatchObject({ code: "FORBIDDEN" });

    const answer = await desk.devices.removeOthers();
    expect(answer.removed).toBeGreaterThanOrEqual(2);
    expect((await asSeenFrom(first.laptop, first.admin)).role).toBe("user");
    expect((await asSeenFrom(second.laptop, second.admin)).role).toBe("user");
    expect(await first.row()).toBeUndefined();
    expect((await asSeenFrom(device, owner)).role).toBe("admin");
    // What waits and what is blocked are left as they are.
    expect(await waits.row()).toMatchObject({ status: "pending" });
    expect(await barred.row()).toMatchObject({ status: "denied" });
    const approved = await db.select().from(adminDevices).where(eq(adminDevices.status, "approved"));
    expect(approved).toHaveLength(1);
    expect(approved[0].userId).toBe(owner.id);
    const noted = await db.select().from(auditLog).where(eq(auditLog.action, "device.removeOthers"));
    expect(noted.at(-1)?.after).toMatchObject({ removed: expect.arrayContaining([expect.stringContaining(first.admin.email!)]) });
    expect(await desk.devices.removeOthers()).toEqual({ removed: 0 });
  });

  it("clears the recent sign-ins from the list and leaves every one on the trail", async () => {
    const device = await ownersDevice();
    const desk = await callerFrom(device, owner);
    const other = await asking();
    await other.signIn();
    const signIns = async () => (await db.select({ id: auditLog.id }).from(auditLog).where(eq(auditLog.action, "admin.signIn"))).length;
    const before = await desk.devices.desk();
    expect(before.signIns.length).toBeGreaterThan(0);
    expect(before.signInsClearedAt).toBeNull();
    const onTrail = await signIns();
    // Only the owner, on an authorised device, clears the list.
    await expect((await callerFrom(other.laptop, other.admin)).devices.clearSignIns()).rejects.toMatchObject({ code: "FORBIDDEN" });

    const answer = await desk.devices.clearSignIns();
    expect(answer.hidden).toBe(onTrail);
    const after = await desk.devices.desk();
    expect(after.signIns).toEqual([]);
    expect(after.signInsClearedAt).toBeInstanceOf(Date);
    // The trail keeps every sign-in, and says the list was cleared.
    expect(await signIns()).toBe(onTrail);
    const noted = await db.select().from(auditLog).where(eq(auditLog.action, "device.clearSignIns"));
    expect(noted).toHaveLength(1);
    expect(noted[0]).toMatchObject({ actorEmail: owner.email, after: { hidden: onTrail } });
    // Nothing new to hide is nothing written.
    expect(await desk.devices.clearSignIns()).toEqual({ hidden: 0 });
    expect(await db.select().from(auditLog).where(eq(auditLog.action, "device.clearSignIns"))).toHaveLength(1);

    // A sign-in after the clearing shows, and the next clearing hides just it.
    await other.signIn();
    const next = await desk.devices.desk();
    expect(next.signIns).toHaveLength(1);
    expect(next.signIns[0].account).toBe(other.admin.email);
    expect(await desk.devices.clearSignIns()).toEqual({ hidden: 1 });
    expect((await desk.devices.desk()).signIns).toEqual([]);
    expect(await signIns()).toBe(onTrail + 1);
  });
});

describe("a granted employee", () => {
  it("has the grant only on an authorised device", async () => {
    const ownerDevice = await ownersDevice();
    const employee = await account("user");
    await db.insert(staffGrants).values({ userId: employee.id, capability: "vendor.setCommission", grantedBy: owner.id });
    const laptop = deviceAt("admin.netlet.test");
    await appRouter.createCaller({ user: null, req: laptop.req(), res: laptop.res() }).auth.login({ email: employee.email, password: PASSWORD });
    const locked = await actorOf(await asSeenFrom(laptop, employee));
    expect(locked).toMatchObject({ kind: "customer", adminLocked: true });
    expect(can(locked, "vendor.setCommission")).toBe(false);
    const [row] = await db.select().from(adminDevices).where(eq(adminDevices.userId, employee.id));
    await (await callerFrom(ownerDevice, owner)).devices.decide({ id: row.id, decision: "approve" });
    expect(can(await actorOf(await asSeenFrom(laptop, employee)), "vendor.setCommission")).toBe(true);
  });
});

describe("it fails closed, and can be switched off", () => {
  it("leaves rights alone with ADMIN_DEVICES=off", async () => {
    vi.stubEnv("ADMIN_DEVICES", "off");
    const admin = await account("admin");
    expect((await asSeenFrom(deviceAt("netlet.test"), admin)).role).toBe("admin");
  });

  it("leaves rights alone with no owner to decide", async () => {
    const admin = await account("admin");
    env.ownerEmail = "";
    try {
      expect((await asSeenFrom(deviceAt("netlet.test"), admin)).role).toBe("admin");
    } finally {
      env.ownerEmail = "owner@netlet.test";
    }
  });

  it("authorises nothing while the table is missing, and says so", async () => {
    const ownerDevice = await ownersDevice();
    await db.execute(sql`alter table admin_devices rename to admin_devices_away`);
    try {
      expect((await asSeenFrom(ownerDevice, owner)).role).toBe("user");
      expect(await (await callerFrom(ownerDevice, owner)).devices.access()).toMatchObject({ access: "closed" });
      // Signing in still works; the device simply carries nothing.
      await appRouter.createCaller({ user: null, req: ownerDevice.req(), res: ownerDevice.res() }).auth.login({ email: owner.email, password: PASSWORD });
    } finally {
      await db.execute(sql`alter table admin_devices_away rename to admin_devices`);
    }
  });

  it("knows a signed-out browser that carries an authorised device, and no other", async () => {
    const ownerDevice = await ownersDevice();
    expect(await appRouter.createCaller({ user: null, req: ownerDevice.req(), res: ownerDevice.res() }).devices.access()).toEqual({ signedIn: false, rule: true, known: true });
    const stranger = deviceAt("admin.netlet.test");
    expect(await appRouter.createCaller({ user: null, req: stranger.req(), res: stranger.res() }).devices.access()).toEqual({ signedIn: false, rule: true, known: false });
  });
});
