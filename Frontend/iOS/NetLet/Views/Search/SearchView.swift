import SwiftUI

/// The header's search, opened: the field takes the keyboard and a sheet of
/// the header's glass grows down from it over the dimmed page — the web's
/// phone search sheet.
///
/// With nothing typed it offers what is true: a row of quick links — Today's
/// deals only while the home page draws them — this phone's recent searches as
/// chips, what is trending, and the departments as the home page's tiles.
/// While typing it asks the server once typing pauses and offers, in one row,
/// the stores that sell it, the same words inside a department and a brand the
/// words name, then up to six products with what each costs and was. The
/// keyboard's Search key opens the results page.
struct SearchOverlay: View {
    @State private var model: SearchViewModel?
    @Environment(AppModel.self) private var app

    var body: some View {
        if let model {
            SearchSheet(model: model)
        } else {
            Color.clear.onAppear {
                let made = SearchViewModel(catalog: app.services.catalog)
                // The shelves the home page holds answer the first letters at once.
                let shelf = app.shelf
                made.held = { (shelf.catalogue.value ?? []) + shelf.bestsellers }
                model = made
            }
        }
    }
}

private struct SearchSheet: View {
    @Bindable var model: SearchViewModel
    @FocusState private var focused: Bool
    @State private var dictation: Dictation
    @State private var photoOpen = false
    /// The sheet has grown out of the header: false for the first frame and
    /// again while it rolls back up on Close.
    @State private var unrolled = false
    /// The sheet is folding away; nothing more is pressed meanwhile.
    @State private var closing = false
    /// "Refine with NetLet AI" is asking the model about the words.
    @State private var refining = false
    /// Why the refined search did not come, said under its button.
    @State private var refineNote: String?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    init(model: SearchViewModel) {
        _model = Bindable(wrappedValue: model)
        // Made here, not as the property's initial value, for the main actor's sake.
        _dictation = State(initialValue: Dictation())
    }

    /// The field's row — what shows of the sheet before it unrolls and after
    /// it has rolled back up.
    private static let fieldRow: CGFloat = 64

