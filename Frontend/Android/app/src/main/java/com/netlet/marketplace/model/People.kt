package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** Somebody with an account, as NetLet's People desk lists them (`inventory.people.list`). */
@Serializable
data class PortalPerson(
    val id: Int,
    /** Null for an account made with a phone alone. */
    val email: String? = null,
    val name: String? = null,
    val phone: String? = null,
    /** "admin" or "user". */
    val role: String,
    val lastSignedIn: String? = null,
    val createdAt: String,
    val vendors: List<Membership> = emptyList(),
    /** Capabilities granted on their own (3.3.9): "vendor.setCommission". */
    val grants: List<String>? = null,
    /** The shop's owner, whose administrator cannot be taken away. */
    val owner: Boolean? = null,
) {
    @Serializable data class Membership(val vendorId: Int, val vendorName: String, val role: String)

    /** The name, else the email, else the number — an account made with a phone may have neither of the first two. */
    val shownName: String
        get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: email?.takeIf { it.isNotEmpty() }
            ?: phone?.takeIf { it.isNotEmpty() }?.let { com.netlet.marketplace.ui.account.displayNumber(it) } ?: "#$id"

    /** How to reach them: the email, else the mobile number. */
    val contact: String?
        get() = email?.takeIf { it.isNotEmpty() } ?: phone?.takeIf { it.isNotEmpty() }?.let { com.netlet.marketplace.ui.account.displayNumber(it) }

    fun hasGrant(capability: String) = grants.orEmpty().contains(capability)
}

@Serializable
data class PeoplePage(val rows: List<PortalPerson> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 50)

/**
 * Who an account is, typed: an email, or a Kuwaiti mobile for an account made
 * with a phone — `accountTyped` and `kuwaitMobile` (`Shared/auth/phone.ts`),
 * the iPhone's `Validation.accountProblem`, on the shared test's cases.
 */
object AccountTyped {
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    /** `+965` and eight digits starting 4, 5, 6 or 9, however it was typed, or null. */
    fun kuwaitMobile(raw: String): String? {
        val digits = raw.trim().map {
            when (it) {
                in '٠'..'٩' -> '0' + (it - '٠')
                in '۰'..'۹' -> '0' + (it - '۰')
                else -> it
            }
        }.filter { it in '0'..'9' }.joinToString("")
        val withoutTrunk = if (digits.startsWith("00965")) digits.drop(2) else digits
        val local = if (withoutTrunk.startsWith("965")) withoutTrunk.drop(3) else withoutTrunk
        if (local.length != 8 || local[0] !in "4569") return null
        return "+965$local"
    }

    /** An email address in the shape the server takes. */
    fun isEmail(typed: String): Boolean = EMAIL.matches(typed.trim())

    /** What is wrong with what was typed, as a message key, or null. */
    fun problem(typed: String): String? {
        val value = typed.trim()
        if (value.isEmpty()) return "admin.accountRequired"
        if ('@' in value) return if (EMAIL.matches(value)) null else "admin.accountInvalid"
        return if (kuwaitMobile(value) == null) "admin.accountInvalid" else null
    }
}
