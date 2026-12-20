import Foundation

/// The switches a UI test, a screenshot run or a developer hands the app at
/// launch: `-NetLetDemo YES` (answer from the recordings), `-NetLetDemoAs`,
/// `-NetLetDemoOffline`, `-NetLetOpen checkout` (start on a screen),
/// `-NetLetAPIBaseURL http://localhost:3000` (another server),
/// `-NetLetLockAnswers` (a stand-in for Face ID), `-NetLetAppearance`,
/// `-NetLetAppLock`, `-NetLetUITest`, `-NetLetSettleSeconds`.
///
/// They are read here and nowhere else, and only in a Debug build: a release —
/// what TestFlight and the App Store carry — answers none of them, so no
/// launch argument or stray default can point NetLet at another server,
/// answer from the recordings or stand in a lock that always opens.
/// `swiftLaunchSwitches.test.ts` fails on a switch read anywhere else.
enum LaunchSwitches {
    #if DEBUG
    static func string(_ key: String, defaults: UserDefaults = .standard) -> String? { defaults.string(forKey: key) }
    static func bool(_ key: String, defaults: UserDefaults = .standard) -> Bool { defaults.bool(forKey: key) }
    static func double(_ key: String, defaults: UserDefaults = .standard) -> Double { defaults.double(forKey: key) }

    /// Answering from the recordings: `-NetLetDemo YES`, or a bare
    /// `-NetLetDemo` among the arguments, as the tests pass it.
    static func demo(arguments: [String], defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: "NetLetDemo") || arguments.contains("-NetLetDemo")
    }
    #else
    static func string(_ key: String, defaults: UserDefaults = .standard) -> String? { nil }
    static func bool(_ key: String, defaults: UserDefaults = .standard) -> Bool { false }
    static func double(_ key: String, defaults: UserDefaults = .standard) -> Double { 0 }
    static func demo(arguments: [String], defaults: UserDefaults = .standard) -> Bool { false }
    #endif

    /// The screen a screenshot run starts on (`-NetLetOpen`).
    static var open: String? { string("NetLetOpen") }
}
