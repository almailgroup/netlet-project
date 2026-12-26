import SwiftUI
import UIKit

/// The assistant's mark: a navy disc with sparkles, the web's `Mark`.
struct AssistantMark: View {
    var size: CGFloat = 40

    var body: some View {
        Image(systemName: "sparkles")
            .font(.system(size: size * 0.42, weight: .semibold))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(Circle().fill(Brand.navyFill))
            .accessibilityHidden(true)
    }
}

/// One answer, the web's `ChatAnswer`: its words as paragraphs and lists,
/// the searches it suggests as NetLet's own shelves, a line saying it came
/// from a model, and its actions — Read aloud (`AnswerReader`, the phone's
/// own voice), Share (the share sheet), Copy, and on the latest answer of a
/// chat that can ask again, Try another answer (`onRegenerate`).
struct ChatAnswerView: View {
    let message: ChatModel.Message
    var note = "shopChat.generated"
    /// Following anything out of an answer; the shop chat puts itself away.
    var onNavigate: (() -> Void)?
    /// Ask the same question again for another answer; given for the latest answer alone.
    var onRegenerate: (() -> Void)?
    @State private var copied = false
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still
    /// Computed rather than stored: Swift 5 mode reads a stored property's
    /// initial value off the main actor this reader belongs to.
    private var reader: AnswerReader { .shared }

    var body: some View {
        let streaming = message.state == "streaming"
        let pieces = ChatText.pieces(message.text, streaming: streaming)
        let searches = pieces.compactMap { piece -> String? in
            if case .search(let term) = piece { return term }
            return nil
        }
        let words = pieces.compactMap { piece -> String? in
            if case .text(let text) = piece { return text }
            return nil
        }.joined(separator: "\n\n")
        let blocks = DescriptionBlock.parse(words)
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(blocks.enumerated()), id: \.offset) { at, block in
                let writing = streaming && at == blocks.count - 1
                switch block {
                case .paragraph(let text):
                    WrittenText(text: text, writing: writing)
                case .list(let items):
                    VStack(alignment: .leading, spacing: 4) {
                        ForEach(Array(items.enumerated()), id: \.offset) { row, item in
                            HStack(alignment: .firstTextBaseline, spacing: 6) {
                                Text("•").foregroundStyle(Brand.body)
                                WrittenText(text: item, writing: writing && row == items.count - 1)
                            }
                        }
                    }
                }
            }
            if streaming && blocks.isEmpty {
                WrittenText(text: "", writing: true)
            }
            if !searches.isEmpty && !streaming {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(searches, id: \.self) { term in ChatSearchShelf(term: term, onNavigate: onNavigate) }
                }
                .accessibilityElement(children: .contain)
                .accessibilityLabel(l.t("assistant.searchesLabel"))
                .transition(after)
            }
            if message.state == "blocked" {
                Text(l.t("assistant.blocked")).font(.inter(13)).foregroundStyle(Brand.body)
            }
            if message.state == "stopped" {
                Text(l.t("assistant.stopped")).font(.inter(13)).foregroundStyle(Brand.body)
            }
            if !streaming {
                HStack(spacing: 8) {
                    Text(l.t(note)).font(.inter(12)).foregroundStyle(Brand.body)
                    Spacer(minLength: 0)
                    if !words.isEmpty { actions(words) }
                }
                .transition(after)
            }
        }
        // The shelves and the presses come up once the last letter is down.
        .animation(still ? nil : .easeOut(duration: 0.35), value: streaming)
        .environment(\.layoutDirection, l.layoutDirection)
    }

    private var after: AnyTransition { .opacity.combined(with: .offset(y: 8)) }

    /// Read aloud, Share, Copy and Try another answer, each a disc of glass.
    private func actions(_ words: String) -> some View {
        let reading = reader.speaking == message.id
        return GlassGroup {
            HStack(spacing: 4) {
                Button {
                    reader.toggle(message.id, text: ChatText.spokenAnswer(message.text), language: l.current)
                } label: {
                    AnswerDisc(symbol: reading ? "stop.fill" : "speaker.wave.2", on: reading)
                }
                .buttonStyle(.tap)
                .accessibilityLabel(l.t(reading ? "shopChat.stopReading" : "shopChat.readAloud"))
                .accessibilityAddTraits(reading ? .isSelected : [])
                ShareLink(item: words) {
                    AnswerDisc(symbol: "square.and.arrow.up")
                }
                .buttonStyle(.tap)
                .accessibilityLabel(l.t("shopChat.share"))
                Button {
                    Clipboard.copy(words)
                    copied = true
                    Task {
                        try? await Task.sleep(for: .seconds(1.6))
                        copied = false
                    }
                } label: {
                    AnswerDisc(symbol: copied ? "checkmark" : "doc.on.doc")
                }
                .buttonStyle(.tap).pressFeels(nil)
                .accessibilityLabel(l.t(copied ? "shopChat.copied" : "shopChat.copy"))
                if let onRegenerate {
                    Button {
                        reader.stop()
                        onRegenerate()
                    } label: {
                        AnswerDisc(symbol: "arrow.triangle.2.circlepath")
                    }
                    .buttonStyle(.tap).pressFeels(nil)
                    .accessibilityLabel(l.t("shopChat.regenerate"))
                }
            }
        }
    }
}

