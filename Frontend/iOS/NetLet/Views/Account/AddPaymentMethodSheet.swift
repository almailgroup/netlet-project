import SwiftUI

/// "Add a payment method", drawn ahead of the payment provider — the web's
/// `AddPaymentMethod`, on the owner's word ("add a mockup design for adding
/// your payment method … later on we will integrate the payment methods … so
/// do the design for now for it to be ready for future"). The saved cards'
/// Add opens it.
///
/// **It is a preview, and says so before anything else.** The three ways are
/// checkout's own round faces (`RoundFace`, `PaymentMark`), and choosing one
/// shows what adding it will be: a card's face and its four boxes, a switch to
/// make it the default and Save card; KNET, paid on the bank's own page and
/// saving nothing; Apple Pay, which uses the cards in the Wallet. **The card's
/// boxes, the switch and Save are switched off**: a box that took a real card
/// number and could not keep it would be a form that lies. The boxes carry the
/// content types a card form needs, so turning it on is the provider's
/// tokenising call and taking `disabled` off, not a redesign.
struct AddPaymentMethodSheet: View {
    @Environment(LanguageSettings.self) private var l
    @Environment(\.dismiss) private var dismiss
    @State private var way: PaymentMark = .card

    private let ways: [(mark: PaymentMark, title: String)] = [
        (.card, "payments.add.typeCard"),
        (.knet, "checkout.payKnet"),
        (.apple, "checkout.payApple"),
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    preview
                    chooser
                    switch way {
                    case .knet: knet
                    case .apple: apple
                    default: card
                    }
                }
                .padding(16)
            }
            .background(Brand.ground)
            .safeAreaInset(edge: .bottom) {
                if way == .card {
                    saveBar
                }
            }
            .navigationTitle(l.t("payments.addCard"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    BarButton(l.t("common.close")) { dismiss() }
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .accessibilityIdentifier("add-payment-method")
    }

    private var preview: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "sparkles")
                .font(.system(size: 14, weight: .semibold))
                .padding(.top, 2)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 6) {
                Text(l.t("checkout.paySoon"))
                    .font(.inter(11, .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(Capsule().fill(Color(light: 0x7A3B1D, dark: 0x9A4E28)))
                Text(l.t("payments.add.preview"))
                    .font(.inter(13))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(Color(light: 0x7A3B1D, dark: 0xF3C7A6))
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color(light: 0xFFF7EF, dark: 0x2B1E14)))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color(light: 0xE8B98F, dark: 0x6B4A2E), style: StrokeStyle(lineWidth: 1, dash: [5, 4])))
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("add-payment-preview")
    }

    private var chooser: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(l.t("payments.add.chooseType"))
                .font(.inter(14, .heavy))
                .foregroundStyle(Brand.navy)
                .accessibilityAddTraits(.isHeader)
            HStack(spacing: 8) {
                ForEach(ways, id: \.mark) { entry in
                    let chosen = entry.mark == way
                    Button {
                        withAnimation(.easeOut(duration: 0.18)) { way = entry.mark }
                    } label: {
                        VStack(spacing: 0) {
                            RoundFace(fill: entry.mark.fill(chosen: chosen), ring: chosen) { entry.mark.mark(chosen: chosen) }
                            RoundLabel(title: l.t(entry.title))
                        }
                        .frame(maxWidth: .infinity)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.tap)
                    .accessibilityLabel(l.t(entry.title))
                    .accessibilityAddTraits(chosen ? .isSelected : [])
                    .accessibilityIdentifier("add-payment-way-\(entry.mark.rawValue)")
                }
            }
        }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 14) {
            CardFacePreview(nameLabel: l.t("payments.add.nameOnCard"))
                .frame(maxWidth: 340)
                .frame(maxWidth: .infinity)
            Text(l.t("payments.add.accepts"))
                .font(.inter(13))
                .foregroundStyle(Brand.muted)
            VStack(alignment: .leading, spacing: 12) {
                LabeledField(label: l.t("payments.add.cardNumber"), text: .constant(""), placeholder: "1234 5678 9012 3456", keyboard: .numberPad, content: .creditCardNumber, leftToRight: true, soft: true)
                LabeledField(label: l.t("payments.add.nameOnCard"), text: .constant(""), placeholder: l.t("payments.add.nameHint"), content: .name, soft: true)
                HStack(alignment: .top, spacing: 12) {
                    LabeledField(label: l.t("payments.add.expiry"), text: .constant(""), placeholder: l.t("payments.add.expiryHint"), keyboard: .numberPad, leftToRight: true, soft: true)
                    LabeledField(label: l.t("payments.add.cvv"), text: .constant(""), placeholder: "123", hint: l.t("payments.add.cvvHint"), keyboard: .numberPad, leftToRight: true, soft: true)
                }
                Toggle(isOn: .constant(false)) {
                    Text(l.t("payments.add.makeDefault"))
                        .font(.inter(14, .bold))
                        .foregroundStyle(Brand.navy)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
            }
            .disabled(true)
            .accessibilityIdentifier("add-payment-boxes")
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "lock").font(.system(size: 13, weight: .semibold)).padding(.top, 2).accessibilityHidden(true)
                Text(l.t("payments.add.tokenNote")).fixedSize(horizontal: false, vertical: true)
            }
            .font(.inter(13))
            .foregroundStyle(Brand.muted)
        }
    }

    private var knet: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(l.t("payments.add.knetBody"))
                .font(.inter(14))
                .foregroundStyle(Brand.body)
                .fixedSize(horizontal: false, vertical: true)
            ForEach(Array(["payments.add.knetStep1", "payments.add.knetStep2", "payments.add.knetStep3"].enumerated()), id: \.offset) { index, step in
                HStack(alignment: .top, spacing: 12) {
                    Text("\(index + 1)")
                        .font(.inter(13, .heavy))
                        .foregroundStyle(Brand.navy)
                        .frame(width: 28, height: 28)
                        .background(Circle().fill(Brand.tint))
                        .accessibilityHidden(true)
                    Text(l.t(step))
                        .font(.inter(14))
                        .foregroundStyle(Brand.navy)
                        .padding(.top, 3)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(12)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
            }
        }
        .accessibilityIdentifier("add-payment-knet")
    }

    private var apple: some View {
        HStack(alignment: .top, spacing: 14) {
            RoundFace(fill: PaymentMark.apple.fill(chosen: false), ring: false) { PaymentMark.apple.mark(chosen: false) }
            Text(l.t("payments.add.appleBody"))
                .font(.inter(14))
                .foregroundStyle(Brand.body)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("add-payment-apple")
    }

    private var saveBar: some View {
        Button {} label: {
            HStack(spacing: 8) {
                Image(systemName: "lock").font(.system(size: 14, weight: .semibold))
                Text(l.t("payments.add.save"))
                Text(l.t("checkout.paySoon"))
                    .font(.inter(12, .bold))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(Capsule().fill(Brand.surface.opacity(0.7)))
            }
            .font(.inter(15, .bold))
            .foregroundStyle(Brand.muted)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(Capsule().fill(Brand.well))
        }
        .buttonStyle(.tap)
        .disabled(true)
        .accessibilityIdentifier("add-payment-save")
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .glassBar()
    }
}

