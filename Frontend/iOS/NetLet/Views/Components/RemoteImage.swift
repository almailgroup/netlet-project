import SwiftUI

/// A merchant's picture, which is never a broken icon.
///
/// Until uploads are universal these are addresses a seller typed, so a dead
/// link is an ordinary state — the web's `Thumb` rule. Absent and failing both
/// draw the same quiet fallback, and the box keeps its size either way, so a
/// picture arriving late moves nothing.
///
/// The picture comes from `ImagePipeline`, at the size of the box it fills:
/// drawn on the first frame when it has been seen before, faded in when it
/// arrives, and still on its way if the box scrolls off and comes back — the
/// load belongs to the picture, not to this view (see `ImagePipeline` for the
/// photos that never arrived under `AsyncImage`).
struct RemoteImage: View {
    let reference: String?
    var contentMode: ContentMode = .fill
    var label: String?

    @Environment(AppModel.self) private var app
    @Environment(\.displayScale) private var scale
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        let url = app.services.configuration.resolve(reference)
        GeometryReader { box in
            // A box not yet laid out asks for nothing: its size decides the copy.
            PipelinedImage(url: url, pixels: ImagePipeline.pixels(for: box.size, scale: scale), sized: box.size.width >= 1 && box.size.height >= 1,
                           contentMode: contentMode, still: still)
                .frame(width: box.size.width, height: box.size.height)
                // A filled picture spills past its box: clipped there, and
                // pressable only there — a clip alone leaves what it hides
                // pressable, over whatever is beside the box.
                .clipped()
                .contentShape(Rectangle())
        }
        .accessibilityElement()
        .accessibilityLabel(label ?? "")
        .accessibilityHidden(label == nil)
    }
}

/// The picture at one size, asked of the pipeline once the box has one.
private struct PipelinedImage: View {
    let url: URL?
    let pixels: Int
    let sized: Bool
    let contentMode: ContentMode
    let still: Bool

    @State private var image: UIImage?
    @State private var failed = false
    /// Whose picture `image` is, so a box handed another address never shows
    /// the last one while the new one comes — and a box that only changed
    /// size keeps its picture until the copy for the new size is ready.
    @State private var shownURL: URL?

    /// The copy this box showed last, while its address has not changed.
    private var ownCopy: UIImage? {
        guard let url, shownURL == url else { return nil }
        return image
    }

    /// Any copy decoded for another box, until this size's is ready.
    private var interim: UIImage? {
        guard sized, let url else { return nil }
        return ImagePipeline.shared.anySize(url)
    }

    var body: some View {
        let key: String? = sized ? url.map { ImagePipeline.key($0, pixels: pixels) } : nil
        // Seen before at this size: drawn on this frame rather than after a round trip.
        let cached: UIImage? = sized ? url.flatMap { ImagePipeline.shared.cached($0, pixels: pixels) } : nil
        // Else the copy this box already showed, or any copy decoded for another
        // box — the card that opened this page — until this size's is ready.
        let ready = cached ?? ownCopy ?? interim
        ZStack {
            if let ready {
                Image(uiImage: ready)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
                    .transition(.opacity)
            } else if url == nil || failed {
                fallback
            } else {
                LoadingTint(still: still)
            }
        }
        .task(id: key) {
            guard let url, key != nil, cached == nil else { return }
            failed = false
            let loaded = await ImagePipeline.shared.image(url, pixels: pixels)
            // Gone from the screen: the pipeline keeps the picture for the next time.
            guard !Task.isCancelled else { return }
            withAnimation(still || shownURL == url ? nil : .easeOut(duration: 0.2)) {
                if let loaded {
                    image = loaded
                    shownURL = url
                }
                failed = loaded == nil && shownURL != url
            }
        }
    }

    private var fallback: some View {
        ZStack {
            Brand.tint
            Image(systemName: "photo")
                .font(.title2)
                .foregroundStyle(Brand.muted.opacity(0.6))
        }
    }
}

/// A picture on its way: the photo's ground, breathing gently, so a box still
/// loading reads differently from one with no picture — and held still for
/// somebody who asked for less motion.
struct LoadingTint: View {
    let still: Bool
    @State private var lit = false

    var body: some View {
        Brand.tint
            .overlay(Color.white.opacity(lit ? 0.45 : 0))
            .onAppear {
                // Still under the UI tests too: a photo that never comes would
                // breathe for ever, and XCUITest waits for the app to be idle
                // before every question it asks — so a page whose photo was
                // slow never answered "is the top of the page drawn?".
                guard !still, !UITestHooks.on else { return }
                withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) { lit = true }
            }
    }
}
