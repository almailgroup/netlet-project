import SwiftUI

/// One product, in the shop's frame — the web's `/products/<handle>`.
struct ProductDetailView: View {
    let handle: String
    /// The page fades in when the product arrives after a wait; opened on a
    /// card's copy, it is there from the first frame and holds still.
    @State private var arrival = Arrival()
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        ModelHost(make: { ProductDetailViewModel(handle: handle, catalog: app.services.catalog, source: app.viewSources.take()) }) { model in
            content(model)
        }
    }

    @ViewBuilder
    private func content(_ model: ProductDetailViewModel) -> some View {
        ZStack {
            if case .loaded(let found) = model.product, let product = found {
                ProductPage(product: product, model: model)
                    .arrives(arrival.fades())
            } else {
                // Waiting, failed or gone: still the shop's frame, with its way back.
                ShopPage(logo: false, refresh: { await model.load(language: l.current) }, viewSource: "product") {
                    LoadStateView(state: model.product, retry: { await model.load(language: l.current) }) { _ in
                        EmptyStateView(
                            systemImage: "shippingbox",
                            title: l.t("product.notFound"),
                            note: l.t("product.notFoundNote")
                        )
                        .card(padding: 0)
                    }
                    .padding(16)
                }
            }
        }
        .notesArrival(waiting: model.product.isWaiting, into: $arrival)
        .task(id: l.current) {
            await model.load(language: l.current)
            // Opened, so the home page's "Previously viewed" and the picks can count it — on this phone alone.
            if case .loaded(let found) = model.product, let found {
                app.viewed.remember(found.id)
                // And counted for its store: a view, the app and where it was opened from — never who.
                if !model.counted {
                    model.counted = true
                    app.countView(productId: found.id, source: model.source)
                }
            }
        }
    }
}

