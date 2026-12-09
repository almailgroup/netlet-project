package com.netlet.marketplace.model

import com.netlet.marketplace.core.ContactFilter
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Paid placements' places, rates, room and banner shape, from `portal.json`'s `ads` (`Shared/commerce/adBookings.ts`). */
data class AdsRules(
    val slots: List<String> = listOf("home", "department", "home_banner"),
    val rates: Map<String, String> = emptyMap(),
    val capacity: Map<String, Int> = emptyMap(),
    val maxDays: Int = 30,
    val maxLeadDays: Int = 90,
    val headlineMax: Int = 80,
    val noteMax: Int = 400,
    val bannerAspect: Double = 3.0,
    val bannerMinWidth: Int = 900,
    val bannerMaxWidth: Int = 2400,
)

/** A booked placement (`ads.list`). */
@Serializable
data class AdBooking(
    val id: Int,
    val vendorName: String? = null,
    val productTitle: String,
    val productHandle: String? = null,
    /** department, home_banner or home. */
    val slot: String,
    val departmentName: String? = null,
    val departmentNameAr: String? = null,
    val startsOn: String,
    val endsOn: String,
    val cancelledOn: String? = null,
    val dailyRate: String,
    val total: String,
    /** upcoming, running, ended, cancelled, inReview or rejected. */
    val state: String,
    val accrued: String = "0.000",
    val deducted: String = "0.000",
    val cancellable: Boolean = false,
    val banner: Banner? = null,
) {
    @Serializable
    data class Banner(
        val status: String? = null,
        val imageUrl: String? = null,
        val headline: String,
        val headlineAr: String? = null,
        val note: String? = null,
        /** valid, expired or missing: the store's discount permit, said beside a banner NetLet reads. */
        val permit: String = "missing",
    )

    /** A placement cancelled while it ran ended on the day it was cancelled. */
    val shownEnd: String get() = cancelledOn?.takeIf { it < endsOn && it >= startsOn } ?: endsOn
}

/** What a run would cost and whether the store's earnings cover it (`ads.quote`). */
@Serializable
data class AdQuote(
    val cost: String,
    val dailyRate: String,
    val room: String,
    val problem: String? = null,
    val fullDays: List<String> = emptyList(),
)

/** Which days a place has room on (`ads.calendar`), the calendar a store books from. */
@Serializable
data class PlacementCalendar(val today: String, val dailyRate: String, val capacity: Int, val days: List<Day> = emptyList()) {
    @Serializable
    data class Day(val date: String, val taken: Int = 0, val free: Int = 0)
}

@Serializable data class AdBooked(val total: String)
@Serializable data class BannerReviewed(val status: String)

/** A press on the calendar's answer: the run picked, and the day a second press would end it from (null once a run is whole). */
data class CalendarPick(val startsOn: String, val days: Int, val anchor: String?)

/**
 * Paid placements in words and days — the iPhone's `AdWords` and the web's
 * `PlacementCalendar`: days are Kuwaiti days as `yyyy-mm-dd`, counted on the
 * calendar alone, never on a clock that keeps summer time.
 */
object AdWords {
    private val KUWAIT: ZoneId = ZoneId.of("Asia/Kuwait")

    /** The places a store books here: the home page's products are asked for on their own page. */
    fun bookable(rules: AdsRules): List<String> = rules.slots.filter { it != "home" }

    fun slotKey(slot: String) = when (slot) {
        "home" -> "ads.slotHome"
        "department" -> "ads.slotDepartment"
        else -> "ads.slotBanner"
    }

    fun stateKey(state: String) = when (state) {
        "upcoming" -> "ads.stateUpcoming"
        "running" -> "ads.stateRunning"
        "cancelled" -> "ads.stateCancelled"
        "inReview" -> "ads.stateInReview"
        "rejected" -> "ads.stateRejected"
        else -> "ads.stateEnded"
    }

    fun stateTone(state: String) = when (state) {
        "running" -> "good"
        "upcoming" -> "navy"
        "inReview" -> "warning"
        "rejected" -> "danger"
        else -> "neutral"
    }

    fun permitKey(permit: String) = when (permit) {
        "valid" -> "ads.permitValid"
        "expired" -> "ads.permitExpired"
        else -> "ads.permitMissing"
    }

    fun todayInKuwait(): String = LocalDate.now(KUWAIT).toString()

    fun addDays(day: String, days: Int): String = runCatching { LocalDate.parse(day).plusDays(days.toLong()).toString() }.getOrDefault(day)

    /** Days from one day to another, both counted (`daysInclusive`). */
    fun daysInclusive(from: String, to: String): Int =
        runCatching { ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)).toInt() + 1 }.getOrDefault(0)

    /** `approvalStart`: a banner approved after its booked start runs from today. */
    fun approvalStart(startsOn: String, today: String): String = if (startsOn < today) today else startsOn

    /** `headlineProblem`: the store's words on NetLet's front page, read by the contact filter. */
    fun headlineProblem(headline: String, required: Boolean, max: Int): String? {
        val text = headline.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return when {
            text.isEmpty() -> if (required) "ads.bannerNeedsHeadline" else null
            text.length > max -> "ads.bannerTooLong"
            ContactFilter.findings(text).isNotEmpty() -> "ads.bannerContact"
            else -> null
        }
    }

    /** The calendar's days by month, `yyyy-mm`, in order. */
    fun months(days: List<PlacementCalendar.Day>): List<Pair<String, List<PlacementCalendar.Day>>> =
        days.groupBy { it.date.take(7) }.toList()

    /** Blank cells before a month's first day, Sunday first: the Kuwaiti week. */
    fun leadingBlanks(firstDay: String?): Int = firstDay?.let {
        runCatching { LocalDate.parse(it).dayOfWeek.let { day -> if (day == DayOfWeek.SUNDAY) 0 else day.value } }.getOrNull()
    } ?: 0

    /**
     * A press on a day: the first press is the run's first day; a second on or
     * after it is its last, if every day between has room and the run is not
     * too long; otherwise the press starts a new run. A full day, or one past
     * the last a run may start on, picks nothing (null).
     */
    fun press(date: String, anchor: String?, free: Map<String, Int>, lastStart: String, maxDays: Int): CalendarPick? {
        if ((free[date] ?: 0) <= 0) return null
        if (anchor != null && date >= anchor) {
            val length = daysInclusive(anchor, date)
            val blocked = (0 until maxOf(0, length)).any { (free[addDays(anchor, it)] ?: 0) == 0 }
            if (length <= maxDays && !blocked) return CalendarPick(anchor, length, null)
        }
        if (date > lastStart) return null
        return CalendarPick(date, 1, date)
    }

    /** The upload's own id, from its address under `/media` (`/media/<id>.webp`). */
    fun mediaId(url: String): String = url.substringAfterLast('/').substringBefore('.')
}
