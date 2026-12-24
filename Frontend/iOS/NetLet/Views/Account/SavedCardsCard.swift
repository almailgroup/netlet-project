import SwiftUI

/// The cards a shopper has saved, a card of the Wallet (`WalletView`) — the
/// web's `SavedCards`. It was the Payment methods screen, on the owner's word
/// ("add a manage card for payment methods saved", then "remove the ways to
/// pay … only saved cards; you can only add payment methods"), and moved into
/// the Wallet with the points, also on the owner's word.
///
/// The saved cards and one way to add one, nothing else: the ways to pay
/// (cash on delivery, KNET, a card, Apple Pay) are checkout's question. There
/// are no saved cards yet, and "Add a payment method" opens a preview of adding
/// one (`AddPaymentMethodSheet`, on the owner's word: "a mockup design for
/// adding your payment method"), its boxes switched off: saving one needs a
/// payment provider that holds it as a token, and NetLet integrates none yet.
/// NetLet never stores a card number, and the card says so.
struct SavedCardsCard: View {
    @Environment(LanguageSettings.self) private var l
    @Environment(AppModel.self) private var app
    @State private var adding = false

    var body: some View {
        cards
            .sheet(isPresented: $adding) {
                AddPaymentMethodSheet().languageDirection()
            }
            .onAppear {
                guard app.addPaymentStart else { return }
                app.addPaymentStart = false
                adding = true
            }
    }

    private var cards: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(l.t("payments.savedCards"))
                .font(.inter(15, .bold))
                .foregroundStyle(Brand.navy)
                .accessibilityAddTraits(.isHeader)
            HStack(alignment: .top, spacing: 14) {
                Image(systemName: "creditcard")
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(Brand.navy)
                    .frame(width: 44, height: 44)
                    .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.tint))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(l.t("payments.noCards")).font(.inter(15, .bold)).foregroundStyle(Brand.navy)
                    Text(l.t("payments.noCardsNote")).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(14)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color(light: 0xFBFCFE, dark: 0x1A263D)))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Brand.line, style: StrokeStyle(lineWidth: 1, dash: [5, 4])))
            .accessibilityElement(children: .combine)
            Button {
                ScrollTrace.note("add payment pressed")
                adding = true
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "plus").font(.system(size: 15, weight: .bold))
                    Text(l.t("payments.addCard"))
                }
                .font(.inter(15, .bold))
                .foregroundStyle(Brand.navy)
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(Capsule().fill(Brand.surface))
                .overlay(Capsule().strokeBorder(Brand.navy.opacity(0.25), lineWidth: 1))
                .contentShape(Capsule())
            }
            .buttonStyle(.tap)
            .accessibilityHint(l.t("payments.noCardsNote"))
            .accessibilityIdentifier("add-payment-open")
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "lock").font(.system(size: 13, weight: .semibold)).padding(.top, 2).accessibilityHidden(true)
                Text(l.t("payments.neverStored")).fixedSize(horizontal: false, vertical: true)
            }
            .font(.inter(13))
            .foregroundStyle(Brand.muted)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .panel()
    }
}