/// The product page, the web's `ProductDetail` as a phone draws it: where it
/// sits, the photographs, then one card that decides the purchase — who sells
/// it, the name, the rating, the price and its saving, whether it is in stock
/// and when it would arrive, the choice of variant, how many, Add to cart
/// beside the heart and Buy now under them — and after the decision the
/// details as four sections that open and close, then related products.
/// Once the page's own buttons have gone up under the header, the price and
/// the same two buttons float over the tab bar.
private struct ProductPage: View {
    let product: Product
    @Bindable var model: ProductDetailViewModel
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @State private var failure: String?
    @State private var buttonsGone = false
    @State private var open: Set<String> = ["specifications"]
    /// The photos, open on the list or straight on full screen. One value
    /// rather than a flag and a second flag beside it: a value read only
    /// inside a cover's content is the old one the first time it presents.
    @State private var photos: PhotoViewerStart?
    /// Whether the shopper holds a membership, for the member price line.
    @State private var member = false
    /// The governorate the account delivers to, named in "Get it by … to …".
    @State private var area: Governorate?
    /// Add to cart has just worked: the button says so for a moment.
    @State private var added = false
    @State private var addedReset: Task<Void, Never>?
    /// A refurbished product's own shop, which its related products come from —
    /// the new shop's catalogue holds none of them.
    @State private var refurbishedShelf: [Product] = []
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        ShopPage(logo: false, refresh: { await model.load(language: l.current) }, assistant: !buttonsGone, assistantProduct: product, assistantFolded: true, viewSource: "product") {
            VStack(alignment: .leading, spacing: 0) {
                ProductPhotos(product: product, index: $model.imageIndex) { photos = .photos }
                buyBox
                    .padding(.top, 24)
                // The product's catalogues, directly under the product: the
                // maker's brochure, spec sheet or manual. Nothing when none.
                ProductCataloguesSection(productId: product.id)
                // Complements before reviews, reviews before more to consider.
                BoughtTogetherShelf(product: product)
                ReviewsSection(product: product)
                    .padding(.top, 40)
                related
            }
            .padding(.horizontal, 16)
            // The photo leads the page now that no trail sits over it.
            .padding(.top, 16)
            .padding(.bottom, 48)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .overlay(alignment: .bottom) {
            // The bar's own animation, never the whole page's.
            ZStack(alignment: .bottom) {
                if buttonsGone {
                    stickyBar
                        .floatsAtFoot()
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .animation(still ? nil : .easeOut(duration: 0.2), value: buttonsGone)
        }
        .sensoryFeedback(.impact(weight: .medium, intensity: Haptics.strength), trigger: app.cart.itemCount) { _, _ in Haptics.enabled }
        .fullScreenCover(item: $photos) { start in
            PhotoSheet(product: product, index: $model.imageIndex, startFull: start == .zoom) { photos = nil }
                .environment(\.layoutDirection, l.layoutDirection)
                .buttonStyle(HapticDefaultStyle())
        }
        .task(id: product.isRefurbished ? "\(product.id)|\(l.current.rawValue)" : "") {
            guard product.isRefurbished else { return }
            refurbishedShelf = (try? await app.services.catalog.refurbished(first: 24, department: nil, language: l.current)) ?? []
        }
        .task(id: app.session.isSignedIn) {
            guard app.session.isSignedIn else {
                member = false
                area = nil
                return
            }
            member = (try? await app.services.api.call(API.myMembership))?.member ?? false
            area = ReferenceData.shared.governorate(id: (try? await app.services.account.profile())?.deliveryZoneId)
        }
        .task {
            // A screenshot's start (`-NetLetOpen photos:` or `zoom:`), taken once.
            guard let start = app.photoViewerStart else { return }
            app.photoViewerStart = nil
            photos = start
        }
    }

    private var variant: ProductVariant? { model.variant ?? product.leadVariant }

    /// The SKU and the department, said once each.
    private var facts: [String] {
        var said: [String] = []
        if let sku = variant?.sku, !sku.isEmpty {
            said.append(l.t("product.sku") + ": \u{2066}\(sku)\u{2069}")
        }
        if let type = product.productType, !type.isEmpty {
            said.append(l.t("product.category") + ": " + (ReferenceData.shared.department(named: type).map { l.t($0.label) } ?? type))
        }
        return said
    }

    // MARK: The card that decides the purchase

    private var buyBox: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let vendor = product.vendor, !vendor.isEmpty {
                FlowLayout(spacing: 8) {
                    if let slug = product.vendorSlug {
                        Button(l.t("browse.soldBy", ["name": vendor])) { app.push(.store(slug: slug)) }
                            .font(.inter(12, .bold))
                            .foregroundStyle(Brand.accentInk)
                            .buttonStyle(.tap)
                    } else {
                        Text(vendor).font(.inter(12, .bold)).foregroundStyle(Brand.muted)
                    }
                    StoreBadges(badges: product.vendorBadges)
                }
            }
            // The SKU and the department on one quiet line rather than two.
            if !facts.isEmpty {
                Text(facts.joined(separator: "  ·  "))
                    .font(.inter(13, .medium))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 10)
            }
            Text(product.title)
                .font(.inter(26, .heavy))
                .tracking(-0.5)
                .lineSpacing(4)
                .foregroundStyle(Brand.ink)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 8)
            if let rating = product.rating {
                HStack(spacing: 8) {
                    StarRow(value: rating.value, scaleMax: rating.scaleMax, size: 15)
                    Text(rating.value.formatted(.number.precision(.fractionLength(1))))
                        .font(.inter(14, .heavy))
                        .foregroundStyle(Brand.ink)
                    if let count = rating.count {
                        Text("(" + (count == 1 ? l.t("product.reviewOne") : l.t("product.reviews", ["count": "\(count)"])) + ")")
                            .font(.inter(14))
                            .foregroundStyle(Brand.muted)
                    }
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(rating.count.map { l.t("product.ratingAriaCount", ["value": "\(rating.value)", "max": "\(Int(rating.scaleMax))", "count": "\($0)"]) }
                    ?? l.t("product.ratingAria", ["value": "\(rating.value)", "max": "\(Int(rating.scaleMax))"]))
                .padding(.top, 12)
            }
            if product.isRefurbished {
                // A shop of its own: said plainly beside the name, the web's note.
                RefurbishedNote(text: l.t("refurbished.productNote"))
                    .padding(.top, 14)
            }
            if product.isExpress {
                HStack(spacing: 6) {
                    Image(systemName: "bolt.fill").font(.system(size: 12))
                    Text(l.t("product.expressTitle"))
                }
                .font(.inter(12, .bold))
                // Navy on the orange, the shop's rule: white is 3.08:1 there.
                .foregroundStyle(Brand.deepNavy)
                .padding(.horizontal, 12)
                .padding(.vertical, 4)
                .background(Capsule().fill(Brand.orange))
                .padding(.top, 16)
            }
            price.padding(.top, 20)
            priceNotes
            Rectangle().fill(Brand.navy.opacity(0.08)).frame(height: 1).padding(.vertical, 20)
            VStack(alignment: .leading, spacing: 8) {
                availability
                if variant?.preorder == nil {
                    DeliveryLine(speed: product.deliverySpeed, provider: product.deliveryProvider, area: area?.name(l.current))
                }
            }
            choices.padding(.top, 8)
            // The fitting beside the choosing: the size guide and seeing it on you.
            FlowLayout(spacing: 20) {
                if let chart = product.sizeChart {
                    SizeGuideButton(product: product, chart: chart) { size in
                        model.choose(size: size, axis: chart.axis, in: product)
                    }
                }
                TryOnButton(product: product)
            }
            .padding(.top, 8)
            if let addons = product.addons, !addons.isEmpty {
                AddonPicker(addons: addons, chosen: $model.addons).padding(.top, 16)
            }
            if let variant = model.variant ?? product.leadVariant {
                BundlesPanel(variantId: variant.id)
            }
            quantity.padding(.top, 20)
            buttons
                .padding(.top, 14)
                .background {
                    GeometryReader { proxy in
                        Color.clear.onChange(of: proxy.frame(in: .global).maxY < 120) { _, gone in buttonsGone = gone }
                    }
                }
            if let failure { FieldProblem(key: failure).padding(.top, 8) }
            if variant?.preorder != nil {
                Text(l.t("product.preorderNote"))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
                    .padding(.top, 12)
            }
            VStack(alignment: .leading, spacing: 12) {
                if let variant = model.variant, variant.availableForSale, variant.preorder == nil,
                   product.subscription != nil, app.features.isOn("subscriptions") {
                    SubscribePanel(product: product, variant: variant, quantity: model.quantity)
                }
                // Auto purchase (0095): this, ordered at an hour the shopper
                // chooses, once or repeating, paid their default way.
                if let variant = model.variant, variant.availableForSale, variant.preorder == nil, app.features.isOn("autoPurchase") {
                    AutoPurchasePanel(product: product, variant: variant, quantity: model.quantity)
                }
                FollowButton(product: product)
                FrequentProductButton(product: product, variant: model.variant ?? product.leadVariant, quantity: model.quantity)
                if let variant = model.variant ?? product.leadVariant {
                    PriceRequestPanel(variant: variant)
                }
                // A member of the affiliate programme shares from here and
                // earns on the sale (3.7); nobody else is shown it.
                if let code = app.memberCode {
                    ShareAndEarn(url: app.services.configuration.url(path: ReferralCode.productPath(handle: product.handle, code: code)))
                }
                if product.isExpress {
                    Label(l.t("product.expressNote"), systemImage: "checkmark.seal")
                        .font(.inter(12, .semibold))
                        .foregroundStyle(Brand.muted)
                        .frame(maxWidth: .infinity)
                        .multilineTextAlignment(.center)
                }
                // On a phone it follows everything that buys, the web's place for it.
                ProductAssistantPanel(product: product)
            }
            .padding(.top, 16)
            Rectangle().fill(Brand.navy.opacity(0.08)).frame(height: 1).padding(.vertical, 20)
            information
        }
        .padding(24)
        .frame(maxWidth: .infinity, alignment: .leading)
        // The shadow from the box's shape: round everything in the buy box it
        // was drawn off screen again on every frame of the page's scroll.
        .background(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .fill(Brand.surface)
                .shadow(color: Brand.shadow.opacity(0.05), radius: 16, x: 0, y: 8)
        )
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
    }

    /// How many the price is for: the bag's plain line once there is one,
    /// else the stepper's — the count Buy now says.
    private var priceCount: Int { bagLine?.quantity ?? model.quantity }

    /// The extras ticked, each priced per unit as the bag charges them.
    private var chosenExtras: [Money] {
        (product.addons ?? []).filter { model.addons.contains($0.id) }.map(\.price)
    }

    /// The total for the quantity chosen, and the price of one under it, on
    /// the owner's word (`QuantityPrice`, the web's `priceForQuantity`).
    private var quote: QuantityPrice? {
        guard let variant else { return nil }
        return QuantityPrice(price: variant.price, compareAt: variant.saving == nil ? nil : variant.compareAtPrice,
                             quantity: priceCount, extras: chosenExtras, measure: variant.measure)
    }

    @ViewBuilder
    private var price: some View {
        if let quote {
            QuantityPriceView(quote: quote, savingPercent: variant?.savingPercent)
        }
        // How the store lets its shoppers pay, on the owner's word (0093).
        PayWithLine(methods: product.payments).padding(.top, 6)
    }

    /// A member's own price, shown only to a member — a price somebody is told
    /// about and cannot have is not one to show them — and the price per kilo
    /// or litre of something sold by weight (`UnitPrice`).
    @ViewBuilder
    private var priceNotes: some View {
        if let variant {
            if member, let memberPrice = variant.memberPrice {
                let mine = QuantityPrice(price: memberPrice, quantity: priceCount, extras: chosenExtras)
                Label(mine.quantity > 1
                      ? l.t("membership.yourPriceFor", ["total": l.price(mine.total), "price": l.price(mine.unit)])
                      : l.t("membership.yourPrice", ["price": l.price(mine.total)]),
                      systemImage: "checkmark.seal.fill")
                    .font(.inter(13, .heavy))
                    .foregroundStyle(Brand.navy)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 4)
                    .background(Capsule().fill(Color(light: 0xE7EDF5, dark: 0x1A293D)))
                    .padding(.top, 8)
            }
            if let measure = variant.measure,
               let per = ListingRules.shared.unitPrice(variant.price, unit: measure.unit, step: measure.stepAmount) {
                Text(l.t("unit.perUnit", ["price": l.price(per.price), "unit": l.t("unit.\(per.unit)")]))
                    .font(.inter(14))
                    .foregroundStyle(Brand.muted)
                    .padding(.top, 4)
            }
        }
    }

    @ViewBuilder
    private var availability: some View {
        if let variant = model.variant {
            if !variant.availableForSale {
                Label(l.t("product.outOfStock"), systemImage: "xmark.circle").foregroundStyle(Color(light: 0xB3261E, dark: 0xE9A9A5))
                    .font(.inter(14, .bold))
            } else if let preorder = variant.preorder {
                // The release date is the promise; one already past is no date at all (`preorder.ts`).
                Label(preorder.releaseAt.map { l.t("product.preorderShips", ["date": OrderWording.day($0, language: l.current)]) } ?? l.t("product.preorderShipsUnknown"), systemImage: "clock")
                    .foregroundStyle(Brand.navy)
                    .font(.inter(14, .bold))
            } else {
                Label(l.t("product.inStock"), systemImage: "checkmark.circle").foregroundStyle(Brand.success)
                    .font(.inter(14, .bold))
            }
        } else if !product.isAvailable {
            Label(l.t("product.soldOut"), systemImage: "xmark.circle").foregroundStyle(Color(light: 0xB3261E, dark: 0xE9A9A5))
                .font(.inter(14, .bold))
        }
    }

    /// Options when they tell every variant apart, names otherwise, and
    /// nothing for a product with one variant (`choiceMode`).
    @ViewBuilder
    private var choices: some View {
        if product.variants.count > 1 {
            if model.choosesByOption(product) {
                ForEach(product.options, id: \.name) { option in
                    VStack(alignment: .leading, spacing: 8) {
                        (Text(option.name + ": ").font(.inter(14, .semibold)).foregroundColor(Brand.muted)
                            + Text(model.selection[option.name] ?? "").font(.inter(14, .bold)).foregroundColor(Brand.ink))
                        GlassGroup {
                            FlowLayout(spacing: 8) {
                                ForEach(option.values, id: \.self) { value in
                                    ChoiceChip(
                                        title: value,
                                        selected: model.selection[option.name] == value,
                                        available: model.isAvailable(option: option.name, value: value, in: product)
                                    ) {
                                        model.select(option: option.name, value: value, in: product)
                                    }
                                }
                            }
                        }
                    }
                    .padding(.top, 16)
                }
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    Text(l.t("product.chooseOption")).font(.inter(14, .semibold)).foregroundStyle(Brand.muted)
                    GlassGroup {
                        FlowLayout(spacing: 8) {
                            ForEach(product.variants) { variant in
                                ChoiceChip(title: variant.title, selected: model.variant?.id == variant.id, available: variant.availableForSale) {
                                    model.select(variant: variant)
                                }
                            }
                        }
                    }
                }
                .padding(.top, 16)
            }
        }
    }

    /// How many, and what the bag already holds of this option — the stepper
    /// is "how many more", and a 1 beside a bag of 5 read as the bag being wrong.
    @ViewBuilder
    private var quantity: some View {
        if let variant = model.variant, variant.availableForSale {
            // Every line of this option — plain, with extras, in a set — the web's count.
            let inBag = (app.cart.cart?.items ?? []).filter { $0.variantId == variant.id }.reduce(0) { $0 + $1.quantity }
            FlowLayout(spacing: 12) {
                Text(l.t("product.quantity") + ":").font(.inter(14, .semibold)).foregroundStyle(Brand.muted)
                    .frame(minHeight: 44)
                // What is left after what the bag holds of it, in any line
                // (`BagStock.room`): it offered the whole shelf over a bag
                // that already held most of it, and checkout then refused.
                let room = BagStock.room(variant.maxQuantity, inBag: inBag)
                // Once this option is in the bag as a plain line, the stepper
                // *is* that line, on the owner's word ("you cannot remove that
                // product when you tap on the − icon"): a press changes the bag
                // at once and the minus is the bin at one. Before that it is
                // "how many", a box to type into that stops at one.
                if let line = bagLine {
                    let lines = app.cart.cart?.items ?? [line]
                    QuantityStepper(quantity: line.quantity, maximum: BagStock.lineCeiling(line, in: lines), name: product.title, compact: true, typed: true) { next in
                        let app = self.app
                        let words = l.t("cart.updateFailed")
                        let language = self.l
                        Task {
                            // The bin at one and a typed zero ask first, on the owner's word.
                            if next == 0, !(await RemovalQuestion.cart(product.title, language)) { return }
                            if !(await app.cart.setQuantity(lineId: line.lineId, to: next)) {
                                Haptics.refused()
                                app.toast(words)
                            }
                        }
                    }
                } else {
                    QuantityStepper(quantity: min(model.quantity, room), maximum: room, name: product.title, compact: true, typed: true, removes: false) { next in
                        model.quantity = min(max(1, next), room)
                    }
                    .onChange(of: room, initial: true) { _, most in
                        if model.quantity > most { model.quantity = most }
                    }
                }
                if bagLine != nil {
                    Button {
                        app.select(.cart)
                    } label: {
                        Text(l.t("product.inYourCartNow"))
                            .font(.inter(13, .semibold))
                            .foregroundStyle(Brand.navy)
                            .underline()
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.tap)
                } else if inBag > 0 {
                    Button {
                        app.select(.cart)
                    } label: {
                        Text(inBag == 1 ? l.t("product.inYourCartOne") : l.t("product.inYourCartMany", ["count": "\(inBag)"]))
                            .font(.inter(13, .semibold))
                            .foregroundStyle(Brand.navy)
                            .underline()
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.tap)
                }
            }
        }
    }

    /// Add to cart and Buy now side by side, the preview's pair
    /// (`AddToCartStyle`, `BuyNowStyle`): one row of capsules a thumb's
    /// height, where two white buttons and a heart were stacked. The heart is
    /// on the photo's corner, as on the card.
    @ViewBuilder
    private var buttons: some View {
        if soldOut {
            // Two greyed buttons say nothing can be done; the reminder is the thing that can.
            StockReminderButton(product: product, style: .page)
        } else {
            pair
        }
    }

    /// Nothing of it can be bought, and none of it is in the bag.
    private var soldOut: Bool { !product.isAvailable && bagLine == nil }

    private var pair: some View {
        let ready = model.variant?.availableForSale == true || bagLine != nil
        return HStack(spacing: 10) {
            Button {
                Task { await add(openCheckout: false) }
            } label: {
                AddToCartLabel(title: addLabel, adding: model.adding, done: added)
                    .padding(.horizontal, 10)
                    .frame(maxWidth: .infinity, minHeight: 50)
            }
            .buttonStyle(AddToCartStyle(done: added))
            Button {
                Task { await add(openCheckout: true) }
            } label: {
                BuyNowLabel(title: buyLabel)
                    .padding(.horizontal, 10)
                    .frame(maxWidth: .infinity, minHeight: 50)
            }
            .buttonStyle(BuyNowStyle())
        }
        .disabled(!ready && model.variant != nil)
        .opacity(ready || model.variant == nil ? 1 : 0.5)
        .animation(still ? nil : .spring(duration: 0.3, bounce: 0.25), value: added)
    }

    /// The bag's plain line for the option chosen, when no extra is ticked —
    /// the line the stepper and the two buttons then speak for.
    private var bagLine: CartItem? {
        guard let variant = model.variant, model.addons.isEmpty else { return nil }
        return app.cart.cart?.plainLine(for: variant.id)
    }

    private var addLabel: String {
        if bagLine != nil { return l.t("product.viewCart") }
        if model.variant == nil && product.isAvailable { return l.t("product.chooseOption") }
        if model.variant?.preorder != nil { return model.quantity > 1 ? l.t("product.preorderCount", ["count": "\(model.quantity)"]) : l.t("product.preorderAction") }
        return l.t("product.addToCart")
    }

    private var buyLabel: String {
        let count = bagLine?.quantity ?? model.quantity
        return count > 1 ? l.t("product.buyNowCount", ["count": "\(count)"]) : l.t("product.buyNow")
    }

    /// The price and the same two buttons, over the tab bar once the page's
    /// own have gone up under the header (`StickyBuyBar`) — the same pair,
    /// a size smaller.
    ///
    /// **The buttons' words are never cut, on the owner's word** (a picture
    /// of the bar reading "Add…" and "Bu…"). The name and price beside them
    /// took an equal claim to the width, so a short name still squeezed both
    /// buttons. The buttons are laid out first now (`layoutPriority`) at
    /// their own width, with their icons while both fit whole and without on
    /// a phone too narrow for that (`ViewThatFits`); the price is never cut
    /// (`fixedSize`), and only the product's name gives way.
    private var stickyBar: some View {
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 0) {
                Text(product.title).font(.inter(12)).foregroundStyle(Brand.ink).lineLimit(1)
                if let quote {
                    Text(l.price(quote.total)).font(.inter(16, .heavy)).foregroundStyle(Brand.navy)
                        .lineLimit(1)
                        .fixedSize()
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Group {
                if soldOut {
                    StockReminderButton(product: product, style: .bar).fixedSize()
                } else {
                    ViewThatFits(in: .horizontal) {
                        stickyButtons(icons: true, inset: 14)
                        stickyButtons(icons: false, inset: 14)
                        stickyButtons(icons: false, inset: 10)
                    }
                    .disabled(model.variant?.availableForSale != true && bagLine == nil)
                }
            }
            .layoutPriority(1)
        }
        .animation(still ? nil : .spring(duration: 0.3, bounce: 0.25), value: added)
        .padding(.leading, 18)
        .padding(.trailing, 7)
        .padding(.vertical, 7)
        .background(GlassCapsule())
        .padding(.horizontal, 12)
        .padding(.bottom, 8)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("product.buyBar", ["name": product.title]))
    }

    /// The bar's pair at one width: with or without their icons, at an inset.
    private func stickyButtons(icons: Bool, inset: CGFloat) -> some View {
        HStack(spacing: 8) {
            Button {
                Task { await add(openCheckout: false) }
            } label: {
                AddToCartLabel(title: bagLine != nil ? l.t("product.viewCart") : l.t("product.addToCart"), adding: model.adding, done: added, iconSize: 13, icon: icons, holdsWidth: true)
                    .padding(.horizontal, inset)
                    .frame(minHeight: 42)
            }
            .buttonStyle(AddToCartStyle(done: added, size: 14))
            Button {
                Task { await add(openCheckout: true) }
            } label: {
                BuyNowLabel(title: buyLabel, iconSize: 12, icon: icons)
                    .padding(.horizontal, inset)
                    .frame(minHeight: 42)
            }
            .buttonStyle(BuyNowStyle(size: 14))
        }
    }

    // MARK: After the decision

    private var information: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(l.t("product.information")).font(.inter(17, .heavy)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
                .padding(.bottom, 8)
            section("specifications", symbol: "list.bullet.indent", title: l.t("product.specifications")) { specifications }
            section("shipping", symbol: "truck.box", title: l.t("product.shippingPolicy")) {
                VStack(alignment: .leading, spacing: 14) {
                    if product.isExpress { policyRow("bolt", "product.expressTitle", "shipping.express.body") }
                    policyRow("truck.box", "shipping.standard.title", "shipping.standard.body")
                    policyRow("tag", "shipping.charges.title", "shipping.charges.body")
                    policyRow("wallet.pass", "shipping.payment.title", "shipping.payment.body")
                }
            }
            section("warranty", symbol: "checkmark.shield", title: l.t("product.warrantyPolicy")) {
                VStack(alignment: .leading, spacing: 14) {
                    policyRow("checkmark.shield", l.t("warranty.seller.title"), product.warranty.map { l.t("warranty.seller.stated", ["value": $0]) } ?? l.t("warranty.seller.none"), translated: true)
                    policyRow("checkmark.shield", "shipping.protection.title", "shipping.protection.body")
                    policyRow("wrench.and.screwdriver", "warranty.claim.title", "warranty.claim.body")
                }
            }
            section("returns", symbol: "arrow.uturn.backward", title: l.t("product.returnsPolicy")) {
                VStack(alignment: .leading, spacing: 14) {
                    policyRow("arrow.uturn.backward", l.t("shipping.returns.title"), l.t("returns.window.body", ["days": "\(app.returnWindowDays)"]), translated: true)
                    policyRow("shippingbox", "returns.condition.title", "returns.condition.body")
                    policyRow("wallet.pass", "returns.refund.title", "returns.refund.body")
                }
            }
        }
    }

    /// One of the four, the WAI-ARIA disclosure the web draws on a phone.
    private func section<Content: View>(_ id: String, symbol: String, title: String, @ViewBuilder content: () -> Content) -> some View {
        let shown = open.contains(id)
        return VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(still ? nil : .easeOut(duration: 0.2)) {
                    if shown { open.remove(id) } else { open.insert(id) }
                }
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: symbol).font(.system(size: 15, weight: .semibold)).foregroundStyle(Brand.navy).frame(width: 22)
                    Text(title).font(.inter(15, .bold)).foregroundStyle(Brand.navy).frame(maxWidth: .infinity, alignment: .leading)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Brand.muted)
                        .rotationEffect(.degrees(shown ? 180 : 0))
                }
                .frame(minHeight: 52)
                .contentShape(Rectangle())
            }
            .buttonStyle(.tap)
            .accessibilityAddTraits(.isHeader)
            if shown {
                content()
                    .padding(.bottom, 16)
                    .transition(.opacity)
            }
        }
        .overlay(alignment: .bottom) { Rectangle().fill(Brand.cardLine).frame(height: 1) }
    }

    private func policyRow(_ symbol: String, _ title: String, _ body: String, translated: Bool = false) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: symbol)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 34, height: 34)
                .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.navy.opacity(0.08)))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Brand.navy.opacity(0.12), lineWidth: 1))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(translated ? title : l.t(title)).font(.inter(14, .bold)).foregroundStyle(Brand.ink)
                Text(translated ? body : l.t(body)).font(.inter(13)).lineSpacing(3).foregroundStyle(Brand.body)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    @ViewBuilder
    private var specifications: some View {
        let blocks = DescriptionBlock.parse(product.description)
        let specs = product.shownSpecifications(l.current)
        VStack(alignment: .leading, spacing: 12) {
            ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                switch block {
                case .paragraph(let text):
                    Text(text).font(.inter(14)).lineSpacing(6).foregroundStyle(Brand.body)
                        .fixedSize(horizontal: false, vertical: true)
                case .list(let items):
                    VStack(alignment: .leading, spacing: 4) {
                        ForEach(items, id: \.self) { item in
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text("•").foregroundStyle(Brand.navy.opacity(0.4))
                                Text(item).font(.inter(14)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                }
            }
            if specs.isEmpty {
                if blocks.isEmpty {
                    Text(l.t("product.noSpecs")).font(.inter(14)).foregroundStyle(Brand.muted)
                }
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(specs.enumerated()), id: \.offset) { index, row in
                        HStack(alignment: .firstTextBaseline, spacing: 12) {
                            Text(row.label).font(.inter(13)).foregroundStyle(Brand.muted)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Text(row.value).font(.inter(13, .semibold)).foregroundStyle(Brand.ink)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(index % 2 == 0 ? Brand.well : Brand.surface)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
            }
        }
    }

    // MARK: Related products

    @ViewBuilder
    private var related: some View {
        let others = relatedProducts
        if !others.isEmpty {
            VStack(alignment: .leading, spacing: 16) {
                Rectangle().fill(Brand.cardLine).frame(height: 1)
                    .padding(.bottom, 24)
                Text(l.t("product.relatedTitle")).shelfTitle()
                ProductGrid(products: others)
            }
            .padding(.top, 56)
        }
    }

    /// The same department or a shared tag (`Shared/commerce/related.ts`); the
    /// seller only breaks a tie, and nothing scoring nothing fills a place.
    private var relatedProducts: [Product] {
        let tags = Set(product.tags.map { $0.lowercased() })
        /* A refurbished product's are refurbished too: the two shops never mix. */
        let pool = product.isRefurbished ? refurbishedShelf : (app.shelf.catalogue.value ?? [])
        let scored: [(product: Product, score: Int, offset: Int)] = pool.enumerated().compactMap { offset, other in
            guard other.id != product.id else { return nil }
            var score = 0
            if let type = product.productType, !type.isEmpty, other.productType == type { score += 3 }
            score += Set(other.tags.map { $0.lowercased() }).intersection(tags).count * 2
            guard score > 0 else { return nil }
            if other.vendor == product.vendor { score += 1 }
            return (other, score, offset)
        }
        return scored.sorted { $0.score != $1.score ? $0.score > $1.score : $0.offset < $1.offset }.prefix(4).map { $0.product }
    }

    private func add(openCheckout: Bool) async {
        failure = nil
        guard model.variant != nil else {
            // Nothing chosen yet: the first button says so, and pressing it
            // shows where the choice is.
            failure = "product.chooseOption"
            return
        }
        // In the bag already as a plain line: Buy now goes straight to
        // checkout and Add to cart has become View cart.
        if bagLine != nil {
            if openCheckout { app.openCheckout(buying: model.variant?.id) } else { app.select(.cart) }
            return
        }
        // Buy now on an item already in the bag goes straight to checkout rather than adding it again.
        if openCheckout, let variant = model.variant, app.cart.quantity(of: variant.id) > 0 {
            app.openCheckout(buying: variant.id)
            return
        }
        // Buy now opens checkout at once on the bag drawn ahead, which waits
        // for the bag to settle before an order can be placed — the web's rule.
        if openCheckout {
            app.openCheckout(buying: model.variant?.id)
            if !(await model.add(to: app.cart, product: product)) {
                Haptics.refused()
                app.toast(l.t("cart.buyFailed"))
            }
            return
        }
        Haptics.succeeded()
        announce(l.t("cart.added", ["name": product.title]))
        added = true
        addedReset?.cancel()
        addedReset = Task {
            try? await Task.sleep(for: .seconds(1.6))
            guard !Task.isCancelled else { return }
            added = false
        }
        if !(await model.add(to: app.cart, product: product)) {
            Haptics.refused()
            addedReset?.cancel()
            added = false
            failure = "cart.addFailed"
        }
    }
}

/// The product page's white buttons: a white surface, a light navy rim, navy
/// words, shaded while a finger is down (`PURCHASE_TONE`).
struct PurchaseButtonStyle: ButtonStyle {
    var radius: CGFloat = 14
    var size: CGFloat = 15

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.inter(size, .bold))
            .foregroundStyle(Brand.navy)
            .liquidGlass(.clear, in: RoundedRectangle(cornerRadius: radius, style: .continuous), pressed: configuration.isPressed)
            .pressHaptic(configuration.isPressed, strength: Haptics.actionStrength)
    }
}

