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
///   place, a little past its size and back. The sound starts with a soft
///   rising pop.
/// - **0.30** — it lands: the chime's first bell and a light tap together.
/// - **0.62** — a breath in (the logo draws back a touch, as something does
///   before it moves), then the zoom: the letters and the orange fade out as
///   the roof grows, so the roof's shape is a window and the shop is in it,
///   and it grows into the apex — where the two bars of the roof meet — slow
///   to start and fast at the end, until the screen is all window. The shop
///   settles from a little large to its own size behind it.
///
/// **The logo is the owner's file and the window is drawn** (`LogoMark`): the
/// roof's own geometry in the logo picture's pixels — two bars at forty-five
/// degrees and a navy dot near each foot, fitted to the file so the two lie
/// one on the other — so the window is as sharp at a hundred times its size
/// as at its own. The curtain is one path — the screen with the roof cut out
/// of it, even-odd — so growing it is redrawing a few curves a frame, never a
/// mask over the whole screen.
///
/// **The sound is `launch-chime.wav`, made for this animation, on the owner's
/// word** ("add a sound effect for the opening"), beat for beat with the
/// clock above: a soft rising pop as the logo springs up, a warm bell and a
/// low thump as it lands at 0.30s (the haptic tap's instant), a short breath
/// in at 0.62s, and a whoosh through the zoom that rises and widens as the
/// roof rushes at the viewer, letting go softly as the shop appears at 1.42s.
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

    /// How large the logo is drawn, by its own scale: 1 is its size at rest.
    @State private var zoom: CGFloat = 0.7
    /// The logo is on screen.
    @State private var shown = false
    /// The roof is a window onto the shop rather than the logo.
    @State private var open = false
    /// The letters and the orange have gone.
    @State private var clear = false
    /// Reduce Motion's way out: the curtain fades.
    @State private var gone = false
    /// The screen's size, read as it is laid out, for how far the zoom goes.
    @State private var screen: CGSize = .zero

    /// Where the sound's landing is, and so where the logo's is.
    static let landing: Duration = .milliseconds(300)
    /// The logo's width at rest.
    static let width: CGFloat = 230

    var body: some View {
        GeometryReader { box in
            ZStack {
                // The screen with the roof cut out of it, once the roof is a window.
                LogoCurtain(zoom: zoom, width: Self.width, cut: open)
                    .fill(Color.white, style: FillStyle(eoFill: true))
                // The roof's two navy dots, flying out with the window.
                LogoDots(zoom: zoom, width: Self.width)
                    .fill(LogoMark.navy)
                    .opacity(open ? 1 : 0)
                // The logo itself, until the zoom fades its letters and orange out.
                logo
                    .frame(width: Self.width, height: Self.width * LogoMark.size.height / LogoMark.size.width)
                    .scaleEffect(zoom, anchor: LogoMark.apexAnchor)
                    .position(x: box.size.width / 2, y: box.size.height / 2)
                    .opacity(shown && !clear ? 1 : 0)
            }
            .onChange(of: box.size, initial: true) { _, size in screen = size }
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
            zoom = 1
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
        // Up into its place, a little past its size and back.
        withAnimation(.spring(response: 0.42, dampingFraction: 0.66)) {
            shown = true
            zoom = 1
        }
        try? await Task.sleep(for: Self.landing)
        // The landing: the first bell and a tap together.
        Haptics.tap()
        try? await Task.sleep(for: .milliseconds(320))
        // A breath in before it moves.
        withAnimation(.easeInOut(duration: 0.16)) { zoom = 0.9 }
        try? await Task.sleep(for: .milliseconds(160))
        // The roof becomes a window and rushes at the viewer: slow to start,
        // fast at the end, as a thing coming at you does.
        open = true
        // The wave swells as the roof rushes in, and lets go as the shop shows.
        Haptics.play(.scene)
        revealing()
        withAnimation(.easeIn(duration: 0.14)) { clear = true }
        withAnimation(.timingCurve(0.7, 0, 0.84, 0, duration: 0.62)) {
            zoom = LogoMark.zoomToCover(screen, width: Self.width)
        }
        try? await Task.sleep(for: .milliseconds(640))
        done()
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

/// The white over the shop, with the roof cut out of it once `cut`.
private struct LogoCurtain: Shape {
    var zoom: CGFloat
    let width: CGFloat
    let cut: Bool

    var animatableData: CGFloat {
        get { zoom }
        set { zoom = newValue }
    }

    func path(in rect: CGRect) -> Path {
        var path = Path(rect)
        if cut {
            path.addPath(LogoMark.roof.applying(LogoMark.placement(in: rect, width: width, zoom: zoom)))
        }
        return path
    }
}

/// The roof's dots at a zoom, animatable by it.
private struct LogoDots: Shape {
    var zoom: CGFloat
    let width: CGFloat

    var animatableData: CGFloat {
        get { zoom }
        set { zoom = newValue }
    }

    func path(in rect: CGRect) -> Path {
        LogoMark.dots.applying(LogoMark.placement(in: rect, width: width, zoom: zoom))
    }
}

/// The opening's sound, held apart from the splash so it outlives it: the
/// splash leaves as the shop appears, and a player that was its state went
/// with it, cutting the whoosh's end off. This keeps the player until the sound has
/// run to its end, then lets it go.
final class LaunchChime {
    static let shared = LaunchChime()
    private let sound = ChimePlayer("launch-chime", volume: 0.85)

    /// Made ready and played at once, so the bell and the landing are the
    /// same instant — on the sound's own queue, which the opening's first
    /// frames do not wait for.
    func play() { sound.play(release: true) }
}
