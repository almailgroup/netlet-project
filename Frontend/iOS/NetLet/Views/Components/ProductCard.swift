import SwiftUI
import UIKit
import UIKit.UIGestureRecognizerSubclass

/// A price, and the was-price beside it when the shop may advertise a saving.
struct PriceView: View {
    let price: Money
    var was: Money?
    var size: CGFloat = 16
    /// The product page's price, 24 on a phone.
    var large = false
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let size = large ? 24 : self.size
        // Never broken inside an amount: the was-price goes to the next line
        // when both do not fit, the web's `flex-wrap`.
        return FlowLayout(spacing: 6) {
            Text(l.price(price))
                .font(.inter(size, .bold))
                .foregroundStyle(Brand.navy)
                .fixedSize()
            if let was, was > price {
                Text(l.price(was))
                    .font(.inter(size >= 20 ? 14 : 12))
                    .strikethrough()
                    .foregroundStyle(Brand.muted)
                    .fixedSize()
                    .frame(minHeight: size * 1.2)
                    .accessibilityLabel(l.t("browse.onOffer") + ", " + l.price(was))
            }
        }
    }
}

/// The saving, navy on the orange: white on `#f2683a` is 3.08:1, navy is 4.65:1.
/// What a refurbished product wears on its photo and beside its name
/// (`refurbished.badge`): the section's green, with the recycling mark.
struct RefurbishedBadge: View {
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: "arrow.3.trianglepath").font(.system(size: 9, weight: .bold))
            Text(l.t("refurbished.badge"))
        }
        .font(.inter(11, .bold))
        .foregroundStyle(Brand.renewed)
        .padding(.horizontal, 6)
        .padding(.vertical, 2)
        .background(RoundedRectangle(cornerRadius: 6, style: .continuous).fill(Brand.renewedFill))
    }
}

/// The refurbished section's note — on its page, and on a refurbished
/// product's own — in the section's green, the web's note box.
struct RefurbishedNote: View {
    let text: String

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "arrow.3.trianglepath")
                .font(.system(size: 15, weight: .semibold))
                .padding(.top, 1)
                .accessibilityHidden(true)
            Text(text)
                .font(.inter(14))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(Brand.renewed)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.renewedWash))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Brand.renewedFill, lineWidth: 1))
        .accessibilityElement(children: .combine)
    }
}

/// New or refurbished, for the person adding or editing a product — the
/// web's `ConditionChoice`: two choices, each saying where it is shown.
struct ConditionChoice: View {
    @Binding var refurbished: Bool
    var disabled = false
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(l.t("refurbished.conditionLabel")).font(.subheadline.weight(.semibold)).foregroundStyle(Brand.ink)
            option(false, title: "refurbished.conditionNew", hint: "refurbished.conditionNewHint")
            option(true, title: "refurbished.conditionRefurbished", hint: "refurbished.conditionRefurbishedHint")
        }
        .accessibilityElement(children: .contain)
    }

    private func option(_ value: Bool, title: String, hint: String) -> some View {
        let chosen = refurbished == value
        return Button {
            guard !chosen else { return }
            refurbished = value
        } label: {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: chosen ? "largecircle.fill.circle" : "circle")
                    .font(.system(size: 20))
                    .foregroundStyle(chosen ? Brand.navy : Brand.muted)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(l.t(title)).font(.subheadline.weight(.semibold)).foregroundStyle(Brand.ink)
                    Text(l.t(hint)).font(.caption).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(chosen ? Brand.tint : Brand.surface))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(chosen ? Brand.navy : Brand.line, lineWidth: chosen ? 1.5 : 1))
            .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.tap).pressFeels(chosen ? .tap : .on)
        .disabled(disabled)
        .accessibilityAddTraits(chosen ? [.isSelected] : [])
    }
}

struct SavingBadge: View {
    let percent: Int
    var large = false

    var body: some View {
        Text("−\(percent)%")
            .font(.inter(large ? 15 : 13, .bold))
            .foregroundStyle(Brand.deepNavy)
            .padding(.horizontal, large ? 10 : 7)
            .padding(.vertical, large ? 5 : 3)
            .background(Capsule().fill(Brand.orange))
            .environment(\.layoutDirection, .leftToRight)
    }
}