/// The seller's band said as a date to plan on — "Get it by Tue 13 Oct" —
/// counted in business days across the Kuwaiti weekend, and nothing at all
/// when the seller stated nothing (`DeliverySpeedLine`).
struct DeliveryLine: View {
    let speed: String?
    let provider: String?
    /// The shopper's governorate, when the account has one (`speed.getByTo`).
    var area: String? = nil
    @Environment(LanguageSettings.self) private var l

    /// Business days each band covers; made to order has none.
    static let windows: [String: ClosedRange<Int>] = ["same_day": 0...0, "next_day": 1...1, "two_to_four": 2...4, "up_to_week": 4...7]

    var body: some View {
        if speed != nil || provider != nil {
            VStack(alignment: .leading, spacing: 4) {
                if let speed, let window = Self.windows[speed] {
                    let date = day(Self.addBusinessDays(window.upperBound))
                    Text(area.map { l.t("speed.getByTo", ["date": date, "area": $0]) } ?? l.t("speed.getBy", ["date": date]))
                        .font(.inter(15, .bold))
                        .foregroundStyle(Brand.success)
                }
                FlowLayout(spacing: 8) {
                    Label(speed.map { l.t("speed.\($0)") } ?? l.t("product.shippedBy", ["name": provider ?? ""]), systemImage: "truck.box")
                        .font(.inter(13, .bold))
                        .foregroundStyle(Brand.navy)
                    if speed != nil, let provider {
                        Text(l.t("product.shippedBy", ["name": provider])).font(.inter(13)).foregroundStyle(Brand.muted)
                    }
                    if speed != nil {
                        Text(l.t("speed.bySeller")).font(.inter(12)).foregroundStyle(Brand.muted)
                    }
                }
            }
        }
    }