    var body: some View {
        ZStack(alignment: .top) {
            // The page dimmed under the sheet, while it unrolls and rolls up;
            // a press on it puts the search away.
            Color(red: 6 / 255, green: 27 / 255, blue: 59 / 255).opacity(unrolled ? 0.35 : 0)
                .ignoresSafeArea()
                .onTapGesture { close() }
                .accessibilityHidden(true)
            VStack(spacing: 0) {
                field
                if dictation.listening || dictation.problem != nil {
                    Text(dictation.listening ? l.t("search.voiceListening") + " " + l.t("ios.voice.privacy") : l.t(Dictation.messageKey(dictation.problem ?? "")))
                        .font(.inter(12))
                        .foregroundStyle(dictation.listening ? Brand.body : Brand.danger)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 20)
                        .padding(.bottom, 6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityAddTraits(.updatesFrequently)
                        .transition(.opacity.combined(with: .move(edge: .top)))
                }
                ScrollView {
                    ZStack(alignment: .topLeading) {
                        if model.trimmed.isEmpty {
                            VStack(alignment: .leading, spacing: 0) { suggestions }
                                .transition(.opacity)
                        } else {
                            results.transition(.opacity)
                        }
                    }
                    .animation(still ? nil : .easeOut(duration: 0.18), value: model.trimmed.isEmpty)
                    .padding(.horizontal, 16)
                    .padding(.top, 4)
                    .padding(.bottom, 20)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .scrollDismissesKeyboard(.interactively)
                .frame(maxHeight: .infinity, alignment: .top)
            }
            .animation(still ? nil : .easeOut(duration: 0.2), value: dictation.listening || dictation.problem != nil)
            // **Connected to the keyboard, on the owner's word.** The words stop
            // at the keyboard's top, as every scroll does, but the glass runs on
            // down behind it to the foot of the screen: the sheet stopped 48
            // points short, and the gap showed the page — the home page's
            // footer and the assistant's button — between the two. The phone's
            // own keyboard sits on the glass now, one surface from the field
            // to the keys.
            .background {
                GlassSurface(top: 0.7, foot: 0.7, material: true)
                    .ignoresSafeArea()
            }
            // It grows down out of the header and folds back into it — the
            // web's sheet unrolling — by a clip that only ever reveals, never a
            // fade or a scale on the glass, which would wash its blur out.
            .clipShape(Unroll(progress: unrolled ? 1 : 0, closed: Self.fieldRow))
            .allowsHitTesting(!closing)
        }
        .onAppear {
            model.query = app.searchText
            model.language = l.current
            withAnimation(still ? nil : .spring(duration: 0.42, bounce: 0.1)) { unrolled = true }
            // Opened by the header's microphone or camera: straight to that.
            switch app.searchStart {
            case .voice?:
                dictation.start(language: l.current) { heard in model.query = heard }
            case .photo?:
                photoOpen = true
            case nil:
                focused = true
            }
            app.searchStart = nil
        }
        .onChange(of: dictation.listening) { _, listening in
            // What was heard is shown back in the field before anything is searched.
            if !listening { focused = true }
        }
        .sheet(isPresented: $photoOpen) {
            PhotoSearchSheet { words in
                model.query = words
                focused = true
            }
        }
        .onDisappear { dictation.cancel() }
        .onChange(of: model.query) { model.queryChanged() }
        .onChange(of: l.current) { _, language in
            model.language = language
            if !model.trimmed.isEmpty { Task { await model.run(model.trimmed) } }
        }
    }

    // MARK: The field

    /// The server is being asked about the words in the field.
    private var asking: Bool {
        !model.trimmed.isEmpty && model.answered != model.trimmed && model.result.error == nil
    }

    private var field: some View {
        HStack(spacing: 8) {
            HStack(spacing: 0) {
                TextField("", text: $model.query)
                    .font(.inter(16))
                    .foregroundStyle(Brand.navy)
                    .focused($focused)
                    .submitLabel(.search)
                    .onSubmit { submit(model.trimmed) }
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .padding(.horizontal, 12)
                    .accessibilityLabel(l.t("header.searchAria"))
                    // The empty field offers the shop's own examples in turn,
                    // as the header's does, until the first letter is typed.
                    .overlay(alignment: .leading) {
                        if model.query.isEmpty && !dictation.listening {
                            CyclingExample(examples: app.shelf.searchExamples(language: l))
                                .font(.inter(16))
                                .foregroundStyle(Brand.muted)
                                .padding(.horizontal, 12)
                                .allowsHitTesting(false)
                                .accessibilityHidden(true)
                        }
                    }
                trailingControls
                Button {
                    submit(model.trimmed)
                } label: {
                    SubmitDisc(asking: asking, still: still)
                }
                .buttonStyle(.tap).pressFeels(.lift).pressFeels(nil).pressFeels(nil)
                .accessibilityLabel(l.t("header.searchSubmit"))
                .padding(.leading, 6)
            }
            .padding(.leading, 8)
            .padding(.trailing, 4)
            .frame(height: 44)
            // The header's own bright glass, so the field does not change
            // under the words as the sheet grows out of it.
            .liquidGlass(.bright, interactive: false)
            // `.glass-field:focus-within`: a navy edge and a soft navy ring,
            // which grows in as the field takes the keyboard.
            .overlay(Capsule().strokeBorder(Brand.navy.opacity(focused ? 1 : 0), lineWidth: 1))
            .background(Capsule().stroke(Brand.navy.opacity(focused ? 0.12 : 0), lineWidth: focused ? 6 : 0))
            .animation(still ? nil : .easeOut(duration: 0.2), value: focused)
            Button(l.t("search.close")) { close() }
                .pressFeels(nil)
                .font(.inter(15, .semibold))
                .foregroundStyle(Brand.navy)
                .frame(minHeight: 44)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
    }

    /// Speaking or pointing is instead of typing, so the pair shares the
    /// clear button's place: on an empty field only. Each comes and goes with
    /// a small spring rather than a cut.
    @ViewBuilder
    private var trailingControls: some View {
        let voice = app.features.isOn("voiceSearch") && Dictation.isAvailable
        let photo = app.features.isOn("photoSearch") && app.photoSearchReady
        HStack(spacing: 0) {
            if model.query.isEmpty && !dictation.listening {
                if voice {
                    Button {
                        focused = false
                        dictation.start(language: l.current) { heard in model.query = heard }
                    } label: {
                        Image(systemName: "mic")
                            .font(.system(size: 17))
                            .foregroundStyle(Brand.muted)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.tap)
                    .accessibilityLabel(l.t("search.voice"))
                    .transition(.scale(scale: 0.5).combined(with: .opacity))
                }
                if photo {
                    Button {
                        focused = false
                        photoOpen = true
                    } label: {
                        Image(systemName: "camera")
                            .font(.system(size: 17))
                            .foregroundStyle(Brand.muted)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.tap)
                    .accessibilityLabel(l.t("search.photo"))
                    .transition(.scale(scale: 0.5).combined(with: .opacity))
                }
                if voice || photo {
                    // A hairline, so the pair reads as other ways in rather
                    // than two more things the search disc might mean.
                    Rectangle()
                        .fill(Brand.line)
                        .frame(width: 1, height: 20)
                        .padding(.horizontal, 2)
                        .accessibilityHidden(true)
                        .transition(.opacity)
                }
            }
            if dictation.listening {
                Button {
                    dictation.stop()
                } label: {
                    ListeningMic(still: still)
                }
                .buttonStyle(.tap).pressFeels(nil)
                .accessibilityLabel(l.t("shopChat.stopListening"))
                .transition(.scale(scale: 0.5).combined(with: .opacity))
            }
            if !model.query.isEmpty && !dictation.listening {
                Button {
                    model.query = ""
                    app.searchText = ""
                    focused = true
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(Brand.muted)
                        .frame(width: 28, height: 28)
                        .background(Circle().fill(Brand.surface))
                        .overlay(Circle().strokeBorder(Brand.line, lineWidth: 1))
                        .frame(width: 36, height: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.tap).pressFeels(.fresh)
                .accessibilityLabel(l.t("header.searchClear"))
                .transition(.scale(scale: 0.5).combined(with: .opacity))
            }
        }
        .animation(still ? nil : .spring(duration: 0.28, bounce: 0.25), value: model.query.isEmpty)
        .animation(still ? nil : .spring(duration: 0.28, bounce: 0.25), value: dictation.listening)
    }

    // MARK: Nothing typed yet

    /// In the order somebody reaches for them, the web's (`SearchStart`): the
    /// quick links, which were under five rows of departments; what this phone
    /// searched for; what is trending; then the departments, four to a row.
    @ViewBuilder
    private var suggestions: some View {
        sideways {
            if app.shelf.dealsDrawn {
                shortcut("tag", l.t("home.heroDeals")) { open(.deals) }
            }
            shortcut("sparkles", l.t("footer.newArrivals")) { open(.newest) }
            shortcut("storefront", l.t("stores.title")) { open(.stores) }
        }
        .padding(.top, 4)
        .rise(0, shown: unrolled)
        if !model.recent.isEmpty {
            HStack {
                heading(l.t("header.recentSearches"))
                Spacer()
                // Asks first, on the owner's word.
                Button(l.t("header.clearRecent")) {
                    Task {
                        guard await RemovalQuestion.ask(l, title: l.t("remove.recentTitle"), message: l.t("remove.recentBody"), confirm: l.t("header.clearRecent")) else { return }
                        model.clearRecent()
                    }
                }
                    .font(.inter(14, .bold))
                    .foregroundStyle(Brand.accentInk)
                    .frame(minHeight: 44)
                    .accessibilityLabel(l.t("header.clearRecentAria"))
            }
            .padding(.top, 8)
            .rise(1, shown: unrolled)
            FlowChips(items: Array(model.recent.prefix(6))) { submit($0) }
                .padding(.bottom, 4)
                .rise(2, shown: unrolled)
        }
        let trending = Array(app.shelf.trending.prefix(Self.trendingShown))
        if trending.count >= Self.trendingFloor {
            heading(l.t("rail.trending.title"))
                .padding(.top, 14)
                .padding(.bottom, 10)
                .rise(3, shown: unrolled)
            sideways {
                ForEach(trending) { product in trendingCard(product) }
            }
            .rise(4, shown: unrolled)
        }
        HStack {
            heading(l.t("header.shopByDepartment"))
            Spacer()
            Button(l.t("nav.allDepartments")) { open(.department(slug: nil)) }
                .font(.inter(14, .bold))
                .foregroundStyle(Brand.accentInk)
                .frame(minHeight: 44)
        }
        .padding(.top, 8)
        .rise(5, shown: unrolled)
        let departments = ReferenceData.shared.shopDepartments
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 76), spacing: 8)], spacing: 8) {
            ForEach(Array(departments.enumerated()), id: \.element.id) { index, department in
                tile(slug: department.slug, title: l.t(department.label)) {
                    open(.department(slug: department.slug))
                }
                .rise(6 + index, shown: unrolled)
            }
        }
    }

    /// How many trending products the row holds, and how few draw none
    /// (`TRENDING_SHOWN`, `TRENDING_FLOOR` on the web).
    private static let trendingShown = 8
    private static let trendingFloor = 3

    /// A row that runs to the screen's edges and scrolls sideways: what is cut
    /// at the edge says there is more.
    private func sideways<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 8) { content() }
                .padding(.horizontal, 16)
        }
        .padding(.horizontal, -16)
    }

    private func heading(_ text: String) -> some View {
        Text(text)
            .font(.inter(15, .heavy))
            .foregroundStyle(Brand.navy)
            .accessibilityAddTraits(.isHeader)
    }

    private func tile(slug: String, title: String, press: @escaping () -> Void) -> some View {
        Button(action: press) {
            VStack(spacing: 2) {
                DepartmentArt(slug: slug)
                    .aspectRatio(4.0 / 3.0, contentMode: .fit)
                Text(title)
                    .font(.inter(12, .bold))
                    .foregroundStyle(Brand.navy)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .minimumScaleFactor(0.85)
            }
            .padding(.horizontal, 4)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.surface.opacity(0.9)))
            .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 14))
        .accessibilityElement(children: .combine)
    }

    private func trendingCard(_ product: Product) -> some View {
        Button {
            openProduct(product)
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                photo(product, side: 116)
                Text(product.title)
                    .font(.inter(13, .medium))
                    .foregroundStyle(Brand.navy)
                    .lineLimit(2, reservesSpace: true)
                    .multilineTextAlignment(.leading)
                price(product)
            }
            .frame(width: 116, alignment: .leading)
            .padding(8)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface.opacity(0.9)))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 16))
        .accessibilityElement(children: .combine)
    }

    private func shortcut(_ symbol: String, _ label: String, press: @escaping () -> Void) -> some View {
        Button(action: press) {
            HStack(spacing: 8) {
                Image(systemName: symbol).font(.system(size: 14, weight: .semibold)).foregroundStyle(Brand.accentInk)
                Text(label).font(.inter(14, .bold)).foregroundStyle(Brand.navy).lineLimit(1)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(Capsule().fill(Brand.surface.opacity(0.9)))
            .contentShape(Capsule())
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 22))
    }

    /// A product's photo whole on white, as a card fits it.
    private func photo(_ product: Product, side: CGFloat) -> some View {
        RemoteImage(reference: product.images.first?.url, contentMode: .fit)
            .frame(width: side, height: side)
            .background(Brand.photo)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    /// What it costs, what it was and the saving, as a card says them — each
    /// piece whole, the was-price and the saving going to the next line where
    /// a narrow card has no room for them.
    private func price(_ product: Product) -> some View {
        let variant = product.variants.first(where: \.availableForSale) ?? product.variants.first
        let several = product.priceRange.max > product.priceRange.min
        let now = several ? product.priceRange.min : variant?.price ?? product.priceRange.min
        let onOffer = !several && variant?.saving != nil
        let was: Money? = onOffer ? variant?.compareAtPrice : nil
        let percent = variant?.savingPercent ?? 0
        return FlowLayout(spacing: 6) {
            Text(several ? l.t("browse.priceFrom", ["min": l.price(now)]) : l.price(now))
                .font(.inter(14, .bold))
                .foregroundStyle(Brand.navy)
                .fixedSize()
            if let was {
                Text(l.price(was))
                    .font(.inter(12))
                    .strikethrough()
                    .foregroundStyle(Brand.muted)
                    .fixedSize()
                    .accessibilityLabel(Text(verbatim: l.t("browse.onOffer") + ", " + l.price(was)))
                if percent > 0 {
                    SavingBadge(percent: percent).fixedSize()
                }
            }
        }
    }

    // MARK: While typing

    @ViewBuilder
    private var results: some View {
        let words = model.trimmed
        VStack(alignment: .leading, spacing: 8) {
            ways(words)
            if model.answered != words, let held = model.interim {
                // Products already in hand answer the words while the server is asked.
                ForEach(held.prefix(Self.suggestedProducts)) { product in
                    productRow(product)
                        .transition(.opacity.combined(with: .offset(y: 8)))
                }
                seeAll(words, count: nil)
            } else {
                answer(words)
            }
        }
        .padding(.top, 4)
        // Each answer's rows move into place rather than being swapped in a
        // frame: a row that stays slides to its new place, a new one rises.
        .animation(still ? nil : .snappy(duration: 0.24), value: shownIDs)
        // A note about other words says nothing about these.
        .onChange(of: words) { _, _ in refineNote = nil }
    }

    private static let suggestedProducts = 6

    /// The ways to narrow the words, one row that scrolls sideways over the
    /// products — one under another they pushed every product under the
    /// keyboard. The stores that sell what was found lead, on the owner's word
    /// ("when you search for something it would show the stores that sell it
    /// at the top"), in the server's order; then the departments the words
    /// name, the same words inside the departments that hold them, and a brand.
    @ViewBuilder
    private func ways(_ words: String) -> some View {
        let answered = model.answered == words ? model.result.value : nil
        let stores = Array((answered?.stores ?? []).prefix(Self.suggestedStores))
        let within = answered?.departments ?? []
        let named = namedDepartments(words)
        let brand = namedBrand(words)
        if !stores.isEmpty || !within.isEmpty || !named.isEmpty || brand != nil {
            sideways {
                ForEach(stores) { store in
                    way(store.name, line: l.t("search.kindStore") + " · " + l.productCount(store.matching ?? store.products)) {
                        open(.store(slug: store.slug))
                    } mark: {
                        StoreMark(name: store.name, logoUrl: store.logoUrl)
                            .scaleEffect(36.0 / 48.0)
                            .frame(width: 36, height: 36)
                    }
                }
                ForEach(named) { department in
                    way(l.t(department.label), line: l.t("search.kindDepartment")) {
                        open(.department(slug: department.slug))
                    } mark: {
                        DepartmentArt(slug: department.slug).frame(width: 36, height: 36)
                    }
                }
                ForEach(within, id: \.slug) { found in
                    if let department = ReferenceData.shared.department(slug: found.slug) {
                        way("\u{2068}\(words)\u{2069} " + l.t("search.inDepartment", ["department": l.t(department.label)]), line: l.productCount(found.count)) {
                            model.remember(words)
                            open(.search(query: words, department: department.slug))
                        } mark: {
                            DepartmentArt(slug: department.slug).frame(width: 36, height: 36)
                        }
                    }
                }
                if let brand {
                    way(brand.name, line: l.t("search.kindBrand")) {
                        open(.brand(name: brand.name))
                    } mark: {
                        symbolMark("tag")
                    }
                }
            }
        }
    }

    private func symbolMark(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(Brand.navy)
            .frame(width: 36, height: 36)
            .background(Circle().fill(Brand.tint))
    }

    private func way<Mark: View>(_ title: String, line: String, press: @escaping () -> Void, @ViewBuilder mark: () -> Mark) -> some View {
        let face = mark()
        return Button(action: press) {
            HStack(spacing: 8) {
                face
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: title).font(.inter(14, .bold)).foregroundStyle(Brand.navy).lineLimit(1)
                    Text(verbatim: line).font(.inter(12)).foregroundStyle(Brand.muted).lineLimit(1)
                }
            }
            .padding(.leading, 6)
            .padding(.trailing, 14)
            .frame(minHeight: 50)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface.opacity(0.9)))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 16))
        .accessibilityElement(children: .combine)
    }

    /// The products the rows show now, to animate between one answer and the next.
    private var shownIDs: [String] {
        if model.answered != model.trimmed, let held = model.interim { return held.prefix(Self.suggestedProducts).map(\.id) }
        return model.result.value?.products.prefix(Self.suggestedProducts).map(\.id) ?? []
    }

    /// The server's answer, or the last one while it is asked again.
    @ViewBuilder
    private func answer(_ words: String) -> some View {
        switch model.result {
        case .loaded(let found):
            if let corrected = found.correctedTo, !corrected.isEmpty {
                Text(l.t("search.showingFor", ["term": corrected]))
                    .font(.inter(13))
                    .foregroundStyle(Brand.body)
                    .padding(.vertical, 2)
            }
            ForEach(found.products.prefix(Self.suggestedProducts)) { product in
                productRow(product)
                    .transition(.opacity.combined(with: .offset(y: 8)))
            }
            if found.products.isEmpty {
                Text(l.t("header.noMatchYet"))
                    .font(.inter(14))
                    .foregroundStyle(Brand.body)
                    .padding(.vertical, 12)
            }
            seeAll(words, count: found.total)
            refine(words)
        case .failed:
            seeAll(words, count: nil)
            refine(words)
        case .idle, .loading:
            // The rows' own outline, breathing, rather than a spinner in a gap.
            SkeletonRows(still: still)
                .transition(.opacity)
        }
    }

    /// How many stores lead the suggestions (`SUGGESTED_STORES` on the web).
    private static let suggestedStores = 2

    private func namedDepartments(_ words: String) -> [Department] {
        let typed = words.lowercased()
        guard typed.count >= 2 else { return [] }
        return ReferenceData.shared.shopDepartments.filter { department in
            let names = [l.t(department.label), department.name, department.nameAr].map { $0.lowercased() }
            let stocked = (app.shelf.counts?[department.slug] ?? 1) > 0
            return stocked && names.contains { $0.hasPrefix(typed) || typed.hasPrefix($0) }
        }
    }

    private func namedBrand(_ words: String) -> BrandCount? {
        let typed = words.lowercased()
        guard typed.count >= 2 else { return nil }
        return app.shelf.brands.first { $0.name.lowercased().hasPrefix(typed) }
    }

    private func openProduct(_ product: Product) {
        // Opened over the page under the search: counted as a search's.
        app.viewSources.note("search")
        open(.product(handle: product.handle))
    }

    private func productRow(_ product: Product) -> some View {
        let department = ReferenceData.shared.department(named: product.productType)
        let sells = product.variants.contains(where: \.availableForSale)
        return Button {
            model.remember(model.trimmed)
            openProduct(product)
        } label: {
            HStack(spacing: 12) {
                photo(product, side: 64)
                VStack(alignment: .leading, spacing: 3) {
                    Text(highlighted(product.title, model.trimmed))
                        .font(.inter(14))
                        .foregroundStyle(Brand.navy)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    price(product)
                    if !sells {
                        Text(l.t("product.soldOut")).font(.inter(12, .bold)).foregroundStyle(Brand.danger)
                    } else if let department {
                        Text(l.t(department.label)).font(.inter(12)).foregroundStyle(Brand.muted).lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(8)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface.opacity(0.9)))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 16))
    }

    /// The words searched for, in bold — matched word by word, as the search matches.
    private func highlighted(_ title: String, _ words: String) -> AttributedString {
        var text = AttributedString(title)
        let terms = words.lowercased().split(whereSeparator: \.isWhitespace).map(String.init).filter { !$0.isEmpty }
        for term in terms {
            var searchRange = text.startIndex..<text.endIndex
            while let found = text[searchRange].range(of: term, options: [.caseInsensitive, .diacriticInsensitive]) {
                text[found].font = Font.inter(14, .bold)
                searchRange = found.upperBound..<text.endIndex
            }
        }
        return text
    }

    private func seeAll(_ words: String, count: Int?) -> some View {
        Button {
            submit(words)
        } label: {
            HStack(spacing: 6) {
                Text(count.map { l.t("header.seeAllCount", ["count": "\($0)", "query": words]) } ?? l.t("header.seeAllResults", ["query": words]))
                    .multilineTextAlignment(.center)
                Image(systemName: "chevron.forward").font(.system(size: 12, weight: .bold))
            }
            .font(.inter(14, .bold))
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .frame(maxWidth: .infinity, minHeight: 46)
            .background(Capsule().fill(Brand.navyFill))
            .contentShape(Capsule())
        }
        .buttonStyle(.tap).pressFeels(nil)
    }

    /// "Refine with NetLet AI", the web's quieter button under the results: a
    /// model's version of the words, as an option and never the default. It
    /// lands on the same results page; when it does not come the shopper is
    /// told so and the standard results stay. Drawn only while the shop's
    /// models are on (`ai.available`), so it is never a button that can only
    /// apologise.
    @ViewBuilder
    private func refine(_ words: String) -> some View {
        if words.count >= 2, app.ai?.chat == true || app.ai?.catalog == true {
            VStack(alignment: .leading, spacing: 6) {
                Button {
                    Task { await askRefined(words) }
                } label: {
                    HStack(spacing: 8) {
                        if refining {
                            ProgressView().controlSize(.small).tint(Brand.navy)
                        } else {
                            Image(systemName: "sparkles")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(Brand.accentInk)
                        }
                        Text(l.t(refining ? "header.refining" : "header.refineWithAi"))
                            .font(.inter(14, .semibold))
                            .foregroundStyle(Brand.navy)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .liquidGlass(.frost, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(.tap).pressFeels(.think)
                .disabled(refining)
                if let refineNote {
                    Text(l.t(refineNote))
                        .font(.inter(13))
                        .foregroundStyle(Brand.body)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.updatesFrequently)
                }
            }
            .padding(.top, 6)
        }
    }

    private func askRefined(_ words: String) async {
        guard !refining else { return }
        refining = true
        refineNote = nil
        defer { refining = false }
        // The shelf's own titles for the model to choose among: what this
        // search found, then what the app already holds.
        var titles: [String] = []
        for product in (model.result.value?.products ?? []) + model.held() where !titles.contains(product.title) {
            titles.append(String(product.title.prefix(160)))
            if titles.count == 24 { break }
        }
        guard !titles.isEmpty else {
            refineNote = "header.aiUnavailable"
            return
        }
        do {
            let answer = try await app.services.api.call(API.refineSearch, API.RefineInput(query: String(words.prefix(120)), catalogTitles: titles))
            let refined = answer.query.trimmingCharacters(in: .whitespacesAndNewlines)
            submit(refined.isEmpty ? words : refined)
        } catch {
            // The ceiling is the one refusal with words of its own.
            let said = APIError.from(error).serverMessage
            refineNote = said == "search.refineTooMany" ? "search.refineTooMany" : "header.aiUnavailable"
            announce(l.t(refineNote ?? "header.aiUnavailable"))
        }
    }

    // MARK: Going somewhere

    private func submit(_ words: String) {
        let trimmed = words.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        model.remember(trimmed)
        focused = false
        app.search(trimmed)
    }

    private func open(_ route: Route) {
        app.searchText = model.query
        focused = false
        app.searchOpen = false
        app.push(route)
    }

    /// Put away by Close or a press on the dim: the sheet rolls back up into
    /// the header as the keyboard goes down, and is gone once it has.
    private func close() {
        guard !closing else { return }
        Haptics.play(.sidebarClosed)
        app.searchText = model.query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "" : app.searchText
        focused = false
        dictation.cancel()
        guard !still else {
            app.searchOpen = false
            return
        }
        closing = true
        withAnimation(.easeIn(duration: Self.rollUp)) { unrolled = false }
        Task {
            try? await Task.sleep(for: .seconds(Self.rollUp))
            app.searchOpen = false
        }
    }

    private static let rollUp = 0.24
}

// MARK: - The sheet's motion

/// The sheet as far as it has unrolled: the field's row at nothing, the whole
/// screen at one — reaching up past the view's top behind the status bar and
/// down past its foot behind the keyboard, where the glass is drawn too. The
/// foot is rounded while it moves, so it reads as a sheet sliding down out of
/// the header rather than a curtain.
private struct Unroll: Shape {
    var progress: CGFloat
    /// What shows at nothing: the field's row.
    let closed: CGFloat

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let above: CGFloat = 200
        let below: CGFloat = 600
        let foot = closed + (rect.height + below - closed) * min(max(progress, 0), 1)
        let shape = UnevenRoundedRectangle(topLeadingRadius: 0, bottomLeadingRadius: 24, bottomTrailingRadius: 24, topTrailingRadius: 0, style: .continuous)
        return shape.path(in: CGRect(x: rect.minX, y: rect.minY - above, width: rect.width, height: foot + above))
    }
}

