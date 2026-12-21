package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable

/**
 * One role on NetLet's team — `team.desk`'s `roles` (`Shared/inventory/team.ts`).
 * A ready-made role carries its `slug` and keeps its name in the dictionary
 * unless NetLet gave it one of its own.
 */
@Serializable
data class TeamRole(
    val id: Int,
    val slug: String? = null,
    val name: String? = null,
    val nameAr: String? = null,
    val areas: List<String> = emptyList(),
    /** How many people hold it. */
    val members: Int = 0,
    /** A role NetLet made that nobody holds; a ready-made role is never deleted. */
    val deletable: Boolean = false,
) {
    /** `roleName`: its own name in this language, the other language's, or the ready-made one's key. */
    fun ownName(language: Language): String? {
        val own = if (language == Language.AR) nameAr?.takeIf(String::isNotBlank) ?: name else name?.takeIf(String::isNotBlank) ?: nameAr
        return own?.takeIf(String::isNotBlank)
    }
}

/**
 * One person on the admin side: a full administrator (`roleId` null) or a
 * member holding a role, with what the person reading may do to them — the
 * server's answer, so the page draws only what the API accepts.
 */
@Serializable
data class TeamMember(
    val userId: Int,
    val name: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val roleId: Int? = null,
    val owner: Boolean = false,
    val you: Boolean = false,
    val addedAt: String? = null,
    val addedBy: String? = null,
    val lastSignedIn: String? = null,
    val mayChange: Boolean = false,
    val mayRemove: Boolean = false,
    val mayMakeFull: Boolean = false,
    /** A full administrator may change their name, email and password (`teamDetailsRefusal`). */
    val mayEdit: Boolean = false,
    /** Whether they set two-step sign-in up; null before migration 0098. */
    val twoStepOn: Boolean? = null,
)

/** NetLet's team page — `team.desk`. `ready` false before migration 0090 is pasted. */
@Serializable
data class TeamDesk(
    val ready: Boolean,
    val roles: List<TeamRole> = emptyList(),
    val members: List<TeamMember> = emptyList(),
    /** Only a full administrator changes what a role opens, or makes one. */
    val mayEditRoles: Boolean = false,
    /** Only a full administrator makes somebody one. */
    val mayMakeFull: Boolean = false,
    /** Whether members holding a role must use two-step sign-in; absent from an older server. */
    val twoStep: TeamTwoStep? = null,
)

/** `team.desk`'s `twoStep`: a full administrator's switch, `ready` false before migration 0098. */
@Serializable
data class TeamTwoStep(
    val ready: Boolean = false,
    val teamRequired: Boolean = true,
    val mayChange: Boolean = false,
)

/** What `team.editMember` changed: `name`, `email`, `password`. */
@Serializable data class TeamDetailsChanged(val changed: List<String> = emptyList())

/**
 * A member's details as typed against what they hold — only what changed is
 * sent (`team.editMember`), a name emptied as null, and a new email or
 * password needs the administrator's own password or code.
 */
data class MemberChange(
    val nameChanged: Boolean,
    /** The new name, or null to take the name away; read only when [nameChanged]. */
    val name: String?,
    /** The new email, lower case, or null when it is left as it was. */
    val email: String?,
    /** The new password, or null when none was typed. */
    val password: String?,
) {
    val any get() = nameChanged || email != null || password != null
    val asksConfirm get() = email != null || password != null

    companion object {
        fun of(member: TeamMember, name: String, email: String, password: String): MemberChange {
            val nextName = name.trim()
            val nextEmail = email.trim().lowercase()
            return MemberChange(
                nameChanged = nextName != member.name.orEmpty(),
                name = nextName.ifEmpty { null },
                email = nextEmail.takeIf { it.isNotEmpty() && it != member.email.orEmpty().lowercase() },
                password = password.takeIf(String::isNotEmpty),
            )
        }
    }
}

@Serializable data class TeamAdded(val userId: Int)
@Serializable data class TeamRoleMade(val id: Int)

/** The team's small rules, `Shared/inventory/team.ts` on its own cases. */
object TeamRules {
    /**
     * What is wrong with a member's details as typed, by box (`name`,
     * `email`, `password`, `confirm`), in the order the form draws them.
     */
    fun detailsProblems(
        change: MemberChange, typedEmail: String, confirm: String, nameMax: Int,
        emailShaped: (String) -> Boolean, passwordAcceptable: (String) -> Boolean,
    ): Map<String, String> {
        val found = linkedMapOf<String, String>()
        if ((change.name?.length ?: 0) > nameMax) found["name"] = "team.memberNameTooLong"
        val email = typedEmail.trim()
        if (email.isNotEmpty() && !emailShaped(email)) found["email"] = "team.emailShape"
        change.password?.let { if (!passwordAcceptable(it)) found["password"] = "team.passwordNeeded" }
        if (change.asksConfirm && confirm.isBlank()) found["confirm"] = "team.confirmNeeded"
        return found
    }

    private fun squash(text: String) = text.trim().split(Regex("\\s+")).filter(String::isNotEmpty).joinToString(" ")

    /**
     * `roleProblems`: what is wrong with a role as typed, by field (`name`,
     * `nameAr`, `areas`) — a role NetLet makes needs a name in one language at
     * least, a ready-made one may keep its own, and every role opens one area.
     */
    fun problems(name: String, nameAr: String, chosen: List<String>, ready: Boolean, areas: List<String>, nameMax: Int): Map<String, String> {
        val english = squash(name)
        val arabic = squash(nameAr)
        val found = mutableMapOf<String, String>()
        if (!ready && english.isEmpty() && arabic.isEmpty()) found["name"] = "team.nameNeeded"
        if (english.length > nameMax) found["name"] = "team.nameTooLong"
        if (arabic.length > nameMax) found["nameAr"] = "team.nameArTooLong"
        if (chosen.none { it in areas }) found["areas"] = "team.areasNeeded"
        return found
    }

    /** `cleanAreas`: known areas only, once each, in the menu's order. */
    fun cleanAreas(chosen: Collection<String>, areas: List<String>): List<String> = areas.filter { it in chosen }

    /** `storedNames`: a name squashed, and empty as null. */
    fun stored(name: String): String? = squash(name).takeIf(String::isNotEmpty)
}