    private func day(_ date: Date) -> String { Self.shortDay(date, l.current) }

    /// "Tue 13 Oct", on Kuwait's calendar, in the page's language — the
    /// web's `shortDay`. It read "Tue, Oct 13" in English, the month first,
    /// and "ثلاثاء، 13 أكتوبر" in Arabic, the short weekday without its
    /// article; the Arabic weekday is the whole word, as the web's is.
    static func shortDay(_ date: Date, _ language: Language) -> String {
        KeptFormatters.date(date, key: "shortDay|\(language.rawValue)") {
            let formatter = DateFormatter()
            formatter.locale = language.dateLocale
            formatter.timeZone = kuwait
            formatter.setLocalizedDateFormatFromTemplate(language == .ar ? "EEEEdMMM" : "EEEdMMM")
            return formatter
        }
    }

    /// The slowest band among a parcel's lines, which is when it is complete
    /// (`slowestSpeed`); nil when no line's seller stated one.
    static func slowest(_ speeds: [String?]) -> String? {
        let order = ["same_day", "next_day", "two_to_four", "up_to_week", "made_to_order"]
        return speeds.compactMap { $0 }.filter { order.contains($0) }.max { order.firstIndex(of: $0)! < order.firstIndex(of: $1)! }
    }

    /// When a band says a parcel arrives — "Arrives Tue 13 Oct" or a range,
    /// counted from today across the Kuwaiti weekend (`arrivalFor`) — or the
    /// band's own words where it has no window.
    static func arrival(_ speed: String?, language: LanguageSettings, now: Date = Date()) -> String? {
        guard let speed else { return nil }
        guard let window = windows[speed] else { return language.t("speed.\(speed)") }
        let from = shortDay(addBusinessDays(window.lowerBound, from: now), language.current)
        let to = shortDay(addBusinessDays(window.upperBound, from: now), language.current)
        return from == to ? language.t("checkout.arrivesOne", ["date": to]) : language.t("checkout.arrives", ["from": from, "to": to])
    }

