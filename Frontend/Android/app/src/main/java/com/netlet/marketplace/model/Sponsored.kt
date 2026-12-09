package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * Sponsored products (migration 0089) — the web's `/admin/sponsored` and the
 * iPhone's `PortalSponsoredView`. A store asks for one of its products among
 * the home page's first products on days it chooses; NetLet approves at a day
 * rate and asks for the payment; the store pays from its earnings or by bank
 * transfer, which NetLet confirms. The server decides every state and every
 * button (`sponsor.list`); the app draws what it is sent.
 */

/** The lengths, the highest day rate and the days to pay, from `portal.json`'s `sponsor`. */
data class SponsorLimits(
    val noteMax: Int = 400,
    val referenceMax: Int = 80,
    val maxRate: String = "999.000",
    val payWithinDays: Int = 3,
)

/** What a request would cost and whether it can be sent (`sponsor.quote`). */
@Serializable
data class SponsorQuote(
    val ready: Boolean = true,
    val cost: String,
    val dailyRate: String,
    val fullDays: List<String> = emptyList(),
    val room: String = "0.000",
    val problem: String? = null,
)

/** One request, as `sponsor.list` sends it: the server's state, step and buttons. */
@Serializable
data class SponsorRow(
    val id: Int,
    val vendorId: Int,
    val vendorName: String,
    val productId: Int? = null,
    val productTitle: String,
    val productHandle: String? = null,
    val photo: String? = null,
    val startsOn: String,
    val endsOn: String,
    val days: Int,
    val dailyRate: String,
    val total: String,
    val status: String,
    /** review, payment, sent, paid, declined, withdrawn or lapsed. */
    val state: String,
    /** requested, payment, live or ended. */
    val step: String,
    val stopped: Boolean = false,
    val note: String? = null,
    val reply: String? = null,
    val payBy: String? = null,
    val suggestedPayBy: String,
    val paidWith: String? = null,
    val paymentReference: String? = null,
    val transferReference: String,
    val placement: Placement? = null,
    val actions: Actions = Actions(),
    val refundIfStopped: String? = null,
    val storeRoom: String? = null,
    val results: Results? = null,
) {
    @Serializable
    data class Placement(val state: String, val startsOn: String, val endsOn: String, val cancelledOn: String? = null, val accrued: String = "0.000")

    @Serializable
    data class Actions(
        val approve: Boolean = false,
        val decline: Boolean = false,
        val payFromEarnings: Boolean = false,
        val sendTransfer: Boolean = false,
        val confirmPayment: Boolean = false,
        val notReceived: Boolean = false,
        val withdraw: Boolean = false,
        val stop: Boolean = false,
    ) {
        val any: Boolean get() = approve || decline || payFromEarnings || sendTransfer || confirmPayment || notReceived || withdraw || stop
    }

    @Serializable
    data class Results(val daysShown: Int, val homeViews: Int, val homeVisitors: Int, val viewsBefore: Int, val lift: Int? = null, val orders: Int)

    companion object {
        val STEPS = listOf("requested", "payment", "live", "ended")
    }
}

/** A page of requests with each view's count, NetLet's bank account and the store's room. */
@Serializable
data class SponsorList(
    val ready: Boolean = true,
    val counts: Counts = Counts(),
    val transfer: Transfer? = null,
    val room: String? = null,
    val rateCard: String = "0.000",
    val capacity: Int = 0,
    val rows: List<SponsorRow> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 20,
) {
    @Serializable
    data class Counts(val todo: Int = 0, val open: Int = 0, val live: Int = 0, val done: Int = 0, val all: Int = 0) {
        fun of(view: String): Int = when (view) {
            "todo" -> todo
            "open" -> open
            "live" -> live
            "done" -> done
            else -> all
        }
    }

    @Serializable
    data class Transfer(val name: String, val iban: String)
}

@Serializable data class SponsorWaiting(val forNetLet: Int = 0, val toPay: Int = 0)
@Serializable data class SponsorSent(val id: Int, val total: String)
@Serializable data class SponsorRefund(val refund: String? = null)

/** The run NetLet asks to be paid for: the days still to come at the rate it chose. */
data class ApprovedRun(val startsOn: String, val days: Int, val total: Money)