/// Minus, the count and plus — a bin at one, the way the delivery apps work.
///
/// **In the bag the count is a box** (`typed`, on the owner's word): a press
/// on it opens the number keypad with the box empty and the count as its
/// placeholder, and what is typed is the line's quantity once the keyboard is
/// put away (`TypedQuantity`, the web's `typedQuantity`) — nothing typed
/// changes nothing, zero takes the line out, over the ceiling is held to it.
///
/// **`compact` is 36 tall** (minus and plus 36 × 36, the box 38 × 28, 110
/// wide in all), on the owner's word, where it was 44 and the flag did
/// nothing: a bag line sets it beside its price — in the 205 points a
/// 393-point phone leaves the line, which 118 did not — and the product page,
/// the preview and Frequently bought draw the same one, since the product
/// page's stepper is the cart's.
struct QuantityStepper: View {
    let quantity: Int
    let maximum: Int
    var name = ""
    var busy = false
    /// The bag line's size, 36 tall; 44 otherwise.
    var compact = false
    var typed = false
    /// The minus at one is the bin and zero takes the line out — the bag's
    /// rule. A product page has nothing in the bag to take out, so there the
    /// count stops at one and typing nought puts the number back.
    var removes = true
    let change: (Int) -> Void
    @State private var draft = ""
    @FocusState private var typing: Bool
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        HStack(spacing: 0) {
            Button {
                change(quantity - 1)
            } label: {
                Image(systemName: quantity <= 1 && removes ? "trash" : "minus")
                    // The minus turns into the bin at one, and back.
                    .contentTransition(.symbolEffect(.replace))
                    .animation(still ? nil : .snappy(duration: 0.25), value: quantity <= 1 && removes)
                    .frame(width: press.width, height: press.height)
            }
            .buttonStyle(.action)
            // The bin asks first, so it is a tap until the answer.
            .pressFeels(quantity <= 1 && removes ? .tap : .notch)
            .disabled(!removes && quantity <= 1)
            .accessibilityLabel(quantity <= 1 && removes ? l.t("cart.remove", ["name": name]) : l.t("cart.decrease", ["name": name]))
            if typed {
                TextField("\(quantity)", text: $draft)
                    .keyboardType(.numberPad)
                    .multilineTextAlignment(.center)
                    .font(.inter(compact ? 15 : 16, .bold))
                    .monospacedDigit()
                    .foregroundStyle(Brand.navy)
                    .focused($typing)
                    .frame(width: compact ? 38 : 42, height: compact ? 28 : 34)
                    .background(RoundedRectangle(cornerRadius: compact ? 8 : 9, style: .continuous).fill(typing ? Brand.surface : Brand.navy.opacity(0.06)))
                    .overlay(RoundedRectangle(cornerRadius: compact ? 8 : 9, style: .continuous).strokeBorder(Brand.navy, lineWidth: typing ? 1.5 : 0))
                    .onAppear { draft = "\(quantity)" }
                    .onChange(of: quantity) { _, next in if !typing { draft = "\(next)" } }
                    .onChange(of: draft) { _, text in
                        let kept = TypedQuantity.draft(text)
                        if kept != text { draft = kept }
                    }
                    .onChange(of: typing) { _, now in
                        if now { draft = "" } else { commit() }
                    }
                    .accessibilityLabel(l.t("cart.quantityOf", ["name": name]))
                    .accessibilityValue(Text(verbatim: "\(quantity)"))
            } else {
                Group {
                    if busy { ProgressView().tint(Brand.navy) } else { Text("\(quantity)").font(.inter(16, .bold)).monospacedDigit().rollsAs(Double(quantity)) }
                }
                .frame(minWidth: 30)
                .accessibilityLabel(l.t("cart.quantityShort", ["count": "\(quantity)"]))
            }
            Button {
                if quantity >= maximum { sayStockLimit(maximum, app: app, l: l) } else { change(quantity + 1) }
            } label: {
                Image(systemName: "plus")
                    .frame(width: press.width, height: press.height)
                    // Faint at the limit, never dead: pressed, it says why.
                    .opacity(quantity >= maximum ? 0.4 : 1)
            }
            .buttonStyle(.action)
            // At the limit the refusal is what is felt.
            .pressFeels(quantity >= maximum ? nil : .notch)
            .accessibilityLabel(l.t("cart.increase", ["name": name]))
        }
        .foregroundStyle(Brand.navy)
        .disabled(busy && !typing)
        .liquidGlass(.clear)
    }

    /// The minus's and the plus's size.
    private var press: CGSize { compact ? CGSize(width: 36, height: 36) : CGSize(width: 44, height: 44) }

    /// The typed number, once the keyboard is put away.
    private func commit() {
        let text = draft
        draft = "\(quantity)"
        switch TypedQuantity.read(text, ceiling: maximum) {
        case .remove?:
            if removes { change(0) }
        case .set(let value, let capped)?:
            // Held to what there is, or to the line ceiling — each said as what it is.
            if capped { sayStockLimit(maximum, app: app, l: l) }
            if value != quantity { change(value) }
        case nil:
            break
        }
    }
}

/// What a plus says when there is no more to add — the web's
/// `useStockLimit`. On the owner's report that "the plus doesn't let me add
/// more": every stepper stopped at what the shelf holds by greying its plus,
/// and most of the live shop's pieces are one of a kind, so the plus went
/// grey after one, without a word, which read as a broken button. It stays
/// pressable; at the limit it is felt as a refusal and says the limit — what
/// there is, or the line's ceiling, each as what it is.
@MainActor
func sayStockLimit(_ ceiling: Int, app: AppModel, l: LanguageSettings) {
    Haptics.refused()
    app.toast(ceiling < BagStock.ceiling
        ? l.t("cart.onlyAvailable", ["count": "\(ceiling)"])
        : l.t("cart.atMost", ["count": "\(BagStock.ceiling)"]))
}

/// A product in a grid or on a shelf — the web's `ProductCard` on a phone.
///
/// A photograph to the card's edges at 4:5, which a finger swipes through (up
/// to five, with dots saying which), the saving and the heart over it, and
/// **the bag in its end corner** (`PhotoCartControl`, on the owner's word):
/// a plus that adds one and opens a stepper, which folds into the count once
/// the presses stop. Then the store, the name, the rating and the price, and
/// Buy now under them. A product with sizes asks which first, and both the
/// plus and Buy now open it.
///
/// **Holding the card opens a preview of the product**, on the owner's word
/// (`QuickViewSheet`, the app's alone): the photographs, the price, the choice
/// and the buttons, with the whole page a press away. The card is drawn afresh
/// the moment the hold is felt, so the finger lifting off it presses nothing —
/// the photo under it is a link, and the lift opened the product behind the
/// preview, the web's own long-press lesson.
///
/// **The hold is the photo's and the words', never the card's own buttons.**
/// It was the whole card's, so a press on the photo's plus that lasted 0.4s
/// added the product, opened the preview over it and drew the card afresh,
/// stepper and all: the product went into a sheet the moment it went into the
/// bag. The plus, the stepper, the heart and Buy now do only what they say;
/// the web's own hold is on the photo alone.
struct ProductCard: View {
    let product: Product
    /// The Deals band's lead: two columns wide, a wider photo, a larger price.
    var feature = false
    /// A line in the store's place — "Sponsored · store", or why it was
    /// recommended — as the web's card takes a `note`.
    var note: String? = nil

    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    /// Moves on with each hold, so the card under the finger is a new one.
    @State private var held = 0
    /// The card's own namespace: its photo is what the product's page grows
    /// out of when the card is pressed, and shrinks back into (`CardOpening`).
    @Namespace private var zoom

