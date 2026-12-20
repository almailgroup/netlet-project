import SwiftUI

/// "Add a payment method", drawn ahead of the payment provider — the web's
/// `AddPaymentMethod`, on the owner's word ("add a mockup design for adding
/// your payment method … so do the design for now for it to be ready for
/// future"). The saved cards' Add opens it.
///
/// **A card alone, on the owner's word** ("remove PayPal", after "there
/// shouldn't be KNET or Apple Pay"): KNET and Apple Pay are ways to pay at
/// checkout and save nothing, and PayPal went in its turn, so the sheet is
/// the card's form with no choice before it. The networks NetLet takes carry
/// their marks (`NetworkBadge`, from their published artwork).
///
/// **The card's number is recognised as it is typed** ("it should
/// automatically detect what type of card it is. Visa, Mastercard or American
/// Express"; `CardNumber`, the web's `cardNumber.ts`): the face turns the
/// network's colour and carries its mark, the mark shows at the box's end,
/// the other two fade in the row of the cards taken, and VoiceOver is told
/// once. The number is grouped as the card prints it, the security code asks
/// four digits of an American Express, and a number none of the three could
/// be, a check digit that does not add up, a month that is not one and a card
/// that has expired are each said under their box.
///
/// **It is still a preview, and says so before anything else**: the boxes
/// take typing so the card can be recognised, and nothing typed is sent or
/// kept — the sheet holds it in its own state and forgets it when it closes.
/// Save card stays off with "Coming soon" until a payment provider takes the
/// number itself. The boxes carry the content types a card form needs, so
/// turning it on is the provider's tokenising call.
struct AddPaymentMethodSheet: View {
    @Environment(LanguageSettings.self) private var l
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    preview
                    CardPreview()
                }
                .padding(16)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Brand.ground)
            .safeAreaInset(edge: .bottom) {
                saveButton
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .glassBar()
            }
            .navigationTitle(l.t("payments.addCard"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    BarButton(l.t("common.close")) { dismiss() }
                }
            }
        }
        // A card number being typed is not in the app switcher's picture.
        .hiddenInAppSwitcher()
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

    private var saveButton: some View {
        Button {} label: {
            HStack(spacing: 8) {
                Image(systemName: "lock").font(.system(size: 14, weight: .semibold))
                Text(l.t("payments.add.save"))
                ComingSoonChip()
            }
            .font(.inter(15, .bold))
            .foregroundStyle(Brand.muted)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(Capsule().fill(Brand.well))
        }
        .buttonStyle(.tap)
        .disabled(true)
        .accessibilityIdentifier("add-payment-save")
    }
}

private struct ComingSoonChip: View {
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        Text(l.t("checkout.paySoon"))
            .font(.inter(12, .bold))
            .foregroundStyle(Color(red: 74 / 255, green: 90 / 255, blue: 114 / 255))
            .padding(.horizontal, 8)
            .padding(.vertical, 2)
            .background(Capsule().fill(Color.white.opacity(0.75)))
    }
}

/// The card: its face as the boxes fill it, the networks taken, the boxes,
/// the default switch and how the number will be kept.
private struct CardPreview: View {
    @Environment(LanguageSettings.self) private var l
    @State private var number = ""
    @State private var name = ""
    @State private var expiry = ""
    @State private var cvc = ""
    @State private var makeDefault = false

    private var brand: CardBrand? { CardNumber.brand(number) }

    private var numberBinding: Binding<String> {
        Binding(
            get: { CardNumber.formatted(number) },
            set: { typed in
                let digits = CardNumber.digits(typed)
                number = String(digits.prefix(CardNumber.maxDigits(CardNumber.brand(digits))))
            }
        )
    }

    private var expiryBinding: Binding<String> {
        Binding(get: { expiry }, set: { expiry = CardNumber.formatExpiry($0) })
    }

    private var cvcBinding: Binding<String> {
        Binding(get: { cvc }, set: { cvc = CardNumber.cvcDigits($0, CardNumber.brand(number)) })
    }

