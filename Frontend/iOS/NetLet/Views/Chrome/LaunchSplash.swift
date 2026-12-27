import AVFoundation
import SwiftUI

/// The app opening, on the owner's word ("make the opening intro animation
/// better, don't add glow … a zoom into the logo as it reveals the app
/// itself"), with the new logo on the owner's later word ("remove the old
/// logo completely and keep the new logo"): the launch white, the logo —
/// the navy name under its orange roof — springing into place, and then the
/// shop seen *through* the roof as it rushes at the viewer. The roof is a
/// window onto the app, and it grows until the window is the screen.
///
/// One clock, three beats, nothing that glows:
/// - **0.00** — the launch screen's own white (`LaunchBackground`), so nothing
///   changes where the system hands over, and the logo springs up into its
///   place, a little past its size and back, with a small wooden knock.
/// - **0.30** — it lands: a rounder wooden knock and a light tap together.
/// - **0.62** — a breath in (the logo draws back a touch, as something does
///   before it moves), then the zoom: the letters and the orange fade out as
///   the roof grows, so the roof's shape is a window and the shop is in it,
///   and it grows into the apex — where the two bars of the roof meet — by an
///   even share of its size a frame, a little faster toward the end
///   (`LaunchMotion`), until the screen is all window at 1.46. The shop
///   settles from a little large to its own size behind it.
///
/// **The logo is the owner's file and the window is drawn** (`LogoMark`): the
/// roof's own geometry in the logo picture's pixels — two bars at forty-five
/// degrees and a navy dot near each foot, fitted to the file so the two lie
/// one on the other — so the window is as sharp at a hundred times its size
/// as at its own. The curtain is one path — the screen with the roof cut out
/// of it, even-odd — so growing it is redrawing a few curves a frame, never a
/// mask over the whole screen — and the system draws those frames, not the app
/// (`LaunchZoom`).
///
/// **The sound is `launch-chime.wav`, made for this animation, on the owner's
/// word** ("add a sound effect for the opening"), beat for beat with the
/// clock above: a small wooden knock as the logo springs up, a rounder one as
/// it lands at 0.30s (the haptic tap's instant), then the whoosh through the
/// zoom, rising and widening as the roof rushes at the viewer and letting go
/// softly as the shop appears. The knocks are the owner's choice, on recorded
/// instruments, in place of a computed bell; the whoosh is the one it always
/// had ("don't remove the swoop sound").
/// **Nothing follows the whoosh, on the owner's word**: a chord as the shop
/// appeared and a pad ringing on under the home page were taken off ("remove
/// the second ding … like a continuous stretching sound"). `LaunchChime`
/// holds the player rather than the splash, which leaves as the shop appears
/// and would take the whoosh's end with it.
/// It plays in the `.ambient` category, so
/// the silent switch silences it — Apple's rule for a sound nobody needs — and
/// somebody's music keeps playing under it.
///
/// A cold launch only: coming back from the background finds the app where it
/// was. The shop loads underneath the whole time, so the wait is the
/// animation rather than added to it. Under Reduce Motion the logo fades in
/// and the curtain fades away, with the same sound. The UI tests and the
/// screenshots open straight onto their screen (`NetLetApp`).
struct LaunchSplash: View {
    /// The zoom has begun: the shop behind settles to its own size with it.
    let revealing: () -> Void
    let done: () -> Void
    @Environment(\.accessibilityReduceMotion) private var still

    /// The logo is on screen, under Reduce Motion.
    @State private var shown = false
    /// The roof is a window onto the shop rather than the logo.
    @State private var open = false
    /// Reduce Motion's way out: the curtain fades.
    @State private var gone = false

    /// Where the sound's landing is, and so where the logo's is.
    static let landing: Duration = .seconds(LaunchMotion.landing)
    /// The logo's width at rest.
    static let width: CGFloat = 230

    var body: some View {
        ZStack {
            if still {
                Color.white
                logo
                    .frame(width: Self.width, height: Self.width * LogoMark.size.height / LogoMark.size.width)
                    .opacity(shown ? 1 : 0)
            } else {
                LaunchZoom()
            }
        }
        .task { await play() }
        .opacity(gone ? 0 : 1)
        .ignoresSafeArea()
        .allowsHitTesting(!open && !gone)
        .accessibilityHidden(true)
    }

    @ViewBuilder private var logo: some View {
        if let image = WebAssets.logo {
            Image(uiImage: image)
                .resizable()
                .interpolation(.high)
        } else {
            BrandLogoMark(height: Self.width / BrandLogo.aspect)
        }
    }

