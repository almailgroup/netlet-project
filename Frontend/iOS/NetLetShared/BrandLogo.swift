import SwiftUI
import UIKit

/// NetLet's logo where something small names the shop — the Lock Screen's
/// order card, the Dynamic Island and the home screen widgets — on the
/// owner's word ("remove the old logo completely and keep the new logo"):
/// the owner's own file, the navy name under the orange roof, or its
/// white-lettered twin on a dark ground. It replaced the old roof drawn
/// beside "NetLet" set in the system font.
///
/// The pictures are the website's two logo files made 360 pixels wide
/// (`logo-small.png`, `logo-small-white.png`, in this folder, so both the
/// app and the widget extension carry them): a widget and a Live Activity
/// are drawn under a memory ceiling, and the logo is never wider than a
/// hundred points there. The app's own screens draw the full-size files
/// (`WebAssets.logo`).
enum BrandLogo {
    /// The logo's width over its height, the owner's file's own.
    static let aspect: CGFloat = 968 / 431

    private static let cache = NSCache<NSString, UIImage>()

    static func image(white: Bool, green: Bool = false) -> UIImage? {
        // The green one is NetLet Groceries' button's (`logo-small-green.png`).
        let name = green ? "logo-small-green" : white ? "logo-small-white" : "logo-small"
        if let kept = cache.object(forKey: name as NSString) { return kept }
        guard let path = Bundle.main.path(forResource: name, ofType: "png"),
              let image = UIImage(contentsOfFile: path) else { return nil }
        cache.setObject(image, forKey: name as NSString)
        return image
    }
}

/// The logo `height` points tall, its width following. A copy that cannot be
/// read draws the shop's name, so the place never goes blank.
struct BrandLogoMark: View {
    var white = false
    /// NetLet Groceries' green logo, the grocery button's.
    var green = false
    var height: CGFloat

    var body: some View {
        if let image = BrandLogo.image(white: white, green: green) {
            Image(uiImage: image)
                .resizable()
                .interpolation(.high)
                .aspectRatio(BrandLogo.aspect, contentMode: .fit)
                .frame(width: height * BrandLogo.aspect, height: height)
                .accessibilityHidden(true)
        } else {
            Text(verbatim: "netlet")
                .font(.system(size: height * 0.8, weight: .heavy))
                .foregroundStyle(white ? Color.white : green ? Brand.grocery : Brand.deepNavy)
                .accessibilityHidden(true)
        }
    }
}
