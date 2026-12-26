import SwiftUI

/// How Auto purchase's hours and days are written: on Kuwait's clock and
/// calendar, in the app's language, whatever the phone's own zone. On the
/// main actor, as `OrderWording`, whose isolating it borrows, is.
@MainActor
enum AutoWording {
    /// "10:00" for an hour of a Kuwaiti day.
    static func hour(day: String, hour: Int, language: Language) -> String {
        guard let at = AutoSchedule.slotAt(day: day, hour: hour) else { return "\(hour):00" }
        return OrderWording.isolated(KeptFormatters.date(at, key: "autoHour|\(language.rawValue)") {
            let formatter = DateFormatter()
            formatter.locale = language.dateLocale
            formatter.timeZone = TimeZone(identifier: "Asia/Kuwait")
            formatter.dateStyle = .none
            formatter.timeStyle = .short
            return formatter
        })
    }

    /// "Thu 17 Dec, 10:00": when a plan runs.
    static func slot(_ when: Date, language: Language) -> String {
        OrderWording.isolated(KeptFormatters.date(when, key: "autoSlot|\(language.rawValue)") {
            let formatter = DateFormatter()
            formatter.locale = language.dateLocale
            formatter.timeZone = TimeZone(identifier: "Asia/Kuwait")
            formatter.setLocalizedDateFormatFromTemplate("EEE d MMM jj:mm")
            return formatter
        })
    }

    /// What a way to pay is called.
    static func payment(_ method: String) -> String { "storePay.method.\(method)" }
}

