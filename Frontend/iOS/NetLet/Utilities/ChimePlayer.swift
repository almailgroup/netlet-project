import AVFoundation
import Foundation

/// One of the app's sounds (the opening's, the Deals ribbon's, an order
/// placed), made ready and played on a queue of its own, never on the main
/// thread.
///
/// Making an `AVAudioPlayer` sets the audio session's category, reads the file
/// and wakes the audio server, and the server can take its time: on a phone
/// busy coming up, and above all on a simulator with no sound device behind it.
/// The Deals sound was made ready on the main thread three seconds after every
/// launch; on GitHub's Mac a UI test's launch once stood still for ninety
/// seconds after its first frames, and that was the one call then that waits
/// on another process (not proven: the runner takes no spindump). Whatever the
/// server does, here it is a queue that waits and not the screen. Every sound
/// in the app goes through this (`swiftSounds.test.ts`).
final class ChimePlayer: @unchecked Sendable {
    private let resource: String
    private let volume: Float
    private let queue: DispatchQueue
    /// Touched only on `queue`.
    private var player: AVAudioPlayer?

    init(_ resource: String, volume: Float) {
        self.resource = resource
        self.volume = volume
        queue = DispatchQueue(label: "net.netlet.sound.\(resource)", qos: .userInitiated)
    }

    /// Made ready ahead, so a later play starts with its picture.
    func prepare() {
        queue.async { _ = self.ready() }
    }

    /// From its start. `fresh` waits while it is still playing rather than
    /// starting it again; `release` lets the player go half a second after the
    /// sound has run to its end, for a sound heard once.
    func play(fresh: Bool = false, release: Bool = false) {
        queue.async {
            guard let sound = self.ready() else { return }
            if fresh, sound.isPlaying { return }
            try? AVAudioSession.sharedInstance().setActive(true)
            sound.currentTime = 0
            sound.play()
            guard release else { return }
            self.queue.asyncAfter(deadline: .now() + sound.duration + 0.5) {
                guard self.player === sound else { return }
                sound.stop()
                self.player = nil
            }
        }
    }

    /// The player, made once. Called on `queue` alone.
    private func ready() -> AVAudioPlayer? {
        if let player { return player }
        guard let url = Bundle.main.url(forResource: resource, withExtension: "wav") else { return nil }
        let started = Date()
        // Silent with the phone's switch, and mixed under whatever else is
        // playing.
        try? AVAudioSession.sharedInstance().setCategory(.ambient, options: [.mixWithOthers])
        guard let sound = try? AVAudioPlayer(contentsOf: url) else { return nil }
        sound.volume = volume
        sound.prepareToPlay()
        player = sound
        // A UI test's trace says how long the audio server took.
        ScrollTrace.note("sound \(resource) ready in \(Int(Date().timeIntervalSince(started) * 1000))ms")
        return sound
    }
}
