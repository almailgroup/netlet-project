import SwiftUI

/// Auto purchase — the web's `AccountAutoPurchase`: each plan, when it runs
/// next and on what repeat, where it goes and how it is paid (the account's
/// default, never asked), what it holds and what each item costs now against
/// the price agreed — and whether the next run would leave an item out and
/// why. Pause, resume, skip, a new time, another address and delete; delete
/// and removing an item ask first.
struct AutoPurchasesView: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        ModelHost(make: { Loader { try await app.services.api.call(API.autoPurchases) } }) { mine in
            ShopPage(header: false, refresh: { await mine.load() }, viewSource: "account") {
                AccountSection(title: l.t("auto.section"), hint: l.t("account.hint.auto")) {
                    LoadStateView(state: mine.state, retry: { await mine.load() }) { answer in
                        if !answer.ready {
                            Text(l.t("auto.notOpen")).font(.inter(14)).foregroundStyle(Brand.muted).frame(maxWidth: .infinity, alignment: .leading).card()
                        } else if answer.plans.isEmpty {
                            VStack(alignment: .leading, spacing: 8) {
                                Image(systemName: "calendar.badge.clock").font(.system(size: 22)).foregroundStyle(Brand.navy)
                                Text(l.t("auto.none")).font(.inter(14)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .card()
                        } else {
                            VStack(spacing: 10) {
                                ForEach(answer.plans) { plan in
                                    AutoPlanCard(plan: plan, payment: answer.payment) { await mine.load() }
                                }
                            }
                        }
                    }
                }
            }
            .task { await mine.load() }
        }
    }
}

private struct AutoPlanCard: View {
    let plan: AutoPlan
    let payment: String?
    let changed: () async -> Void
    @State private var editing: Editing?
    @State private var deleting = false
    @State private var working = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private enum Editing: Identifiable { case schedule, address
        var id: Int { self == .schedule ? 0 : 1 }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top) {
                Text(plan.title(l)).font(.inter(16, .heavy)).foregroundStyle(Brand.ink).frame(maxWidth: .infinity, alignment: .leading)
                Text(l.t("auto.status.\(plan.status)"))
                    .font(.inter(11, .heavy))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Capsule().fill(plan.status == "active" ? Brand.successFill : plan.status == "paused" ? Brand.accentWash : Brand.tint))
                    .foregroundStyle(Brand.ink)
            }
            VStack(alignment: .leading, spacing: 4) {
                fact("calendar.badge.clock", schedule)
                fact("mappin.and.ellipse", plan.address?.label ?? l.t("auto.paused.noAddress"))
                fact("wallet.pass", payment.map { l.t("auto.payWith", ["method": l.t(AutoWording.payment($0))]) } ?? l.t("auto.paused.noPayment"))
            }
            if plan.status == "paused", let reason = plan.pausedReason {
                Text(l.t("auto.paused.\(reason)")).font(.inter(13, .semibold)).foregroundStyle(Brand.accentInk).fixedSize(horizontal: false, vertical: true)
            }
            if plan.status == "done" {
                Text(l.t("auto.finished")).font(.inter(13, .semibold)).foregroundStyle(Brand.muted)
            }
            Text(l.t("auto.items")).font(.inter(12, .heavy)).foregroundStyle(Brand.muted)
            VStack(spacing: 0) {
                ForEach(plan.items) { item in
                    AutoPlanItemRow(item: item, lastOne: plan.items.count == 1, changed: changed)
                    if item.id != plan.items.last?.id { Divider() }
                }
            }
            Text(l.t("auto.estimate", ["total": l.price(plan.estimate)])).font(.inter(13, .heavy)).foregroundStyle(Brand.ink)
            if !plan.runs.isEmpty {
                Text(l.t("auto.runs")).font(.inter(12, .heavy)).foregroundStyle(Brand.muted)
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(plan.runs, id: \.self) { run in runRow(run) }
                }
            }
            FlowLayout(spacing: 8) {
                if plan.status == "active" {
                    action(l.t("auto.pause"), "pause.fill") { await change(.pause) }
                    if plan.cadence != "once" { action(l.t("auto.skip"), "forward.end.fill") { await change(.skip) } }
                }
                if plan.status == "paused", plan.pausedReason != "noAddress", !(plan.cadence == "once" && plan.nextRunAt == nil) {
                    action(l.t("auto.resume"), "play.fill") { await change(.resume) }
                }
                action(l.t("auto.reschedule"), "calendar") { editing = .schedule }
                action(l.t("auto.changeAddress"), "mappin") { editing = .address }
                Button { deleting = true } label: {
                    Label(l.t("auto.delete"), systemImage: "trash").font(.inter(13, .bold))
                }
                .foregroundStyle(Brand.danger)
                .padding(.horizontal, 12)
                .frame(minHeight: 40)
                .background(Capsule().strokeBorder(Brand.line, lineWidth: 1))
                .buttonStyle(.tap)
                .disabled(working)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card()
        .confirmationDialog(l.t("auto.deleteTitle", ["plan": plan.title(l)]), isPresented: $deleting, titleVisibility: .visible) {
            Button(l.t("auto.delete"), role: .destructive) { Task { await change(.delete) } }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text(l.t("auto.deleteBody"))
        }
        .sheet(item: $editing) { which in
            ZStack {
                if which == .schedule {
                    AutoRescheduleSheet(plan: plan) { cadence, day, hour in
                        let saved = await change(.schedule(cadence: cadence, day: day, hour: hour))
                        if saved { editing = nil }
                        return saved
                    }
                } else {
                    AutoAddressSheet(current: plan.address?.id) { addressId in
                        if await change(.address(addressId)) { editing = nil }
                    }
                }
            }
            .languageDirection()
        }
    }

    private var schedule: String {
        let cadence = l.t(AutoSchedule.repeatKey(plan.cadence))
        guard plan.status == "active", let next = plan.nextRunAt else { return cadence }
        return "\(cadence) · \(l.t("auto.next", ["when": AutoWording.slot(next, language: l.current)]))"
    }

    private func fact(_ symbol: String, _ text: String) -> some View {
        Label {
            Text(text).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
        } icon: {
            Image(systemName: symbol).font(.system(size: 13)).foregroundStyle(Brand.muted)
        }
    }

    @ViewBuilder private func runRow(_ run: AutoPlan.Run) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                Text(AutoWording.slot(run.dueAt, language: l.current)).font(.inter(12)).foregroundStyle(Brand.muted)
                if let reference = run.orderReference {
                    Button(l.t("auto.run.\(run.outcome)", ["reference": reference])) { app.open(.order(reference: reference)) }
                        .font(.inter(12, .bold))
                        .foregroundStyle(Brand.navy)
                        .buttonStyle(.tap)
                } else {
                    Text(l.t("auto.run.\(run.outcome)", ["reference": ""])).font(.inter(12, .bold)).foregroundStyle(Brand.ink)
                }
            }
            ForEach(run.skipped, id: \.self) { entry in
                Text(l.t("auto.run.leftOut", ["title": OrderWording.isolated(plan.leftOutTitle(entry, arabic: l.current == .ar)), "reason": reasonText(entry.reason)]))
                    .font(.inter(12))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func reasonText(_ reason: String) -> String {
        ["priceRose", "soldOut", "unavailable", "notTaken"].contains(reason) ? l.t("auto.short.\(reason)") : l.t(reason)
    }

    private func action(_ title: String, _ symbol: String, _ run: @escaping () async -> Void) -> some View {
        Button { Task { await run() } } label: {
            Label(title, systemImage: symbol).font(.inter(13, .bold))
        }
        .foregroundStyle(Brand.navy)
        .padding(.horizontal, 12)
        .frame(minHeight: 40)
        .background(Capsule().fill(Brand.tint))
        .buttonStyle(.tap)
        .disabled(working)
    }

    @discardableResult
    private func change(_ action: API.AutoPlanChange.Action) async -> Bool {
        guard !working else { return false }
        working = true
        defer { working = false }
        let feel: Haptic = switch action {
        case .delete: .delete
        case .pause: .off
        default: .on
        }
        let done = await app.attempt(done: "auto.saved", feel: feel) {
            _ = try await app.services.api.call(API.changeAutoPurchase, .init(id: plan.id, action: action))
        }
        if done { await changed() }
        return done
    }
}

