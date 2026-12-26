import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Copying, the one way the app writes the pasteboard
/// (`swiftClipboard.test.ts` fails on any other). A secret — a driver's
/// password as it is handed over — stays on this phone (`localOnly`, never
/// reaching a Mac or an iPad through Universal Clipboard) and leaves the
/// pasteboard after `secretLifetime`.
@MainActor
enum Clipboard {
    static let secretLifetime: TimeInterval = 120

    /// Felt as two quick taps, so the button that copies is itself silent.
    static func copy(_ text: String, secret: Bool = false) {
        Haptics.play(.copy)
        if secret {
            UIPasteboard.general.setItems([[UTType.utf8PlainText.identifier: text]],
                                          options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(secretLifetime)])
        } else {
            UIPasteboard.general.string = text
        }
    }
}

/// Covers a screen holding a secret — a card number being typed, a driver's
/// password being handed over — whenever NetLet is not the app in front, so
/// the app switcher's picture of it is the page's ground and nothing else.
struct HiddenInAppSwitcher: ViewModifier {
    @Environment(\.scenePhase) private var phase

    func body(content: Content) -> some View {
        content.overlay {
            if phase != .active {
                Brand.ground.ignoresSafeArea().accessibilityHidden(true)
            }
        }
    }
}

extension View {
    func hiddenInAppSwitcher() -> some View { modifier(HiddenInAppSwitcher()) }
}