    private var numberProblem: String? {
        switch CardNumber.problem(number) {
        case .unsupported: return "payments.add.unsupported"
        case .invalid: return "payments.add.invalidNumber"
        case nil: return nil
        }
    }

    private var expiryProblem: String? {
        let now = Calendar(identifier: .gregorian).dateComponents([.year, .month], from: Date())
        switch CardNumber.expiryProblem(expiry, year: now.year ?? 2026, month: now.month ?? 1) {
        case .month: return "payments.add.badMonth"
        case .past: return "payments.add.expired"
        case nil: return nil
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            CardFace(digits: number, brand: brand, name: name, expiry: expiry, nameLabel: l.t("payments.add.nameOnCard"))
                .frame(maxWidth: 340)
                .frame(maxWidth: .infinity)
            networks
            VStack(alignment: .leading, spacing: 12) {
                numberBox
                LabeledField(label: l.t("payments.add.nameOnCard"), text: $name, placeholder: l.t("payments.add.nameHint"), content: .name, soft: true, limit: 60)
                HStack(alignment: .top, spacing: 12) {
                    LabeledField(label: l.t("payments.add.expiry"), text: expiryBinding, placeholder: l.t("payments.add.expiryHint"), problem: expiryProblem, keyboard: .numberPad, leftToRight: true, soft: true,
                                 format: CardNumber.formatExpiry)
                        .accessibilityIdentifier("add-payment-expiry")
                    LabeledField(label: l.t("payments.add.cvv"), text: cvcBinding, placeholder: brand == .amex ? "1234" : "123", hint: l.t(brand == .amex ? "payments.add.cvvHintAmex" : "payments.add.cvvHint"), keyboard: .numberPad, leftToRight: true, soft: true,
                                 format: { [brand] in CardNumber.cvcDigits($0, brand) })
                        .accessibilityIdentifier("add-payment-cvv")
                }
                Toggle(isOn: $makeDefault) {
                    Text(l.t("payments.add.makeDefault"))
                        .font(.inter(14, .bold))
                        .foregroundStyle(Brand.navy)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
            }
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "lock").font(.system(size: 13, weight: .semibold)).padding(.top, 2).accessibilityHidden(true)
                Text(l.t("payments.add.tokenNote")).fixedSize(horizontal: false, vertical: true)
            }
            .font(.inter(13))
            .foregroundStyle(Brand.muted)
        }
        // A container's own element, or its name replaces every box's inside
        // it: the number field was found as "add-payment-card" (iOS run
        // 49649023172's screen record).
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("add-payment-card")
        .onChange(of: brand) { _, found in
            // Said once, as the network becomes known.
            guard let found else { return }
            AccessibilityNotification.Announcement(l.t("payments.add.detected", ["brand": l.t("payments.brand.\(found.rawValue)")])).post()
        }
    }

    /// The three networks taken, the one typed standing out once it is known.
    private var networks: some View {
        HStack(alignment: .center, spacing: 10) {
            HStack(spacing: 6) {
                ForEach(CardBrand.allCases, id: \.self) { network in
                    NetworkBadge(network: PaymentNetwork(network), dim: brand != nil && brand != network)
                }
            }
            Text(l.t("payments.add.accepts"))
                .font(.inter(13))
                .foregroundStyle(Brand.muted)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /// The card number, left to right in either language, its network's mark at its end.
    private var numberBox: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(l.t("payments.add.cardNumber"))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Brand.ink)
            HStack(spacing: 8) {
                // UIKit's box, which writes the groups itself as each digit
                // is typed (`FormattedTextField` says why SwiftUI's does not).
                FormattedTextField(placeholder: brand == .amex ? "3782 822463 10005" : "1234 5678 9012 3456",
                                   text: numberBinding,
                                   format: { CardNumber.formatted(CardNumber.digits($0)) },
                                   content: .creditCardNumber,
                                   font: .monospacedDigitSystemFont(ofSize: 17, weight: .regular),
                                   label: l.t("payments.add.cardNumber"),
                                   identifier: "add-payment-number")
                ZStack {
                    if let brand {
                        NetworkBadge(network: PaymentNetwork(brand), spoken: l.t("payments.brand.\(brand.rawValue)"))
                            .accessibilityIdentifier("add-payment-brand")
                            .transition(.scale(scale: 0.8).combined(with: .opacity))
                    } else {
                        Image(systemName: "creditcard")
                            .font(.system(size: 17, weight: .medium))
                            .foregroundStyle(Calm.icon)
                            .accessibilityHidden(true)
                    }
                }
                .frame(width: 44, height: 28)
                .animation(.spring(response: 0.3, dampingFraction: 0.8), value: brand)
            }
            .environment(\.layoutDirection, .leftToRight)
            .padding(.horizontal, 14)
            .frame(minHeight: 52)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(numberProblem == nil ? Calm.field : Brand.surface))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(numberProblem != nil ? Brand.danger : Calm.rim, lineWidth: numberProblem == nil ? 1 : 1.5)
            )
            FieldProblem(key: numberProblem)
                .accessibilityIdentifier("add-payment-number-problem")
        }
    }
}

