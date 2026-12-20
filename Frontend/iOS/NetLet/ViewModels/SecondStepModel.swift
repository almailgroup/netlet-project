import Foundation
import Observation

/// The second step of signing in, for an account with two-step sign-in on —
/// the web's `SecondStep` (`AuthForm.tsx`).
///
/// The password, the emailed code, Apple, Google, Face ID or a reset was
/// right, and the server answered with a five-minute ticket instead of a
/// session (`auth.twoStepNeeded`, `APIError.twoStepNeeded`). This asks for
/// the six-digit code from the authenticator app — or one of the backup codes
/// saved when it was set up — and spends both on `auth.twoStepVerify`, which
/// signs in. Each code works once; misses count, as a password's do.
@Observable
@MainActor
final class SecondStepModel {
    let ticket: String
    /// What was typed: six digits from the app, or a backup code.
    var code = ""
    /// A backup code rather than the app's.
    var usesBackup = false {
        didSet {
            guard usesBackup != oldValue else { return }
            code = ""
            tried = false
            refusal = nil
        }
    }
    /// Set once Verify is pressed: the problem arrives with Verify and leaves with the fix.
    private(set) var tried = false
    private(set) var working = false
    /// What the server said: a wrong code, a ticket that ran out, the throttle.
    private(set) var refusal: String?
    private let account: AccountServicing

    init(ticket: String, account: AccountServicing) {
        self.ticket = ticket
        self.account = account
    }

    /// The app's code is six digits (Arabic-Indic ones read as digits); a
    /// backup code is whatever was saved, so it only has to be there.
    var codeProblem: String? {
        if usesBackup {
            return code.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "twoStep.backupRequired" : nil
        }
        // The authenticator's code, not the email's: "Enter the 6 digits the app shows."
        return Validation.normaliseCode(code).count == 6 ? nil : "twoStep.codeShape"
    }

    /// The ticket ran out, or was spent elsewhere: only signing in again helps.
    var expired: Bool { refusal == "auth.twoStepExpired" }

    /// What is sent: the six digits, or the backup code as typed, trimmed.
    var sentCode: String {
        usesBackup ? code.trimmingCharacters(in: .whitespacesAndNewlines) : Validation.normaliseCode(code)
    }

    func codeChanged() {
        if refusal != nil, !expired { refusal = nil }
    }

    /// Verify. Answers the account once signed in.
    func verify() async -> API.TwoStepSignedIn? {
        tried = true
        guard codeProblem == nil, !working else { return nil }
        refusal = nil
        working = true
        defer { working = false }
        do {
            return try await account.twoStepVerify(ticket: ticket, code: sentCode)
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled { refusal = failure.messageKey(knownKey: Phrasebook.shared.has) }
            return nil
        }
    }
}
