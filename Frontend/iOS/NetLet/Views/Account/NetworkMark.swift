import SwiftUI

/// The marks a saved payment carries: the three card networks NetLet takes
/// and PayPal.
enum PaymentNetwork: String, CaseIterable, Sendable {
    case visa, mastercard, amex, paypal

    init(_ brand: CardBrand) {
        switch brand {
        case .visa: self = .visa
        case .mastercard: self = .mastercard
        case .amex: self = .amex
        }
    }
}

/// A network's own mark, drawn from its published artwork — the web's
/// `content/paymentMarks.ts`, exported to `paymentMarks.json` by
/// `pnpm ios:resources`, its paths the absolute M, L, C and Z the tab icons'
/// parser reads (`TabIcon.cgPath`). Its own colours, or its white version on
/// a dark card face; never tinted, never mirrored.
struct NetworkMark: View {
    let network: PaymentNetwork
    var onDark = false

    var body: some View {
        if let art = PaymentMarkArt.all[network.rawValue], art.box.count == 4, art.box[2] > 0, art.box[3] > 0 {
            ZStack {
                ForEach(Array(art.layers.enumerated()), id: \.offset) { _, layer in
                    MarkShape(d: layer.d, box: CGRect(x: art.box[0], y: art.box[1], width: art.box[2], height: art.box[3]))
                        .fill(PaymentMarkArt.colour(onDark ? (layer.onDark ?? layer.fill) : layer.fill), style: FillStyle(eoFill: true))
                }
            }
            .aspectRatio(art.box[2] / art.box[3], contentMode: .fit)
            .environment(\.layoutDirection, .leftToRight)
            .accessibilityHidden(true)
        }
    }
}

/// The marks' artwork as exported, apart from the view so a test (and
/// anything off the main actor) can read it.
enum PaymentMarkArt {
    struct Layer: Decodable, Sendable {
        let d: String
        let fill: String
        var onDark: String?
    }

    struct Art: Decodable, Sendable {
        /// The artwork's own box: x, y, width and height.
        let box: [Double]
        let layers: [Layer]
    }

    static let all: [String: Art] = (try? JSONDecoder().decode([String: Art].self, from: Bundle.main.resource("paymentMarks", "json"))) ?? [:]

    static func colour(_ hex: String) -> Color {
        TabIcon.color(hex).map { Color(uiColor: $0) } ?? .black
    }
}

/// One of a mark's paths, scaled from the artwork's box into the frame it is given.
private struct MarkShape: Shape {
    let d: String
    let box: CGRect

    func path(in rect: CGRect) -> Path {
        let scale = min(rect.width / box.width, rect.height / box.height)
        let x = rect.minX + (rect.width - box.width * scale) / 2 - box.minX * scale
        let y = rect.minY + (rect.height - box.height * scale) / 2 - box.minY * scale
        var transform = CGAffineTransform(a: scale, b: 0, c: 0, d: scale, tx: x, ty: y)
        guard let placed = TabIcon.cgPath(d).copy(using: &transform) else { return Path() }
        return Path(placed)
    }
}

/// A mark on a small white badge with a hairline rim, as the card's boxes
/// show the networks — the web's `MarkBadge`. American Express's badge is its
/// own blue with its words in white, as its acceptance mark is drawn: its mark
/// is a blue box with the words cut out, so it sits on a white square the
/// badge's height, inside the blue. Faded while the number typed is another
/// network's. With `spoken` it is the network's name to VoiceOver (the box's
/// mark, which says which card was typed); otherwise it is for the eye alone.
struct NetworkBadge: View {
    let network: PaymentNetwork
    var dim = false
    var width: CGFloat = 44
    var height: CGFloat = 28
    var spoken: String?

    var body: some View {
        RoundedRectangle(cornerRadius: 6, style: .continuous)
            .fill(network == .amex ? PaymentMarkArt.colour("#006FCF") : Color.white)
            .overlay {
                if network == .amex {
                    ZStack {
                        Rectangle().fill(Color.white).padding(height * 0.01)
                        NetworkMark(network: network)
                    }
                    .frame(width: height, height: height)
                } else {
                    NetworkMark(network: network).frame(height: height * (network == .visa ? 0.46 : 0.62))
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            .overlay {
                if network != .amex {
                    RoundedRectangle(cornerRadius: 6, style: .continuous).strokeBorder(Color(red: 223 / 255, green: 229 / 255, blue: 238 / 255), lineWidth: 1)
                }
            }
            .frame(width: width, height: height)
            .opacity(dim ? 0.35 : 1)
            .animation(.easeOut(duration: 0.2), value: dim)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(spoken ?? "")
            .accessibilityHidden(spoken == nil)
    }
}