/// One of an answer's actions: a small disc of Liquid Glass, navy while it is on.
private struct AnswerDisc: View {
    let symbol: String
    var on = false

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(on ? Color.white : Brand.navy)
            .frame(width: 34, height: 34)
            .liquidGlass(on ? .navy : .clear, in: Circle())
            .frame(height: 40)
            .contentShape(Rectangle())
    }
}

/// A search the answer suggested, as NetLet's own shelf: its first four
/// products at the catalogue's own prices, and See all. A model naming a
/// product could name one NetLet does not sell; the search shows what is on
/// the shelf at what it costs.
struct ChatSearchShelf: View {
    let term: String
    var onNavigate: (() -> Void)?
    @State private var products: [Product]?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Button {
                    follow(.search(query: term))
                } label: {
                    Label(term, systemImage: "magnifyingglass")
                        .font(.inter(14, .semibold))
                        .foregroundStyle(Brand.navy)
                        .lineLimit(1)
                }
                .buttonStyle(.tap).pressFeels(nil)
                Spacer()
                if products?.isEmpty == false {
                    Button(l.t("shopChat.seeAll")) { follow(.search(query: term)) }
                        .font(.inter(13, .semibold))
                        .foregroundStyle(Brand.accentInk)
                        .buttonStyle(.tap).pressFeels(nil)
                }
            }
            if let products {
                if !products.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(products, id: \.id) { product in ShelfCard(product: product, follow: follow) }
                        }
                    }
                }
            } else {
                HStack(spacing: 10) {
                    ThinkingBall(size: 26, searching: true)
                    ThinkingWord(word: l.t("shopChat.searching"), after: 0.15)
                }
                .frame(maxWidth: .infinity, minHeight: 60, alignment: .leading)
                .accessibilityElement(children: .combine)
            }
        }
        .padding(10)
        .answerGlass(radius: 16)
        .task(id: term) {
            products = (try? await app.services.api.call(API.search, .init(q: term, locale: l.current.rawValue, limit: 4)))?.products ?? []
        }
    }

    private func follow(_ route: Route) {
        onNavigate?()
        app.open(route)
    }
}

/// One product on an answer's shelf, with the card's plain Add on its photo
/// when there is nothing to choose.
private struct ShelfCard: View {
    let product: Product
    let follow: (Route) -> Void
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button {
                app.viewSources.note("other")
                follow(.product(handle: product.handle))
            } label: {
                VStack(alignment: .leading, spacing: 4) {
                    Color.clear
                        .frame(width: 120, height: 120)
                        .overlay { RemoteImage(reference: product.images.first?.url) }
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    Text(product.title).font(.inter(12, .semibold)).foregroundStyle(Brand.ink).lineLimit(2).frame(width: 120, alignment: .leading)
                    Text(l.price(product.priceRange.min)).font(.inter(12, .bold)).foregroundStyle(Brand.navy)
                }
            }
            .buttonStyle(.tap).pressFeels(.lift)
        }
        .overlay(alignment: .topTrailing) { addDisc }
    }

    @ViewBuilder
    private var addDisc: some View {
        if product.variants.count == 1, let variant = product.variants.first, variant.availableForSale {
            let count = app.cart.quantity(of: variant.id)
            Button {
                announce(l.t("cart.added", ["name": product.title]))
                Task {
                    if !(await app.cart.add(variantId: variant.id, product: product)) {
                        Haptics.refused()
                        app.toast(l.t("cart.addFailed"))
                    }
                }
            } label: {
                Group {
                    if count > 0 {
                        Text(count > 99 ? "99+" : "\(count)").font(.inter(12, .bold)).foregroundStyle(.white)
                    } else {
                        Image(systemName: "plus").font(.system(size: 13, weight: .bold)).foregroundStyle(Brand.navy)
                    }
                }
                .frame(width: 30, height: 30)
                .background(Circle().fill(count > 0 ? Brand.navyFill : Brand.surface))
                .overlay(Circle().strokeBorder(Brand.line, lineWidth: count > 0 ? 0 : 1))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.action).pressFeels(.attach)
            .accessibilityLabel(l.t("card.addName", ["name": product.title]) + (count > 0 ? " · " + l.t("card.inCart", ["count": "\(count)"]) : ""))
        }
    }
}

