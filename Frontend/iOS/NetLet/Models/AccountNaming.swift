import Foundation

/// An account as the portal's people meet one — the web's `contactLine` and
/// `accountName` in `components/admin/account.ts`. An account made with a
/// phone alone has no email (migration 0077): the desks printed a blank where
/// the address goes, so its number says who it is.
enum AccountNaming {
    /// How to reach it: the email, else the number as people read one
    /// ("+965 5012 3456", `shownPhone`), else nil.
    static func contact(email: String?, phone: String?) -> String? {
        if let email, !email.isEmpty { return email }
        if let phone, !phone.isEmpty { return "+\(PhoneNumber.countryCode) \(PhoneNumber.display(phone))" }
        return nil
    }

    /// What it is called: the name, else the email or the number.
    static func name(_ name: String?, email: String?, phone: String?) -> String? {
        if let name, !name.isEmpty { return name }
        return contact(email: email, phone: phone)
    }

    /// A number somebody typed, written as it is read out ("+965 5000 1111")
    /// when it is a Kuwaiti one, else as typed — the web's `readableNumber`.
    static func readable(_ typed: String) -> String {
        guard let phone = PhoneNumber.normalise(typed) else { return typed }
        return "+\(PhoneNumber.countryCode) \(PhoneNumber.display(phone))"
    }
}
