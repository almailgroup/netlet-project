import SwiftUI

/// "Where you're signed in", on Your profile, as the website's
/// (`SignedInDevices` in `SignInSecurity.tsx`): every place the account is
/// signed in that NetLet can end (`auth.sessions`, migration 0098), this
/// phone first, each with what it is, when it was last used and from where,
/// and Sign out behind a question; "Sign out everywhere else" while there is
/// another. Not drawn until 0098 is pasted (`ready`). Ending this phone's own
/// session signs the app out here too.
struct SignedInDevicesCard: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @State private var list: API.SignedInSessions?
    @State private var ending: API.SignedInSession?
    @State private var endingAll = false
    @State private var working = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let list, list.ready {
                card(list.sessions)
            }
        }
        .task { await load() }
        .alert(
            l.t(ending?.current == true ? "sessions.endHereTitle" : "sessions.endTitle"),
            isPresented: Binding(get: { ending != nil }, set: { if !$0 { ending = nil } }),
            presenting: ending
        ) { session in
            Button(l.t(session.current ? "sessions.signOutHere" : "sessions.signOut"), role: .destructive) {
                Task { await end(session) }
            }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: { session in
            Text(l.t(session.current ? "sessions.endHereBody" : "sessions.endBody"))
        }
        .alert(l.t("sessions.endOthersTitle"), isPresented: $endingAll) {
            Button(l.t("sessions.signOutOthers"), role: .destructive) {
                Task { await endOthers() }
            }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text(l.t("sessions.endOthersBody", ["count": "\(others)"]))
        }
    }

    private var others: Int { list?.sessions.filter { !$0.current }.count ?? 0 }

    private func card(_ sessions: [API.SignedInSession]) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "laptopcomputer.and.iphone")
                    .font(.system(size: 18, weight: .regular))
                    .foregroundStyle(Brand.navy)
                    .frame(width: 44, height: 44)
                    .background(Circle().fill(Calm.sky))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(l.t("sessions.title"))
                        .font(.inter(17, .bold))
                        .foregroundStyle(Brand.ink)
                        .accessibilityAddTraits(.isHeader)
                    Text(l.t("sessions.note"))
                        .font(.inter(14))
                        .foregroundStyle(Brand.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(sessions.enumerated()), id: \.element.id) { index, session in
                    if index > 0 {
                        Rectangle()
                            .fill(Brand.cardLine)
                            .frame(height: 1)
                            .accessibilityHidden(true)
                    }
                    row(session)
                }
            }
            if others > 0 {
                Button {
                    guard !working else { return }
                    endingAll = true
                } label: {
                    Label(l.t("sessions.signOutOthers"), systemImage: "rectangle.portrait.and.arrow.right")
                }
                .buttonStyle(SecondaryButtonStyle())
                .disabled(working)
                .accessibilityIdentifier("sessions-sign-out-others")
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .panel()
        // An element of its own first, or the name would replace every name inside.
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("signed-in-devices")
    }

    private func row(_ session: API.SignedInSession) -> some View {
        HStack(spacing: 12) {
            Image(systemName: Self.onPhone(session.device) ? "iphone" : "laptopcomputer")
                .font(.system(size: 16))
                .foregroundStyle(Brand.muted)
                .frame(width: 22)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(deviceName(session))
                    .font(.inter(15, .semibold))
                    .foregroundStyle(Brand.ink)
                    .fixedSize(horizontal: false, vertical: true)
                if session.current {
                    Text(l.t("sessions.thisDevice"))
                        .font(.inter(12, .bold))
                        .foregroundStyle(Brand.success)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(Capsule().fill(Brand.success.opacity(0.12)))
                }
                Text(lastUsed(session))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button(l.t(session.current ? "sessions.signOutHere" : "sessions.signOut")) {
                guard !working else { return }
                ending = session
            }
            .font(.inter(14, .bold))
            .foregroundStyle(Brand.danger)
            .frame(minHeight: 44)
            .buttonStyle(.tap)
            .disabled(working)
            .accessibilityLabel(Text(verbatim: "\(l.t(session.current ? "sessions.signOutHere" : "sessions.signOut")): \(deviceName(session))"))
        }
        .padding(.vertical, 10)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(session.current ? "session-this-device" : "session-row")
    }

    /// A phone's or a tablet's sign-in is drawn as one, the website's rule.
    nonisolated static func onPhone(_ device: String?) -> Bool {
        guard let device else { return false }
        return device.range(of: "iPhone|Android|iPad|NetLet/", options: [.regularExpression, .caseInsensitive]) != nil
    }

    private func deviceName(_ session: API.SignedInSession) -> String {
        guard let device = session.device?.trimmingCharacters(in: .whitespaces), !device.isEmpty else {
            return l.t("sessions.unknownDevice")
        }
        return "\u{2068}\(device)\u{2069}"
    }

    private func lastUsed(_ session: API.SignedInSession) -> String {
        let when = l.t("sessions.lastUsed", ["when": OrderWording.dateTime(session.lastSeenAt, language: l.current)])
        guard let address = session.address, !address.isEmpty else { return when }
        return "\(when) · \u{2066}\(address)\u{2069}"
    }

    private func load() async {
        if let answer = try? await app.services.api.call(API.signedInSessions) { list = answer }
    }

    private func end(_ session: API.SignedInSession) async {
        guard !working else { return }
        working = true
        defer { working = false }
        do {
            let answer = try await app.services.api.call(API.endSession, .init(id: session.id))
            Haptics.succeeded()
            if answer.signedOut || session.current {
                // The server ended this phone's own session and its cookie:
                // the app forgets the account here as Sign out does.
                await app.signOut()
                return
            }
            app.toast(l.t("sessions.ended"))
        } catch {
            say(error)
        }
        await load()
    }

    private func endOthers() async {
        guard !working else { return }
        working = true
        defer { working = false }
        do {
            let answer = try await app.services.api.call(API.endOtherSessions)
            Haptics.succeeded()
            app.toast(l.t("sessions.endedOthers", ["count": "\(answer.ended)"]))
        } catch {
            say(error)
        }
        await load()
    }

    private func say(_ error: Error) {
        Haptics.refused()
        let failure = APIError.from(error)
        if failure != .cancelled { app.toast(l.t(failure.messageKey(knownKey: Phrasebook.shared.has))) }
    }
}
