import SwiftUI

/// The reset mail's six-digit code and the new password, on one screen — the
/// web's `ResetByCode`, drawn under sign-in's "Check your email" and under
/// "Your profile"'s "Forgot your current password?". The link in the same
/// mail still works; this is the way the form asks for.
struct ResetByCodeFields: View {
    let email: String
    /// Saving signed in: the account, as the server answered it.
    let signedIn: (User) async -> Void
    /// The new password is set and the account has two-step sign-in on. A
    /// caller with a step of its own for it takes it there; without one, the
    /// second step opens as a sheet over the form.
    var secondStep: ((String) -> Void)? = nil
    /// A sign-up whose code never came back: its own code step takes it from here.
    var verify: ((String, String) -> Void)? = nil
    @Environment(AppModel.self) private var app

    var body: some View {
        ModelHost(make: { ResetByCodeModel(email: email, account: app.services.account) }) { model in
            ResetByCodeForm(model: model, signedIn: signedIn, secondStep: secondStep, verify: verify)
        }
    }
}

private struct ResetByCodeForm: View {
    @Bindable var model: ResetByCodeModel
    let signedIn: (User) async -> Void
    let secondStep: ((String) -> Void)?
    let verify: ((String, String) -> Void)?
    /// The second step's ticket, while its sheet is up.
    @State private var ticket: String?
    @Environment(LanguageSettings.self) private var l
    @FocusState private var focus: Field?

    enum Field: Hashable { case code, password, again }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                Text(l.t("auth.codeLabel"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Brand.ink)
                    .accessibilityHidden(true)
                CodeBoxes(
                    code: $model.code,
                    label: l.t("auth.codeLabel"),
                    invalid: model.tried && (model.codeProblem != nil || model.refusalIsCode),
                    focus: $focus,
                    field: .code
                )
                .onChange(of: model.code) { _, value in
                    model.codeChanged()
                    // A whole code moves on to the password, the way a phone's own fields do.
                    if Validation.normaliseCode(value).count == 6, model.password.isEmpty { focus = .password }
                }
                FieldProblem(key: model.tried ? (model.codeProblem ?? (model.refusalIsCode ? model.refusal : nil)) : nil)
            }
            VStack(alignment: .leading, spacing: 10) {
                LabeledField(
                    label: l.t("account.newPassword"),
                    text: $model.password,
                    problem: model.tried ? model.passwordProblem : nil,
                    content: .newPassword,
                    secure: true,
                    leftToRight: true
                )
                .focused($focus, equals: .password)
                .onChange(of: model.password) { _, _ in model.passwordChanged() }
                PasswordMeter(password: model.password)
            }
            LabeledField(
                label: l.t("auth.passwordAgainLabel"),
                text: $model.again,
                problem: model.tried ? model.againProblem : nil,
                content: .newPassword,
                secure: true,
                leftToRight: true
            )
            .focused($focus, equals: .again)
            if let refusal = model.refusal, !model.refusalIsCode {
                FieldProblem(key: refusal)
            }
            Button {
                Task { await save() }
            } label: {
                if model.working {
                    HStack(spacing: 8) { ProgressView().tint(.white); Text(l.t("auth.signingIn")) }
                } else {
                    Text(l.t("auth.newPasswordSave"))
                }
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(model.working)
        }
        .secondStepSheet(ticket: $ticket, signedIn: signedIn)
    }

    private func save() async {
        switch await model.finish() {
        case .signedIn(let user)?:
            await signedIn(user)
        case .verify(let email, let password)?:
            verify?(email, password)
        case .secondStep(let held)?:
            if let secondStep { secondStep(held) } else { ticket = held }
        case nil:
            Haptics.refused()
            if model.codeProblem != nil || model.refusalIsCode { focus = .code } else if model.passwordProblem == nil, model.againProblem != nil { focus = .again } else { focus = .password }
        }
    }
}