/// A card's face as the boxes would fill it, for the eye alone. A card is
/// printed left to right in either language, so it is drawn that way on the
/// Arabic page too.
private struct CardFacePreview: View {
    let nameLabel: String

    var body: some View {
        ZStack(alignment: .topLeading) {
            RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Color(red: 10 / 255, green: 40 / 255, blue: 90 / 255))
            GeometryReader { box in
                Circle().fill(Color(red: 18 / 255, green: 58 / 255, blue: 120 / 255))
                    .frame(width: box.size.width * 0.66)
                    .offset(x: box.size.width * 0.55, y: -box.size.width * 0.3)
                Circle().fill(Color(red: 13 / 255, green: 51 / 255, blue: 114 / 255))
                    .frame(width: box.size.width * 0.6)
                    .offset(x: -box.size.width * 0.12, y: box.size.height * 0.55)
            }
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(Color(red: 226 / 255, green: 194 / 255, blue: 122 / 255))
                        .frame(width: 44, height: 32)
                        .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).strokeBorder(Color(red: 201 / 255, green: 162 / 255, blue: 78 / 255), lineWidth: 2))
                    Spacer()
                    Image(systemName: "wave.3.right").font(.system(size: 18, weight: .semibold)).foregroundStyle(.white.opacity(0.8))
                }
                Spacer(minLength: 12)
                Text("•••• •••• •••• ••••")
                    .font(.inter(20, .semibold))
                    .kerning(2)
                    .foregroundStyle(.white.opacity(0.9))
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                HStack(alignment: .bottom) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(nameLabel).font(.inter(12)).foregroundStyle(.white.opacity(0.65)).lineLimit(1)
                        Text("MM/YY").font(.inter(13, .semibold)).foregroundStyle(.white.opacity(0.85))
                    }
                    Spacer(minLength: 8)
                    HStack(spacing: 8) {
                        Text("VISA").font(.system(size: 18, weight: .black).italic()).foregroundStyle(.white)
                        ZStack {
                            Circle().fill(Color(red: 235 / 255, green: 0, blue: 27 / 255)).frame(width: 22, height: 22).offset(x: -7)
                            Circle().fill(Color(red: 247 / 255, green: 158 / 255, blue: 27 / 255)).frame(width: 22, height: 22).offset(x: 7).opacity(0.92)
                        }
                        .frame(width: 36, height: 22)
                    }
                }
                .padding(.top, 12)
            }
            .padding(20)
        }
        .aspectRatio(1.586, contentMode: .fit)
        .shadow(color: Color(red: 10 / 255, green: 40 / 255, blue: 90 / 255).opacity(0.35), radius: 14, y: 10)
        .environment(\.layoutDirection, .leftToRight)
        .accessibilityHidden(true)
    }
}
