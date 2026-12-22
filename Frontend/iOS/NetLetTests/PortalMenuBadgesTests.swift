import XCTest
@testable import NetLet

/// What waits, by menu page — `menuBadges.ts`' own cases
/// (`Frontend/Web/src/components/admin/menuBadges.test.ts`).
final class PortalMenuBadgesTests: XCTestCase {
    private var pages: [String] { PortalRules.shared.menu.flatMap(\.links).map(\.href) }

    func testALinksPageIsReadWithoutItsViewOrItsPlace() {
        XCTAssertEqual(PortalMenuBadges.page(of: "/admin/orders?view=toDo"), "/admin/orders")
        XCTAssertEqual(PortalMenuBadges.page(of: "/admin/review#catalogues"), "/admin/review")
        XCTAssertEqual(PortalMenuBadges.page(of: "/admin/fraud?view=waiting#top"), "/admin/fraud")
        XCTAssertEqual(PortalMenuBadges.page(of: "/admin/stock/"), "/admin/stock")
        XCTAssertEqual(PortalMenuBadges.page(of: "/admin"), "/admin")
    }

    func testOneStoresPageIsFiledUnderVendorsAndNeverAPageUnderOverview() {
        XCTAssertFalse(pages.isEmpty, "the exported menu is read")
        XCTAssertEqual(PortalMenuBadges.menuPage(for: "/admin/vendors/3", pages: pages), "/admin/vendors")
        XCTAssertEqual(PortalMenuBadges.menuPage(for: "/admin/vendors", pages: pages), "/admin/vendors")
        XCTAssertEqual(PortalMenuBadges.menuPage(for: "/admin/orders", pages: pages), "/admin/orders")
        XCTAssertNil(PortalMenuBadges.menuPage(for: "/admin/no-such-page", pages: ["/admin/orders"]))
        XCTAssertNil(PortalMenuBadges.menuPage(for: "/admin/devices", pages: ["/admin", "/admin/orders"]))
        XCTAssertEqual(PortalMenuBadges.menuPage(for: "/admin", pages: ["/admin", "/admin/orders"]), "/admin")
    }

    func testTheQueuesOfOnePageAreAddedTogether() {
        let badges = PortalMenuBadges.badges([
            .init(href: "/admin/orders?view=toDo", value: 5),
            .init(href: "/admin/orders?view=toCollect", value: 2),
            .init(href: "/admin/orders", value: 1),
            .init(href: "/admin/review", value: 4),
            .init(href: "/admin/review#catalogues", value: 3),
            .init(href: "/admin/vendors/3", value: 1),
            .init(href: "/admin/vendors", value: 2),
        ], pages: pages)
        XCTAssertEqual(badges["/admin/orders"], 8)
        XCTAssertEqual(badges["/admin/review"], 7)
        XCTAssertEqual(badges["/admin/vendors"], 3)
    }

    func testAStandingLevelAnEmptyQueueAndAPageNotInTheMenuAreLeftOut() {
        let badges = PortalMenuBadges.badges([
            .init(href: "/admin/stock", value: 40, menu: false),
            .init(href: "/admin/returns", value: 0),
            .init(href: "/admin/devices", value: 2),
        ], pages: pages.filter { $0 != "/admin/devices" })
        XCTAssertTrue(badges.isEmpty)
    }

    func testABadgeStaysABadge() {
        XCTAssertEqual(PortalMenuBadges.text(7), "7")
        XCTAssertEqual(PortalMenuBadges.text(99), "99")
        XCTAssertEqual(PortalMenuBadges.text(100), "99+")
        XCTAssertEqual(PortalMenuBadges.text(4210), "99+")
    }

    func testTheFoldedGroupsAreKeptAsThePhoneStoredThem() {
        XCTAssertTrue(PortalMenuBadges.parseFolded(nil).isEmpty)
        XCTAssertTrue(PortalMenuBadges.parseFolded("").isEmpty)
        let folded = PortalMenuBadges.parseFolded("admin.navMoney, admin.navPlatform,")
        XCTAssertEqual(folded, ["admin.navMoney", "admin.navPlatform"])
        XCTAssertEqual(PortalMenuBadges.serialiseFolded(folded), "admin.navMoney,admin.navPlatform")
        XCTAssertEqual(PortalMenuBadges.parseFolded(PortalMenuBadges.serialiseFolded(folded)), folded)
    }
}
