import SwiftUI

// MARK: - Delivery companies

/// The delivery companies NetLet works with — the web's `/admin/couriers`:
/// each company's contact, its details as facts, its drivers, and a company
/// added or changed in a sheet (migration 0097, on the owner's word: "expand
/// the options available for creating a delivery company"). A driver's login
/// is made here and handed over ("create a new delivery account … you give it
/// to the delivery person"). Suspending a company asks first.
struct PortalCouriersView: View {
    @State private var list: CourierDetailsList?
    @State private var failed: APIError?
    @State private var suspending: CourierDetails?
    @State private var adding = false
    @State private var editing: CourierDetails?
    @State private var busy = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let ready = list?.ready ?? true
        PortalScreen(title: l.t("admin.couriers"), intro: l.t("admin.couriersNote"), refresh: { await load() }) {
            if let list, !list.ready {
                PortalNotice(text: l.t("courier.notOpen"), tone: .warning)
            }
            Button { adding = true } label: { Label(l.t("courier.add"), systemImage: "plus") }
                .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                .accessibilityIdentifier("courier-add")
            if let list {
                if list.companies.isEmpty {
                    PortalEmpty(text: l.t("dispatch.noCompanies"))
                } else {
                    ForEach(list.companies) { company in
                        PortalCard {
                            header(company, ready: ready)
                            CourierFacts(company: company)
                            Divider()
                            CourierDriversSection(courierId: company.id, companyName: company.name) { await load() }
                        }
                    }
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .task { await load() }
        .sheet(isPresented: $adding) {
            CourierFormSheet(title: l.t("dispatch.newCourier"), initial: CourierDraft(), ready: ready, saveLabel: l.t("dispatch.create")) { draft in
                await save(draft, ready: ready, courierId: nil)
            }
            .languageDirection()
        }
        .sheet(item: $editing) { company in
            CourierFormSheet(title: l.t("courier.edit"), initial: CourierRules.draft(of: company), ready: ready, saveLabel: l.t("courier.save")) { draft in
                await save(draft, ready: true, courierId: company.id)
            }
            .languageDirection()
        }
        .confirmationDialog(suspending.map { l.t("dispatch.suspendTitle", ["name": $0.name]) } ?? "",
                            isPresented: Binding(get: { suspending != nil }, set: { if !$0 { suspending = nil } }), titleVisibility: .visible) {
            Button(l.t("dispatch.suspend"), role: .destructive) {
                if let company = suspending { Task { await setStatus(company, "suspended") } }
            }
            Button(l.t("common.cancel"), role: .cancel) { suspending = nil }
        } message: {
            Text(l.t("dispatch.suspendBody"))
        }
    }

    private func header(_ company: CourierDetails, ready: Bool) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "building.2")
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 46, height: 46)
                .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.tint))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(company.name + (company.nameAr.map { " · \($0)" } ?? ""))
                    .font(.inter(16, .bold))
                    .foregroundStyle(Brand.navy)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                let contact = [company.contactName, company.contactPhone.map(AccountNaming.readable), company.contactEmail]
                    .compactMap { $0 }.filter { !$0.isEmpty }
                if !contact.isEmpty {
                    Text(contact.map(latin).joined(separator: " · ")).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                FlowLayout(spacing: 8) {
                    StatusPill(label: l.t(company.status == "active" ? "dispatch.statusActive" : "dispatch.statusSuspended"),
                               tone: .portal(company.status == "active" ? "good" : "danger"))
                    if ready {
                        Button { editing = company } label: { Label(l.t("courier.edit"), systemImage: "pencil") }
                            .buttonStyle(PortalSmallButtonStyle())
                    }
                    if company.status == "active" {
                        Button { suspending = company } label: { Text(l.t("dispatch.suspend")) }
                            .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                            .disabled(busy)
                    } else {
                        Button { Task { await setStatus(company, "active") } } label: { Text(l.t("dispatch.restore")) }
                            .buttonStyle(PortalSmallButtonStyle())
                            .disabled(busy)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func load() async {
        do {
            list = try await app.services.api.call(API.courierDetails)
            failed = nil
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, list == nil { failed = failure }
        }
    }

    private func setStatus(_ company: CourierDetails, _ status: String) async {
        busy = true
        defer {
            busy = false
            suspending = nil
        }
        if await app.attempt(feel: status == "suspended" ? .off : .on, fallback: "admin.saveFailed", { _ = try await app.services.api.call(API.setCourierStatus, .init(courierId: company.id, status: status)) }) {
            await load()
        }
    }

    /// Records a new company or saves one; true once the server took it.
    private func save(_ draft: CourierDraft, ready: Bool, courierId: Int?) async -> Bool {
        let form = CourierRules.request(draft, ready: ready)
        let api = app.services.api
        let ok: Bool
        if let courierId {
            ok = await app.attempt(done: "courier.saved", fallback: "admin.saveFailed") { _ = try await api.call(API.updateCourier, .init(courierId: courierId, form: form)) }
        } else {
            ok = await app.attempt(done: "dispatch.created", fallback: "admin.saveFailed") { _ = try await api.call(API.createCourier, form) }
        }
        if ok { await load() }
        return ok
    }
}

/// What a company does, as facts with their symbols: its office, where it
/// delivers, when, what it drives, its cash, its papers, where it is paid,
/// and NetLet's own notes.
private struct CourierFacts: View {
    let company: CourierDetails
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let facts = lines
        let vehicles = CourierRules.vehicles.filter { company.vehicles?.contains($0) == true }
        if !facts.isEmpty || !vehicles.isEmpty || company.notes?.isEmpty == false {
            VStack(alignment: .leading, spacing: 10) {
                if !vehicles.isEmpty {
                    FlowLayout(spacing: 8) {
                        ForEach(vehicles, id: \.self) { vehicle in
                            Label(l.t(ShippingWords.vehicle(vehicle)), systemImage: CourierVehicle.symbol(vehicle))
                                .font(.inter(13, .semibold))
                                .foregroundStyle(Brand.navy)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 7)
                                .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.tint))
                        }
                    }
                }
                ForEach(Array(facts.enumerated()), id: \.offset) { _, fact in
                    Label { Text(fact.text).fixedSize(horizontal: false, vertical: true) } icon: { Image(systemName: fact.symbol) }
                        .font(.inter(13, fact.loud ? .bold : .regular))
                        .foregroundStyle(fact.loud ? Brand.danger : Brand.body)
                }
                if let notes = company.notes, !notes.isEmpty {
                    VStack(alignment: .leading, spacing: 3) {
                        Label(l.t("courier.notesTitle"), systemImage: "note.text").font(.inter(12, .bold)).foregroundStyle(Brand.navy)
                        Text(notes).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.well))
                }
            }
        }
    }

    private struct Fact {
        let symbol: String
        let text: String
        var loud = false
    }

    private var lines: [Fact] {
        var facts: [Fact] = []
        let reference = ReferenceData.shared
        if let office = reference.governorate(id: company.governorate)?.name(l.current) {
            facts.append(Fact(symbol: "mappin", text: l.t("courier.factOffice", ["area": office])))
        }
        if let areas = company.areas, !areas.isEmpty, areas.count < CourierRules.governorates.count {
            let names = areas.map { reference.governorate(id: $0)?.name(l.current) ?? $0 }
            facts.append(Fact(symbol: "map", text: l.t("courier.factCovers", ["areas": l.list(names)])))
        }
        let days = CourierRules.weekDays.filter { company.workDays?.contains($0) == true }.map { CourierWeek.name($0, language: l.current) }
        let hours = [company.worksFrom, company.worksUntil].compactMap { $0.map { String($0.prefix(5)) } }
        if !days.isEmpty || hours.count == 2 {
            let text = ([l.list(days)].filter { !$0.isEmpty } + (hours.count == 2 ? [latin("\(hours[0])–\(hours[1])")] : [])).joined(separator: " ")
            facts.append(Fact(symbol: "clock", text: text))
        }
        if !company.collectsCash {
            facts.append(Fact(symbol: "banknote", text: l.t("courier.factNoCash")))
        } else if let limit = company.cashLimit.flatMap({ Money(amount: $0) }) {
            facts.append(Fact(symbol: "banknote", text: l.t("courier.factCashUpTo", ["amount": limit.formatted(l.current)])))
        }
        if let number = company.commercialRegistration, !number.isEmpty {
            facts.append(Fact(symbol: "doc.text", text: l.t("courier.factCr", ["number": latin(number)])))
        }
        let today = StoreRules.kuwaitDay(Date())
        let state = CourierRules.licenceState(company.licenceExpiresOn, today: today)
        if state != "none", let day = company.licenceExpiresOn {
            let shown = OrderWording.day(day, language: l.current)
            let key = state == "expired" ? "courier.licenceExpired" : state == "soon" ? "courier.licenceSoon" : "courier.licenceValid"
            facts.append(Fact(symbol: "checkmark.seal", text: l.t(key, ["date": shown]), loud: state == "expired"))
        }
        if let iban = company.payoutIban, iban.count > 8 {
            facts.append(Fact(symbol: "building.columns", text: l.t("courier.factPayout", ["iban": latin("\(iban.prefix(4)) •••• \(iban.suffix(4))")])))
        }
        return facts
    }
}