/// The search disc. While the server is asked about the words, a white arc
/// runs round its edge — the same answer the outline rows give below, at the
/// thumb.
private struct SubmitDisc: View {
    let asking: Bool
    let still: Bool

    var body: some View {
        ZStack {
            Circle().fill(Brand.navyFill)
            Image(systemName: "magnifyingglass")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
            if asking {
                TurningArc(still: still).transition(.opacity)
            }
        }
        .frame(width: 36, height: 36)
        .animation(.easeOut(duration: 0.15), value: asking)
    }
}

/// The arc itself, a view of its own so each time it appears it starts
/// turning afresh — a turn held by the disc would end where it last stopped.
private struct TurningArc: View {
    let still: Bool
    @State private var turning = false

    var body: some View {
        Circle()
            .trim(from: 0, to: 0.28)
            .stroke(Color.white.opacity(0.9), style: StrokeStyle(lineWidth: 2, lineCap: .round))
            .padding(3)
            .rotationEffect(.degrees(turning ? 360 : 0))
            .onAppear {
                withAnimation(.linear(duration: still ? 1.6 : 0.9).repeatForever(autoreverses: false)) { turning = true }
            }
    }
}

/// The microphone while it listens: filled, with a ring breathing out of it —
/// the web's breathing microphone. Still under Reduce Motion.
private struct ListeningMic: View {
    let still: Bool
    @State private var breathing = false