/**
 * The rules a request is checked by before it is sent
 * (`Shared/commerce/sponsorRequests.ts`), tested on that file's own cases:
 * the same lengths, the same highest day rate and the same days.
 */
object SponsorRules {
    /** A real `yyyy-mm-dd` day: "2026-02-31" is not one. */
    fun isDay(text: String): Boolean =
        Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(text) && runCatching { LocalDate.parse(text) }.isSuccess

    /** `rateProblem`: a day rate above nothing, in dinars and up to three decimals, no higher than the highest. */
    fun rateProblem(rate: String, limits: SponsorLimits): String? {
        val text = rate.trim()
        if (!Regex("^\\d{1,6}(\\.\\d{1,3})?$").matches(text)) return "sponsor.rateBad"
        val fils = Money.parseFils(text) ?: return "sponsor.rateBad"
        if (fils <= 0) return "sponsor.rateBad"
        if (fils > (Money.parseFils(limits.maxRate) ?: Long.MAX_VALUE)) return "sponsor.rateTooHigh"
        return null
    }

    /** `payByProblem`: a real day, not past, and not after the run's first day (today, once that has passed). */
    fun payByProblem(payBy: String, startsOn: String, today: String): String? {
        if (!isDay(payBy)) return "sponsor.payByBad"
        if (payBy < today) return "sponsor.payByPast"
        val latest = if (startsOn < today) today else startsOn
        if (payBy > latest) return "sponsor.payByLate"
        return null
    }

    /** `referenceProblem`: the bank's reference, three characters at least. */
    fun referenceProblem(reference: String, limits: SponsorLimits): String? {
        val text = reference.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (text.length < 3) return "sponsor.referenceNeeded"
        if (text.length > limits.referenceMax) return "sponsor.referenceTooLong"
        return null
    }

    /** `defaultPayBy`: three days from today, never after the first day, and today once it has passed. */
    fun defaultPayBy(startsOn: String, today: String, limits: SponsorLimits): String {
        if (startsOn <= today) return today
        val within = AdWords.addDays(today, limits.payWithinDays)
        return if (within < startsOn) within else startsOn
    }

    /** `approvedRun`: the days still to come at the rate chosen, or null while the rate is not one. */
    fun approvedRun(startsOn: String, endsOn: String, today: String, rate: String, limits: SponsorLimits): ApprovedRun? {
        if (rateProblem(rate, limits) != null) return null
        val fils = Money.parseFils(rate.trim()) ?: return null
        val first = if (startsOn < today) today else startsOn
        val days = maxOf(0, AdWords.daysInclusive(first, endsOn))
        return ApprovedRun(first, days, Money(fils * days))
    }

    /** The words a request's state is said in, for the side reading it. */
    fun stateKey(state: String, store: Boolean): String = when {
        !store && state == "review" -> "sponsor.stateReviewNetLet"
        !store && state == "payment" -> "sponsor.statePaymentNetLet"
        !store && state == "sent" -> "sponsor.stateSentNetLet"
        state == "review" -> "sponsor.stateReview"
        state == "payment" -> "sponsor.statePayment"
        state == "sent" -> "sponsor.stateSent"
        state == "paid" -> "sponsor.statePaid"
        state == "declined" -> "sponsor.stateDeclined"
        state == "withdrawn" -> "sponsor.stateWithdrawn"
        else -> "sponsor.stateLapsed"
    }

    fun stateTone(state: String): String = when (state) {
        "paid" -> "good"
        "review", "payment", "sent" -> "warning"
        "declined" -> "danger"
        else -> "neutral"
    }

    fun stepKey(step: String): String = when (step) {
        "payment" -> "sponsor.stepPayment"
        "live" -> "sponsor.stepLive"
        "ended" -> "sponsor.stepEnded"
        else -> "sponsor.stepRequested"
    }

    /** The views a side reads, in its order: a store starts on everything, NetLet on what waits for it. */
    fun views(store: Boolean): List<String> =
        if (store) listOf("all", "todo", "open", "live", "done") else listOf("todo", "open", "live", "done", "all")

    fun viewKey(view: String, store: Boolean): String = when (view) {
        "todo" -> if (store) "sponsor.viewToPay" else "sponsor.viewTodo"
        "open" -> "sponsor.viewOpen"
        "live" -> "sponsor.viewLive"
        "done" -> "sponsor.viewDone"
        else -> "sponsor.viewAll"
    }
}
