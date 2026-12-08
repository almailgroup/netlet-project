import XCTest
@testable import NetLet

/// Auto purchase (migration 0095): the little of `Shared/commerce/autoPurchase.ts`
/// the app asks before it sends — Kuwait's hours, the first one offered, what
/// a schedule may not be, a plan's name — on `autoPurchase.test.ts`'s own
/// cases, and the answers recorded off a local server: a weekly plan whose
/// second run left the eggs out at a higher price, a paused one, the desk's
/// counts and every write's answer.
final class AutoPurchaseTests: XCTestCase {
    let client = Fixtures.client

    private func iso(_ text: String) -> Date {
        let parse = ISO8601DateFormatter()
        parse.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return parse.date(from: text)!
    }

    private var demo: TRPCClient { TRPCClient(configuration: client.configuration, transport: DemoTransport()) }

    func testTheRepeatsAndLimitsComeFromTheSharedRule() {
        XCTAssertEqual(AutoSchedule.repeats, ["once", "daily", "weekly", "biweekly", "monthly"])
        XCTAssertEqual(AutoSchedule.maxQuantity, 20)
        XCTAssertEqual(AutoSchedule.maxAheadDays, 90)
        XCTAssertEqual(AutoSchedule.nameMax, 80)
        XCTAssertTrue(AutoSchedule.repeats.allSatisfy { Phrasebook.shared.has(AutoSchedule.repeatKey($0)) })
    }

    func testAKuwaitiHourIsThreeHoursBehindInUTC() {
        XCTAssertEqual(AutoSchedule.slotAt(day: "2026-12-10", hour: 9), iso("2026-12-10T06:00:00.000Z"))
        XCTAssertEqual(AutoSchedule.slotAt(day: "2026-12-10", hour: 0), iso("2026-12-09T21:00:00.000Z"))
        XCTAssertEqual(AutoSchedule.slotAt(day: "2026-12-10", hour: 23), iso("2026-12-10T20:00:00.000Z"))
        for hour in 0...23 {
            let slot = AutoSchedule.slotOf(AutoSchedule.slotAt(day: "2026-03-01", hour: hour)!)
            XCTAssertEqual(slot.day, "2026-03-01")
            XCTAssertEqual(slot.hour, hour)
        }
        let late = AutoSchedule.slotOf(iso("2026-12-09T22:30:00.000Z"))
        XCTAssertEqual(late.day, "2026-12-10")
        XCTAssertEqual(late.hour, 1)
    }

    func testAScheduleTakesTheNextHourAndRefusesTheOneBegun() {
        let now = iso("2026-12-10T06:05:00.000Z") // 09:05 in Kuwait
        XCTAssertNil(AutoSchedule.problem(repeat: "once", day: "2026-12-10", hour: 10, now: now))
        XCTAssertEqual(AutoSchedule.problem(repeat: "once", day: "2026-12-10", hour: 9, now: now), "auto.tooSoon")
        XCTAssertEqual(AutoSchedule.problem(repeat: "daily", day: "2026-12-09", hour: 20, now: now), "auto.tooSoon")
        XCTAssertEqual(AutoSchedule.problem(repeat: "yearly", day: "2026-12-11", hour: 9, now: now), "auto.badRepeat")
        XCTAssertEqual(AutoSchedule.problem(repeat: "once", day: "2026-12-11", hour: 24, now: now), "auto.badHour")
        XCTAssertEqual(AutoSchedule.problem(repeat: "once", day: "2026-02-31", hour: 9, now: now), "auto.badDate")
        XCTAssertEqual(AutoSchedule.problem(repeat: "once", day: "11/12/2026", hour: 9, now: now), "auto.badDate")
        XCTAssertNil(AutoSchedule.problem(repeat: "once", day: "2027-03-09", hour: 9, now: now))
        XCTAssertEqual(AutoSchedule.problem(repeat: "once", day: "2027-03-11", hour: 9, now: now), "auto.tooFar")
        for problem in ["auto.tooSoon", "auto.badRepeat", "auto.badHour", "auto.badDate", "auto.tooFar", "auto.nameTooLong"] {
            XCTAssertTrue(Phrasebook.shared.has(problem), problem)
        }
    }

    func testTheFirstHourOfferedIsTheNextOneOrNineTomorrow() {
        let soon = AutoSchedule.suggested(now: iso("2026-12-10T06:05:00.000Z"))
        XCTAssertEqual(soon.day, "2026-12-10")
        XCTAssertEqual(soon.hour, 10)
        let late = AutoSchedule.suggested(now: iso("2026-12-10T19:30:00.000Z")) // 22:30
        XCTAssertEqual(late.day, "2026-12-11")
        XCTAssertEqual(late.hour, 9)
    }

    func testANameIsTrimmedAndALongOneRefused() {
        XCTAssertEqual(AutoSchedule.cleanName("  Weekly   water "), "Weekly water")
        XCTAssertNil(AutoSchedule.cleanName("   "))
        XCTAssertNil(AutoSchedule.nameProblem(String(repeating: "x", count: 80)))
        XCTAssertEqual(AutoSchedule.nameProblem(String(repeating: "x", count: 81)), "auto.nameTooLong")
    }