/// The questions to ask, one row above the box in both chats — wrapped, so
/// none is ever cut at an edge (`ChatSuggestions`).
struct ChatSuggestionsRow: View {
    let questions: [String]
    let label: String
    let onAsk: (String) -> Void

    var body: some View {
        if !questions.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text(label).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
                GlassGroup {
                    FlowLayout(spacing: 6) {
                        ForEach(questions, id: \.self) { question in
                            Button {
                                onAsk(question)
                            } label: {
                                Text(question)
                                    .font(.inter(13, .medium))
                                    .foregroundStyle(Brand.navy)
                                    .multilineTextAlignment(.leading)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 8)
                                    .liquidGlass(.bright, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                            }
                            .buttonStyle(.tap).pressFeels(nil)
                        }
                    }
                }
            }
            .accessibilityElement(children: .contain)
            .accessibilityLabel(label)
        }
    }
}

/// The box a question is typed into — or spoken into, where speech is on —
/// with Send, or Stop while an answer comes. A draft carrying contact details
/// or too long is said above it and not sent.
struct ChatComposer: View {
    let chat: ChatModel
    @Binding var draft: String
    let placeholder: String
    let label: String
    var focused: FocusState<Bool>.Binding
    /// The only field on its screen, so the keyboard's own Done stands aside
    /// for as long as the screen is up rather than while this box is in use.
    let alone: Bool
    let send: (String) -> Void
    @State private var dictation: Dictation
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    init(chat: ChatModel, draft: Binding<String>, placeholder: String, label: String, focused: FocusState<Bool>.Binding, alone: Bool = false, send: @escaping (String) -> Void) {
        self.chat = chat
        _draft = draft
        self.placeholder = placeholder
        self.label = label
        self.focused = focused
        self.alone = alone
        self.send = send
        // Made here rather than as the property's initial value, which Swift 5
        // mode evaluates outside the main actor this object belongs to.
        _dictation = State(initialValue: Dictation())
    }