/// The symbols for what a company drives, and a week day's name.
enum CourierVehicle {
    static func symbol(_ vehicle: String) -> String {
        switch vehicle {
        case "bike": return "bicycle"
        case "car": return "car"
        case "van": return "bus"
        default: return "truck.box"
        }
    }
}

enum CourierWeek {
    /// A week day's name in the page's language, from a known Sunday.
    @MainActor
    static func name(_ day: String, language: Language, short: Bool = true) -> String {
        let index = CourierRules.weekDays.firstIndex(of: day) ?? 0
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        let date = calendar.date(from: DateComponents(year: 2024, month: 1, day: 7 + index, hour: 12)) ?? Date()
        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.locale = Locale(identifier: language == .ar ? "ar-KW@numbers=latn" : "en_GB")
        formatter.dateFormat = short ? "EEE" : "EEEE"
        return formatter.string(from: date)
    }
}

/// A company's details in a sheet, for a new company and for changing one:
/// grouped by what they are for, every box held to `CourierRules.problems`
/// with its problem said under it on Save. Before 0097 it is the four fields
/// the table had.
private struct CourierFormSheet: View {
    let title: String
    let initial: CourierDraft
    let ready: Bool
    let saveLabel: String
    let save: (CourierDraft) async -> Bool
    @State private var draft = CourierDraft()
    @State private var tried = false
    @State private var saving = false
    @State private var started = false
    @Environment(\.dismiss) private var dismiss
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    group(l.t("courier.sectionCompany"), symbol: "building.2") {
                        field("dispatch.companyName", $draft.name, problem: .name, limit: CourierRules.limits.name)
                        LabeledField(label: optional("dispatch.companyNameAr"), text: $draft.nameAr, limit: CourierRules.limits.nameAr)
                            .environment(\.layoutDirection, .rightToLeft)
                        if ready { field("courier.contactName", $draft.contactName, optional: true, limit: CourierRules.limits.contactName) }
                        field("dispatch.companyPhone", $draft.contactPhone, optional: true, problem: .contactPhone, keyboard: .phonePad, leftToRight: true, limit: CourierRules.limits.contactPhone)
                        field("dispatch.companyEmail", $draft.contactEmail, optional: true, problem: .contactEmail, keyboard: .emailAddress, leftToRight: true, limit: CourierRules.limits.contactEmail)
                    }
                    if ready {
                        group(l.t("courier.sectionOffice"), symbol: "mappin.and.ellipse") {
                            field("courier.addressLine", $draft.addressLine, optional: true, limit: CourierRules.limits.addressLine)
                            ChoiceField(label: optional("courier.governorate"),
                                        current: draft.governorate.isEmpty ? nil : draft.governorate,
                                        placeholder: l.t("courier.chooseGovernorate"),
                                        options: [("", l.t("courier.chooseGovernorate"))] + CourierRules.governorates.map { ($0, ReferenceData.shared.governorate(id: $0)?.name(l.current) ?? $0) }) {
                                draft.governorate = $0 ?? ""
                            }
                        }
                        group(l.t("courier.sectionPapers"), symbol: "doc.text") {
                            field("courier.commercialRegistration", $draft.commercialRegistration, optional: true, leftToRight: true, limit: CourierRules.limits.commercialRegistration)
                            field("courier.tradeLicence", $draft.tradeLicence, optional: true, leftToRight: true, limit: CourierRules.limits.tradeLicence)
                            Toggle(l.t("courier.licenceExpiresOn"), isOn: Binding(get: { !draft.licenceExpiresOn.isEmpty }, set: { on in
                                draft.licenceExpiresOn = on ? (draft.licenceExpiresOn.isEmpty ? StoreRules.kuwaitDay(Date()) : draft.licenceExpiresOn) : ""
                            }))
                            .font(.inter(14, .semibold))
                            if !draft.licenceExpiresOn.isEmpty {
                                DatePicker(l.t("courier.licenceExpiresOn"), selection: dayBinding, displayedComponents: .date)
                                    .tint(Brand.control)
                                    .labelsHidden()
                                    .kuwaitDays()
                            }
                        }
                        group(l.t("courier.sectionWork"), symbol: "clock") {
                            chips(l.t("courier.areas"), hint: l.t("courier.areasHint"), options: CourierRules.governorates.map { ($0, ReferenceData.shared.governorate(id: $0)?.name(l.current) ?? $0) }, chosen: $draft.areas)
                            chips(l.t("courier.workDays"), options: CourierRules.weekDays.map { ($0, CourierWeek.name($0, language: l.current, short: false)) }, chosen: $draft.workDays)
                            Toggle(l.t("courier.workingHours"), isOn: Binding(get: { !draft.worksFrom.isEmpty }, set: { on in
                                draft.worksFrom = on ? "09:00" : ""
                                draft.worksUntil = on ? "21:00" : ""
                            }))
                            .font(.inter(14, .semibold))
                            if !draft.worksFrom.isEmpty {
                                HStack(spacing: 16) {
                                    timePicker("courier.worksFrom", $draft.worksFrom)
                                    timePicker("courier.worksUntil", $draft.worksUntil)
                                }
                                if let problem = shown(.worksFrom) ?? shown(.worksUntil) {
                                    Text(problem).font(.inter(12, .semibold)).foregroundStyle(Brand.danger)
                                }
                            }
                        }
                        group(l.t("courier.sectionVehicles"), symbol: "truck.box") {
                            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                                ForEach(CourierRules.vehicles, id: \.self) { vehicle in
                                    let on = draft.vehicles.contains(vehicle)
                                    Button {
                                        toggle(&draft.vehicles, vehicle, order: CourierRules.vehicles)
                                    } label: {
                                        VStack(spacing: 6) {
                                            Image(systemName: CourierVehicle.symbol(vehicle)).font(.system(size: 24, weight: .semibold))
                                            Text(l.t(ShippingWords.vehicle(vehicle))).font(.inter(13, .bold))
                                        }
                                        .foregroundStyle(on ? Brand.navy : Brand.body)
                                        .frame(maxWidth: .infinity, minHeight: 76)
                                        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(on ? Brand.tint : Brand.surface))
                                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(on ? Brand.navy : Brand.cardLine, lineWidth: on ? 2 : 1))
                                    }
                                    .buttonStyle(.tap)
                                    .accessibilityAddTraits(on ? .isSelected : [])
                                }
                            }
                        }
                        group(l.t("courier.sectionCash"), symbol: "banknote") {
                            Toggle(l.t("courier.collectsCash"), isOn: $draft.collectsCash).font(.inter(14, .semibold))
                            if draft.collectsCash {
                                field("courier.cashLimit", $draft.cashLimit, optional: true, hint: l.t("courier.cashLimitHint"), problem: .cashLimit, keyboard: .decimalPad, leftToRight: true, limit: 20)
                            }
                        }
                        group(l.t("courier.sectionPayout"), symbol: "building.columns") {
                            field("courier.payoutIban", $draft.payoutIban, optional: true,
                                  hint: StoreRules.ibanReadAs(draft.payoutIban).map { l.t("admin.ibanReadAs", ["iban": $0]) },
                                  problem: .payoutIban, leftToRight: true, limit: 42)
                            field("courier.payoutAccountName", $draft.payoutAccountName, optional: true, limit: CourierRules.limits.payoutAccountName)
                        }
                        group(l.t("courier.notes"), symbol: "note.text") {
                            LabeledField(label: optional("courier.notes"), text: $draft.notes, hint: l.t("courier.notesHint"), axis: .vertical, limit: CourierRules.limits.notes)
                        }
                    }
                    Button {
                        tried = true
                        guard CourierRules.problems(draft).isEmpty || (!ready && onlyBasicsFine) else { return }
                        Task {
                            saving = true
                            let ok = await save(draft)
                            saving = false
                            if ok { dismiss() }
                        }
                    } label: { Label(saveLabel, systemImage: "checkmark") }
                        .buttonStyle(PrimaryButtonStyle())
                        .disabled(saving)
                        .accessibilityIdentifier("courier-save")
                }
                .padding(16)
            }
            .background(Brand.ground)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    BarButton(l.t("common.cancel")) { dismiss() }
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .onAppear {
            guard !started else { return }
            started = true
            draft = initial
        }
    }

    /// Before 0097, only the company's own four fields are judged.
    private var onlyBasicsFine: Bool {
        let problems = CourierRules.problems(draft)
        return problems[.name] == nil && problems[.contactPhone] == nil && problems[.contactEmail] == nil
    }

    private func shown(_ field: CourierRules.Field) -> String? {
        guard tried, let problem = CourierRules.problems(draft)[field] else { return nil }
        return l.t(CourierRules.key(problem))
    }

    private func optional(_ key: String) -> String { "\(l.t(key)) (\(l.t("admin.optional")))" }

    private func field(_ key: String, _ text: Binding<String>, optional isOptional: Bool = false, hint: String? = nil, problem: CourierRules.Field? = nil,
                       keyboard: UIKeyboardType = .default, leftToRight: Bool = false, limit: Int) -> some View {
        LabeledField(label: isOptional ? optional(key) : l.t(key), text: text, hint: hint,
                     problem: problem.flatMap(shown), keyboard: keyboard, leftToRight: leftToRight, limit: limit)
    }

    private func group<Content: View>(_ title: String, symbol: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Label {
                Text(title).font(.inter(15, .bold)).foregroundStyle(Brand.navy)
            } icon: {
                Image(systemName: symbol).font(.system(size: 15, weight: .semibold)).foregroundStyle(Brand.navy)
                    .frame(width: 32, height: 32)
                    .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.tint))
            }
            .accessibilityAddTraits(.isHeader)
            content()
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Brand.surface))
    }

    private func chips(_ legend: String, hint: String? = nil, options: [(String, String)], chosen: Binding<[String]>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(legend).font(.inter(13, .semibold)).foregroundStyle(Brand.ink)
            if let hint { Text(hint).font(.inter(12)).foregroundStyle(Brand.muted) }
            FlowLayout(spacing: 8) {
                ForEach(options, id: \.0) { option in
                    let on = chosen.wrappedValue.contains(option.0)
                    Button {
                        toggle(&chosen.wrappedValue, option.0, order: options.map(\.0))
                    } label: {
                        HStack(spacing: 4) {
                            if on { Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)) }
                            Text(option.1).font(.inter(13, .semibold))
                        }
                        .foregroundStyle(on ? Color.white : Brand.body)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 38)
                        .background(Capsule().fill(on ? Brand.navyFill : Brand.surface))
                        .overlay(Capsule().stroke(on ? Color.clear : Brand.cardLine, lineWidth: 1))
                    }
                    .buttonStyle(.tap)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
    }

    private func toggle(_ list: inout [String], _ value: String, order: [String]) {
        if list.contains(value) { list.removeAll { $0 == value } } else { list = order.filter { list.contains($0) || $0 == value } }
    }

    private func timePicker(_ key: String, _ value: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(l.t(key)).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
            DatePicker(l.t(key), selection: Binding(get: { CourierTime.date(value.wrappedValue) }, set: { value.wrappedValue = CourierTime.text($0) }),
                       displayedComponents: .hourAndMinute)
                .tint(Brand.control)
                .labelsHidden()
                .kuwaitDays()
        }
    }

    private var dayBinding: Binding<Date> {
        Binding(get: { CourierTime.dayDate(draft.licenceExpiresOn) }, set: { draft.licenceExpiresOn = StoreRules.kuwaitDay($0) })
    }
}