    static let kuwait = TimeZone(identifier: "Asia/Kuwait") ?? TimeZone(secondsFromGMT: 3 * 3600)!

    /// `days` business days from today in Kuwait, skipping Friday and Saturday;
    /// zero still moves off a weekend.
    static func addBusinessDays(_ days: Int, from now: Date = Date()) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = kuwait
        func weekend(_ date: Date) -> Bool {
            let weekday = calendar.component(.weekday, from: date)
            return weekday == 6 || weekday == 7
        }
        var date = calendar.startOfDay(for: now)
        while weekend(date) { date = calendar.date(byAdding: .day, value: 1, to: date) ?? date }
        var left = max(0, days)
        while left > 0 {
            date = calendar.date(byAdding: .day, value: 1, to: date) ?? date
            if !weekend(date) { left -= 1 }
        }
        return date
    }
}

extension Product {
    /// The seller's own warranty as they typed it (`merchantWarranty`).
    var warranty: String? {
        let row = attributes.first { $0.namespace != "reviews" && $0.key.lowercased().filter { !" _-".contains($0) } == "warranty" }
        let value = row?.value.trimmingCharacters(in: .whitespaces) ?? ""
        return value.isEmpty ? nil : value
    }
}

/// One option value, as a chip that says whether it is chosen and whether it can be bought.
struct ChoiceChip: View {
    let title: String
    let selected: Bool
    let available: Bool
    let choose: () -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        Button(action: choose) {
            Text(title)
                .font(.subheadline.weight(selected ? .bold : .regular))
                .strikethrough(!available)
                .foregroundStyle(selected ? .white : (available ? Brand.navy : Brand.muted))
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .glassChip(chosen: selected)
        }
        .buttonStyle(.tap)
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityValue(available ? "" : l.t("product.unavailable"))
    }
}