private struct AutoPlanItemRow: View {
    let item: AutoPlan.Item
    let lastOne: Bool
    let changed: () async -> Void
    @State private var working = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            RemoteImage(reference: item.image, label: name)
                .frame(width: 48, height: 48)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 4) {
                if let handle = item.productHandle {
                    Button { app.push(.product(handle: handle)) } label: {
                        Text(title).font(.inter(14, .bold)).foregroundStyle(Brand.navy).multilineTextAlignment(.leading)
                    }
                    .buttonStyle(.tap)
                } else {
                    Text(title).font(.inter(14, .bold)).foregroundStyle(Brand.ink)
                }
                Text(priceLine).font(.inter(12)).foregroundStyle(Brand.muted)
                if let reason = item.leftOut {
                    Text(l.t("auto.why.\(reason)")).font(.inter(12, .semibold)).foregroundStyle(Brand.danger).fixedSize(horizontal: false, vertical: true)
                }
                HStack(spacing: 8) {
                    QuantityStepper(quantity: item.quantity, maximum: AutoSchedule.maxQuantity, name: name, busy: working, compact: true, removes: false) { quantity in
                        Task { await change(.quantity(quantity)) }
                    }
                    if item.leftOut == "priceRose", let now = item.priceNow {
                        Button(l.t("auto.acceptPrice", ["price": l.price(now)])) { Task { await change(.acceptPrice(now.amount)) } }
                            .font(.inter(13, .bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .frame(minHeight: 36)
                            .background(Capsule().fill(Brand.navyFill))
                            .buttonStyle(.tap)
                            .disabled(working)
                    }
                    if !lastOne {
                        Button {
                            Task {
                                if await RemovalQuestion.ask(l, title: l.t("auto.removeTitle"), message: l.t("auto.removeBody", ["name": OrderWording.isolated(name)])) {
                                    await change(.remove)
                                }
                            }
                        } label: {
                            Image(systemName: "trash").font(.system(size: 14)).frame(width: 36, height: 36)
                        }
                        .foregroundStyle(Brand.navy)
                        .background(Circle().fill(Brand.tint))
                        .buttonStyle(.tap)
                        .accessibilityLabel(l.t("auto.remove", ["name": name]))
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 8)
    }

    private var name: String { item.shownTitle(arabic: l.current == .ar) }

    private var title: String {
        item.variantLabel.map { "\(name) · \($0)" } ?? name
    }

    private var priceLine: String {
        if let now = item.priceNow, now != item.priceCeiling {
            return l.t("auto.priceLine", ["price": l.price(now), "ceiling": l.price(item.priceCeiling)])
        }
        return l.t("auto.each", ["price": l.price(item.priceCeiling)])
    }

    private func change(_ action: API.AutoItemChange.Action) async {
        guard !working else { return }
        working = true
        defer { working = false }
        // Taking it off was felt as the question was answered.
        var feel: Haptic? = .on
        if case .remove = action { feel = nil }
        if await app.attempt(feel: feel, { _ = try await app.services.api.call(API.changeAutoPurchaseItem, .init(id: item.id, action: action)) }) {
            await changed()
        }
    }
}

/// A new hour, a new repeat, or both — and a finished one-off started again.
private struct AutoRescheduleSheet: View {
    let plan: AutoPlan
    let save: (String, String, Int) async -> Bool
    @State private var cadence: String
    @State private var day: Date
    @State private var hour: Int
    @State private var problem: String?
    @State private var working = false
    @Environment(\.dismiss) private var dismiss
    @Environment(LanguageSettings.self) private var l

    init(plan: AutoPlan, save: @escaping (String, String, Int) async -> Bool) {
        self.plan = plan
        self.save = save
        var ahead: (day: String, hour: Int)?
        if let next = plan.nextRunAt, next > Date() { ahead = AutoSchedule.slotOf(next) }
        let start = ahead ?? AutoSchedule.suggested()
        _cadence = State(initialValue: plan.cadence)
        _day = State(initialValue: AutoSchedule.slotAt(day: start.day, hour: 12) ?? Date())
        _hour = State(initialValue: ahead == nil ? start.hour : plan.runHour)
    }

    var body: some View {
        NavigationStack {
            Form {
                DatePicker(l.t("auto.day"), selection: $day,
                           in: Date().addingTimeInterval(-86_400)...Date().addingTimeInterval(Double(AutoSchedule.maxAheadDays) * 86_400),
                           displayedComponents: .date)
                    .tint(Brand.control)
                    .kuwaitDays()
                    .onChange(of: day) { problem = nil }
                Picker(l.t("auto.time"), selection: $hour) {
                    ForEach(0..<24, id: \.self) { value in
                        Text(AutoWording.hour(day: AutoSchedule.dayText(day), hour: value, language: l.current)).tag(value)
                    }
                }
                .onChange(of: hour) { problem = nil }
                Picker(l.t("auto.repeat"), selection: $cadence) {
                    ForEach(AutoSchedule.repeats, id: \.self) { value in Text(l.t(AutoSchedule.repeatKey(value))).tag(value) }
                }
                if let problem {
                    Text(l.t(problem)).font(.inter(13, .semibold)).foregroundStyle(Brand.danger)
                }
                Button(l.t("auto.save")) {
                    Task {
                        let dayText = AutoSchedule.dayText(day)
                        if let issue = AutoSchedule.problem(repeat: cadence, day: dayText, hour: hour) { problem = issue; return }
                        working = true
                        defer { working = false }
                        _ = await save(cadence, dayText, hour)
                    }
                }
                .disabled(working)
            }
            .navigationTitle(l.t("auto.reschedule"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { BarButton(l.t("common.close")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Another address from the book.
private struct AutoAddressSheet: View {
    let current: Int?
    let save: (Int) async -> Void
    @State private var addresses: [SavedAddress]?
    @State private var failed = false
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        NavigationStack {
            List {
                if let addresses {
                    if addresses.isEmpty {
                        Button(l.t("auto.addAddress")) { dismiss(); app.open(.addresses) }
                    }
                    ForEach(addresses) { address in
                        Button {
                            Task { await save(address.id) }
                        } label: {
                            HStack {
                                Text(address.label).foregroundStyle(Brand.ink)
                                Spacer()
                                if address.id == current { Image(systemName: "checkmark").foregroundStyle(Brand.navy) }
                            }
                        }
                    }
                } else if failed {
                    Button(l.t("delivery.loadFailed")) { Task { await read() } }
                } else {
                    ProgressView()
                }
            }
            .navigationTitle(l.t("auto.deliverTo"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { BarButton(l.t("common.close")) { dismiss() } }
            }
        }
        .presentationDetents([.medium])
        .task { await read() }
    }

    private func read() async {
        failed = false
        do { addresses = try await app.services.account.addresses() } catch {
            if APIError.from(error) != .cancelled { failed = true }
        }
    }
}
