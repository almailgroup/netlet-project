#if DEBUG
import SwiftUI

/// Debug only: NetLet AI's answer at every moment, over the home page's own
/// picture (`-NetLetOpen answerProbe`) — thinking, being typed, looking on the
/// shelves, whole, and one that did not come — so the CI photographs the light,
/// the dot and the glass. The demo has no gateway, and its answers fail at once.
struct AnswerProbe: View {
    @Environment(LanguageSettings.self) private var l

    private var words: String {
        l.current == .ar
            ? "ابحث عن هذه الأمور:\n- بطارية تدوم 20 ساعة أو أكثر\n- إلغاء الضوضاء"
            : "Look for these:\n- A battery that lasts 20 hours or more\n- Noise cancelling"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 10) {
                ThinkingBall(size: 30)
                ThinkingWord(word: l.t("shopChat.thinking"), after: 0)
            }
            answer(.init(id: 1, fromShopper: false, text: words, state: "streaming"))
            HStack(spacing: 10) {
                ThinkingBall(size: 30, searching: true)
                ThinkingWord(word: l.t("shopChat.searching"), after: 0)
            }
            answer(.init(id: 2, fromShopper: false, text: words, state: "done"), again: true)
            answer(.init(id: 3, fromShopper: false, text: l.t("ai.error.contact"), state: "stopped"))
            Spacer(minLength: 0)
        }
        .padding(16)
        .padding(.top, 60)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background {
            GlassSurface(top: 0.7, foot: 0.7)
                .background {
                    LinearGradient(colors: [Brand.navyFill, Brand.orange, Brand.ground, Brand.navyFill], startPoint: .top, endPoint: .bottom)
                }
                .ignoresSafeArea()
        }
    }

    private func answer(_ message: ChatModel.Message, again: Bool = false) -> some View {
        var regenerate: (() -> Void)?
        if again { regenerate = {} }
        return HStack(alignment: .top, spacing: 8) {
            AssistantMark(size: 26)
            ChatAnswerView(message: message, onRegenerate: regenerate)
                .padding(12)
                .answerGlass()
        }
    }
}
#endif