/// A seller's description, read as the web reads it (`descriptionBlocks`):
/// lines starting with -, • or * are a list, the rest are paragraphs.
enum DescriptionBlock: Equatable {
    case paragraph(String)
    case list([String])

    static func parse(_ text: String) -> [DescriptionBlock] {
        var blocks: [DescriptionBlock] = []
        var paragraph: [String] = []
        var list: [String] = []
        func flushParagraph() {
            if !paragraph.isEmpty { blocks.append(.paragraph(paragraph.joined(separator: " "))) }
            paragraph = []
        }
        func flushList() {
            if !list.isEmpty { blocks.append(.list(list)) }
            list = []
        }
        for raw in text.components(separatedBy: .newlines) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.isEmpty {
                flushParagraph()
                flushList()
            } else if let first = line.first, ["-", "•", "*"].contains(first) {
                flushParagraph()
                let item = line.dropFirst().trimmingCharacters(in: .whitespaces)
                if !item.isEmpty { list.append(item) }
            } else {
                flushList()
                paragraph.append(line)
            }
        }
        flushParagraph()
        flushList()
        return blocks
    }
}

/// "Share and earn points", under the product's buy buttons — the web's
/// `ShareAndEarn`, for a member of the affiliate programme only: the share
/// carries their code, so a sale through it earns them NetLet points.
private struct ShareAndEarn: View {
    let url: URL
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(spacing: 12) {
            PointsCoin(size: 34)
            VStack(alignment: .leading, spacing: 2) {
                Text(l.t("affiliate.shareAndEarn")).font(.inter(14, .bold)).foregroundStyle(Brand.navy)
                Text(l.t("affiliate.shareAndEarnHint")).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            ShareLink(item: url) {
                Label(l.t("affiliate.share"), systemImage: "square.and.arrow.up")
                    .font(.inter(13, .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .liquidGlass(.navy)
            }
            .simultaneousGesture(TapGesture().onEnded { Haptics.tap() })
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color(light: 0xFFF7F1, dark: 0x3D291A)))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color(light: 0xF4D7C4, dark: 0x564134), lineWidth: 1))
    }
}