    /// The card's identity: its product, and how many holds it has had.
    /// **It names the product, and that is what drew only one card.** It was
    /// the hold count alone — 0 on every card — and an explicit id on what a
    /// lazy grid or row draws stands in for the `ForEach`'s own, so every card
    /// on a shelf had the same identity and the grid drew one of them: a
    /// department of 27 products showed one card under "27 products".
    private var identity: String { "\(product.id)#\(held)" }

    var body: some View {
        let variant = product.leadVariant
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .top) {
                CardGallery(product: product, feature: feature)
                    .modifier(CardHold(open: open, action: preview))
                HStack(alignment: .top) {
                    badges(variant)
                    Spacer(minLength: 0)
                    HeartButton(product: product)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                PhotoCartControl(product: product).padding(8)
            }
            // The photo is its 4:5 at the card's width, whatever the row is.
            // Left flexible, a row taller than the card shared its height
            // between the photo and the spacer above Buy now: the photo shrank
            // to a narrower 4:5 in the middle and a gap opened under the price.
            .fixedSize(horizontal: false, vertical: true)
            // The photo, with what is drawn on it: where the product's page grows from.
            .modifier(ZoomSource(namespace: zoom))
            VStack(alignment: .leading, spacing: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    if let line = note ?? product.vendor, !line.isEmpty {
                        Text(line)
                            .font(.inter(12))
                            .foregroundStyle(Brand.muted)
                            .lineLimit(1)
                    }
                    NavigationLink(value: CardOpening(handle: product.handle, namespace: zoom)) {
                        Text(product.title)
                            .font(.inter(feature ? 17 : 14, .semibold))
                            .foregroundStyle(Brand.navy)
                            .multilineTextAlignment(.leading)
                            .lineLimit(2, reservesSpace: !feature)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .buttonStyle(.tap)
                    .accessibilityAction(named: Text(l.t("quick.open", ["name": product.title]))) { preview() }
                    .padding(.top, 2)
                    if let rating = product.rating {
                        RatingLine(rating: rating).padding(.top, 4)
                    }
                    if let variant {
                        PriceView(price: variant.price, was: variant.saving == nil ? nil : variant.compareAtPrice, size: feature ? 20 : 16)
                            .padding(.top, 6)
                        // The price per kilo or litre of something sold by weight (`UnitPrice`).
                        if let measure = variant.measure,
                           let per = ListingRules.shared.unitPrice(variant.price, unit: measure.unit, step: measure.stepAmount) {
                            Text(l.t("unit.perUnit", ["price": l.price(per.price), "unit": l.t("unit.\(per.unit)")]))
                                .font(.inter(12))
                                .foregroundStyle(Brand.muted)
                                .padding(.top, 2)
                        }
                    }
                }
                .contentShape(Rectangle())
                .modifier(CardHold(action: preview))
                Spacer(minLength: 0)
                CardActions(product: product)
                    .padding(.top, 10)
            }
            .padding(.horizontal, 10)
            .padding(.top, 8)
            .padding(.bottom, 10)
        }
        .id(identity)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func preview() {
        Haptics.play(.lift)
        held += 1
        app.previewing = product
    }

    /// A short press on the photo: the product's page, grown out of the photo.
    private func open() {
        Haptics.play(.lift)
        app.push(card: CardOpening(handle: product.handle, namespace: zoom))
    }

    @ViewBuilder
    private func badges(_ variant: ProductVariant?) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            if let percent = variant?.savingPercent, percent > 0 {
                SavingBadge(percent: percent, large: feature)
            }
            if variant?.preorder != nil {
                tag(l.t("product.preorder"), fill: Brand.navyFill)
            }
            if product.isRefurbished {
                RefurbishedBadge()
            }
            if product.isExpress {
                HStack(spacing: 4) {
                    Image(systemName: "bolt.fill").font(.system(size: 9))
                    Text(l.t("product.express"))
                }
                .font(.inter(11, .bold))
                .foregroundStyle(.white)
                .padding(.horizontal, 6)
                .padding(.vertical, 2)
                .background(RoundedRectangle(cornerRadius: 6, style: .continuous).fill(Brand.navyFill))
            }
            if !product.isAvailable {
                tag(l.t("product.soldOut"), fill: Brand.body)
            }
        }
        .padding(8)
        .allowsHitTesting(false)
    }

    private func tag(_ text: String, fill: Color) -> some View {
        Text(text)
            .font(.inter(11, .bold))
            .foregroundStyle(.white)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(RoundedRectangle(cornerRadius: 6, style: .continuous).fill(fill))
    }
}

