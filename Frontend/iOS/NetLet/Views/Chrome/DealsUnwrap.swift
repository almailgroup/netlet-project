import ImageIO
import SwiftUI
import UIKit

/// When a press on the Deals tab plays the unwrap, on the owner's word ("the
/// deals animation should only be played once, when app is opened and when
/// the user taps on it … and should play it again after 20 taps on deals").
/// The first press after the app is opened plays it, and then every twentieth
/// press after that — the 21st, the 41st — so it stays a treat and is never
/// the price of using the tab. It played on every press before. Half an hour
/// away from the app is the app opened again: a phone keeps an app in memory
/// for days, and somebody who comes back to it the next morning has opened it.
enum DealsUnwrapRule {
    /// How many presses there are from one unwrap to the next.
    static let every = 20
    /// How long away from the app counts as having left it.
    static let away: TimeInterval = 30 * 60

    /// Whether this press on Deals plays the unwrap: `press` counts them since
    /// the app was opened, from 1.
    static func plays(press: Int) -> Bool {
        press >= 1 && (press - 1) % every == 0
    }

    /// Whether coming back after this many seconds away starts the count again.
    static func opensAfresh(awayFor seconds: TimeInterval) -> Bool {
        seconds >= away
    }
}

/// Says when the app goes to the background and when it comes back, for the
/// count above; called once, as the app starts.
@MainActor
enum AppAway {
    private static var observers: [NSObjectProtocol] = []

    static func watch(left: @escaping @MainActor () -> Void, returned: @escaping @MainActor () -> Void) {
        guard observers.isEmpty else { return }
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { left() }
        })
        observers.append(center.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { returned() }
        })
    }
}

/// The Deals tab's own moment, on the owner's word: the page is wrapped like a
/// gift. A satin ribbon glides in already tied, a gold percent tag hanging from
/// its bow, as the page dims a little behind it; light passes over the satin;
/// one end is pulled, the bow slips open and the tag drops; the ribbon slides
/// away and the deals rise into place (`DealRise`). Two seconds.
///
/// It is a film, `deals-unwrap.clip`: a real ribbon, modelled and rendered in
/// 3D with a clear background, sixty frames a second (`DealsReel`). It was
/// drawn in code twice — a bag with confetti, then flat ribbons — and the owner
/// asked for the real thing. The film is a picture, so it is never mirrored on
/// the Arabic page, and it fills the screen whatever its shape, centred.
///
/// It is drawn over the whole app by the clock, so it lays nothing out and
/// re-renders no page, and **takes no touch**: the Deals page under it is
/// usable from the first frame. A press on the tab plays it — the first after
/// the app is opened, and every twentieth after that (`DealsUnwrapRule`) — and
/// the app's own moves to the tab never do. Reduce Motion plays nothing, sound
/// included, and VoiceOver is told nothing, since nothing it says has changed.
struct DealsUnwrap: View {
    @Environment(AppModel.self) private var app
    @Environment(\.accessibilityReduceMotion) private var still
    /// Which play is on screen; nil while there is none.
    @State private var playing: Int?

