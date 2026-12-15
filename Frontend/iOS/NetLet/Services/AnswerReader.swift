import AVFoundation
import Observation

/// Reading an assistant's answer aloud on the phone's own voice — the web's
/// `useReadAloud`. iOS's voices live on the phone, so nothing is sent anywhere
/// to be spoken. One answer speaks at a time: starting one stops any other,
/// and closing the chat stops it (`stop`). It keeps an audio session of its
/// own (`usesApplicationAudioSession` off), so the chimes' ambient category —
/// which the Ring/Silent switch silences — never decides whether an answer
/// somebody asked to hear is heard.
@Observable
@MainActor
final class AnswerReader: NSObject {
    static let shared = AnswerReader()

    /// The message being read, by its id.
    private(set) var speaking: Int?
    @ObservationIgnored private let synthesizer = AVSpeechSynthesizer()
    /// The utterance now playing: a stopped one's "cancelled" arrives later
    /// and must not take the next answer's Stop away.
    @ObservationIgnored private var current: ObjectIdentifier?

    override private init() {
        super.init()
        synthesizer.usesApplicationAudioSession = false
        synthesizer.delegate = self
    }

    /// Reads `text` as message `id`, or stops it when it is the one reading.
    func toggle(_ id: Int, text: String, language: Language) {
        if speaking == id {
            stop()
            return
        }
        let words = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !words.isEmpty else { return }
        synthesizer.stopSpeaking(at: .immediate)
        let utterance = AVSpeechUtterance(string: words)
        utterance.voice = AVSpeechSynthesisVoice(language: language == .ar ? "ar-SA" : "en-US")
        current = ObjectIdentifier(utterance)
        speaking = id
        synthesizer.speak(utterance)
    }

    func stop() {
        current = nil
        speaking = nil
        synthesizer.stopSpeaking(at: .immediate)
    }

    fileprivate func ended(_ utterance: ObjectIdentifier) {
        guard utterance == current else { return }
        current = nil
        speaking = nil
    }
}

extension AnswerReader: AVSpeechSynthesizerDelegate {
    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        let ended = ObjectIdentifier(utterance)
        Task { @MainActor in self.ended(ended) }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        let ended = ObjectIdentifier(utterance)
        Task { @MainActor in self.ended(ended) }
    }
}