/// `hh:mm` and a Kuwaiti day to and from the dates a picker takes, on Kuwait's clock.
enum CourierTime {
    private static var kuwait: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Asia/Kuwait") ?? TimeZone(secondsFromGMT: 3 * 3600)!
        return calendar
    }

    static func date(_ text: String) -> Date {
        let minutes = CourierRules.minutes(text) ?? 9 * 60
        return kuwait.date(from: DateComponents(year: 2024, month: 1, day: 7, hour: minutes / 60, minute: minutes % 60)) ?? Date()
    }

    static func text(_ date: Date) -> String {
        let parts = kuwait.dateComponents([.hour, .minute], from: date)
        return String(format: "%02d:%02d", parts.hour ?? 0, parts.minute ?? 0)
    }

    static func dayDate(_ day: String) -> Date {
        let parts = day.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return Date() }
        return kuwait.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12)) ?? Date()
    }
}

/// A company's drivers: who has a login, a new login made and handed over in
/// a sheet, and an account that already exists attached. Each login says
/// "Send a password link" where it has an email.
private struct CourierDriversSection: View {
    let courierId: Int
    let companyName: String
    let changed: () async -> Void
    @State private var members: [CourierMember]?
    @State private var email = ""
    @State private var removing: CourierMember?
    @State private var busy = false
    @State private var making = false
    @State private var attaching = false
    /// Add was pressed: what is wrong with the address is said under it.
    @State private var tried = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label(l.t("courier.drivers"), systemImage: "truck.box")
                .font(.inter(15, .bold)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
            if let members {
                if members.isEmpty {
                    Text(l.t("courier.noDrivers")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                } else {
                    ForEach(members) { member in row(member) }
                }
            } else {
                ProgressView().tint(Brand.navy)
            }
            FlowLayout(spacing: 8) {
                Button { making = true } label: { Label(l.t("courier.newDriver"), systemImage: "person.badge.plus") }
                    .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                    .accessibilityIdentifier("courier-new-driver")
                Button { attaching.toggle() } label: { Label(l.t("courier.attachExisting"), systemImage: "link") }
                    .buttonStyle(PortalSmallButtonStyle())
            }
            if attaching {
                // An email, or the number of a driver who signed up by phone.
                LabeledField(label: l.t("admin.accountField"), text: $email, hint: l.t("dispatch.addMemberNoteNumber"),
                             problem: tried ? Validation.accountProblem(email).map { l.t($0) } : nil,
                             keyboard: .emailAddress, leftToRight: true)
                Button {
                    tried = true
                    guard Validation.accountProblem(email) == nil else { return }
                    Task { await add() }
                } label: { Label(l.t("dispatch.addMember"), systemImage: "person.badge.plus") }
                    .buttonStyle(PortalSmallButtonStyle())
                    .disabled(busy)
            }
        }
        .task { await load() }
        .sheet(isPresented: $making) {
            NewDriverSheet(courierId: courierId, companyName: companyName) {
                await load()
                await changed()
            }
            .languageDirection()
        }
        .confirmationDialog(removing.map { l.t("dispatch.removeMemberTitle", ["name": $0.shownName]) } ?? "",
                            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), titleVisibility: .visible) {
            Button(l.t("admin.removeMember"), role: .destructive) {
                if let member = removing { Task { await remove(member) } }
            }
            Button(l.t("common.cancel"), role: .cancel) { removing = nil }
        } message: {
            Text(l.t("dispatch.removeMemberBody"))
        }
    }

    private func row(_ member: CourierMember) -> some View {
        HStack(spacing: 10) {
            Text(String((member.name?.isEmpty == false ? member.name! : member.shownName).prefix(1)).uppercased())
                .font(.inter(15, .heavy))
                .foregroundStyle(Calm.peachInk)
                .frame(width: 40, height: 40)
                .background(Circle().fill(Calm.peach))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                if let name = member.name, !name.isEmpty { Text(name).font(.inter(14, .semibold)).foregroundStyle(Brand.ink) }
                if let contact = member.contact {
                    Text(latin(contact)).font(.inter(12)).foregroundStyle(Brand.muted).lineLimit(1).truncationMode(.middle)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if member.email != nil {
                Button { Task { await sendReset(member) } } label: {
                    Image(systemName: "key").font(.system(size: 15)).foregroundStyle(Brand.navy).frame(width: 44, height: 44)
                }
                .buttonStyle(.tap)
                .disabled(busy)
                .accessibilityLabel(l.t("courier.sendReset"))
            }
            Button { removing = member } label: {
                Image(systemName: "trash").font(.system(size: 15)).foregroundStyle(Brand.danger).frame(width: 44, height: 44)
            }
            .buttonStyle(.tap)
            .disabled(busy)
            .accessibilityLabel(l.t("dispatch.removeMember", ["id": member.shownName]))
        }
    }

    private func load() async {
        members = (try? await app.services.api.call(API.courierMembers, .init(courierId: courierId))) ?? members ?? []
    }

    private func add() async {
        busy = true
        defer { busy = false }
        let address = email.trimmingCharacters(in: .whitespaces)
        if await app.attempt(done: "dispatch.memberAdded", feel: .attach, fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.addCourierMember, .init(courierId: courierId, account: address))
        }) {
            email = ""
            tried = false
            attaching = false
            await load()
            await changed()
        }
    }

    private func remove(_ member: CourierMember) async {
        busy = true
        defer {
            busy = false
            removing = nil
        }
        if await app.attempt(done: "dispatch.memberRemoved", feel: .delete, fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.removeCourierMember, .init(courierId: courierId, userId: member.userId))
        }) {
            await load()
            await changed()
        }
    }

    /// Says which of the two happened: "sent" when no mail could go is how
    /// somebody ends up waiting for an email that was never coming.
    private func sendReset(_ member: CourierMember) async {
        busy = true
        defer { busy = false }
        var answer: ResetSent?
        _ = await app.attempt(feel: .send, fallback: "admin.saveFailed") {
            answer = try await app.services.api.call(API.sendDriverReset, .init(courierId: courierId, userId: member.userId, locale: l.current.rawValue))
        }
        guard let answer else { return }
        app.toast(answer.sent ? l.t("admin.resetSentTo", ["email": answer.email ?? ""]) : l.t("admin.resetNotConfigured"))
    }
}

