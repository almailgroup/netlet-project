import XCTest
@testable import NetLet

/// The home page's banner: NetLet's administrator's pictures for the big tile,
/// read as the server sends them and held to the shared rule's own cases
/// (`Shared/commerce/homeBanner.test.ts`).
final class FrontBannerTests: XCTestCase {
    func testTheBannersAnswerDecodes() async throws {
        let none = try await Fixtures.client.call(API.frontBanners)
        XCTAssertEqual(none, [], "the demo's front door is NetLet's own pictures")
        let client = TRPCClient(configuration: Fixtures.client.configuration, transport: DemoTransport(variant: "banner"))
        let uploaded = try await client.call(API.frontBanners)
        XCTAssertEqual(uploaded.count, 2)
        XCTAssertEqual(uploaded[0].href, "/category/electronics")
        XCTAssertEqual(uploaded[1].href, "/categories", "a picture with no link opens the Categories page")
        XCTAssertEqual(uploaded[0].name(.ar), "هواتف هذا الأسبوع")
        XCTAssertNil(uploaded[1].name(.en))
        let saved = try await client.call(API.setFrontBanners, .init(banners: uploaded))
        XCTAssertEqual(saved, uploaded)
    }

    func testAMissingLinkOrNameIsSentAsNull() throws {
        let data = try JSONEncoder().encode(FrontBanner(picture: "/media/abcdefghijklmnopqrstuvwx.webp"))
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(Set(object.keys), ["picture", "link", "nameEn", "nameAr"])
        XCTAssertTrue(object["link"] is NSNull)
    }

    func testTheLinkIsAPageOnTheShopAndNothingElse() {
        let rules = FrontBannerRules.shared
        XCTAssertEqual(rules.max, 6)
        XCTAssertEqual(rules.aspect, 1.6, accuracy: 0.001)
        XCTAssertNil(rules.linkProblem(nil))
        XCTAssertNil(rules.linkProblem("/category/electronics"))
        XCTAssertNil(rules.linkProblem("/category/all?offer=1"))
        for bad in ["https://example.com", "//example.com/x", "category/electronics", "/a b", "/a\\b", "/" + String(repeating: "a", count: 200), "javascript:alert(1)"] {
            XCTAssertEqual(rules.linkProblem(bad), "homeBanner.badLink", bad)
        }
        XCTAssertNil(rules.cleanLink("  "))
        XCTAssertEqual(rules.cleanLink(" /deals "), "/deals")
        XCTAssertEqual(rules.cleanName("  Summer   sale "), "Summer sale")
        XCTAssertNil(rules.cleanName(""))
        XCTAssertEqual(rules.nameProblem(String(repeating: "a", count: 121)), "homeBanner.nameTooLong")
        XCTAssertNil(rules.nameProblem(String(repeating: "a", count: 120)))
    }

    func testAPagesWholeAddressOnNetLetIsReadAsItsPage() {
        let rules = FrontBannerRules.shared
        XCTAssertEqual(rules.cleanLink("https://netlet.net/category/electronics"), "/category/electronics")
        XCTAssertEqual(rules.cleanLink(" http://www.netlet.net/category/all?offer=1 "), "/category/all?offer=1")
        XCTAssertEqual(rules.cleanLink("NetLet.net/stores/acme"), "/stores/acme")
        XCTAssertEqual(rules.cleanLink("https://netlet.net"), "/")
        XCTAssertEqual(rules.cleanLink("https://netlet.net?x=1"), "/?x=1")
        for other in ["https://netlet.net.example/x", "https://netlet.net@example.com/x", "https://netlet.net:80/x",
                      "https://admin.netlet.net/orders", "https://example.com/netlet.net/x", "https://netlet.net//example.com", "https://netlet.net/\\example.com"] {
            XCTAssertEqual(rules.linkProblem(rules.cleanLink(other)), "homeBanner.badLink", other)
        }
    }
}