/// A card's face as the boxes fill it, for the eye alone: NetLet's navy until
/// the number says which network, then that network's colour and mark. A card
/// is printed left to right in either language, so it is drawn that way on the
/// Arabic page too.
private struct CardFace: View {
    let digits: String
    let brand: CardBrand?
    let name: String
    let expiry: String
    let nameLabel: String

    private var fill: Color {
        switch brand {
        case .visa: return Color(red: 26 / 255, green: 31 / 255, blue: 113 / 255)
        case .mastercard: return Color(red: 29 / 255, green: 29 / 255, blue: 31 / 255)
        case .amex: return Color(red: 0, green: 111 / 255, blue: 207 / 255)
        case nil: return Color(red: 10 / 255, green: 40 / 255, blue: 90 / 255)
        }
    }

    private var shownName: String {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        return trimmed.isEmpty ? nameLabel : trimmed.uppercased()
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            RoundedRectangle(cornerRadius: 20, style: .continuous).fill(fill)
            GeometryReader { box in
                Circle().fill(Color.white.opacity(0.07))
                    .frame(width: box.size.width * 0.66)
                    .offset(x: box.size.width * 0.55, y: -box.size.width * 0.3)
                Circle().fill(Color.white.opacity(0.05))
                    .frame(width: box.size.width * 0.6)
                    .offset(x: -box.size.width * 0.12, y: box.size.height * 0.55)
            }
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            // Only drawn: a clip hides the circles past the card's corners and
            // leaves them pressable, and the top one reached over the lower
            // half of a tile once drawn above the card (iOS run 49693519008).
            .allowsHitTesting(false)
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
                Text(CardNumber.face(digits, brand))
                    .font(.system(size: 20, weight: .semibold).monospacedDigit())
                    .kerning(1.5)
                    .foregroundStyle(.white)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                HStack(alignment: .bottom) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(shownName).font(.inter(12)).foregroundStyle(.white).lineLimit(1)
                        Text(expiry.isEmpty ? "MM/YY" : expiry).font(.inter(13, .semibold)).foregroundStyle(.white)
                    }
                    Spacer(minLength: 8)
                    faceMark
                }
                .padding(.top, 12)
            }
            .padding(20)
        }
        .aspectRatio(1.586, contentMode: .fit)
        .animation(.easeOut(duration: 0.3), value: brand)
        .shadow(color: fill.opacity(0.35), radius: 14, y: 10)
        .environment(\.layoutDirection, .leftToRight)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var faceMark: some View {
        switch brand {
        case .visa: NetworkMark(network: .visa, onDark: true).frame(height: 18)
        case .mastercard: NetworkMark(network: .mastercard).frame(height: 34)
        case .amex: NetworkMark(network: .amex, onDark: true).frame(height: 40)
        case nil: Color.clear.frame(width: 1, height: 34)
        }
    }
}
