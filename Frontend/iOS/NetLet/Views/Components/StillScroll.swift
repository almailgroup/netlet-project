import SwiftUI
import UIKit

/// Keeps a page from sliding sideways under a finger, on the owner's word about
/// checkout ("the contents move around with your finger"), and leaves its
/// scroll alone. It held the page still at its top and foot too for a while,
/// with one direction locked, and the owner found that "so stiff when
/// scrolling up and down. It should be like the cart page": so up and down is
/// the system's own scroll now, its give at both ends included, as the cart's
/// is. Only the sideways bounce is off. SwiftUI's `ScrollView` has no say over
/// that, so this finds the `UIScrollView` it is drawn in and sets it there. Put
/// it in the scroll's content as a background, with the content held to the
/// scroll's width (`containerRelativeFrame(.horizontal)`), so nothing a hair
/// too wide leaves room to slide into.
///
/// From iOS 26 a sideways swipe anywhere on a pushed page is the system's way
/// back (the navigation controller's content pop), and it slides the whole
/// page with the finger — on checkout, the page "moving around" the owner
/// saw, which the first UI test of this found by leaving checkout for the
/// cart on its first sideways swipe. So while this is on screen that swipe is
/// off; the edge swipe and the Back button still go back, and the page it
/// belongs to gets the swipe back once this leaves the window.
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
        /// The navigation controller's content pop, and whether this turned
        /// it off (and so turns it on again on leaving the window).
        private weak var contentPop: UIGestureRecognizer?
        private var turnedPopOff = false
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
            if window == nil {
                if turnedPopOff { contentPop?.isEnabled = true }
                turnedPopOff = false
                contentPop = nil
            } else {
                settle()
            }
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            settle()
        }

        /// The nearest scroll view this is drawn in, kept from bouncing
        /// sideways. Asked again on every layout, in case SwiftUI sets it back
        /// while drawing the page afresh.
        func settle() {
            holdContentPop()
            guard let scroll = held ?? enclosingScroll() else { return }
            if scroll.alwaysBounceHorizontal { scroll.alwaysBounceHorizontal = false }
            if #available(iOS 17.4, *), scroll.bouncesHorizontally { scroll.bouncesHorizontally = false }
            guard held !== scroll else { return }
            held = scroll
            guard UITestHooks.on else { return }
            watching = scroll.observe(\.contentOffset, options: [.new]) { [weak self] scroll, _ in
                MainActor.assumeIsolated { self?.record(scroll) }
            }
        }

        /// iOS 26's swipe back from anywhere on the page, off while this is in
        /// a window. Asked for by name and only where the navigation
        /// controller answers to it, so an older iOS (and any SDK) has nothing
        /// to turn off and nothing to fail on.
        private func holdContentPop() {
            guard window != nil, contentPop == nil, let navigation = enclosingNavigation() else { return }
            let name = "interactiveContentPopGestureRecognizer"
            guard navigation.responds(to: NSSelectorFromString(name)),
                  let pop = navigation.value(forKey: name) as? UIGestureRecognizer else { return }
            contentPop = pop
            if pop.isEnabled {
                pop.isEnabled = false
                turnedPopOff = true
            }
        }

        private func enclosingNavigation() -> UINavigationController? {
            var responder: UIResponder? = self
            while let current = responder {
                if let controller = current as? UIViewController, let navigation = controller.navigationController {
                    return navigation
                }
                responder = current.next
            }
            return nil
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
                // Asked about up and down alone: what `bounces` answers with
                // only the sideways one off is the system's to say.
                var gives = scroll.bounces
                if #available(iOS 17.4, *) { gives = scroll.bouncesVertically }
                return "scroll=found bounces=\(gives) sideways=\(rounded(sideways)) pastTop=\(rounded(max(pastTop, 0))) pastFoot=\(rounded(max(pastFoot, 0))) content=\(rounded(scroll.contentSize.width)) bounds=\(rounded(scroll.bounds.width)) contentPop=\(contentPop.map { $0.isEnabled ? "on" : "off" } ?? "none")"
            }
            set {}
        }
    }
}
