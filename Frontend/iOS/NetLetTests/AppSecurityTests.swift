import WebKit
import XCTest
@testable import NetLet

/// The security patches for the app: the server a build talks to, and the
/// captcha box's rule (Android's `AppSecurityTest` holds the same cases).
final class AppSecurityTests: XCTestCase {
    func testAReleaseTalksOnlyToAnHttpsServer() {
        XCTAssertEqual(APIConfiguration.usable("https://netlet.net", plainHTTP: false)?.host(), "netlet.net")
        XCTAssertNil(APIConfiguration.usable("http://localhost:3000", plainHTTP: false))
        XCTAssertNil(APIConfiguration.usable("HTTP://netlet.net", plainHTTP: false))
        XCTAssertEqual(APIConfiguration.usable("http://localhost:3000", plainHTTP: true)?.port, 3000)
        XCTAssertNil(APIConfiguration.usable("ftp://netlet.net", plainHTTP: true))
        XCTAssertNil(APIConfiguration.usable("https://", plainHTTP: true))
        XCTAssertNil(APIConfiguration.usable("   ", plainHTTP: true))
        XCTAssertNil(APIConfiguration.usable(nil, plainHTTP: true))
    }

    func testTheCaptchaBoxLoadsOnlyItsPageAndGooglesFrames() {
        let origin = URL(string: "https://netlet.net")!
        let allows = { (url: String, main: Bool) in CaptchaRules.allows(URL(string: url), mainFrame: main, origin: origin) }
        XCTAssertTrue(allows("https://netlet.net", true))
        XCTAssertTrue(allows("https://netlet.net/", true))
        XCTAssertTrue(allows("about:blank", true))
        XCTAssertFalse(allows("https://netlet.net/account", true))
        XCTAssertFalse(allows("https://www.google.com/intl/en/policies/privacy/", true))
        XCTAssertFalse(allows("https://evil.example", true))
        XCTAssertFalse(allows("http://netlet.net", true))
        XCTAssertTrue(allows("https://www.google.com/recaptcha/api2/anchor?k=x", false))
        XCTAssertTrue(allows("https://www.gstatic.com/recaptcha/releases/x/recaptcha__en.js", false))
        XCTAssertTrue(allows("https://www.recaptcha.net/recaptcha/api2/bframe", false))
        XCTAssertTrue(allows("about:srcdoc", false))
        XCTAssertFalse(allows("https://notgoogle.com/recaptcha", false))
        XCTAssertFalse(allows("https://google.com.evil.example/recaptcha", false))
        XCTAssertFalse(allows("http://www.google.com/recaptcha/api2/anchor", false))
        XCTAssertFalse(allows("javascript:alert(1)", false))
        XCTAssertFalse(CaptchaRules.allows(nil, mainFrame: true, origin: origin))
    }

    func testTheCaptchaHandsOverOnlyAToken() {
        XCTAssertEqual(CaptchaRules.token("03AFcWeA6_x-Yz.9"), "03AFcWeA6_x-Yz.9")
        XCTAssertNil(CaptchaRules.token(""))
        XCTAssertNil(CaptchaRules.token(nil))
        XCTAssertNil(CaptchaRules.token("a b"))
        XCTAssertNil(CaptchaRules.token("<script>"))
        XCTAssertNil(CaptchaRules.token("اختبار"))
        XCTAssertNil(CaptchaRules.token(String(repeating: "a", count: 4001)))
        XCTAssertNotNil(CaptchaRules.token(String(repeating: "a", count: 4000)))
    }

    /// WebKit skips a delegate method it does not find without a word, so
    /// the box's two are asked for by the names WebKit calls.
    @MainActor
    func testTheCaptchaBoxsDelegatesAreTheOnesWebKitCalls() {
        let coordinator = CaptchaView.Coordinator(onToken: { _ in })
        XCTAssertTrue(coordinator.responds(to: NSSelectorFromString("webView:decidePolicyForNavigationAction:decisionHandler:")))
        XCTAssertTrue(coordinator.responds(to: NSSelectorFromString("webView:createWebViewWithConfiguration:forNavigationAction:windowFeatures:")))
        XCTAssertTrue(coordinator.responds(to: NSSelectorFromString("userContentController:didReceiveScriptMessage:")))
    }
}