/// Auto purchase on the product page — the web's `AutoPurchasePanel`: one
/// line and a button until it is pressed; open, a new plan or one the shopper
/// has, and for a new one the day, the hour, the repeat, the address and a
/// name. The way to pay is never asked: it is the account's default, said here.
struct AutoPurchasePanel: View {
    let product: Product
    let variant: ProductVariant
    let quantity: Int
    @State private var open = false
    @State private var target = 0
    @State private var cadence = "weekly"
    @State private var day = Date()
    @State private var hour = 9
    @State private var name = ""
    @State private var addresses: [SavedAddress]?
    @State private var bookFailed = false
    @State private var addressId: Int?
    @State private var plans: AutoPlans?
    @State private var problem: String?
    @State private var working = false
    @FocusState private var nameFocused: Bool
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private var count: Int { min(max(1, quantity), AutoSchedule.maxQuantity) }
    private var openPlans: [AutoPlan] { (plans?.plans ?? []).filter { $0.status != "done" } }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label(l.t("auto.title"), systemImage: "calendar.badge.clock")
                .font(.inter(15, .heavy))
                .foregroundStyle(Brand.navy)
            Text(plans != nil && plans?.payment == nil
                 ? l.t("auto.introNoPayment")
                 : l.t("auto.intro", ["method": l.t(AutoWording.payment(plans?.payment ?? "cod"))]))
                .font(.inter(14))
                .foregroundStyle(Brand.ink)
                .fixedSize(horizontal: false, vertical: true)
            Text(l.t("auto.promise", ["price": l.price(variant.price)]))
                .font(.inter(12))
                .foregroundStyle(Brand.muted)
                .fixedSize(horizontal: false, vertical: true)
            if !open {
                Button(l.t(app.session.isSignedIn ? "auto.setUp" : "auto.signIn")) {
                    if app.session.isSignedIn { open = true } else { app.authPresented = true }
                }
                .buttonStyle(SecondaryButtonStyle())
            } else {
                form
            }
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.tint.opacity(0.6)))
        .task(id: open) {
            guard open else { return }
            let first = AutoSchedule.suggested()
            if let at = AutoSchedule.slotAt(day: first.day, hour: first.hour) { day = at }
            hour = first.hour
            await readBook()
            await readPlans()
        }
    }

    @ViewBuilder private var form: some View {
        if !openPlans.isEmpty {
            Picker(l.t("auto.addTo"), selection: $target) {
                Text(l.t("auto.newPlan")).tag(0)
                ForEach(openPlans) { plan in Text(plan.title(l)).tag(plan.id) }
            }
            .pickerStyle(.menu)
            .tint(Brand.navy)
        }
        if target == 0 {
            DatePicker(l.t("auto.day"), selection: $day,
                       in: Date().addingTimeInterval(-86_400)...Date().addingTimeInterval(Double(AutoSchedule.maxAheadDays) * 86_400),
                       displayedComponents: .date)
                .tint(Brand.control)
                .font(.inter(14))
                .kuwaitDays()
                .onChange(of: day) { problem = nil }
            Picker(l.t("auto.time"), selection: $hour) {
                ForEach(0..<24, id: \.self) { value in
                    Text(AutoWording.hour(day: AutoSchedule.dayText(day), hour: value, language: l.current)).tag(value)
                }
            }
            .pickerStyle(.menu)
            .tint(Brand.navy)
            .onChange(of: hour) { problem = nil }
            Picker(l.t("auto.repeat"), selection: $cadence) {
                ForEach(AutoSchedule.repeats, id: \.self) { value in Text(l.t(AutoSchedule.repeatKey(value))).tag(value) }
            }
            .pickerStyle(.menu)
            .tint(Brand.navy)
            if let problem, problem != "auto.nameTooLong" {
                Text(l.t(problem)).font(.inter(12, .semibold)).foregroundStyle(Brand.danger)
            }
            addressPicker
            TextField(l.t("auto.namePlaceholder"), text: $name)
                .font(.inter(14))
                .padding(10)
                .background(RoundedRectangle(cornerRadius: 10).fill(Brand.surface))
                .focused($nameFocused)
                .accessibilityLabel(l.t("auto.name"))
                .onChange(of: name) { if problem == "auto.nameTooLong" { problem = nil } }
            if problem == "auto.nameTooLong" {
                Text(l.t("auto.nameTooLong")).font(.inter(12, .semibold)).foregroundStyle(Brand.danger)
            }
        }
        Text(l.t("auto.summary", ["count": "\(count)", "price": l.price(variant.price), "total": l.price(variant.price * count)]))
            .font(.inter(13, .semibold))
        HStack(spacing: 10) {
            Button(l.t(target == 0 ? "auto.create" : "auto.addToPlan")) { Task { await submit() } }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(working)
            Button(l.t("auto.notNow")) { open = false }.buttonStyle(SecondaryButtonStyle())
        }
    }

    @ViewBuilder private var addressPicker: some View {
        if bookFailed, addresses == nil {
            HStack {
                Text(l.t("delivery.loadFailed")).font(.inter(13)).foregroundStyle(Brand.body)
                Button(l.t("home.refreshCatalog")) { Task { await readBook() } }
                    .font(.inter(13, .bold))
                    .foregroundStyle(Brand.navy)
                    .buttonStyle(.tap)
            }
        } else if let addresses {
            if addresses.isEmpty {
                HStack {
                    Text(l.t("auto.needAddress")).font(.inter(13)).foregroundStyle(Brand.body)
                    Button(l.t("auto.addAddress")) { app.open(.addresses) }
                        .font(.inter(13, .bold))
                        .foregroundStyle(Brand.navy)
                        .buttonStyle(.tap)
                }
            } else {
                Picker(l.t("auto.deliverTo"), selection: Binding(get: { addressId ?? addresses.first?.id ?? 0 }, set: { addressId = $0 })) {
                    ForEach(addresses) { address in Text(address.label).tag(address.id) }
                }
                .pickerStyle(.menu)
                .tint(Brand.navy)
            }
        }
    }

    private func readBook() async {
        bookFailed = false
        do {
            let book = try await app.services.account.addresses()
            addresses = book
            if addressId == nil, let defaults = try? await app.services.api.call(API.customerDefaults, NoInput()),
               let chosen = defaults.addressId, book.contains(where: { $0.id == chosen }) {
                addressId = chosen
            }
        } catch {
            if APIError.from(error) != .cancelled { bookFailed = true }
        }
    }

    private func readPlans() async {
        plans = try? await app.services.api.call(API.autoPurchases, NoInput())
    }

    private func submit() async {
        guard let variantId = Int(variant.id) else { return }
        if target != 0 {
            working = true
            defer { working = false }
            let plan = openPlans.first { $0.id == target }
            if await app.attempt(feel: .pin, {
                _ = try await app.services.api.call(API.addToAutoPurchase, .init(planId: target, variantId: variantId, quantity: count, expectPrice: variant.price.amount))
            }) {
                app.toast(l.t("auto.added", ["plan": plan?.title(l) ?? product.title]))
                open = false
            }
            return
        }
        let dayText = AutoSchedule.dayText(day)
        if let issue = AutoSchedule.problem(repeat: cadence, day: dayText, hour: hour) ?? AutoSchedule.nameProblem(name) {
            problem = issue
            if issue == "auto.nameTooLong" { nameFocused = true }
            return
        }
        guard let address = addressId ?? addresses?.first?.id else { return }
        working = true
        defer { working = false }
        var made: CreatedAutoPurchase?
        if await app.attempt(feel: .replyEnded, {
            made = try await app.services.api.call(API.createAutoPurchase, .init(
                name: AutoSchedule.cleanName(name), cadence: cadence, day: dayText, hour: hour, addressId: address,
                items: [.init(variantId: variantId, quantity: count, expectPrice: variant.price.amount)]))
        }), let made {
            let when = made.nextRunAt ?? AutoSchedule.slotAt(day: dayText, hour: hour) ?? Date()
            app.toast(l.t("auto.done", ["when": AutoWording.slot(when, language: l.current)]))
            open = false
            app.accountHome.markStale()
        }
    }
}
