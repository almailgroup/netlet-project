import SwiftUI

/// The second step of signing in — the web's `SecondStep`. The authenticator
/// app's six digits in the sign-up code's boxes, sent by themselves on the
/// sixth, or a backup code typed whole; Verify; and a way back to sign in.
///
/// Drawn by the sign-in form in place of itself, and as a sheet where a
/// reset by code or a phone's code signed in and was asked for it
/// (`secondStepSheet`).
struct SecondStepPanel: View {
    let ticket: String
    /// Signed in: the account, as the server answered it.
    let signedIn: (User) async -> Void
    /// "Back to sign in": the ticket is dropped and the form starts again.
    let back: () -> Void
    @Environment(AppModel.self) private var app

    var body: some View {
        ModelHost(make: { SecondStepModel(ticket: ticket, account: app.services.account) }) { model in
            SecondStepForm(model: model, signedIn: signedIn, back: back)
        }
        .id(ticket)
    }
}

private struct SecondStepForm: View {
    @Bindable var model: SecondStepModel
    let signedIn: (User) async -> Void
    let back: () -> Void
    @Environment(LanguageSettings.self) private var l
    @Environment(AppModel.self) private var app
    @FocusState private var focus: Field?
    /// The six digits last sent by themselves, so the same six are not sent twice.
    @State private var lastTried: String?

    enum Field: Hashable { case code, backup }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button(action: back) {
                Label(l.t("auth.resetBack"), systemImage: "arrow.backward")
                    .font(.inter(14, .semibold))
                    .foregroundStyle(Brand.navy)
                    .frame(minHeight: 44)
            }
            .buttonStyle(.tap)
            .padding(.bottom, 12)
            Image(systemName: "lock.shield")
                .font(.system(size: 22, weight: .medium))
                .foregroundStyle(Brand.navy)
                .frame(width: 48, height: 48)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color(light: 0xEEF2F8, dark: 0x1A283D)))
                .accessibilityHidden(true)
            Text(l.t("twoStep.stepTitle"))
                .font(.inter(26, .heavy))
                .foregroundStyle(Brand.navy)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 18)
            Text(l.t(model.usesBackup ? "twoStep.backupBody" : "twoStep.stepBody"))
                .font(.inter(15))
                .lineSpacing(3)
                .foregroundStyle(Brand.body)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
            VStack(alignment: .leading, spacing: 14) {
                if model.usesBackup {
                    LabeledField(
                        label: l.t("twoStep.backupLabel"),
                        text: $model.code,
                        problem: model.tried ? model.codeProblem : nil,
                        content: .oneTimeCode,
                        leftToRight: true,
                        limit: 40,
                        fieldId: "second-step-backup"
                    )
                    .focused($focus, equals: .backup)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .onAppear { focus = .backup }
                    .onChange(of: model.code) { _, _ in model.codeChanged() }
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(l.t("twoStep.codeLabel"))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Brand.ink)
                            .accessibilityHidden(true)
                        CodeBoxes(
                            code: $model.code,
                            label: l.t("twoStep.codeLabel"),
                            invalid: model.tried && (model.codeProblem != nil || model.refusal == "auth.twoStepWrongCode"),
                            focus: $focus,
                            field: .code
                        )
                        .onAppear { focus = .code }
                        .onChange(of: model.code) { _, value in
                            model.codeChanged()
                            // Six digits send themselves, the sign-up code's rule.
                            let digits = Validation.normaliseCode(value)
                            if digits.count == 6, digits != lastTried, !model.working {
                                lastTried = digits
                                Task { await verify() }
                            }
                        }
                        if model.tried, let problem = model.codeProblem {
                            FieldProblem(key: problem)
                        }
                    }
                }
                if let refusal = model.refusal {
                    RefusalBox(key: refusal) {
                        if model.expired {
                            Button(l.t("auth.resetBack"), action: back)
                        }
                    }
                }
                Button {
                    lastTried = Validation.normaliseCode(model.code)
                    Task { await verify() }
                } label: {
                    if model.working {
                        HStack(spacing: 8) { ProgressView().tint(.white); Text(l.t("auth.verifying")) }
                    } else {
                        Text(l.t("twoStep.verify"))
                    }
                }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(model.working)
                .accessibilityIdentifier("second-step-verify")
                .padding(.top, 4)
                Button(l.t(model.usesBackup ? "twoStep.useApp" : "twoStep.useBackup")) {
                    model.usesBackup.toggle()
                    lastTried = nil
                }
                .font(.inter(14, .semibold))
                .foregroundStyle(Brand.navy)
                .underline()
                .frame(maxWidth: .infinity, minHeight: 44)
                .accessibilityIdentifier("second-step-switch")
            }
            .padding(.top, 22)
        }
    }

    private func verify() async {
        if let answer = await model.verify() {
            if answer.usedBackupCode { app.toast(l.t("twoStep.backupUsed")) }
            await signedIn(answer.user)
        } else {
            Haptics.refused()
            focus = model.usesBackup ? .backup : .code
        }
    }
}

extension View {
    /// A sheet with the second step, for a door that signed in somewhere the
    /// form is not — a reset by code, a phone's texted code. Closing it drops
    /// the ticket; the password, already changed by a reset, signs in again.
    func secondStepSheet(ticket: Binding<String?>, signedIn: @escaping (User) async -> Void) -> some View {
        sheet(item: Binding(
            get: { ticket.wrappedValue.map(SecondStepTicket.init) },
            set: { ticket.wrappedValue = $0?.id }
        )) { held in
            ScrollView {
                SecondStepPanel(ticket: held.id, signedIn: { user in
                    ticket.wrappedValue = nil
                    await signedIn(user)
                }, back: { ticket.wrappedValue = nil })
                .padding(.horizontal, 20)
                .padding(.vertical, 24)
            }
            .languageDirection()
        }
    }
}

/// A ticket, as a sheet's item.
private struct SecondStepTicket: Identifiable {
    let id: String
}