    var body: some View {
        ZStack {
            if let frozen = app.dealsUnwrapFrozen {
                // A screenshot's frame (`-NetLetOpen dealsUnwrap`).
                RibbonFilm(frozen: frozen, ended: {})
            } else if let playing {
                RibbonFilm(frozen: nil) {
                    // A second press began another: that one ends itself.
                    if self.playing == playing { self.playing = nil }
                }
                .id(playing)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .environment(\.layoutDirection, .leftToRight)
        .onChange(of: app.dealsUnwrap) { _, count in play(count) }
        .task {
            // The sound made ready once the app has settled, so the first
            // press starts it with the ribbon rather than a moment into it.
            try? await Task.sleep(for: .seconds(3))
            if !still { DealsChime.shared.prepare() }
        }
    }

    private func play(_ count: Int) {
        guard !still else { return }
        playing = count
        DealsChime.shared.play()
        // The ribbon glides in: a wave that comes and goes.
        Haptics.play(.scene)
        Task { @MainActor in
            // The bow gives: a hum into a tap, the tap on the chime.
            try? await Task.sleep(for: .milliseconds(Int((DealsFilm.opens - DealsFilm.givingLead) * 1000)))
            guard playing == count else { return }
            Haptics.play(.land)
        }
    }
}

/// When things happen in the film, in seconds since the press, and how the
/// page moves with it. Pure, so a test can ask.
enum DealsFilm {
    /// The bow slips open, on the sound's chime.
    static let opens = 1.415
    /// How long before that the vibration for it starts, so its tap lands on it.
    static let givingLead = 0.19
    /// The ribbon is off the screen.
    static let length = 2.0
    /// The deals begin to rise as the bow opens, each a little after the one above.
    static let rises = 1.42
    static let riseStep = 0.055
    static let riseTakes = 0.55
    /// A shelf waiting to rise: faint, a little lower and a little smaller.
    static let waitingOpacity = 0.32
    static let waitingDrop: CGFloat = 26
    static let waitingScale: CGFloat = 0.965

    /// How dark the page is behind the ribbon.
    static func dim(at time: Double) -> Double {
        0.17 * smooth(-0.02, 0.45, time) * (1 - smooth(1.35, 1.85, time))
    }

    /// How long until the shelf in this place starts to rise, or nil once its moment has gone.
    static func riseDelay(order: Int, since time: Double) -> Double? {
        let wait = rises + riseStep * Double(order) - time
        return time >= 0 && wait > 0 ? wait : nil
    }

    static func smooth(_ from: Double, _ to: Double, _ value: Double) -> Double {
        let x = min(1, max(0, (value - from) / (to - from)))
        return x * x * (3 - 2 * x)
    }
}

/// The film's file: every frame's two pictures, the ribbon and its soft shadow,
/// as WebP with a clear background, and where each sits in the frame. The
/// shadow is kept at a quarter of the size, being nothing but soft, and drawn
/// up to its box. "NLC1", then the rate, the size and the count, then a row per
/// picture (its box, where its bytes start and how many); Android reads the
/// same file (`DealsReel.kt`).
struct DealsClip: Sendable {
    struct Part: Equatable, Sendable {
        let box: CGRect
        let start: Int
        let length: Int
    }

    let rate: Double
    let size: CGSize
    /// Each frame's shadow and ribbon; nil where there is nothing to draw.
    let frames: [(shadow: Part?, ribbon: Part?)]
    private let bytes: Data

    static let shared = DealsClip(named: "deals-unwrap")

    init?(named name: String, in bundle: Bundle = .main) {
        guard let url = bundle.url(forResource: name, withExtension: "clip"), let data = try? Data(contentsOf: url, options: .mappedIfSafe) else { return nil }
        self.init(data)
    }

    init?(_ data: Data) {
        func word(_ at: Int) -> Int { Int(data[data.startIndex + at]) | Int(data[data.startIndex + at + 1]) << 8 }
        func long(_ at: Int) -> Int { word(at) | word(at + 2) << 16 }
        guard data.count > 12, data.prefix(4) == Data("NLC1".utf8) else { return nil }
        let count = word(10)
        guard count > 0, word(4) > 0, data.count >= 12 + count * 32 else { return nil }
        func part(_ at: Int) -> Part? {
            let length = long(at + 12)
            guard length > 0, long(at + 8) + length <= data.count else { return nil }
            return Part(box: CGRect(x: word(at), y: word(at + 2), width: word(at + 4), height: word(at + 6)), start: long(at + 8), length: length)
        }
        rate = Double(word(4))
        size = CGSize(width: word(6), height: word(8))
        frames = (0..<count).map { (shadow: part(12 + $0 * 32), ribbon: part(28 + $0 * 32)) }
        bytes = data
    }

    /// The frame showing this many seconds in.
    func index(at time: Double) -> Int { min(frames.count - 1, max(0, Int(time * rate))) }

    /// One picture, decoded here and now: called off the main thread.
    func picture(_ part: Part) -> CGImage? {
        let from = bytes.startIndex + part.start
        let options = [kCGImageSourceShouldCacheImmediately: true] as CFDictionary
        guard let source = CGImageSourceCreateWithData(bytes.subdata(in: from..<from + part.length) as CFData, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(source, 0, options)
    }

    /// Where the film sits on a screen of this size: filling it, centred.
    func placed(on screen: CGSize) -> (scale: CGFloat, origin: CGPoint) {
        let scale = max(screen.width / size.width, screen.height / size.height)
        return (scale, CGPoint(x: (screen.width - size.width * scale) / 2, y: (screen.height - size.height * scale) / 2))
    }
}

/// Frames decoded a little ahead of the clock, three at a time, off the main
/// thread. A phone that falls behind drops the frames whose moment has gone
/// rather than slowing the film down, and no more than a few are ever held.
final class DealsReel: @unchecked Sendable {
    struct Frame {
        let shadow: CGImage?
        let ribbon: CGImage?
    }

    static let ahead = 9
    private let clip: DealsClip
    private let lock = NSLock()
    private var ready: [Int: Frame] = [:]
    private var asked = 0
    private var now = 0
    private let workers: OperationQueue = {
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 3
        queue.qualityOfService = .userInteractive
        return queue
    }()

    init(_ clip: DealsClip) { self.clip = clip }

    /// The newest frame decoded for this moment, nil when there is nothing
    /// newer than what is on screen; and the ones coming up are asked for.
    func take(_ index: Int) -> Frame? {
        lock.lock()
        now = index
        let shown = ready.keys.filter { $0 <= index }.max()
        let frame = shown.flatMap { ready[$0] }
        if let shown { ready = ready.filter { $0.key > shown } }
        let last = min(clip.frames.count - 1, index + Self.ahead)
        let next = max(asked, index)
        asked = max(asked, last + 1)
        lock.unlock()
        if next <= last { for frame in next...last { decode(frame) } }
        return frame
    }

    private func decode(_ index: Int) {
        workers.addOperation { [weak self] in
            guard let self, self.wanted(index) else { return }
            let parts = self.clip.frames[index]
            let frame = Frame(shadow: parts.shadow.flatMap(self.clip.picture), ribbon: parts.ribbon.flatMap(self.clip.picture))
            self.lock.lock()
            if index >= self.now { self.ready[index] = frame }
            self.lock.unlock()
        }
    }

    private func wanted(_ index: Int) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return index >= now
    }

    func stop() { workers.cancelAllOperations() }
}

/// The film on screen: three layers — the page's dim, the shadow, the ribbon —
/// changed by the display's own clock, so no SwiftUI view is drawn for a frame.
private struct RibbonFilm: UIViewRepresentable {
    let frozen: Double?
    let ended: () -> Void

    func makeUIView(context: Context) -> RibbonFilmView { RibbonFilmView(frozen: frozen, ended: ended) }
    func updateUIView(_ view: RibbonFilmView, context: Context) {}
    static func dismantleUIView(_ view: RibbonFilmView, coordinator: ()) { view.stop() }
}

final class RibbonFilmView: UIView {
    private let clip = DealsClip.shared
    private let reel: DealsReel?
    private let ended: () -> Void
    private let frozen: Double?
    private let shade = CALayer()
    private let shadow = CALayer()
    private let ribbon = CALayer()
    private var link: CADisplayLink?
    private var began: CFTimeInterval?
    private var showing: Int?

    init(frozen: Double?, ended: @escaping () -> Void) {
        self.frozen = frozen
        self.ended = ended
        reel = DealsClip.shared.map { DealsReel($0) }
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        backgroundColor = .clear
        shade.backgroundColor = UIColor(red: 10 / 255, green: 31 / 255, blue: 69 / 255, alpha: 1).cgColor
        shade.opacity = 0
        for each in [shade, shadow, ribbon] { layer.addSublayer(each) }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("made in code") }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil, link == nil, let clip else { return }
        if let frozen {
            showing = clip.index(at: frozen)
            let parts = clip.frames[clip.index(at: frozen)]
            draw(DealsReel.Frame(shadow: parts.shadow.flatMap(clip.picture), ribbon: parts.ribbon.flatMap(clip.picture)), dim: DealsFilm.dim(at: frozen))
            return
        }
        let link = CADisplayLink(target: RibbonClock(self), selector: #selector(RibbonClock.tick(_:)))
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        still { place() }
    }

    fileprivate func tick(_ link: CADisplayLink) {
        guard let clip, let reel else { return finish() }
        let start = began ?? link.timestamp
        began = start
        let time = link.targetTimestamp - start
        guard time < DealsFilm.length else { return finish() }
        let index = clip.index(at: time)
        draw(reel.take(index), dim: DealsFilm.dim(at: time), index: index)
    }

    private func finish() {
        stop()
        ended()
    }

    func stop() {
        link?.invalidate()
        link = nil
        reel?.stop()
    }

    private func draw(_ frame: DealsReel.Frame?, dim: Double, index: Int? = nil) {
        still {
            shade.opacity = Float(dim)
            guard let frame else { return }
            if let index { showing = index }
            shadow.contents = frame.shadow
            ribbon.contents = frame.ribbon
            place()
        }
    }

    private func place() {
        shade.frame = bounds
        guard let clip, let showing, bounds.width > 0 else { return }
        let (scale, origin) = clip.placed(on: bounds.size)
        let parts = clip.frames[showing]
        for (layer, part) in [(shadow, parts.shadow), (ribbon, parts.ribbon)] {
            guard let box = part?.box else { continue }
            layer.frame = CGRect(x: origin.x + box.minX * scale, y: origin.y + box.minY * scale, width: box.width * scale, height: box.height * scale)
        }
    }

    /// A layer eases every change by itself; a film's frames are cuts.
    private func still(_ change: () -> Void) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        change()
        CATransaction.commit()
    }
}

/// The display's clock holds what it calls, so it calls this and not the view.
@MainActor
private final class RibbonClock: NSObject {
    private weak var view: RibbonFilmView?
    init(_ view: RibbonFilmView) { self.view = view }
    @objc func tick(_ link: CADisplayLink) {
        guard let view else { return link.invalidate() }
        view.tick(link)
    }
}

/// The unwrap's sound: `deals-unwrap.wav`, made for this film beat for beat — a
/// satin swish as the ribbon glides in, a soft pull as one end is drawn, and
/// one warm chime as the bow opens (`DealsFilm.opens`), which rings on over the
/// deals. Quieter than the one it replaced, on the owner's word. It plays in
/// the ambient category, so the Ring/Silent switch silences it and music keeps
/// playing, the launch chime's rule; it keeps its player, since the tab is
/// pressed again and again.
final class DealsChime {
    static let shared = DealsChime()
    private let sound = ChimePlayer("deals-unwrap", volume: 0.8)

