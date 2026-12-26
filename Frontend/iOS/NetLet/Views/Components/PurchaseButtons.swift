import SwiftUI

/// The pair that buys, on the product page, its floating bar and the preview —
/// the preview's own pair (`PREVIEW_TONE`), on the owner's word ("make the
/// buttons for adding to cart and buying now better and compact"). Add to
/// cart is the brand's navy with white words, and green for the moment it says
/// it worked; Buy now is light glass under navy words — both Liquid Glass, on
/// the owner's word (`LiquidGlass`). Side by side, in one row of
/// capsules, each a thumb's height — the product page stacked two white
/// buttons and a heart (one the photo already carries) over 124 points.
///
/// Each gives under the finger (a step darker, a little smaller) and is felt
/// as it acts (`FeltButton`).
struct AddToCartStyle: PrimitiveButtonStyle {
    /// It has just worked: green, for the moment the button says so.
    var done = false
    var size: CGFloat = 15
    /// Something going into the bag, unless what it says is another act.
    var feel: Haptic = .attach

    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: feel, look: AddToCartLook(done: done, size: size))
    }
}

struct AddToCartLook: ButtonStyle {
    var done = false
    var size: CGFloat = 15
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.inter(size, .bold))
            .foregroundStyle(.white)
            .liquidGlass(done ? .success : .navy, enabled: isEnabled, pressed: configuration.isPressed)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.spring(duration: 0.2, bounce: 0.3), value: configuration.isPressed)
    }
}

/// Buy now: light glass under navy words.
struct BuyNowStyle: PrimitiveButtonStyle {
    var size: CGFloat = 15
    /// It opens checkout.
    var feel: Haptic = .lift

    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: feel, look: BuyNowLook(size: size))
    }
}

struct BuyNowLook: ButtonStyle {
    var size: CGFloat = 15
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.inter(size, .bold))
            .foregroundStyle(Brand.navy.opacity(isEnabled ? 1 : 0.45))
            .liquidGlass(.clear, enabled: isEnabled, pressed: configuration.isPressed)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.spring(duration: 0.2, bounce: 0.3), value: configuration.isPressed)
    }
}

/// What Add to cart says inside itself: the bag and the words, a turning
/// wheel while the first add waits, and a tick and "Added" for a moment once
/// it has worked — said where the finger is rather than in a toast.
struct AddToCartLabel: View {
    let title: String
    var adding = false
    var done = false
    var iconSize: CGFloat = 15
    /// Whether the bag is drawn beside the words: the floating buy bar leaves
    /// it off on a phone too narrow for both buttons' words whole.
    var icon = true
    /// Whether the words keep their room while the tick shows, so the button
    /// never changes width — the floating bar, whose layout is chosen by what
    /// fits, would otherwise change under the tick.
    var holdsWidth = false
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        ZStack {
            if done {
                Label(l.t("ios.product.added"), systemImage: "checkmark")
                    .transition(.scale(scale: 0.8).combined(with: .opacity))
                if holdsWidth { words.hidden().accessibilityHidden(true) }
            } else {
                words
                    .transition(.scale(scale: 0.8).combined(with: .opacity))
            }
        }
        .lineLimit(1)
        .minimumScaleFactor(0.75)
    }

    private var words: some View {
        HStack(spacing: 7) {
            if adding {
                ProgressView().tint(.white).controlSize(.small)
            } else if icon {
                Image(systemName: "bag").font(.system(size: iconSize, weight: .semibold))
            }
            Text(title)
        }
    }
}

/// What Buy now says: the bolt and the words.
struct BuyNowLabel: View {
    let title: String
    var iconSize: CGFloat = 14
    /// Whether the bolt is drawn beside the words (`AddToCartLabel.icon`).
    var icon = true

    var body: some View {
        HStack(spacing: 7) {
            if icon { Image(systemName: "bolt.fill").font(.system(size: iconSize, weight: .semibold)) }
            Text(title)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.75)
    }
}