    private func play() async {
        LaunchChime.shared.play()
        if still {
            withAnimation(.easeOut(duration: 0.35)) { shown = true }
            try? await Task.sleep(for: Self.landing)
            Haptics.tap()
            try? await Task.sleep(for: .milliseconds(600))
            revealing()
            withAnimation(.easeOut(duration: 0.35)) { gone = true }
            try? await Task.sleep(for: .milliseconds(380))
            done()
            return
        }
        // The picture runs by itself (`LaunchZoom`); this is what is felt and
        // what the shop is told, at the same moments.
        try? await Task.sleep(for: Self.landing)
        Haptics.tap()
        try? await Task.sleep(for: .seconds(LaunchMotion.opens - LaunchMotion.landing))
        open = true
        // The wave swells as the roof rushes in, and lets go as the shop shows.
        Haptics.play(.scene)
        revealing()
        try? await Task.sleep(for: .seconds(LaunchMotion.zoomLasts + 0.03))
        done()
    }
}

/// Where the logo is at any moment of the opening, as a pure function of the
/// seconds since it began. Android's `LaunchMotion` holds the same numbers.
///
/// **The zoom grows by the same share of its size from frame to frame, a
/// little faster toward the end**, on the owner's word ("increase the frames
/// of the swoop animation"). A window that ends a hundred and twenty times its
/// size on an ordinary ease stands still for a third of the time and then
/// crosses the screen in a few frames; grown by shares, every frame of it is
/// one the eye can use.
enum LaunchMotion {
    static let landing = 0.30
    /// The breath in before it moves.
    static let breath = 0.62
    /// The roof becomes a window.
    static let opens = 0.78
    static let zoomLasts = 0.68
    static let ends = opens + zoomLasts
    /// How small the breath draws it, and where the zoom starts.
    static let drawnBack = 0.9

    /// The logo's scale: 1 is its size at rest, `cover` all window.
    static func zoom(at time: Double, cover: Double) -> Double {
        if time <= 0 { return 0.7 }
        if time < breath { return 0.7 + 0.3 * spring(time) }
        if time < opens {
            let from = 0.7 + 0.3 * spring(breath)
            let p = (time - breath) / (opens - breath)
            return from + (drawnBack - from) * p * p * (3 - 2 * p)
        }
        let p = min(1, (time - opens) / zoomLasts)
        return drawnBack * pow(cover / drawnBack, pow(p, 1.25))
    }

    /// How much of the logo's own picture shows: in as it springs up, out as
    /// its letters and orange give way to the window.
    static func face(at time: Double) -> Double {
        if time < opens { return min(1, max(0, time / 0.16)) }
        return max(0, 1 - (time - opens) / 0.14)
    }

    /// Up into its place, a little past its size and back: SwiftUI's spring of
    /// response 0.42 and damping 0.66, written out.
    private static func spring(_ time: Double) -> Double {
        let natural = 2 * Double.pi / 0.42
        let damping = 0.66
        let turning = natural * (1 - damping * damping).squareRoot()
        let settled = exp(-damping * natural * time)
        return 1 - settled * (cos(turning * time) + damping * natural / turning * sin(turning * time))
    }
}

/// The opening's picture, handed to Core Animation whole as it is laid out.
///
/// **It runs in the system's own drawing process and not in the app's**, which
/// is what keeps its frames: the shop is being loaded and laid out behind it
/// in the same second and a half, and an animation the app draws loses a frame
/// for every moment its main thread is busy. It asks for up to 120 frames a
/// second (`CADisableMinimumFrameDurationOnPhone` allows it).
///
/// Four layers: the white with the roof cut out of it, a white plug that fills
/// the cut until the roof opens, the roof's two navy dots, and the logo.
private struct LaunchZoom: UIViewRepresentable {
    func makeUIView(context: Context) -> LaunchZoomView { LaunchZoomView() }
    func updateUIView(_ view: LaunchZoomView, context: Context) {}
}

final class LaunchZoomView: UIView {
    private let curtain = CAShapeLayer()
    private let plug = CALayer()
    private let dots = CAShapeLayer()
    private let logo = CALayer()
    /// When the opening began, and the size it was laid out for: a view given
    /// its full size a moment late is laid out again without starting over.
    private var began: CFTimeInterval?
    private var laidOutFor: CGSize = .zero

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        backgroundColor = .clear
        curtain.fillRule = .evenOdd
        curtain.fillColor = UIColor.white.cgColor
        plug.backgroundColor = UIColor.white.cgColor
        dots.fillColor = UIColor(LogoMark.navy).cgColor
        logo.contents = WebAssets.logo?.cgImage
        logo.minificationFilter = .trilinear
        for part in [curtain, plug, dots, logo] { layer.addSublayer(part) }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { nil }