/// A hold previews the product without leaving the shelf (3.1.11), on the
/// photo and the words — the owner's "the product preview is not working in
/// app". From iOS 18 it is `HoldWatcher`, a UIKit recogniser that watches the
/// touch and never takes it; iOS 17 keeps the SwiftUI hold beside the photo's
/// button.
///
/// **Why a watcher, and not a long press.** It was a SwiftUI
/// `LongPressGesture` first, and a SwiftUI long press on what a scroll view
/// holds is the known way iOS 18 and 26 stop the page scrolling under a finger
/// that lands on it. Then it was UIKit's own `UILongPressGestureRecognizer`,
/// and holding a card did nothing at all: `PreviewUITests` held the photo and
/// the words and no preview came, while a tap still opened the product. A
/// gesture inside a SwiftUI scroll view waits for the scroll's pan to fail,
/// and a pan under a finger that stays still fails only when it lifts — by
/// which time a hold has failed too, so it could never begin. The watcher
/// never begins: it stays "possible", fires the preview from its own 0.4s
/// clock, and gives up when the finger travels, lifts or a scroll takes the
/// touch — so it waits on nothing and blocks nothing.
///
/// **On the photo it is the tap as well.** The photo was a SwiftUI `Button`,
/// and a gesture on a view yields to the gestures of what it holds; the photo
/// is a picture now, and a press lifted early without moving opens the
/// product (`open`). The words keep their title link.
struct CardHold: ViewModifier {
    /// What a short press opens — given only where the view is no button of
    /// its own (the photo).
    var open: (() -> Void)? = nil
    let action: () -> Void

    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(iOS 18, *) {
            content.gesture(HoldRecognizer(action: action, tap: open))
        } else {
            content.simultaneousGesture(LongPressGesture(minimumDuration: 0.4).onEnded { _ in action() })
        }
    }
}

@available(iOS 18, *)
private struct HoldRecognizer: UIGestureRecognizerRepresentable {
    let action: () -> Void
    var tap: (() -> Void)?

    func makeUIGestureRecognizer(context: Context) -> HoldWatcher {
        let watcher = HoldWatcher(target: nil, action: nil)
        watcher.onHold = action
        watcher.onTap = tap
        return watcher
    }

    func updateUIGestureRecognizer(_ recognizer: HoldWatcher, context: Context) {
        recognizer.onHold = action
        recognizer.onTap = tap
    }
}

/// Watches one finger: still for `holdAfter` is a hold, lifted sooner without
/// travelling is a tap, anything else is nothing. It never leaves `.possible`
/// on its own account — the hold fires from its own clock — so no failure it
/// waits on can hold it back, and it recognises alongside everything, so it
/// takes nothing from the scroll or the buttons.
final class HoldWatcher: UIGestureRecognizer, UIGestureRecognizerDelegate {
    var onHold: (() -> Void)?
    var onTap: (() -> Void)?
    static let holdAfter: TimeInterval = 0.4
    /// How far a finger may drift and still be holding still — UIKit's own.
    static let slop: CGFloat = 10

    private var start: CGPoint?
    private var pending: DispatchWorkItem?
    private var held = false

    override init(target: Any?, action: Selector?) {
        super.init(target: target, action: action)
        cancelsTouchesInView = false
        delaysTouchesBegan = false
        delaysTouchesEnded = false
        delegate = self
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesBegan(touches, with: event)
        guard start == nil, touches.count == 1, let touch = touches.first else {
            giveUp()
            return
        }
        start = touch.location(in: nil)
        let fire = DispatchWorkItem { [weak self] in
            guard let self, self.start != nil, !self.held else { return }
            self.held = true
            self.onHold?()
        }
        pending = fire
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.holdAfter, execute: fire)
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesMoved(touches, with: event)
        guard let start, let touch = touches.first else { return }
        let now = touch.location(in: nil)
        if hypot(now.x - start.x, now.y - start.y) > Self.slop { giveUp() }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesEnded(touches, with: event)
        let tapped = start != nil && !held
        giveUp()
        if tapped, let onTap { DispatchQueue.main.async { onTap() } }
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesCancelled(touches, with: event)
        giveUp()
    }

    override func reset() {
        super.reset()
        pending?.cancel()
        pending = nil
        start = nil
        held = false
    }

    private func giveUp() {
        pending?.cancel()
        pending = nil
        start = nil
        if state == .possible { state = .failed }
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        true
    }
}

/// The card's photographs: up to five, swiped like the phone's own pictures,
/// with a row of dots saying how many and which. Arabic runs it the other way
/// round with no code of its own. A press opens the product.
struct CardGallery: View {
    let product: Product
    var feature = false
    @State private var current: Int?
    @Environment(AppModel.self) private var app
    @Environment(\.displayScale) private var scale

    static let most = 5