    func testTheRecordedPlansDecode() async throws {
        let mine = try await demo.call(API.autoPurchases)
        XCTAssertTrue(mine.ready)
        XCTAssertEqual(mine.payment, "cod")
        XCTAssertEqual(mine.plans.count, 2)
        let weekly = try XCTUnwrap(mine.plans.first { $0.cadence == "weekly" })
        XCTAssertEqual(weekly.name, "Weekly groceries")
        XCTAssertEqual(weekly.status, "active")
        XCTAssertEqual(weekly.runHour, 9)
        XCTAssertNotNil(weekly.nextRunAt)
        XCTAssertEqual(weekly.items.count, 3)
        let eggs = try XCTUnwrap(weekly.items.first { $0.leftOut != nil })
        XCTAssertEqual(eggs.leftOut, "priceRose")
        XCTAssertGreaterThan(try XCTUnwrap(eggs.priceNow), eggs.priceCeiling)
        XCTAssertTrue(weekly.runs.contains { $0.outcome == "partial" && $0.skipped.first?.reason == "priceRose" && $0.orderReference != nil })
        XCTAssertTrue(weekly.runs.contains { $0.outcome == "placed" })
        let paused = try XCTUnwrap(mine.plans.first { $0.cadence == "once" })
        XCTAssertNil(paused.name)
        XCTAssertEqual(paused.status, "paused")
        XCTAssertEqual(paused.pausedReason, "byShopper")
        for reason in ["priceRose", "soldOut", "unavailable", "notTaken"] {
            XCTAssertTrue(Phrasebook.shared.has("auto.why.\(reason)"), reason)
        }
    }

    func testTheRecordedWritesAndTheDeskDecode() async throws {
        let made = try await demo.call(API.createAutoPurchase, API.NewAutoPurchase(cadence: "daily", day: "2026-12-10", hour: 7, items: [.init(variantId: 35, quantity: 1)]))
        XCTAssertGreaterThan(made.id, 0)
        let added = try await demo.call(API.addToAutoPurchase, API.AddToAutoPurchase(planId: made.id, variantId: 33, quantity: 2))
        XCTAssertTrue(added.added)
        _ = try await demo.call(API.changeAutoPurchase, API.AutoPlanChange(id: made.id, action: .pause))
        _ = try await demo.call(API.changeAutoPurchaseItem, API.AutoItemChange(id: added.itemId, action: .quantity(2)))
        let desk = try await demo.call(API.autoPurchaseOverview)
        XCTAssertTrue(desk.ready)
        XCTAssertEqual(desk.active, 1)
        XCTAssertEqual(desk.paused, 1)
        XCTAssertNotNil(desk.lastTick)
        let ran = try await demo.call(API.runDueAutoPurchases)
        XCTAssertEqual(ran.due, 0)
    }

    /// A change is sent as `{ id, change: { action, … } }`, the schedule's
    /// repeat under its server name.
    func testAChangeIsSentAsTheServerReadsIt() throws {
        let schedule = try JSONSerialization.jsonObject(with: JSONEncoder().encode(API.AutoPlanChange(id: 4, action: .schedule(cadence: "weekly", day: "2026-12-17", hour: 8)))) as? [String: Any]
        let change = try XCTUnwrap(schedule?["change"] as? [String: Any])
        XCTAssertEqual(schedule?["id"] as? Int, 4)
        XCTAssertEqual(change["action"] as? String, "schedule")
        XCTAssertEqual(change["repeat"] as? String, "weekly")
        XCTAssertEqual(change["day"] as? String, "2026-12-17")
        XCTAssertEqual(change["hour"] as? Int, 8)
        let rename = try JSONSerialization.jsonObject(with: JSONEncoder().encode(API.AutoPlanChange(id: 4, action: .rename(nil)))) as? [String: Any]
        XCTAssertTrue((rename?["change"] as? [String: Any])?["name"] is NSNull, "no name is sent as null, the server's way to clear it")
        let item = try JSONSerialization.jsonObject(with: JSONEncoder().encode(API.AutoItemChange(id: 9, action: .acceptPrice("2.250")))) as? [String: Any]
        XCTAssertEqual((item?["change"] as? [String: Any])?["price"] as? String, "2.250")
        let made = try JSONSerialization.jsonObject(with: JSONEncoder().encode(API.NewAutoPurchase(cadence: "monthly", day: "2026-12-31", hour: 9, items: []))) as? [String: Any]
        XCTAssertEqual(made?["repeat"] as? String, "monthly")
        XCTAssertNil(made?["cadence"])
    }

    /// A plan and its items are named in the page's language, the English
    /// where a product has no Arabic title — the web's `planTitle`.
    @MainActor
    func testAPlanIsNamedInThePagesLanguage() async throws {
        let mine = try await demo.call(API.autoPurchases)
        let paused = try XCTUnwrap(mine.plans.first { $0.cadence == "once" })
        let item = try XCTUnwrap(paused.items.first)
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "AutoPurchaseTests-en")!)
        english.set(.en)
        let arabic = LanguageSettings(defaults: UserDefaults(suiteName: "AutoPurchaseTests-ar")!)
        arabic.set(.ar)
        XCTAssertEqual(paused.title(english), item.title)
        XCTAssertEqual(paused.title(arabic), try XCTUnwrap(item.titleAr))
        XCTAssertNotEqual(item.title, item.titleAr)
        let weekly = try XCTUnwrap(mine.plans.first { $0.cadence == "weekly" })
        XCTAssertEqual(weekly.title(arabic), "Weekly groceries", "a name the shopper gave is kept as typed")
        let left = try XCTUnwrap(weekly.runs.flatMap(\.skipped).first)
        let eggs = try XCTUnwrap(weekly.items.first { $0.id == left.item })
        XCTAssertEqual(weekly.leftOutTitle(left, arabic: true), try XCTUnwrap(eggs.titleAr), "what a run left out is named in Arabic on the Arabic page")
        XCTAssertEqual(weekly.leftOutTitle(left, arabic: false), eggs.title)
        let gone = AutoPlan.LeftOut(item: 999, title: "Laban 1L", reason: "soldOut")
        XCTAssertEqual(weekly.leftOutTitle(gone, arabic: true), "Laban 1L", "an item since removed keeps the run's own title")
    }
}
