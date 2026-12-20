import Foundation

/// Where the NetLet server is.
///
/// The address is a build setting (`NETLET_API_BASE_URL` in
/// `Frontend/iOS/Config/Shared.xcconfig`, written into Info.plist), and in a
/// Debug build a launch argument overrides it for development —
/// `-NetLetAPIBaseURL http://localhost:3000` points a simulator at a server on
/// the same Mac. A release reads only the build setting and only an https one,
/// so nothing on a phone can send its session cookie anywhere else, or in the
/// clear.
struct APIConfiguration: Sendable {
    static let fallback = URL(string: "https://netlet.net")!

    let baseURL: URL

    init(baseURL: URL) {
        self.baseURL = baseURL
    }

    #if DEBUG
    static let allowsPlainHTTP = true
    #else
    static let allowsPlainHTTP = false
    #endif

    static func current(bundle: Bundle = .main) -> APIConfiguration {
        let candidates = [
            LaunchSwitches.string("NetLetAPIBaseURL"),
            bundle.object(forInfoDictionaryKey: "NetLetAPIBaseURL") as? String,
        ]
        for candidate in candidates {
            if let url = usable(candidate, plainHTTP: allowsPlainHTTP) {
                return APIConfiguration(baseURL: url)
            }
        }
        return APIConfiguration(baseURL: fallback)
    }

    /// A server's address as written, or nil: https with a host, or http too
    /// where `plainHTTP` allows it (a Debug build, for a laptop's server).
    static func usable(_ text: String?, plainHTTP: Bool) -> URL? {
        guard let text = text?.trimmingCharacters(in: .whitespaces), !text.isEmpty,
              let url = URL(string: text), let host = url.host, !host.isEmpty else { return nil }
        switch url.scheme?.lowercased() {
        case "https": return url
        case "http": return plainHTTP ? url : nil
        default: return nil
        }
    }

    /// A path on the server: `/api/trpc/auth.me`, `/api/media`.
    func url(path: String) -> URL {
        URL(string: path, relativeTo: baseURL)?.absoluteURL ?? baseURL.appendingPathComponent(path)
    }

    /// A picture's address. The catalogue sends uploaded and bundled pictures
    /// as paths on the site (`/media/…`, `/departments/grocery.webp`) and a
    /// seller's own as full https addresses; both become a URL here.
    func resolve(_ reference: String?) -> URL? {
        guard let reference = reference?.trimmingCharacters(in: .whitespaces), !reference.isEmpty else { return nil }
        if reference.hasPrefix("http://") || reference.hasPrefix("https://") { return URL(string: reference) }
        guard reference.hasPrefix("/") else { return nil }
        return URL(string: reference, relativeTo: baseURL)?.absoluteURL
    }
}
