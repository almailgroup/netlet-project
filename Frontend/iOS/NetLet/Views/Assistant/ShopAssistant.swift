import SwiftUI

/// The button in the end corner of every shopping page that opens a
/// conversation with the shop — the web's `ShopAssistant`. Glass round a
/// navy mark and "Need help?" beside it, drawn only while the gateway is set
/// up and the assistant is switched on; a dot says an answer finished while
/// it was closed.
struct ShopAssistantButton: View {
    /// The product on screen, so the conversation starts about it.
    var product: Product?
    /// Folded to its mark while the tab bar is away, on the owner's word:
    /// "Need help?" goes out toward the screen's end edge — the right in
    /// English, the left in Arabic — and comes back on a scroll up.
    var folded = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        if app.assistantOn && !app.chatOpen {
            Button {
                app.openChat(about: product)
            } label: {
                // "Need help?" beside the mark, on the owner's word — the
                // web's button at every width, glass round a navy mark.
                HStack(spacing: 0) {
                    AssistantMark(size: 40)
                        .overlay(alignment: .topTrailing) {
                            if app.chatUnread { NoticeDot().offset(x: 2, y: -2) }
                        }
                    // The words' own box narrows as they leave and clips them,
                    // so they slide out under the pill's end rather than past it.
                    HStack(spacing: 0) {
                        if !folded {
                            Text(l.t("shopChat.needHelp"))
                                .font(.inter(15, .bold))
                                .foregroundStyle(Brand.navy)
                                .lineLimit(1)
                                .fixedSize()
                                .padding(.leading, 10)
                                .transition(.move(edge: .trailing).combined(with: .opacity))
                        }
                    }
                    .clipped()
                }
                .padding(5)
                .padding(.trailing, folded ? 0 : 11)
                .liquidGlass(.frost, lifted: true)
            }
            .buttonStyle(.action).pressFeels(.lift)
            .accessibilityLabel(l.t("shopChat.needHelpName") + (app.chatUnread ? ", " + l.t("shopChat.unread") : ""))
            .transition(.scale(scale: 0.8).combined(with: .opacity))
        }
    }
}

/// The conversation, as a sheet rising over the page — the web's phone
/// `ShopChatPanel`, in Liquid Glass on the owner's word: the sheet is the
/// header's frosted glass over the page (`presentationBackground`), so the
/// shop shows through it blurred, and every control on it is the system's
/// glass — the shopper's questions on navy glass, each answer on a plate of
/// bright glass, the starter cards, the box and the header's discs. Nothing
/// glass sits inside other system glass: the sheet's own surface is NetLet's
/// UIKit blur, and the send disc stands beside the box rather than in it.
///
/// It opens on a greeting by the shopper's own clock and first name, and the
/// questions to start from as four cards; after an answer, the row of the
/// questions it offered. The last question can be edited — put back in the
/// box, and asked in its place — and the latest answer asked again. It keeps
/// the conversation while the app runs; New chat empties it.
struct ShopChatSheet: View {
    @State private var draft = ""
    /// The shopper's question being edited: sending replaces it and what follows.
    @State private var editing: Int?
    @FocusState private var typing: Bool
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private var chat: ChatModel { app.shopChat }