    var body: some View {
        let photos = Array(product.images.prefix(Self.most))
        // Square, on the owner's word ("all images should be square for the
        // product cards … doesn't get cropped in a bad way"): it was 4:5 and
        // filled, which cut the ends off a wide photo. Fitted on white, no
        // photo is cut, and one NetLet AI made square fills it exactly. The
        // feature card's is two columns and the gap wide at a square's height.
        let ratio: CGFloat = feature ? 33.0 / 16.0 : 1
        // The card's width decides the frame and the photos fill it — never
        // the other way round: a scroller sized by its content made every
        // card in a grid as wide as its photos and pushed the grid off screen.
        Color.clear
            .aspectRatio(ratio, contentMode: .fit)
            .overlay {
                if photos.count > 1 {
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(spacing: 0) {
                            ForEach(Array(photos.enumerated()), id: \.offset) { index, photo in
                                frame(photo)
                                    .containerRelativeFrame([.horizontal, .vertical])
                                    .id(index)
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.paging)
                    .scrollPosition(id: $current)
                    .turnsFelt(current ?? 0)
                    // At the photo's start, level with the bag's plus in its
                    // end corner — in the middle, a narrow card's plus sat over them.
                    .overlay(alignment: .bottomLeading) { dots(count: photos.count, at: current ?? 0) }
                } else {
                    frame(photos.first)
                }
            }
            .clipShape(UnevenRoundedRectangle(topLeadingRadius: 15, bottomLeadingRadius: 0, bottomTrailingRadius: 0, topTrailingRadius: 15, style: .continuous))
            // The second photo, fetched once the card is on screen, so the first
            // swipe finds it there — the web's card draws its next photo the same way.
            .task(id: product.id) {
                guard photos.count > 1, let next = app.services.configuration.resolve(photos[1].url) else { return }
                await ImagePipeline.shared.prefetch([next], pixels: ImagePipeline.cardPixels(scale: scale))
            }
    }

    /// One photo. From iOS 18 it is a picture and the card's hold reads a
    /// short press on it as the tap (`CardHold`) — a button here kept the
    /// touch from the hold. iOS 17 keeps the button.
    @ViewBuilder
    private func frame(_ photo: ProductImage?) -> some View {
        if #available(iOS 18, *) {
            picture(photo)
                .accessibilityHidden(true)
        } else {
            Button {
                app.push(.product(handle: product.handle))
            } label: {
                picture(photo)
            }
            .buttonStyle(.tap)
            .accessibilityHidden(true)
        }
    }

    private func picture(_ photo: ProductImage?) -> some View {
        Color.white
            .overlay {
                if let photo {
                    RemoteImage(reference: photo.url, contentMode: .fit, label: photo.altText ?? product.title)
                }
            }
            .clipped()
            .contentShape(Rectangle())
    }

    private func dots(count: Int, at index: Int) -> some View {
        HStack(spacing: 4) {
            ForEach(0..<count, id: \.self) { dot in
                Capsule()
                    .fill(Brand.deepNavy.opacity(dot == index ? 1 : 0.3))
                    .frame(width: dot == index ? 12 : 6, height: 6)
            }
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 4)
        .background(Capsule().fill(Color.white.opacity(0.85)))
        .padding(.leading, 8)
        .padding(.bottom, 23)
        .animation(.easeOut(duration: 0.2), value: index)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// The heart on a card's photo: a disc of Liquid Glass, red and filled once saved.
struct HeartButton: View {
    let product: Product
    /// When this heart was last pressed, so it beats once its answer lands.
    @State private var pressedAt: Date?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let saved = app.saved.isHearted(product.id)
        Button {
            pressedAt = .now
            Task { await app.heart(product) }
        } label: {
            Image(systemName: saved ? "heart.fill" : "heart")
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(saved ? Color(red: 230 / 255, green: 28 / 255, blue: 56 / 255) : Brand.navy)
                .beatsWhenPressed(saved: saved, pressedAt: $pressedAt)
                .frame(width: 32, height: 32)
                .liquidGlass(.frost, in: Circle())
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.action).pressFeels(saved ? .tap : app.features.isOn("wishlists") ? .lift : nil)
        .accessibilityLabel(l.t(saved ? "product.removeSaved" : "product.save", ["name": product.title]))
        .accessibilityAddTraits(saved ? .isSelected : [])
    }
}

/// The product's stars, on the owner's word: five, full, half or empty
/// (`StarRow`), the score and how many said so — the web card's own row.
struct RatingLine: View {
    let rating: Product.Rating
    var starSize: CGFloat = 12
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(spacing: 4) {
            StarRow(value: rating.value, scaleMax: rating.scaleMax, size: starSize)
            Text(rating.value.formatted(.number.precision(.fractionLength(1))))
                .font(.inter(12, .semibold))
                .foregroundStyle(Brand.ink)
            if let count = rating.count {
                Text("(\(count))")
                    .font(.inter(12))
                    .foregroundStyle(Brand.muted)
            }
        }
        .environment(\.locale, l.current.locale)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(
            rating.count.map { l.t("product.ratingAriaCount", ["value": "\(rating.value)", "max": "\(rating.scaleMax)", "count": "\($0)"]) }
                ?? l.t("product.ratingAria", ["value": "\(rating.value)", "max": "\(rating.scaleMax)"])
        )
    }
}

