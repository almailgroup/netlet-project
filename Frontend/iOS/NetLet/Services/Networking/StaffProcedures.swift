import Foundation

/// One role on NetLet's team — `team.desk`'s `roles`, `Shared/inventory/team.ts`.
/// A ready-made role carries its `slug` (`manager`, `finance`, `hr`…) and keeps
/// its name in the dictionary unless NetLet gave it one of its own.
struct TeamRoleRow: Decodable, Sendable, Identifiable, Hashable {
    let id: Int
    let slug: String?
    let name: String?
    let nameAr: String?
    let areas: [String]
    /// How many people hold it.
    let members: Int
    /// A role NetLet made that nobody holds; a ready-made role is never deleted.
    let deletable: Bool

    /// `roleName`: its own name in this language, the other language's, or the ready-made one's.
    @MainActor
    func shownName(_ l: LanguageSettings) -> String {
        let own = l.current == .ar ? (nameAr ?? name) : (name ?? nameAr)
        if let own, !own.isEmpty { return own }
        if let slug { return l.t("team.role.\(slug)") }
        return ""
    }
}

/// One person on the admin side: a full administrator (`roleId` nil) or a
/// member holding a role, with what the person reading may do to them —
/// the server's answer, so the page draws only what the API accepts.
struct TeamMemberRow: Decodable, Sendable, Identifiable, Hashable {
    let userId: Int
    let name: String?
    let email: String?
    /// Who it is when there is no email; absent from an older server.
    var phone: String? = nil
    let roleId: Int?
    let owner: Bool
    let you: Bool
    let addedAt: Date?
    let addedBy: String?
    let lastSignedIn: Date?
    let mayChange: Bool
    let mayRemove: Bool
    let mayMakeFull: Bool
    /// A full administrator may change this person's name, email and
    /// password (`teamDetailsRefusal`); absent from an older server.
    var mayEdit: Bool? = nil
    /// Whether they set two-step sign-in up; nil before migration 0098.
    var twoStepOn: Bool? = nil

    var id: Int { userId }
    var editable: Bool { mayEdit == true }
    var shownName: String { AccountNaming.name(name, email: email, phone: phone) ?? "#\(userId)" }
    var contact: String? { AccountNaming.contact(email: email, phone: phone) }
}

/// NetLet's team page — `team.desk`. `ready` false before migration 0090.
struct TeamDesk: Decodable, Sendable {
    let ready: Bool
    let roles: [TeamRoleRow]
    let members: [TeamMemberRow]
    /// Only a full administrator changes what a role opens, or makes one.
    let mayEditRoles: Bool
    /// Only a full administrator makes somebody one.
    let mayMakeFull: Bool
    /// Whether members holding a role must use two-step sign-in — a full
    /// administrator's switch; absent from an older server.
    var twoStep: TeamTwoStep? = nil
}

/// `team.desk`'s `twoStep`: `ready` false before migration 0098.
struct TeamTwoStep: Decodable, Sendable, Hashable {
    let ready: Bool
    let teamRequired: Bool
    let mayChange: Bool
}

/// What `team.editMember` changed: `name`, `email`, `password`.
struct TeamDetailsChanged: Decodable, Sendable {
    let changed: [String]
}

struct TeamAdded: Decodable, Sendable {
    let userId: Int
}

struct TeamRoleMade: Decodable, Sendable {
    let id: Int
}

extension API {
    struct TeamAdd: Encodable, Sendable {
        /// An email, or a Kuwaiti mobile for an account made with a phone.
        let account: String
        /// Null makes a full administrator.
        let roleId: OrNull<Int>
    }

    struct TeamCreate: Encodable, Sendable {
        let email: String
        let password: String
        let name: OrNull<String>
        let roleId: OrNull<Int>
    }

    struct TeamSetRole: Encodable, Sendable {
        let userId: Int
        let roleId: OrNull<Int>
    }

    struct TeamMember: Encodable, Sendable {
        let userId: Int
    }

    struct TeamRoleInput: Encodable, Sendable {
        let name: String
        let nameAr: String
        let areas: [String]
    }

    struct TeamRoleUpdate: Encodable, Sendable {
        let id: Int
        let name: String
        let nameAr: String
        let areas: [String]
    }

    struct TeamRoleId: Encodable, Sendable {
        let id: Int
    }

    struct TeamSetTwoStep: Encodable, Sendable {
        let required: Bool
    }

    /// Only what changed is sent: a field left nil is left as it is, and a
    /// name sent as null takes the member's name away.
    struct TeamEditMember: Encodable, Sendable {
        let userId: Int
        let name: OrNull<String>?
        let email: String?
        let password: String?
        /// The administrator's own password or authenticator code, for a new email or password.
        let confirm: String?
    }

    static let teamDesk = Procedure<NoInput, TeamDesk>(query: "team.desk")
    static let teamAdd = Procedure<TeamAdd, TeamAdded>(mutation: "team.add")
    static let teamCreate = Procedure<TeamCreate, TeamAdded>(mutation: "team.create")
    static let teamSetRole = Procedure<TeamSetRole, Acknowledged>(mutation: "team.setRole")
    static let teamRemove = Procedure<TeamMember, Acknowledged>(mutation: "team.remove")
    static let teamRoleCreate = Procedure<TeamRoleInput, TeamRoleMade>(mutation: "team.roles.create")
    static let teamRoleUpdate = Procedure<TeamRoleUpdate, Acknowledged>(mutation: "team.roles.update")
    static let teamRoleDelete = Procedure<TeamRoleId, Acknowledged>(mutation: "team.roles.delete")
    static let teamSetTwoStep = Procedure<TeamSetTwoStep, Acknowledged>(mutation: "team.setTwoStep")
    static let teamEditMember = Procedure<TeamEditMember, TeamDetailsChanged>(mutation: "team.editMember")
}