    override func layoutSubviews() {
        super.layoutSubviews()
        guard bounds.width > 0, bounds.height > 0, bounds.size != laidOutFor else { return }
        laidOutFor = bounds.size
        let start = began ?? layer.convertTime(CACurrentMediaTime(), from: nil)
        began = start
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        run(from: start)
        CATransaction.commit()
    }

    private func run(from start: CFTimeInterval) {
        let box = bounds
        let width = LaunchSplash.width
        let cover = Double(LogoMark.zoomToCover(box.size, width: width))
        let frames = Self.frames(cover: cover)
        plug.frame = box
        logo.anchorPoint = CGPoint(x: LogoMark.apexAnchor.x, y: LogoMark.apexAnchor.y)
        logo.bounds = CGRect(x: 0, y: 0, width: width, height: width * LogoMark.size.height / LogoMark.size.width)
        logo.position = LogoMark.apex.applying(LogoMark.placement(in: box, width: width, zoom: 1))

        // What is left when it is over, so a shell late to take the view away
        // shows the shop.
        curtain.path = Self.curtain(box, width: width, zoom: CGFloat(cover))
        dots.path = LogoMark.dots.applying(LogoMark.placement(in: box, width: width, zoom: CGFloat(cover))).cgPath
        plug.opacity = 0
        dots.opacity = 1
        logo.opacity = 0

        let opening = frames.filter { $0.time >= LaunchMotion.opens }
        let whole = LaunchMotion.ends

        // The window, from the moment the roof opens: held at its first shape until then.
        let window = opening.map { Self.curtain(box, width: width, zoom: CGFloat($0.zoom)) }
        let flying = opening.map { LogoMark.dots.applying(LogoMark.placement(in: box, width: width, zoom: CGFloat($0.zoom))).cgPath }
        let from = opening.first?.time ?? LaunchMotion.opens
        let share = opening.map { NSNumber(value: ($0.time - from) / max(0.001, whole - from)) }
        add("path", to: curtain, values: window, times: share, begins: start + from, lasts: whole - from)
        add("path", to: dots, values: flying, times: share, begins: start + from, lasts: whole - from)

        // The plug goes and the dots come on the frame the roof opens.
        let swap = NSNumber(value: LaunchMotion.opens / whole)
        add("opacity", to: plug, values: [1, 0], times: [0, swap, 1], begins: start, lasts: whole, steps: true)
        add("opacity", to: dots, values: [0, 1], times: [0, swap, 1], begins: start, lasts: whole, steps: true)

        // The logo itself, all the way through.
        let times = frames.map { NSNumber(value: $0.time / whole) }
        add("transform.scale", to: logo, values: frames.map { $0.zoom }, times: times, begins: start, lasts: whole)
        add("opacity", to: logo, values: frames.map { LaunchMotion.face(at: $0.time) }, times: times, begins: start, lasts: whole)
    }

    /// The opening at a hundred and twenty moments a second.
    static func frames(cover: Double) -> [(time: Double, zoom: Double)] {
        let count = Int((LaunchMotion.ends * 120).rounded(.up))
        return (0...count).map { index in
            let time = LaunchMotion.ends * Double(index) / Double(count)
            return (time, LaunchMotion.zoom(at: time, cover: cover))
        }
    }

    /// The white over the shop with the roof cut out of it.
    static func curtain(_ box: CGRect, width: CGFloat, zoom: CGFloat) -> CGPath {
        var path = Path(box)
        path.addPath(LogoMark.roof.applying(LogoMark.placement(in: box, width: width, zoom: zoom)))
        return path.cgPath
    }

    private func add(
        _ key: String, to layer: CALayer, values: [Any], times: [NSNumber],
        begins: CFTimeInterval, lasts: CFTimeInterval, steps: Bool = false
    ) {
        let animation = CAKeyframeAnimation(keyPath: key)
        animation.values = values
        animation.keyTimes = times
        animation.calculationMode = steps ? .discrete : .linear
        animation.beginTime = begins
        animation.duration = lasts
        animation.fillMode = .backwards
        animation.preferredFrameRateRange = CAFrameRateRange(minimum: 80, maximum: 120, preferred: 120)
        layer.add(animation, forKey: key)
    }
}

