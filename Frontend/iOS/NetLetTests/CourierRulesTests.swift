import XCTest
@testable import NetLet

/// A delivery company's details (migration 0097): the app's rules are
/// `Shared/inventory/courierProfile.ts` in Swift, on `courierProfile.test.ts`'s
/// own cases, and the list decodes the answer the portal reads.
final class CourierRulesTests: XCTestCase {
    let client = Fixtures.client

    private func draft(_ change: (inout CourierDraft) -> Void = { _ in }) -> CourierDraft {
        var draft = CourierDraft()
        draft.name = "Fast Wheels"
        change(&draft)
        return draft
    }

    func testOnlyANameIsNeeded() {
        XCTAssertEqual(CourierRules.problems(draft()), [:])
        XCTAssertEqual(CourierRules.problems(draft { $0.name = "  " }), [.name: "nameNeeded"])
    }

    func testAPhoneIsAKuwaitiNumberInEitherDigits() {
        XCTAssertEqual(CourierRules.problems(draft { $0.contactPhone = "123" })[.contactPhone], "phoneShape")
        XCTAssertNil(CourierRules.problems(draft { $0.contactPhone = "+965 5080 8606" })[.contactPhone])
        XCTAssertNil(CourierRules.problems(draft { $0.contactPhone = "٥٠٨٠٨٦٠٦" })[.contactPhone])
    }

    func testAnIbanWhoseCheckDigitsFailIsRefused() {
        XCTAssertEqual(CourierRules.problems(draft { $0.payoutIban = "KW00NBOK0000000000001234567890" })[.payoutIban], "ibanInvalid")
        XCTAssertNil(CourierRules.problems(draft { $0.payoutIban = "KW81CBKU0000000000001234560101" })[.payoutIban])
    }

    func testBothHoursOrNeitherAndTheEndAfterTheStart() {
        XCTAssertEqual(CourierRules.problems(draft { $0.worksFrom = "09:00" })[.worksFrom], "hoursBoth")
        XCTAssertEqual(CourierRules.problems(draft { $0.worksFrom = "21:00"; $0.worksUntil = "09:00" })[.worksUntil], "hoursOrder")
        XCTAssertEqual(CourierRules.problems(draft { $0.worksFrom = "09:00"; $0.worksUntil = "21:00" }), [:])
    }

    func testACashLimitIsReadOnlyWhileCashIsTaken() {
        XCTAssertEqual(CourierRules.problems(draft { $0.cashLimit = "abc" })[.cashLimit], "cashLimitShape")
        XCTAssertEqual(CourierRules.problems(draft { $0.cashLimit = "0" })[.cashLimit], "cashLimitShape")
        XCTAssertNil(CourierRules.problems(draft { $0.cashLimit = "abc"; $0.collectsCash = false })[.cashLimit])
        XCTAssertEqual(CourierRules.readCashLimit("٢٥٠٫٥"), "250.5")
    }

    func testARealDayFromAMadeUpOne() {
        XCTAssertTrue(CourierRules.isCalendarDay("2027-02-28"))
        XCTAssertFalse(CourierRules.isCalendarDay("2027-02-30"))
        XCTAssertEqual(CourierRules.problems(draft { $0.licenceExpiresOn = "2027-13-01" })[.licenceExpiresOn], "dayInvalid")
    }

    func testEveryProblemHasItsWords() {
        for problem in ["nameNeeded", "phoneShape", "emailShape", "ibanInvalid", "dayInvalid", "hoursBoth", "hoursOrder", "cashLimitShape"] {
            XCTAssertEqual(CourierRules.key(problem), "courier.problem.\(problem)")
            XCTAssertTrue(Phrasebook.shared.has(CourierRules.key(problem)), problem)
        }
    }

    func testALicencesLastDayIsSaidAsTheWebSaysIt() {
        XCTAssertEqual(CourierRules.licenceState(nil, today: "2026-12-09"), "none")
        XCTAssertEqual(CourierRules.licenceState("2026-12-08", today: "2026-12-09"), "expired")
        XCTAssertEqual(CourierRules.licenceState("2026-12-30", today: "2026-12-09"), "soon")
        XCTAssertEqual(CourierRules.licenceState("2027-06-01", today: "2026-12-09"), "valid")
    }

    func testAStoredAmountComesBackAsTyped() {
        XCTAssertEqual(CourierRules.plainAmount("250.500"), "250.5")
        XCTAssertEqual(CourierRules.plainAmount("250.000"), "250")
        XCTAssertEqual(CourierRules.plainAmount("123456789.500"), "123456789.5", "never written as 1.2e+08")
        XCTAssertEqual(CourierRules.plainAmount("250"), "250")
    }

    func testASuggestedPasswordPassesTheShopsFloor() {
        for _ in 0..<20 {
            let password = CourierRules.makePassword()
            XCTAssertTrue(Validation.checkPassword(password).acceptable, password)
            XCTAssertEqual(password.count, 14)
        }
    }

    func testTheCompaniesDecodeAndComeBackIntoTheForm() async throws {
        let list = try await client.call(API.courierDetails)
        XCTAssertTrue(list.ready)
        XCTAssertEqual(list.companies.map(\.name), ["Desert Express", "Fast Riders", "Gulf Couriers"])
        let fast = try XCTUnwrap(list.companies.first { $0.name == "Fast Riders" })
        XCTAssertEqual(fast.drivers, 1)
        let form = CourierRules.draft(of: fast)
        XCTAssertEqual(form.areas, ["capital", "hawalli", "farwaniya"])
        XCTAssertEqual(form.vehicles, ["bike", "car", "van"])
        XCTAssertEqual(form.worksFrom, "09:00")
        XCTAssertEqual(form.worksUntil, "22:00")
        XCTAssertEqual(form.cashLimit, "250")
        XCTAssertEqual(CourierRules.problems(form), [:], "a saved company opens with nothing to fix")
        let gulf = try XCTUnwrap(list.companies.first { $0.name == "Gulf Couriers" })
        XCTAssertFalse(gulf.collectsCash)
        XCTAssertEqual(CourierRules.draft(of: gulf).areas, [], "no areas means all six")
    }

    func testBefore0097OnlyTheOldFourFieldsAreSent() {
        let form = CourierRules.request(draft { $0.notes = "fragile"; $0.vehicles = ["van"] }, ready: false)
        XCTAssertNil(form.vehicles)
        XCTAssertNil(form.collectsCash)
        XCTAssertEqual(form.name, "Fast Wheels")
    }
}
