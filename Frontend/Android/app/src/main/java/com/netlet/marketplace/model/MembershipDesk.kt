package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import java.time.Instant

/** One grant on NetLet's membership desk (`membership.list`). */
@Serializable
data class MembershipGrant(
    val id: Int,
    /** Null for an account made with a phone alone (migration 0077). */
    val email: String? = null,
    val name: String? = null,
    val phone: String? = null,
    val startsAt: String,
    val endsAt: String,
    val cancelledAt: String? = null,
    val note: String? = null,
    val active: Boolean = false,
) {
    /** How the desk names the account: its email, else its number as people read one, else its name. */
    val who: String
        get() = email?.takeIf { it.isNotEmpty() }
            ?: phone?.takeIf { it.isNotEmpty() }?.let { com.netlet.marketplace.ui.account.displayNumber(it) }
            ?: name.orEmpty()

    /** ended, active, queued or over — the iPhone's `state(now:)`. */
    fun state(now: Instant = Instant.now()): String = when {
        cancelledAt != null -> "ended"
        active -> "active"
        runCatching { Instant.parse(startsAt) }.getOrNull()?.isAfter(now) == true -> "queued"
        else -> "over"
    }

    /** Whether End is offered: not ended, and not over yet. */
    fun endable(now: Instant = Instant.now()): Boolean =
        cancelledAt == null && runCatching { Instant.parse(endsAt) }.getOrNull()?.isAfter(now) == true
}

@Serializable data class MembershipCounts(val current: Int = 0, val all: Int = 0)

@Serializable
data class MembershipPage(
    val rows: List<MembershipGrant> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 25,
    /** How many grants each view holds over the words typed; absent from an older server. */
    val counts: MembershipCounts? = null,
)

/** The free-delivery floor and the price of a month in points; 0 is not for sale. */
@Serializable data class MembershipTerms(val freeDeliveryOver: String? = null, val pointsPerMonth: Int? = null)

@Serializable data class MembershipReport(val members: Int = 0, val orders: Int = 0, val waived: Money)

@Serializable data class GrantedMembership(val endsAt: String)

/** The desk's rules: `pointsPriceOf` (`Shared/commerce/membership.ts`) and the floor's amount, both as typed on an Arabic keyboard too. */
object MembershipRules {
    const val MAX_POINTS_PER_MONTH = 1_000_000

    /** Arabic-Indic and extended Arabic-Indic digits read as digits (`latinDigits`). */
    fun latinDigits(text: String): String = text.map {
        when (it) {
            in '٠'..'٩' -> '0' + (it - '٠')
            in '۰'..'۹' -> '0' + (it - '۰')
            else -> it
        }
    }.joinToString("")

    /** Whole points, or null when what was typed is not a price. */
    fun pointsPrice(typed: String): Int? {
        val trimmed = latinDigits(typed).trim()
        if (!Regex("^\\d{1,7}$").matches(trimmed)) return null
        return trimmed.toInt().takeIf { it <= MAX_POINTS_PER_MONTH }
    }

    /** The free-delivery floor: nothing (no floor), or an amount with at most three decimals. */
    fun floorProblem(typed: String): Boolean {
        val value = latinDigits(typed).trim()
        return value.isNotEmpty() && !Regex("^\\d{1,9}(\\.\\d{1,3})?$").matches(value)
    }

    /** What the floor is sent as: null for nothing, else the amount with its digits folded. */
    fun floorSent(typed: String): String? = latinDigits(typed).trim().ifEmpty { null }

    fun stateKey(state: String) = when (state) {
        "ended" -> "membership.statusEnded"
        "active" -> "membership.statusActive"
        "queued" -> "membership.statusQueued"
        else -> "membership.statusOver"
    }
}