    var body: some View {
        VStack(spacing: 0) {
            header
            Divider().opacity(0.5)
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if let product = chat.product { productChip(product) }
                        if chat.messages.isEmpty { welcome }
                        ForEach(chat.messages) { message in
                            row(message).id(message.id)
                        }
                        Color.clear.frame(height: 1).id("foot")
                    }
                    .padding(16)
                }
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: chat.last?.text) { proxy.scrollTo("foot", anchor: .bottom) }
                .onChange(of: chat.messages.count) { withAnimation { proxy.scrollTo("foot", anchor: .bottom) } }
                .onAppear { proxy.scrollTo("foot", anchor: .bottom) }
            }
            VStack(alignment: .leading, spacing: 10) {
                if !chat.busy {
                    if chat.messages.isEmpty {
                        starterCards
                    } else {
                        let offer = chat.offer(starters: starters.map { $0.text })
                        ChatSuggestionsRow(questions: offer.questions, label: l.t(offer.followUps ? "shopChat.followUps" : "shopChat.suggestions")) { question in
                            send(question)
                        }
                    }
                }
                if editing != nil { editingLine }
                ChatComposer(chat: chat, draft: $draft, placeholder: l.t("shopChat.placeholder"), label: l.t("shopChat.inputLabel"), focused: $typing) { text in
                    send(text)
                }
            }
            .padding(.horizontal, 12)
            .padding(.top, 10)
            .padding(.bottom, 10)
        }
        .environment(\.layoutDirection, l.layoutDirection)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground {
            GlassSurface(top: 0.7, foot: 0.7)
        }
        .onAppear { app.chatUnread = false }
        .felt(chat)
        .onDisappear { AnswerReader.shared.stop() }
        .onChange(of: chat.messages.map(\.id)) {
            // The question being edited went with the conversation it was in.
            if let editing, !chat.messages.contains(where: { $0.id == editing }) { self.editing = nil }
        }
    }

    private var header: some View {
        HStack(spacing: 10) {
            AssistantMark(size: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(l.t("shopChat.title")).font(.inter(16, .bold)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
                Text(l.t("shopChat.note")).font(.inter(12)).foregroundStyle(Color(light: 0x2B3A55, dark: 0xD0D4DA)).lineLimit(2)
            }
            Spacer(minLength: 8)
            if !chat.messages.isEmpty {
                GlassDisc(symbol: "arrow.counterclockwise", label: l.t("shopChat.newChat"), feel: .fresh) {
                    AnswerReader.shared.stop()
                    chat.reset()
                    draft = ""
                    editing = nil
                }
            }
            GlassDisc(symbol: "xmark", label: l.t("shopChat.close")) { app.chatOpen = false }
        }
        .padding(.horizontal, 16)
        .padding(.top, 18)
        .padding(.bottom, 10)
    }

    /// "Good evening, Noura" by the shopper's own clock, then how it helps.
    private var greeting: String {
        let part = ChatText.partOfDay(hour: Calendar.current.component(.hour, from: Date()))
        if let name = ChatText.greetingName(app.session.user?.name) {
            let key = part == "morning" ? "shopChat.goodMorning" : part == "afternoon" ? "shopChat.goodAfternoon" : "shopChat.goodEvening"
            return l.t(key, ["name": "\u{2068}\(name)\u{2069}"])
        }
        return l.t(part == "morning" ? "shopChat.goodMorningPlain" : part == "afternoon" ? "shopChat.goodAfternoonPlain" : "shopChat.goodEveningPlain")
    }

    private var welcome: some View {
        VStack(spacing: 6) {
            AssistantMark(size: 58)
                .padding(.bottom, 6)
            Text(greeting)
                .font(.inter(21, .bold))
                .foregroundStyle(Brand.navy)
                .multilineTextAlignment(.center)
                .accessibilityAddTraits(.isHeader)
            Text(l.t("shopChat.welcome")).font(.inter(16, .semibold)).foregroundStyle(Brand.navy)
            Text(l.t("shopChat.greeting"))
                .font(.inter(13))
                .foregroundStyle(Brand.body)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 2)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 24)
    }

    /// The four questions to start from, two by two, each with its picture.
    private var starterCards: some View {
        let cards = starters
        return GlassGroup {
            VStack(spacing: 8) {
                ForEach(0..<(cards.count + 1) / 2, id: \.self) { row in
                    HStack(alignment: .top, spacing: 8) {
                        starterCard(cards[row * 2])
                        if row * 2 + 1 < cards.count { starterCard(cards[row * 2 + 1]) } else { Color.clear.frame(maxWidth: .infinity) }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("shopChat.suggestions"))
    }

    private func starterCard(_ card: (text: String, symbol: String)) -> some View {
        Button {
            send(card.text)
        } label: {
            HStack(spacing: 10) {
                Image(systemName: card.symbol)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(Brand.navy)
                    .frame(width: 32, height: 32)
                    .background(Circle().fill(Brand.tint))
                    .accessibilityHidden(true)
                Text(card.text)
                    .font(.inter(13, .semibold))
                    .foregroundStyle(Brand.navy)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .padding(10)
            .frame(maxWidth: .infinity, minHeight: 58, maxHeight: .infinity, alignment: .leading)
            .liquidGlass(.bright, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.action).pressFeels(nil)
    }

    /// Editing the last question: said above the box, with Cancel.
    private var editingLine: some View {
        HStack(spacing: 8) {
            Image(systemName: "pencil").font(.system(size: 13, weight: .semibold)).foregroundStyle(Brand.navy).accessibilityHidden(true)
            Text(l.t("shopChat.editing")).font(.inter(13, .semibold)).foregroundStyle(Brand.navy)
            Spacer(minLength: 8)
            Button(l.t("common.cancel")) {
                withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) { editing = nil }
                draft = ""
            }
            .font(.inter(13, .bold))
            .foregroundStyle(Brand.navy)
            .buttonStyle(.tap)
            .frame(minHeight: 36)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 4)
        .liquidGlass(.bright, in: RoundedRectangle(cornerRadius: 14, style: .continuous), interactive: false)
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }

    private func productChip(_ product: ProductBrief) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "shippingbox").foregroundStyle(Brand.muted)
            Text(l.t("shopChat.aboutProduct")).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
            Text(product.title).font(.inter(13, .semibold)).foregroundStyle(Brand.ink).lineLimit(1)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .liquidGlass(.bright, interactive: false)
    }

    @ViewBuilder
    private func row(_ message: ChatModel.Message) -> some View {
        if message.fromShopper {
            VStack(alignment: .trailing, spacing: 6) {
                HStack {
                    Spacer(minLength: 40)
                    Text(message.text)
                        .font(.inter(15))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .liquidGlass(.navy, in: RoundedRectangle(cornerRadius: 20, style: .continuous), interactive: false)
                        .overlay {
                            if editing == message.id {
                                RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(Brand.orange, lineWidth: 2)
                            }
                        }
                        .accessibilityLabel(l.t("shopChat.you") + " " + message.text)
                }
                // The last question can be put back in the box and asked again, changed.
                if message.id == chat.messages.last(where: \.fromShopper)?.id && !chat.busy && editing == nil {
                    Button {
                        withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) { editing = message.id }
                        draft = message.text
                        typing = true
                    } label: {
                        Label(l.t("shopChat.edit"), systemImage: "pencil")
                            .font(.inter(12, .semibold))
                            .foregroundStyle(Brand.navy)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .liquidGlass(.bright)
                    }
                    .buttonStyle(.action).pressFeels(.lift)
                    .transition(.opacity)
                }
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
            .transition(.move(edge: .bottom).combined(with: .opacity))
        } else if !message.text.isEmpty || message.state == "streaming" || message.id == chat.failed?.id {
            let failed = message.id == chat.failed?.id
            HStack(alignment: .top, spacing: 8) {
                AssistantMark(size: 26)
                VStack(alignment: .leading, spacing: 8) {
                    if !message.text.isEmpty {
                        ChatAnswerView(
                            message: message,
                            note: "shopChat.generated",
                            onNavigate: { app.chatOpen = false },
                            onRegenerate: message.id == chat.last?.id && !chat.busy && message.state == "done" ? { chat.retry() } : nil
                        )
                    } else if message.state == "streaming" {
                        HStack(spacing: 10) {
                            TypingDots()
                            Text(l.t("shopChat.thinking")).font(.inter(13, .semibold)).foregroundStyle(Brand.body)
                        }
                        .padding(.vertical, 4)
                    }
                    if failed {
                        Text(l.t(GatewayRefusal(code: chat.error ?? "model_unavailable").messageKey))
                            .font(.inter(13))
                            .foregroundStyle(Brand.danger)
                        Button {
                            chat.retry()
                        } label: {
                            Label(l.t("shopChat.retry"), systemImage: "arrow.counterclockwise")
                                .font(.inter(13, .semibold))
                        }
                        .buttonStyle(SecondaryButtonStyle()).pressFeels(nil)
                    }
                }
                .padding(12)
                .modifier(AnswerPlate(failed: failed))
                .accessibilityElement(children: .contain)
                .accessibilityLabel(l.t("shopChat.them"))
            }
        }
    }

    /// Fitted to the page: a product, or anywhere — each with its picture.
    private var starters: [(text: String, symbol: String)] {
        if chat.product != nil {
            return [("shopChat.askProduct", "sparkles"), ("shopChat.askUse", "lightbulb"), ("shopChat.askCompare", "arrow.left.arrow.right"), ("shopChat.askDelivery", "shippingbox")]
                .map { (text: l.t($0.0), symbol: $0.1) }
        }
        return [("shopChat.askFind", "magnifyingglass"), ("shopChat.askDelivery", "shippingbox"), ("shopChat.askReturns", "arrow.uturn.backward"), ("shopChat.askPay", "creditcard")]
            .map { (text: l.t($0.0), symbol: $0.1) }
    }

    private func send(_ text: String) {
        guard !chat.busy else { return }
        let sent: Bool
        if let editing {
            sent = chat.resend(editing, text: text)
            if sent { self.editing = nil }
        } else {
            sent = chat.send(text)
        }
        if sent {
            draft = ""
            AnswerReader.shared.stop()
        }
    }
}

/// An answer's plate: bright glass, but a solid one under a failure, whose
/// Try again is glass of its own and must not sit on glass.
private struct AnswerPlate: ViewModifier {
    let failed: Bool

    func body(content: Content) -> some View {
        if failed {
            content.background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Brand.surface.opacity(0.94)))
        } else {
            content.liquidGlass(.bright, in: RoundedRectangle(cornerRadius: 18, style: .continuous), interactive: false)
        }
    }
}

/// The sheet's round header buttons, on glass of their own.
private struct GlassDisc: View {
    let symbol: String
    let label: String
    var feel: Haptic = .sidebarClosed
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 40, height: 40)
                .liquidGlass(.frost, in: Circle())
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(feel)
        .accessibilityLabel(label)
    }
}
