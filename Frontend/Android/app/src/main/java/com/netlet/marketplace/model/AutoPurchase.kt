package com.netlet.marketplace.model

import com.netlet.marketplace.core.AccountRules
import com.netlet.marketplace.core.Money
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Auto purchase (migration 0095): products a shopper chose, ordered for them
 * at a Kuwaiti hour, once or repeating, paid the way the account pays by
 * default. The rule is `Shared/commerce/autoPurchase.ts`; this is the little
 * of it the app has to know before it asks — the hours, the first one
 * offered, what a schedule may not be — the iPhone's `AutoSchedule`, tested
 * on the TypeScript's own cases.
 */
object AutoSchedule {
    /** Kuwait's clock: UTC+3, no summer time. */
    val KUWAIT: ZoneOffset = ZoneOffset.ofHours(3)
    private const val DAY_SECONDS = 86_400L

    /** The instant a Kuwaiti day and hour begin: "2026-12-10", 9 → 06:00 UTC. Null for a day that is not one. */
    fun slotAt(day: String, hour: Int): Instant? {
        if (hour !in 0..23) return null
        // ISO_LOCAL_DATE is strict: "2026-02-31" and "11/12/2026" are refused, never rolled on.
        val date = runCatching { LocalDate.parse(day, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull() ?: return null
        return date.atTime(hour, 0).toInstant(KUWAIT)
    }

    /** The Kuwaiti day (`yyyy-mm-dd`) and hour an instant falls in. */
    fun slotOf(at: Instant): Pair<String, Int> {
        val here = at.atOffset(KUWAIT)
        return here.toLocalDate().toString() to here.hour
    }

    /** The first hour offered: the next whole hour, or 9 tomorrow when it is late (`suggestedSlot`). */
    fun suggested(now: Instant = Instant.now()): Pair<String, Int> {
        val (day, hour) = slotOf(now)
        if (hour < 21) return day to hour + 1
        return LocalDate.parse(day).plusDays(1).toString() to 9
    }

    /** What is wrong with a schedule, as the server's message key, or null (`scheduleProblem`). */
    fun problem(cadence: String, day: String, hour: Int, now: Instant = Instant.now(), rules: AccountRules = AccountRules()): String? {
        if (cadence !in rules.autoRepeats) return "auto.badRepeat"
        if (hour !in 0..23) return "auto.badHour"
        val at = slotAt(day, hour) ?: return "auto.badDate"
        if (!at.isAfter(now)) return "auto.tooSoon"
        if (at.epochSecond > now.epochSecond + rules.maxAutoAheadDays * DAY_SECONDS) return "auto.tooFar"
        return null
    }

    /** A name as kept: single-spaced, trimmed, blank as none (`cleanPlanName`). */
    fun cleanName(name: String): String? = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }

    /** A name over the limit, counted as a person sees it (`nameProblem`). */
    fun nameProblem(name: String, rules: AccountRules = AccountRules()): String? {
        val kept = cleanName(name) ?: return null
        return if (kept.codePointCount(0, kept.length) > rules.autoNameMax) "auto.nameTooLong" else null
    }

    /** What each repeat is called. */
    fun repeatKey(cadence: String): String = "auto.repeat.$cadence"

    /** Why an item is left out, named by the shop's own words, or an order's own refusal key (`LEFT_OUT_REASONS`). */
    val LEFT_OUT_REASONS = listOf("priceRose", "soldOut", "unavailable", "notTaken")
}

/** `autoPurchase.mine`. */
@Serializable
data class AutoPlans(
    /** False until migration 0095 is pasted. */
    val ready: Boolean = false,
    /** The way the account pays by default; null while the shop takes none. */
    val payment: String? = null,
    val plans: List<AutoPlan> = emptyList(),
)

@Serializable
data class AutoPlan(
    val id: Int,
    val name: String? = null,
    /** once, daily, weekly, biweekly or monthly (`repeat` on the wire, a word Kotlin keeps). */
    @SerialName("repeat") val cadence: String = "once",
    val runHour: Int = 9,
    val anchorDay: Int = 1,
    /** An ISO instant, or null once a one-off has run. */
    val nextRunAt: String? = null,
    /** active, paused or done. */
    val status: String = "active",
    val pausedReason: String? = null,
    val address: PlanAddress? = null,
    val items: List<Item> = emptyList(),
    val estimate: Money = Money.ZERO,
    val runs: List<Run> = emptyList(),
) {
    @Serializable
    data class PlanAddress(val id: Int, val label: String = "")

    @Serializable
    data class Item(
        val id: Int,
        val variantId: Int? = null,
        val productHandle: String? = null,
        val title: String = "",
        val titleAr: String? = null,
        val variantTitle: String? = null,
        val image: String? = null,
        val quantity: Int = 1,
        val priceCeiling: Money = Money.ZERO,
        val priceNow: Money? = null,
        /** Why the next run would leave it out, or null when it goes in. */
        val leftOut: String? = null,
    ) {
        /** Its title in the page's language, the English where there is no Arabic (`itemTitle`). */
        fun shownTitle(arabic: Boolean): String = if (arabic && !titleAr.isNullOrBlank()) titleAr else title

        val variantLabel: String? get() = variantTitle?.takeIf { it.isNotBlank() && !it.equals("Default", ignoreCase = true) }
    }

    @Serializable
    data class Run(
        val dueAt: String,
        val ranAt: String,
        /** placed, partial, skipped or refused. */
        val outcome: String = "placed",
        val orderReference: String? = null,
        val skipped: List<LeftOut> = emptyList(),
    )

    @Serializable
    data class LeftOut(
        val item: Int,
        val title: String = "",
        /** A left-out reason (priceRose, soldOut…), or an order's refusal key. */
        val reason: String = "",
    )

    /**
     * What a run left out, named as the plan's item is now, in the page's
     * language; the run's own English title for an item since removed (`leftOutTitle`).
     */
    fun leftOutTitle(entry: LeftOut, arabic: Boolean): String = items.firstOrNull { it.id == entry.item }?.shownTitle(arabic) ?: entry.title

    /** Resume is offered only where it can start again: not for a missing address, not for a one-off already past. */
    val mayResume: Boolean get() = status == "paused" && pausedReason != "noAddress" && !(cadence == "once" && nextRunAt == null)
}

@Serializable
data class CreatedAutoPurchase(val id: Int, val nextRunAt: String? = null)

@Serializable
data class AddedToAutoPurchase(val itemId: Int, val added: Boolean = true)

/** `customer.defaults.get`: what every order starts from, the address in use and the way to pay. */
@Serializable
data class CustomerDefaults(
    val ready: Boolean = false,
    val addressId: Int? = null,
    /** The default address's governorate, which prices each seller's delivery. */
    val governorate: String? = null,
    val payment: String? = null,
)
