package com.netlet.marketplace.app

import android.content.SharedPreferences
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.OrderSteps
import com.netlet.marketplace.model.TrackedParcel
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.ui.account.PARCEL_STEPS
import com.netlet.marketplace.ui.account.promiseWords
import com.netlet.marketplace.widget.OrderCard
import com.netlet.marketplace.widget.WidgetShelf
import com.netlet.marketplace.widget.WidgetSnapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The order card's words, composed by the app from the order and the driver's
 * position it already reads (the iPhone's `OrderActivityContent`): the parcel
 * on the road, else the one furthest behind, else the last to arrive; the
 * driver's minutes while they share a position, else the store's own estimate.
 */
object OrderCardWords {
    val labelKeys = listOf("track.placed", "track.preparing", "track.onTheWay", "track.delivered")
    private val kuwait: ZoneId = ZoneId.of("Asia/Kuwait")

    private fun reached(parcel: OrderSteps.Parcel): Int =
        PARCEL_STEPS.indexOf(if (parcel.step == "shipped") "onTheWay" else parcel.step).coerceAtLeast(0)

    /** "Thu 5 Nov" in English, the whole weekday in Arabic, on Kuwait's day (the iPhone's `DeliveryLine.shortDay`). */
    fun shortDay(iso: String, language: Language): String? = runCatching {
        val arabic = language == Language.AR
        val pattern = if (arabic) "EEEE d MMM" else "EEE d MMM"
        DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(if (arabic) "ar-KW-u-nu-latn" else "en-GB"))
            .format(Instant.parse(iso).atZone(kuwait))
    }.getOrNull()

    /** The driver's estimate for this parcel: the tracked parcel its store is among, else the first with an estimate. */
    fun etaFor(parcel: OrderSteps.Parcel, tracked: List<TrackedParcel>): TrackedParcel.Eta? {
        val named = tracked.firstOrNull { it.eta != null && parcel.vendorName != null && parcel.vendorName in it.sellers }
        return (named ?: tracked.firstOrNull { it.eta != null })?.eta
    }

    fun card(app: AppModel, detail: OrderDetail, tracked: List<TrackedParcel>): OrderCard? {
        val steps = detail.steps ?: return null
        if (steps.cancelled) return null
        val first = steps.parcels.firstOrNull() ?: return null
        val coming = steps.parcels.filter { it.step != "delivered" }
        val arrived = coming.isEmpty()
        val parcel = coming.firstOrNull { it.step == "onTheWay" || it.step == "shipped" } ?: coming.minByOrNull(::reached) ?: first
        val eta = if (arrived) null else etaFor(parcel, tracked)
        val labels = labelKeys.map { app.t(it) }
        val headline = when {
            arrived -> steps.parcels.mapNotNull { it.deliveredAt }.maxOrNull()?.let { shortDay(it, app.language) }
                ?.let { app.t("track.deliveredOn", "date" to it) } ?: app.t("track.delivered")
            eta?.kind == "arriving" -> app.t("tracking.arriving")
            eta?.kind == "band" && eta.low != null && eta.high != null -> app.t("tracking.band", "low" to eta.low, "high" to eta.high)
            else -> labels[reached(parcel).coerceAtMost(labels.size - 1)]
        }
        val parts = buildList {
            parcel.vendorName?.takeIf { it.isNotBlank() }?.let { add(app.t("track.from", "store" to "⁨$it⁩")) }
            if (!arrived && eta == null) promiseWords(app, parcel)?.let { add(it) }
            if (coming.size > 1) add(app.t("ios.live.moreParcels"))
        }
        val minutes = when {
            eta?.kind == "arriving" -> app.t("ios.live.now")
            eta?.kind == "band" && eta.low != null && eta.high != null -> app.t("ios.live.minutes", "low" to eta.low, "high" to eta.high)
            else -> null
        }
        return OrderCard(
            step = if (arrived) labels.size - 1 else reached(parcel),
            arrived = arrived,
            headline = headline,
            detail = parts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
            minutes = minutes,
            labels = labels,
            rightToLeft = app.language == Language.AR,
            staleLine = app.t("ios.live.stale"),
            title = app.t("ios.live.title", "reference" to detail.order.reference),
        )
    }
}

/**
 * Keeps the order widget supplied (the iPhone's `WidgetFeed`). A widget asks
 * NetLet nothing with the shopper's session, so the app reads the newest order
 * still coming — else the newest order at all — and leaves its words in the
 * app's preferences (`WidgetShelf`). It runs when the app comes to the
 * front, after a sign-in, a sign-out and a change of language — never in the
 * recorded demo, which would leave a stranger's order on somebody's home
 * screen. A read that fails changes nothing: the widget keeps what it had,
 * and says it is old once it is.
 */
class WidgetFeed(
    private val app: AppModel,
    private val prefs: SharedPreferences,
    /** Draws the widgets again: the order's always, the deals' when the language moved. */
    private val redraw: (languageMoved: Boolean) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        /** A refresh sooner than this after the last is skipped, unless asked for. */
        const val RESTING_MS = 60_000L

        /** Which order the widget follows: one on its way first, else the newest of all. */
        fun reference(onTheWay: List<String>, newest: List<String>): String? = onTheWay.firstOrNull() ?: newest.firstOrNull()
    }

    private var lastRead: Long? = null
    private var reading = false

    /** Whether the widget follows an order that has not arrived. */
    val followsAnOrder: Boolean get() = WidgetShelf.read(prefs)?.order?.let { !it.card.arrived } ?: false

    suspend fun refresh(force: Boolean = false) {
        val session = app.session.state
        if (reading || session is SessionModel.State.Checking || session is SessionModel.State.Unreachable) return
        val signedIn = session is SessionModel.State.SignedIn
        val last = WidgetShelf.read(prefs)
        val fresh = lastRead?.let { now() - it < RESTING_MS } == true
        if (!force && fresh && last?.language == app.language.code && last.signedIn == signedIn) return
        reading = true
        try {
            var order: WidgetSnapshot.Order? = null
            if (signedIn) {
                val coming = runCatching { app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = 1, view = "onTheWay")) }.getOrNull() ?: return
                val newest = if (coming.rows.isEmpty()) {
                    runCatching { app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = 1)) }.getOrNull()?.rows?.map { it.reference } ?: return
                } else emptyList()
                val reference = reference(coming.rows.map { it.reference }, newest)
                if (reference != null) {
                    val (detail, tracked) = coroutineScope {
                        val tracked = async { runCatching { app.client.call(com.netlet.marketplace.net.AfterSalesApi.tracking, com.netlet.marketplace.net.AfterSalesApi.Reference(reference)) }.getOrNull().orEmpty() }
                        val detail = runCatching { app.client.call(AccountApi.order, AccountApi.Reference(reference)) }
                        detail to tracked.await()
                    }
                    if (detail.isFailure) return
                    detail.getOrNull()?.let { read -> OrderCardWords.card(app, read, tracked)?.let { order = WidgetSnapshot.Order(reference, it) } }
                }
            }
            lastRead = now()
            write(WidgetSnapshot(language = app.language.code, signedIn = signedIn, order = order, written = now()), last)
        } finally {
            reading = false
        }
    }

    /** Signing out takes the order off the home screen at once. */
    fun signedOut() {
        lastRead = null
        write(WidgetSnapshot(language = app.language.code, signedIn = false, order = null, written = now()), WidgetShelf.read(prefs))
    }

    private fun write(snapshot: WidgetSnapshot, last: WidgetSnapshot?) {
        WidgetShelf.write(prefs, snapshot)
        redraw(last?.language != snapshot.language)
    }
}