    var body: some View {
        ZStack {
            Circle()
                .fill(Brand.accentInk.opacity(0.35))
                .scaleEffect(breathing ? 1.45 : 1)
                .opacity(breathing ? 0 : 1)
            Circle().fill(Brand.accentInk)
            Image(systemName: "mic.fill")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
        }
        .frame(width: 32, height: 32)
        .frame(width: 36, height: 36)
        .onAppear {
            guard !still else { return }
            withAnimation(.easeOut(duration: 1.1).repeatForever(autoreverses: false)) { breathing = true }
        }
    }
}

/// Three rows shaped like the product rows, breathing, while the server is
/// asked and nothing in hand answers the words.
private struct SkeletonRows: View {
    let still: Bool
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(spacing: 4) {
            ForEach(0..<3, id: \.self) { index in
                HStack(spacing: 12) {
                    LoadingTint(still: still)
                        .frame(width: 64, height: 64)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    VStack(alignment: .leading, spacing: 8) {
                        RoundedRectangle(cornerRadius: 4).fill(Brand.tint).frame(height: 12).padding(.trailing, CGFloat(40 + index * 24))
                        RoundedRectangle(cornerRadius: 4).fill(Brand.tint).frame(width: 90, height: 10)
                    }
                    Spacer(minLength: 0)
                }
                .padding(8)
                .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.surface.opacity(0.85)))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(l.t("nav.loadingPage"))
    }
}