/// Under the price — the bag itself is on the photo (`PhotoCartControl`).
/// **Buy now appears once the photo's plus has put the product in the bag, on
/// the owner's word**, saying how many ("Buy 9 now") and going straight to
/// checkout; before that there is nothing here, and a product with sizes or
/// colours is chosen from its page through the plus. "Sold out" says so when
/// nothing can be bought. The web's `CardAction` on a touch screen.
struct CardActions: View {
    let product: Product
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let variant = product.leadVariant
        Group {
            if let variant, variant.availableForSale {
                if !product.needsChoice, let line = app.cart.cart?.plainLine(for: variant.id) {
                    buyPill(count: line.quantity) { app.openCheckout(buying: variant.id) }
                        .transition(.opacity.combined(with: .scale(scale: 0.96, anchor: .top)))
                }
            } else {
                // Sold out, the one thing worth pressing is a reminder for when it is back.
                StockReminderButton(product: product)
            }
        }
    }

    private func buyPill(count: Int, _ press: @escaping () -> Void) -> some View {
        Button(action: press) {
            HStack(spacing: 6) {
                Image(systemName: "bolt.fill").font(.system(size: 13, weight: .medium))
                Text(count > 1 ? l.t("product.buyNowCount", ["count": "\(count)"]) : l.t("product.buyNow")).lineLimit(1)
            }
            .font(.inter(14, .medium))
            .foregroundStyle(Brand.navy)
            .minimumScaleFactor(0.8)
            .frame(maxWidth: .infinity, minHeight: 44)
            .padding(.horizontal, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(CardPillStyle())
        .accessibilityLabel(count > 1
            ? l.t("card.buyCountName", ["count": "\(count)", "name": product.title])
            : l.t("card.buyName", ["name": product.title]))
    }
}

/// The bag on a card's photo, in its end corner — how the app adds to the
/// cart, on the owner's word; the web's `PhotoCartControl` on a phone.
///
/// Three faces, one at a time, grown and folded in place:
///
/// - **A plus**, white, while the product is not in the bag. A press puts one
///   in and opens the stepper.
/// - **The stepper** — the bin at one or a minus, the count, a plus — in navy
///   across the foot of the photo. Every press changes the bag's line and
///   starts the wait again.
/// - **The count**, the cart and how many side by side, once the stepper has
///   been left alone for `settleSeconds`. A press opens it again. **The
///   number is the stepper's own size, on the owner's word** ("fix the number
///   shown of that product that is already added to cart; make sure it's
///   visible"): it was drawn inside the cart's basket at nine points, where
///   an 11 read as a smudge.
///
/// It reads the bag's plain line for the variant (`plainLine`), the one Buy
/// now follows. A product with sizes or colours opens its page instead, and a
/// sold-out one draws nothing here — its badge on the photo says so.
///
/// **Every press is felt** (`.action`), a refusal as two taps, and VoiceOver
/// is told what each did. Under VoiceOver the
/// stepper does not fold by itself, which would pull it from under somebody
/// moving between its buttons.
struct PhotoCartControl: View {
    let product: Product
    @State private var open = false
    @State private var settle: Task<Void, Never>?
    /// The stepper's number as typed (`TypedQuantity`), while its box is in use.
    @State private var draft = ""
    @FocusState private var typing: Bool
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver

    /// How long the stepper stays open after the last press — the web's
    /// `SETTLE_MS`. Under a UI test it waits longer: a tap returns only once
    /// the app has settled, which the glass's own touch animation can make
    /// last most of 2.5 seconds, so a test could not tell the stepper folding
    /// on its clock from one folding the moment it opened (`UITestHooks`,
    /// the preview's tick's rule; a test may ask for longer still).
    static let settleSeconds: Double = UITestHooks.on ? UITestHooks.settleSeconds : 2.5

    var body: some View {
        if let variant = product.leadVariant, variant.availableForSale {
            let line = product.needsChoice ? nil : app.cart.cart?.plainLine(for: variant.id)
            let stepping = open && line != nil
            /* One view whatever face it shows. A `Group` handed what follows
               to each face, so the plus going as the stepper came fired the
               `.onDisappear` below and folded the stepper the moment it
               opened, and a press on the folded count did the same
               (`swiftGroups.test.ts`, `GroupLifecycleUITests`). */
            ZStack {
                if product.needsChoice {
                    plus(label: l.t("card.chooseName", ["name": product.title]), feel: .lift) {
                        app.push(.product(handle: product.handle))
                    }
                } else if let line, stepping {
                    stepper(line: line, variant: variant)
                } else if let line {
                    countFace(line.quantity)
                } else {
                    plus(label: l.t(variant.preorder == nil ? "card.addName" : "card.preorderName", ["name": product.title]), feel: .attach) {
                        add(variant)
                    }
                }
            }
            // The stepper's width, the count's (wider for two digits), or the plus's square.
            .frame(maxWidth: stepping ? 152 : (line.map { Self.countWidth($0.quantity) } ?? 44), minHeight: 44, maxHeight: 44)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            // Liquid Glass, the tab bar's, on the owner's word ("make the
            // adding to cart design Liquid Glass, just like the bottom menu").
            .modifier(PhotoGlass())
            .animation(reduceMotion ? nil : .snappy(duration: 0.22), value: stepping)
            .animation(reduceMotion ? nil : .snappy(duration: 0.18), value: line == nil)
            .onDisappear {
                settle?.cancel()
                open = false
            }
        }
    }

    /// Into the bag, or for a product with sizes the page that asks which.
    private func plus(label: String, feel: Haptic, press: @escaping () -> Void) -> some View {
        Button(action: press) {
            Image(systemName: "plus").font(.system(size: 18, weight: .bold))
                .foregroundStyle(PhotoGlass.ink)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.action)
        .pressFeels(feel)
        .accessibilityLabel(label)
    }

    /// How wide the folded count is: the cart, the number and their room.
    static func countWidth(_ count: Int) -> CGFloat { count > 9 ? 74 : 62 }

    /// The cart and how many beside it, the number as large as the stepper's
    /// own — the web's folded face. A line holds up to 99, so two digits.
    private func countFace(_ count: Int) -> some View {
        Button {
            open = true
            settleLater()
        } label: {
            HStack(spacing: 5) {
                // The outline cart, as the web draws it, at the number's weight.
                Image(systemName: "cart").font(.system(size: 16, weight: .bold))
                Text("\(count)")
                    .font(.inter(16, .heavy))
                    .monospacedDigit()
                    // Never cut to "1…": the number is the point.
                    .fixedSize()
            }
            .foregroundStyle(PhotoGlass.ink)
            .frame(width: Self.countWidth(count), height: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.action)
        .pressFeels(.lift)
        .transition(.opacity)
        .accessibilityLabel(l.t("card.changeQuantity", ["count": "\(count)", "name": product.title]))
    }

    private func stepper(line: CartItem, variant: ProductVariant) -> some View {
        let count = line.quantity
        return HStack(spacing: 0) {
            Button {
                change(line, to: count - 1)
            } label: {
                Image(systemName: count <= 1 ? "trash" : "minus")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(PhotoGlass.ink)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.action)
            // The bin asks first, so it is a tap until the answer.
            .pressFeels(count <= 1 ? .tap : .notch)
            .accessibilityLabel(l.t(count <= 1 ? "cart.remove" : "cart.decrease", ["name": product.title]))
            // What there is, less the bag's other lines of it (`BagStock`).
            let ceiling = BagStock.cardCeiling(variant, line: line, in: app.cart.cart?.items ?? [])
            // The count is a box, on the owner's word ("pick a custom amount …
            // by tapping on the number and editing the value"): a press opens
            // the number pad with the box empty and the count as its
            // placeholder, and what is typed is the line once the keyboard is
            // put away (`TypedQuantity`) — the bag's own box.
            TextField("\(count)", text: $draft)
                .keyboardType(.numberPad)
                .multilineTextAlignment(.center)
                .font(.inter(16, .bold))
                .monospacedDigit()
                .foregroundStyle(PhotoGlass.ink)
                .focused($typing)
                .frame(maxWidth: .infinity)
                .frame(height: 32)
                .background(RoundedRectangle(cornerRadius: 8, style: .continuous).fill(typing ? Brand.surface : Color.clear))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(Brand.navy, lineWidth: typing ? 1.5 : 0))
                .onAppear { draft = "\(count)" }
                .onChange(of: count) { _, next in if !typing { draft = "\(next)" } }
                .onChange(of: draft) { _, text in
                    let kept = TypedQuantity.draft(text)
                    if kept != text { draft = kept }
                }
                .onChange(of: typing) { _, now in
                    if now {
                        draft = ""
                        settle?.cancel()
                    } else {
                        commit(line, ceiling: ceiling)
                    }
                }
                .accessibilityLabel(l.t("cart.quantityOf", ["name": product.title]))
                .accessibilityValue(Text(verbatim: "\(count)"))
            Button {
                if count >= ceiling {
                    settleLater()
                    sayStockLimit(ceiling, app: app, l: l)
                } else {
                    change(line, to: count + 1)
                }
            } label: {
                Image(systemName: "plus")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(PhotoGlass.ink)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
                    // Faint at the limit, never dead: pressed, it says why.
                    .opacity(count >= ceiling ? 0.4 : 1)
            }
            .buttonStyle(.action)
            // At the limit the refusal is what is felt.
            .pressFeels(count >= ceiling ? nil : .notch)
            .accessibilityLabel(l.t("cart.increase", ["name": product.title]))
        }
        .transition(.opacity)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("card.inCart", ["count": "\(count)"]))
    }

    /// The line is drawn in the bag the moment the plus is pressed and the
    /// stepper opens on it; a refusal folds it away again and says so.
    private func add(_ variant: ProductVariant) {
        open = true
        settleLater()
        announce(l.t("cart.added", ["name": product.title]))
        Task {
            if !(await app.cart.add(variantId: variant.id, product: product)) {
                open = false
                Haptics.refused()
                app.toast(l.t("cart.addFailed"))
            }
        }
    }

    private func change(_ line: CartItem, to quantity: Int) {
        if quantity < 1 {
            // The bin and a typed zero ask first, on the owner's word; kept,
            // the stepper folds again in its own time.
            Task {
                guard await RemovalQuestion.cart(product.title, l) else {
                    settleLater()
                    return
                }
                open = false
                announce(l.t("cart.removedName", ["name": product.title]))
                if !(await app.cart.setQuantity(lineId: line.lineId, to: 0)) { app.toast(l.t("cart.updateFailed")) }
            }
            return
        }
        settleLater()
        announce(l.t("cart.quantityShort", ["count": "\(quantity)"]))
        Task {
            if !(await app.cart.setQuantity(lineId: line.lineId, to: quantity)) { app.toast(l.t("cart.updateFailed")) }
        }
    }

    /// The typed number, once the keyboard is put away: nothing typed changes
    /// nothing, zero takes the line out, over what there is is held to it.
    private func commit(_ line: CartItem, ceiling: Int) {
        let text = draft
        draft = "\(line.quantity)"
        switch TypedQuantity.read(text, ceiling: ceiling) {
        case .remove?:
            change(line, to: 0)
        case .set(let value, let capped)?:
            if capped { sayStockLimit(ceiling, app: app, l: l) }
            if value != line.quantity { change(line, to: value) } else { settleLater() }
        case nil:
            settleLater()
        }
    }

    /// Folds the stepper into the count once the presses stop; each press
    /// starts the wait again. Not under VoiceOver, and never while the count
    /// is being typed.
    private func settleLater() {
        settle?.cancel()
        guard !voiceOver else { return }
        settle = Task { @MainActor in
            try? await Task.sleep(for: .seconds(Self.settleSeconds))
            guard !Task.isCancelled, !typing else { return }
            open = false
        }
    }
}

