import SwiftUI
import UIKit

/// Holds a page still but for the scroll a shopper asked for, on the owner's
/// word about checkout ("the contents move around with your finger. It
/// shouldn't move at all. Should be intact"): never sideways, and never pulled
/// past its top or its foot. SwiftUI's `ScrollView` has no say over its own
/// rubber band, so this finds the `UIScrollView` it is drawn in and sets it
/// there — `bounces` off, no sideways bounce, one direction at a time. Put it
/// in the scroll's content as a background, with the content held to the
/// scroll's width (`containerRelativeFrame(.horizontal)`), so nothing a hair
/// too wide leaves room to slide into.
///
/// Under a UI test it is also the page's own account of how it moved
/// ("still-scroll": how far it went sideways, how far past its top and foot,
/// its content's width against its own), because a rubber band springs back
/// before a test can look at the screen again.
struct StillScroll: UIViewRepresentable {
    func makeUIView(context: Context) -> Probe { Probe() }
    func updateUIView(_ probe: Probe, context: Context) { probe.settle() }

    final class Probe: UIView {
        private weak var held: UIScrollView?
        private var watching: NSKeyValueObservation?
        private var sideways: CGFloat = 0
        private var pastTop: CGFloat = 0
        private var pastFoot: CGFloat = 0

        override init(frame: CGRect) {
            super.init(frame: frame)
            isUserInteractionEnabled = false
            if UITestHooks.on {
                isAccessibilityElement = true
                accessibilityIdentifier = "still-scroll"
                accessibilityLabel = "still scroll"
            } else {
                isAccessibilityElement = false
                accessibilityElementsHidden = true
            }
        }

        required init?(coder: NSCoder) { nil }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            settle()
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            settle()
        }

        /// The nearest scroll view this is drawn in, held still at its ends
        /// and sideways. Asked again on every layout, in case SwiftUI sets
        /// any of it back while drawing the page afresh.
        func settle() {
            guard let scroll = held ?? enclosingScroll() else { return }
            if scroll.bounces { scroll.bounces = false }
            if scroll.alwaysBounceHorizontal { scroll.alwaysBounceHorizontal = false }
            if !scroll.isDirectionalLockEnabled { scroll.isDirectionalLockEnabled = true }
            guard held !== scroll else { return }
            held = scroll
            guard UITestHooks.on else { return }
            watching = scroll.observe(\.contentOffset, options: [.new]) { [weak self] scroll, _ in
                MainActor.assumeIsolated { self?.record(scroll) }
            }
        }

        private func enclosingScroll() -> UIScrollView? {
            var view = superview
            while let current = view {
                if let scroll = current as? UIScrollView { return scroll }
                view = current.superview
            }
            return nil
        }

        private func record(_ scroll: UIScrollView) {
            let inset = scroll.adjustedContentInset
            let offset = scroll.contentOffset
            sideways = max(sideways, abs(offset.x + inset.left))
            pastTop = max(pastTop, -(offset.y + inset.top))
            let foot = scroll.contentSize.height + inset.bottom - scroll.bounds.height
            pastFoot = max(pastFoot, offset.y - max(foot, -inset.top))
        }

        override var accessibilityValue: String? {
            get {
                guard let scroll = held else { return "scroll=none" }
                let rounded = { (value: CGFloat) in Int(value.rounded()) }
                return "scroll=found bounces=\(scroll.bounces) sideways=\(rounded(sideways)) pastTop=\(rounded(max(pastTop, 0))) pastFoot=\(rounded(max(pastFoot, 0))) content=\(rounded(scroll.contentSize.width)) bounds=\(rounded(scroll.bounds.width))"
            }
            set {}
        }
    }
}