    func prepare() { sound.prepare() }

    /// From its start each time: a second play starts the film again, and its
    /// sound with it.
    func play() { sound.play() }
}

/// A shelf of the Deals page waiting behind the ribbon and rising into place as
/// the bow opens, each a little after the one above: opacity, an offset and a
/// scale, so nothing in the page is laid out again. The page is often made by
/// the very press that plays the film, so a shelf asks as it appears as well as
/// when the count moves. Still under Reduce Motion, and on the app's own moves
/// to the tab, which play nothing.
struct DealRise: ViewModifier {
    let order: Int
    @Environment(AppModel.self) private var app
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var waiting = false

    func body(content: Content) -> some View {
        content
            .opacity(waiting ? DealsFilm.waitingOpacity : 1)
            .offset(y: waiting ? DealsFilm.waitingDrop : 0)
            .scaleEffect(waiting ? DealsFilm.waitingScale : 1)
            .onAppear(perform: rise)
            .onChange(of: app.dealsUnwrap) { _, _ in rise() }
    }

    private func rise() {
        guard !still, let began = app.dealsUnwrapAt, let wait = DealsFilm.riseDelay(order: order, since: Date().timeIntervalSince(began)) else { return }
        var cut = Transaction()
        cut.disablesAnimations = true
        withTransaction(cut) { waiting = true }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(wait))
            withAnimation(.timingCurve(0.3, 1, 0.6, 1, duration: DealsFilm.riseTakes)) { waiting = false }
        }
    }
}