    var body: some View {
        let rules = ReferenceData.shared.rules.aiRules
        let problem = ChatModel.draftProblem(draft)
        VStack(alignment: .leading, spacing: 8) {
            let said = noteLine(problem)
            if said != nil || focused.wrappedValue {
                HStack(alignment: .bottom, spacing: 8) {
                    if let said {
                        Text(said)
                            .font(.inter(12))
                            .foregroundStyle(problem == "contact_details" || problem == "too_large" || chat.error != nil ? Brand.danger : Brand.body)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityAddTraits(.updatesFrequently)
                    }
                    if focused.wrappedValue {
                        Spacer(minLength: 0)
                        KeyboardDone { focused.wrappedValue = false }
                    }
                }
            }
            // The box as a capsule of bright glass and the send disc of navy
            // glass beside it, drawn together (`GlassGroup`) — never one glass
            // inside the other, which the system draws as glass on glass.
            GlassGroup {
                HStack(alignment: .bottom, spacing: 8) {
                    HStack(alignment: .bottom, spacing: 6) {
                        TextField(dictation.listening ? l.t("search.voiceListening") : placeholder, text: $draft, axis: .vertical)
                            .lineLimit(1...5)
                            .font(.inter(16))
                            .focused(focused)
                            .submitLabel(.send)
                            .onSubmit { send(draft) }
                            .onChange(of: draft) {
                                if chat.error != nil && chat.failed == nil { chat.dismissError() }
                            }
                            .padding(.vertical, 10)
                            .accessibilityLabel(label)
                        if draft.count >= rules.maxChatText - 200 {
                            Text("\(draft.count)/\(rules.maxChatText)").font(.inter(11)).foregroundStyle(Brand.muted).environment(\.layoutDirection, .leftToRight)
                                .padding(.bottom, 12)
                        }
                        if app.features.isOn("voiceSearch") && Dictation.isAvailable && !chat.busy {
                            Button {
                                if dictation.listening {
                                    dictation.stop()
                                } else {
                                    let before = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                                    dictation.start(language: l.current) { heard in draft = before.isEmpty ? heard : before + " " + heard }
                                }
                            } label: {
                                Image(systemName: dictation.listening ? "mic.fill" : "mic")
                                    .font(.system(size: 16, weight: .semibold))
                                    .foregroundStyle(dictation.listening ? Color.white : Brand.navy)
                                    .frame(width: 36, height: 36)
                                    .background(Circle().fill(dictation.listening ? Brand.navyFill : Color.clear))
                            }
                            .buttonStyle(.tap).pressFeels(nil)
                            .accessibilityLabel(l.t(dictation.listening ? "shopChat.stopListening" : "shopChat.speak"))
                            .padding(.bottom, 4)
                        }
                    }
                    .padding(.leading, 16)
                    .padding(.trailing, 6)
                    .frame(minHeight: 46)
                    .liquidGlass(.bright, in: RoundedRectangle(cornerRadius: 23, style: .continuous), interactive: false)
                    if chat.busy {
                        Button(action: chat.stop) {
                            Image(systemName: "stop.fill")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 46, height: 46)
                                .liquidGlass(.navy, in: Circle())
                                .overlay { ThinkingRing(size: 54) }
                        }
                        .buttonStyle(.tap).pressFeels(nil)
                        .accessibilityLabel(l.t("assistant.stop"))
                    } else {
                        Button {
                            send(draft)
                        } label: {
                            Image(systemName: "paperplane.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(.white)
                                .frame(width: 46, height: 46)
                                .liquidGlass(.navy, in: Circle(), enabled: problem == nil)
                                .flipsForRightToLeftLayoutDirection(true)
                        }
                        .buttonStyle(.action).pressFeels(nil)
                        .disabled(problem != nil)
                        .accessibilityLabel(l.t("shopChat.send"))
                    }
                }
            }
        }
        .onChange(of: focused.wrappedValue) { _, typing in
            if !alone { KeyboardBar.standAside(typing) }
        }
        .onAppear { if alone { KeyboardBar.standAside(true) } }
        .onDisappear {
            dictation.cancel()
            KeyboardBar.standAside(false)
        }
    }

    private func noteLine(_ problem: String?) -> String? {
        if problem == "contact_details" { return l.t("ai.error.contact") }
        if problem == "too_large" { return l.t("ai.error.tooLarge") }
        if let error = chat.error, chat.failed == nil { return l.t(GatewayRefusal(code: error).messageKey) }
        if dictation.listening { return l.t("search.voiceListening") + " " + l.t("ios.voice.privacy") }
        if let trouble = dictation.problem { return l.t(Dictation.messageKey(trouble)) }
        return nil
    }
}

/// Done, for a conversation's box: directly above Send, on the owner's word
/// ("move the done button on top of send"), where the bar over every other
/// keyboard put it in a row of its own between the box and the keys.
struct KeyboardDone: View {
    let action: () -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        Button(action: action) {
            Label(l.t("ios.keyboard.done"), systemImage: "checkmark")
                .font(.inter(14, .bold))
                .foregroundStyle(Brand.navy)
                .padding(.horizontal, 14)
                .frame(minHeight: 36)
                .liquidGlass(.bright)
                .contentShape(Rectangle())
        }
        .buttonStyle(.tap)
        .fixedSize()
    }
}

/// Tells a conversation when it is on screen, so its thinking and its ticks are
/// felt only while they can be seen (`ChatFeel.shown`).
private struct FeltConversation: ViewModifier {
    let chat: ChatModel?
    @State private var here = false

    func body(content: Content) -> some View {
        content
            .onAppear { here = true; chat?.feel.shown = true }
            .onDisappear { here = false; chat?.feel.shown = false }
            // A page's own conversation is made as the page appears.
            .onChange(of: chat == nil) { chat?.feel.shown = here }
    }
}

extension View {
    func felt(_ chat: ChatModel?) -> some View { modifier(FeltConversation(chat: chat)) }
}
