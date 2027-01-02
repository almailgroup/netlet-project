import SwiftUI

/// What the shop says while nothing in it is on sale at all, the web's
/// `ShopOpening`.
///
/// Every page had its own "nothing here", and each pointed at the rest of the
/// shop: a department's said the rest of the catalogue was "a click away",
/// over a button that opened another page saying the same. With no product
/// anywhere that is a loop. This is the one true answer, and its way on is
/// the one page that is not empty: selling.
struct ShopOpening: View {
    /// On the home page itself, where the second way on is an account of
    /// one's own rather than the home page.
    var onHome = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "storefront")
                .font(.system(size: 34))
                .foregroundStyle(Brand.muted)
                .accessibilityHidden(true)
            Text(l.t("opening.title"))
                .font(.inter(20, .bold))
                .foregroundStyle(Brand.navy)
                .multilineTextAlignment(.center)
                .accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier("shop-opening")
            Text(l.t("opening.note"))
                .font(.inter(15))
                .foregroundStyle(Brand.body)
                .multilineTextAlignment(.center)
            VStack(spacing: 10) {
                Button(l.t("footer.sellWithUs")) { app.push(.sell) }
                    .buttonStyle(PrimaryButtonStyle())
                if !onHome {
                    Button(l.t("opening.home")) { app.select(.home) }
                        .buttonStyle(SecondaryButtonStyle())
                } else if app.session.state == .signedOut {
                    Button(l.t("opening.join")) {
                        app.authModePreset = .register
                        app.select(.account)
                    }
                    .buttonStyle(SecondaryButtonStyle())
                }
            }
            .frame(maxWidth: 300)
            .padding(.top, 6)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 32)
        .frame(maxWidth: .infinity)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
    }
}