/// The card's light button, in Liquid Glass: it is drawn only on a card
/// whose product is in the bag, so a grid never carries one per card.
struct CardPillStyle: PrimitiveButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: .lift, look: CardPillLook())
    }
}

struct CardPillLook: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .liquidGlass(.clear, pressed: configuration.isPressed)
    }
}

/// A grid of cards, two to a row on a phone, 12 apart.
struct ProductGrid: View {
    let products: [Product]
    /// A card's line in the store's place, where a shelf has one to say.
    var note: ((Product) -> String?)? = nil

    var body: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            ForEach(products) { product in
                ProductCard(product: product, note: note?(product))
            }
        }
    }
}

/// Five stars for a score, each full, half or empty — the web's `StarRow`
/// over `starFills` (`StarFill.row`): gold for what the score reaches and a
/// pale grey for the rest, a half cut down its middle from the leading edge,
/// so the Arabic page fills from the right. For the eye alone: the line that
/// holds it says the score.
struct StarRow: View {
    let value: Double
    var scaleMax: Double = 5
    var size: CGFloat = 12

    var body: some View {
        HStack(spacing: 1) {
            ForEach(Array(StarFill.row(value, scaleMax: scaleMax).enumerated()), id: \.offset) { _, fill in
                ZStack {
                    star.foregroundStyle(Brand.starEmpty)
                    if fill != .empty {
                        star.foregroundStyle(Brand.star)
                            .mask(alignment: .leading) {
                                Rectangle().frame(width: fill == .full ? size : size / 2)
                            }
                    }
                }
                .frame(width: size, height: size)
            }
        }
        .accessibilityHidden(true)
    }