/// A press the eye sees as well as the finger: the shade every press here
/// gets, and the tile giving a little under the thumb and springing back —
/// the search sheet's tiles and rows, and the Categories tab's.
struct SpringPressStyle: PrimitiveButtonStyle {
    var cornerRadius: CGFloat = 14
    /// What the press feels like (`PressFillStyle.feel`).
    var feel: Haptic = .lift

    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: feel, look: SpringPressLook(cornerRadius: cornerRadius))
    }
}

struct SpringPressLook: ButtonStyle {
    var cornerRadius: CGFloat = 14
    @Environment(\.accessibilityReduceMotion) private var still

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .fill(Brand.navy.opacity(configuration.isPressed ? 0.06 : 0))
                    .allowsHitTesting(false)
            )
            .scaleEffect(configuration.isPressed && !still ? 0.96 : 1)
            .animation(still ? nil : .spring(duration: 0.22, bounce: 0.3), value: configuration.isPressed)
    }
}

private extension View {
    /// Rises into place as the sheet unrolls, one after another in `order`.
    func rise(_ order: Int, shown: Bool) -> some View {
        modifier(Rise(order: order, shown: shown))
    }
}

private struct Rise: ViewModifier {
    let order: Int
    let shown: Bool
    @Environment(\.accessibilityReduceMotion) private var still

    func body(content: Content) -> some View {
        content
            .opacity(shown || still ? 1 : 0)
            .offset(y: shown || still ? 0 : 14)
            .animation(still ? nil : .spring(duration: 0.4, bounce: 0.12).delay(shown ? 0.05 + Double(min(order, 12)) * 0.025 : 0), value: shown)
    }
}