/// The new logo's roof as a vector, in the logo picture's own pixels
/// (`netlet-logo.png`, 968 by 431): two rounded bars at forty-five degrees,
/// mirrored about the middle, and a navy dot near each foot. Fitted to the
/// owner's file (the drawn roof and the file's roof are the same pixels but
/// for two in a thousand), so the window opens exactly where the orange was.
enum LogoMark {
    /// The picture's size, in its pixels.
    static let size = CGSize(width: 968, height: 431)
    /// The logo's own navy, the letters' and the dots'.
    static let navy = Color(red: 26 / 255, green: 46 / 255, blue: 81 / 255)
    /// The line the two bars mirror about.
    static let axis: CGFloat = 520
    /// Inside the roof where its two bars overlap, under the notch and over
    /// the inside corner — the point the zoom goes into.
    static let apex = CGPoint(x: 520, y: 64.75)
    /// How far the nearest edge of the roof is from `apex`.
    static let apexReach: CGFloat = 18.88
    /// The left bar: its middle, length, thickness and corner before it is
    /// turned up to the right.
    static let barCentre = CGPoint(x: 393.58, y: 154.35)
    static let barLength: CGFloat = 332
    static let barThickness: CGFloat = 78.84
    static let barCorner: CGFloat = 20.09
    /// The left foot's dot.
    static let dotCentre = CGPoint(x: 305.52, y: 247.29)
    static let dotRadius: CGFloat = 23.11

    /// The roof, both bars, without its dots.
    static let roof: Path = {
        let flat = Path(
            roundedRect: CGRect(x: -barLength / 2, y: -barThickness / 2, width: barLength, height: barThickness),
            cornerRadius: barCorner,
            style: .circular
        )
        let left = flat.applying(
            CGAffineTransform(rotationAngle: -.pi / 4)
                .concatenating(CGAffineTransform(translationX: barCentre.x, y: barCentre.y))
        )
        let right = left.applying(CGAffineTransform(a: -1, b: 0, c: 0, d: 1, tx: 2 * axis, ty: 0))
        return left.union(right)
    }()

    /// The two dots.
    static let dots: Path = {
        var path = Path()
        for x in [dotCentre.x, 2 * axis - dotCentre.x] {
            path.addEllipse(in: CGRect(x: x - dotRadius, y: dotCentre.y - dotRadius, width: dotRadius * 2, height: dotRadius * 2))
        }
        return path
    }()

    /// Where the apex sits in the picture's frame, for a scale about it.
    static let apexAnchor = UnitPoint(x: apex.x / size.width, y: apex.y / size.height)

    /// Where the picture's pixels go on screen: the logo `width` wide and
    /// centred at zoom 1, and scaled by `zoom` about the apex, which stays
    /// where it is.
    static func placement(in rect: CGRect, width: CGFloat, zoom: CGFloat) -> CGAffineTransform {
        let rest = width / size.width
        let anchor = CGPoint(
            x: rect.midX + (apex.x - size.width / 2) * rest,
            y: rect.midY + (apex.y - size.height / 2) * rest
        )
        let scale = rest * zoom
        return CGAffineTransform(translationX: anchor.x, y: anchor.y)
            .scaledBy(x: scale, y: scale)
            .translatedBy(x: -apex.x, y: -apex.y)
    }

    /// The zoom at which the roof round the apex covers the whole screen: the
    /// roof's nearest edge has to be past the screen's farthest corner from
    /// the apex, with room to spare.
    static func zoomToCover(_ screen: CGSize, width: CGFloat) -> CGFloat {
        let rest = width / size.width
        let rise = abs(apex.y - size.height / 2) * rest
        let farthest = hypot(screen.width / 2, screen.height / 2 + rise) + 24
        return max(1, farthest / (apexReach * rest))
    }
}

/// The opening's sound, held apart from the splash so it outlives it: the
/// splash leaves as the shop appears, and a player that was its state went
/// with it, cutting the whoosh's end off. This keeps the player until the sound has
/// run to its end, then lets it go.
final class LaunchChime {
    static let shared = LaunchChime()
    private let sound = ChimePlayer("launch-chime", volume: 0.85)

    /// Made ready and played at once, so the knock and the landing are the
    /// same instant — on the sound's own queue, which the opening's first
    /// frames do not wait for.
    func play() { sound.play(release: true) }
}