/// A driver's login, made in one step and then handed over: where to sign
/// in, the email and the password, with Copy and Share — once, from what was
/// typed here; NetLet keeps no copy it could show again.
private struct NewDriverSheet: View {
    let courierId: Int
    let companyName: String
    let made: () async -> Void
    @State private var name = ""
    @State private var email = ""
    @State private var password = ""
    @State private var tried = false
    @State private var busy = false
    @State private var handOver: (name: String, email: String, password: String)?
    @State private var copied = false
    @Environment(\.dismiss) private var dismiss
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let handOver {
                        handOverCard(handOver)
                    } else {
                        Text(l.t("courier.newDriverNote", ["host": host])).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                        LabeledField(label: l.t("courier.driverName"), text: $name,
                                     problem: tried && name.trimmingCharacters(in: .whitespaces).isEmpty ? l.t("courier.driverNameNeeded") : nil, limit: 255)
                        LabeledField(label: l.t("courier.driverEmail"), text: $email,
                                     problem: tried ? Validation.portalEmailProblem(email).map { l.t($0) } : nil,
                                     keyboard: .emailAddress, leftToRight: true, limit: 320)
                        LabeledField(label: l.t("courier.driverPassword"), text: $password,
                                     problem: tried && !Validation.checkPassword(password).acceptable ? l.t("admin.formNeedPassword", ["min": "\(ReferenceData.shared.rules.passwordFloor)"]) : nil,
                                     content: .newPassword, leftToRight: true)
                        Button { password = CourierRules.makePassword() } label: { Label(l.t("courier.suggestPassword"), systemImage: "wand.and.stars") }
                            .buttonStyle(SecondaryButtonStyle())
                        Button {
                            tried = true
                            guard !name.trimmingCharacters(in: .whitespaces).isEmpty, Validation.portalEmailProblem(email) == nil,
                                  Validation.checkPassword(password).acceptable else { return }
                            Task { await create() }
                        } label: { Label(l.t("courier.createDriver"), systemImage: "person.badge.plus") }
                            .buttonStyle(PrimaryButtonStyle())
                            .disabled(busy)
                    }
                }
                .padding(16)
            }
            .background(Brand.ground)
            .navigationTitle(l.t("courier.newDriver"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    BarButton(l.t(handOver == nil ? "common.cancel" : "courier.handDone")) { dismiss() }
                }
            }
        }
        // The password is on screen once it is made: not in the app switcher.
        .hiddenInAppSwitcher()
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(handOver != nil && !copied)
    }

    /// The delivery portal's address, from the shop's own.
    private var host: String {
        let shop = (app.services.configuration.baseURL.host() ?? "netlet.net").replacingOccurrences(of: "www.", with: "")
        return "delivery.\(shop)"
    }

    private func handOverCard(_ made: (name: String, email: String, password: String)) -> some View {
        let text = l.t("courier.handText", ["url": "https://\(host)", "email": made.email, "password": made.password])
        return VStack(alignment: .leading, spacing: 12) {
            Label(l.t("courier.handTitle", ["name": made.name]), systemImage: "checkmark.circle.fill")
                .font(.inter(17, .bold)).foregroundStyle(Brand.navy)
            ForEach([("courier.handWhere", host), ("courier.handEmail", made.email), ("courier.handPassword", made.password)], id: \.0) { row in
                VStack(alignment: .leading, spacing: 2) {
                    Text(l.t(row.0)).font(.inter(12, .bold)).foregroundStyle(Brand.muted)
                    Text(latin(row.1)).font(.system(size: 16, weight: .bold, design: .monospaced)).foregroundStyle(Brand.navy).textSelection(.enabled)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.well))
            }
            Text(l.t("courier.handOnce")).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 10) {
                Button {
                    Clipboard.copy(text, secret: true)
                    copied = true
                    app.toast(l.t("courier.handCopied"))
                } label: { Label(l.t(copied ? "courier.handCopied" : "courier.handCopy"), systemImage: copied ? "checkmark" : "doc.on.doc") }
                    .buttonStyle(SecondaryButtonStyle()).pressFeels(nil)
                ShareLink(item: text) { Label(l.t("courier.handShare"), systemImage: "square.and.arrow.up") }
                    .buttonStyle(SecondaryButtonStyle())
                    .simultaneousGesture(TapGesture().onEnded { copied = true })
            }
            Button { dismiss() } label: { Text(l.t("courier.handDone")) }
                .buttonStyle(PrimaryButtonStyle())
                .accessibilityIdentifier("courier-hand-done")
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Brand.navy, lineWidth: 2))
    }

    private func create() async {
        busy = true
        defer { busy = false }
        let request = API.NewDriver(courierId: courierId, name: name.trimmingCharacters(in: .whitespaces),
                                    email: email.trimmingCharacters(in: .whitespaces), password: password)
        var answer: DriverMade?
        _ = await app.attempt(done: "courier.driverCreated", feel: .replyEnded, fallback: "admin.saveFailed") {
            answer = try await app.services.api.call(API.addNewDriver, request)
        }
        guard let answer else { return }
        handOver = (name: request.name, email: answer.email, password: request.password)
        await made()
    }
}
