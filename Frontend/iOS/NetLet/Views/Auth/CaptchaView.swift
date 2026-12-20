import SwiftUI
import WebKit

/// Google's "I'm not a robot" box, which guards Create account on the web too.
///
/// It is the same reCAPTCHA v2 widget, drawn in a web view whose page claims
/// NetLet's own address as its origin — the domain the site key is registered
/// for — and its token comes back through a message handler. The server asks
/// Google about the token before any code is emailed; a token is good once.
struct CaptchaView: UIViewRepresentable {
    let siteKey: String
    let origin: URL
    let language: Language
    let onToken: (String?) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onToken: onToken) }

    func makeUIView(context: Context) -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.userContentController.add(context.coordinator, name: "captcha")
        configuration.websiteDataStore = .nonPersistent()
        configuration.preferences.javaScriptCanOpenWindowsAutomatically = false
        let view = WKWebView(frame: .zero, configuration: configuration)
        // The box goes nowhere but Google's widget (`CaptchaRules`): no other
        // page loads in it, no window opens from it, and only this page's
        // own script can hand the app a token.
        view.navigationDelegate = context.coordinator
        view.uiDelegate = context.coordinator
        view.allowsLinkPreview = false
        context.coordinator.origin = origin
        view.isOpaque = false
        view.backgroundColor = .clear
        view.scrollView.isScrollEnabled = false
        view.loadHTMLString(Self.page(siteKey: siteKey, language: language), baseURL: origin)
        return view
    }

    func updateUIView(_ view: WKWebView, context: Context) {
        context.coordinator.onToken = onToken
    }

    static func dismantleUIView(_ view: WKWebView, coordinator: Coordinator) {
        view.configuration.userContentController.removeScriptMessageHandler(forName: "captcha")
    }

    /// The widget's page. The key is reduced to the characters a key has, so
    /// nothing the server sent can become markup.
    static func page(siteKey: String, language: Language) -> String {
        let key = siteKey.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
        return """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <script src="https://www.google.com/recaptcha/api.js?hl=\(language.rawValue)" async defer></script>
        </head><body style="margin:0;background:transparent;display:flex;justify-content:center">
        <div class="g-recaptcha" data-sitekey="\(key)" data-callback="done" data-expired-callback="lapsed" data-error-callback="lapsed"></div>
        <script>
        function done(token){ window.webkit.messageHandlers.captcha.postMessage(token); }
        function lapsed(){ window.webkit.messageHandlers.captcha.postMessage(""); }
        </script></body></html>
        """
    }

    @MainActor
    final class Coordinator: NSObject, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate {
        var onToken: (String?) -> Void
        var origin: URL?

        init(onToken: @escaping (String?) -> Void) {
            self.onToken = onToken
        }

        /// A token only from this page itself, never from a frame inside it
        /// or a page it was sent to, and only in a token's shape.
        func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let origin, message.frameInfo.isMainFrame,
                  message.frameInfo.securityOrigin.host == origin.host() else { return }
            onToken(CaptchaRules.token(message.body as? String))
        }

        /// Only the page itself and Google's own frames load
        /// (`CaptchaRules.allows`); `AppSecurityTests` holds that WebKit finds
        /// this method, since one it does not find is skipped without a word.
        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction) async -> WKNavigationActionPolicy {
            let mainFrame = navigationAction.targetFrame?.isMainFrame ?? true
            guard let origin else { return .cancel }
            return CaptchaRules.allows(navigationAction.request.url, mainFrame: mainFrame, origin: origin) ? .allow : .cancel
        }

        /// A link meant for a new window (the widget's Privacy and Terms)
        /// opens nothing.
        func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                     for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
            nil
        }
    }
}

/// What the captcha box may load and what it may hand the app — the rule
/// Android's box follows too, on the same cases (`AppSecurityTests`,
/// `AppSecurityTest`).
enum CaptchaRules {
    /// Google's hosts the widget's frames come from.
    static let googleHosts = ["google.com", "gstatic.com", "recaptcha.net"]

    /// The page itself (its own origin, or the blank document a web view
    /// starts on) in the top frame; in a frame inside it, https on one of
    /// Google's hosts or a blank document. Nothing else ever loads.
    static func allows(_ url: URL?, mainFrame: Bool, origin: URL) -> Bool {
        guard let url, let scheme = url.scheme?.lowercased() else { return false }
        if scheme == "about" { return url.absoluteString == "about:blank" || url.absoluteString == "about:srcdoc" }
        guard let host = url.host()?.lowercased() else { return false }
        if mainFrame {
            // The page's own address: NetLet's, or a laptop's in a Debug build.
            return scheme == origin.scheme?.lowercased() && host == origin.host()?.lowercased()
                && (url.path.isEmpty || url.path == "/" || url.path == origin.path)
        }
        return scheme == "https" && googleHosts.contains { host == $0 || host.hasSuffix("." + $0) }
    }

    /// A token as reCAPTCHA writes one, or nil: letters, digits, `-`, `_`
    /// and `.`, no longer than the server takes (4,000).
    static func token(_ text: String?) -> String? {
        guard let text, !text.isEmpty, text.count <= 4000 else { return nil }
        let shaped = text.unicodeScalars.allSatisfy { scalar in
            switch scalar.value {
            case 0x30...0x39, 0x41...0x5A, 0x61...0x7A, 0x2D, 0x2E, 0x5F: return true
            default: return false
            }
        }
        return shaped ? text : nil
    }
}