    private var star: some View {
        Image(systemName: "star.fill")
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
    }
}

/// How each of five stars is drawn for a score — `starFills`: the score put
/// out of five and rounded to the nearest half.
enum StarFill: Equatable {
    case full, half, empty

    static func row(_ value: Double, scaleMax: Double = 5) -> [StarFill] {
        let outOfFive = scaleMax > 0 ? value / scaleMax * 5 : 0
        let halves = Int((min(max(outOfFive, 0), 5) * 2).rounded(.toNearestOrAwayFromZero))
        return (0..<5).map { index in
            let left = halves - index * 2
            return left >= 2 ? .full : left == 1 ? .half : .empty
        }
    }
}

extension Product {
    /// The review score — `productStars`: the shop's own visible reviews
    /// first, out of five with their count, and only without any the score a
    /// listing carries in its `reviews` namespace (`productRating`: a number
    /// or `{ value, scale_max }`, and how many reviews when known).
    struct Rating: Hashable, Sendable {
        let value: Double
        let scaleMax: Double
        let count: Int?
    }

    var rating: Rating? {
        if let score = reviewSummary, score.count > 0, score.average.isFinite {
            return Rating(value: score.average, scaleMax: 5, count: score.count)
        }
        guard let raw = attributes.first(where: { $0.namespace == "reviews" && $0.key == "rating" })?.value else { return nil }
        var value: Double?
        var scaleMax = 5.0
        if let data = raw.data(using: .utf8), let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            value = (object["value"] as? NSNumber)?.doubleValue ?? Double("\(object["value"] ?? "")")
            if let scale = (object["scale_max"] as? NSNumber)?.doubleValue ?? Double("\(object["scale_max"] ?? "")"), scale > 0 { scaleMax = scale }
        }
        if value == nil { value = Double(raw.trimmingCharacters(in: .whitespaces)) }
        guard let value, value >= 0 else { return nil }
        let count = attributes.first(where: { $0.namespace == "reviews" && $0.key == "rating_count" }).flatMap { Int($0.value) }
        return Rating(value: value, scaleMax: scaleMax, count: count.flatMap { $0 >= 0 ? $0 : nil })
    }

    /// Flagged for NetLet Express by a tag the seller typed (`isExpressEligible`).
    var isExpress: Bool {
        tags.contains { tag in
            var word = tag.trimmingCharacters(in: .whitespaces).lowercased()
            if word.hasPrefix("netlet ") { word = String(word.dropFirst("netlet ".count)).trimmingCharacters(in: .whitespaces) }
            return word == "express"
        }
    }
}

/// Says something to VoiceOver where nothing on screen changes to say it —
/// adding from a card opens no drawer, so the count and this are the receipt.
@MainActor
func announce(_ text: String) {
    UIAccessibility.post(notification: .announcement, argument: text)
}

/// The card photo's add-to-cart control in Liquid Glass, the tab bar's, on the
/// owner's word: the system's own glass from iOS 26 — with a white tint, so it
/// stays light and its near-black ink stays readable over a dark photo, as the
/// tab bar does — and on iOS 17 and 18 a thin material under the same tint,
/// with a hairline rim and a soft shadow. Interactive, so it gives under the
/// finger the way the tab bar does.
struct PhotoGlass: ViewModifier {
    /// The tab bar's ink: near-black, never the muted grey.
    static let ink = Color(red: 22 / 255, green: 24 / 255, blue: 29 / 255)

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular.tint(Color.white.opacity(0.55)).interactive(), in: shape)
        } else {
            content
                .background {
                    ZStack {
                        shape.fill(.ultraThinMaterial)
                        shape.fill(Color.white.opacity(0.6))
                    }
                }
                .overlay(shape.strokeBorder(Color.black.opacity(0.12), lineWidth: 1))
                // The shadow is the shape's, never the control's: a shadow round
                // a composite is drawn off screen again on every frame it moves.
                .background(shape.fill(Color.white.opacity(0.01)).shadow(color: Brand.shadow.opacity(0.16), radius: 7, y: 3))
        }
    }
}
