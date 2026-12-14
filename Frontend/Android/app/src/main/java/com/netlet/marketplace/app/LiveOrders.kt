package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.TrackedParcel
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.widget.OrderCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Which orders are followed on the lock screen, decided apart from the
 * notifications so the rule can be tested (the iPhone's `LiveTrackingPlan`):
 * the newest orders on their way, at most `limit`, each shown once — started
 * where it may be, brought up to date where it is already up — and every one
 * whose order is no longer on its way settled, which says how it ended.
 */
object LiveOrdersPlan {
    sealed interface Act {
        data class Show(val reference: String, val start: Boolean) : Act
        data class Settle(val reference: String) : Act
    }

    fun acts(onTheWay: List<String>, showing: List<String>, canStart: Boolean, limit: Int): List<Act> {
        val wanted = onTheWay.distinct().take(limit.coerceAtLeast(0))
        val acts = mutableListOf<Act>()
        for (reference in wanted) {
            if (reference in showing) acts += Act.Show(reference, start = false)
            else if (canStart) acts += Act.Show(reference, start = true)
        }
        for (reference in showing.distinct()) if (reference !in wanted) acts += Act.Settle(reference)
        return acts
    }
}

/**
 * What the phone shows: the system's notifications (`SystemOrderNotifier`),
 * or a test's stand-in. A notification that is up is one that is still
 * following its order; a delivered order's last word is not.
 */
interface OrderNotifier {
    /** Whether this phone lets NetLet post its notifications at all: allowed, and the channel not blocked. */
    val allowed: Boolean

    /** The orders whose notification is up and following now. */
    fun showing(): List<String>

    /** Puts the order's card up, or brings the one up to date; the words were read at `readAt`. */
    fun show(reference: String, card: OrderCard, readAt: Long, channel: OrderChannel)

    /** The order stops being followed: delivered (`last`), its last word stays an hour; else it goes at once. */
    fun end(reference: String, last: OrderCard?, readAt: Long, channel: OrderChannel)

    /** Every order's notification taken away: signing out, or the switch off. */
    fun endAll()
}

/** The notifications' channel, named in the app's language. */
data class OrderChannel(val name: String, val note: String)

/**
 * Follows orders on their way on the lock screen and in the notifications —
 * the iPhone's `LiveTracking`, option 6 of the owner's list. Android lets an
 * app post a notification from anywhere, but NetLet reads its orders only
 * while it is open: when it opens or comes back, after a sign-in, a new
 * language or an order placed, and every `FOLLOW_EVERY_MS` while it stays
 * open. Until NetLet sends pushes, that is as live as it gets, and a card
 * half an hour old says so (`SystemOrderNotifier`'s alarm). Never in the
 * recorded demo, and not when the shopper or the phone turned it off. A card
 * the shopper swipes away is not put up again while that order is on its way.
 */
class LiveOrders(
    private val app: AppModel,
    private val prefs: SharedPreferences,
    private val notifier: OrderNotifier,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        /** The iPhone's key: the shopper's own switch, on until turned off. */
        const val SWITCH_KEY = "netlet.liveTracking"
        /** The orders whose card the shopper swiped away. */
        const val DISMISSED_KEY = "netlet.liveDismissed"
        const val MOST_ORDERS = 3
        const val STALE_AFTER_MS = 30 * 60_000L
        /** How long a delivered order's last word stays. */
        const val KEEP_DELIVERED_MS = 60 * 60_000L
        const val FOLLOW_EVERY_MS = 90_000L

        /** The shopper swiped this order's card away: it stays away while the order is on its way. */
        fun dismissed(prefs: SharedPreferences, reference: String) {
            val set = prefs.getStringSet(DISMISSED_KEY, emptySet()).orEmpty() + reference
            prefs.edit().putStringSet(DISMISSED_KEY, set).apply()
        }
    }

    /** The switch in Preferences, kept on the phone. */
    var switchedOn by mutableStateOf(prefs.getBoolean(SWITCH_KEY, true))
        private set

    /** Whether the phone lets NetLet show anything, read again whenever asked. */
    val systemAllows: Boolean get() = notifier.allowed

    private var syncing = false
    private var following: Job? = null

    private val channel: OrderChannel get() = OrderChannel(app.t("android.live.channel"), app.t("android.live.channelNote"))

    /** The switch turned: off takes every card away; on reads the orders at once. */
    suspend fun setSwitchedOn(on: Boolean) {
        switchedOn = on
        prefs.edit().putBoolean(SWITCH_KEY, on).apply()
        if (on) sync() else { stopFollowing(); notifier.endAll() }
    }

    /** Brings the lock screen in line with the orders on their way. */
    suspend fun sync() {
        val session = app.session.state
        if (syncing || session is SessionModel.State.Checking || session is SessionModel.State.Unreachable) return
        syncing = true
        try {
            if (session !is SessionModel.State.SignedIn || !switchedOn || !notifier.allowed) {
                if (notifier.showing().isNotEmpty() || session !is SessionModel.State.SignedIn) notifier.endAll()
                return
            }
            // A list that could not be read changes nothing: the cards stay as they were.
            val page = runCatching {
                app.client.call(AccountApi.orders, AccountApi.OrderList(page = 1, pageSize = MOST_ORDERS, view = "onTheWay"))
            }.getOrNull() ?: return
            val onTheWay = page.rows.map { it.reference }
            // A card swiped away stays away while its order is on its way; one no longer on it is forgotten.
            val swiped = prefs.getStringSet(DISMISSED_KEY, emptySet()).orEmpty()
            val stillSwiped = swiped.filter { it in onTheWay }.toSet()
            if (stillSwiped != swiped) prefs.edit().putStringSet(DISMISSED_KEY, stillSwiped).apply()
            val acts = LiveOrdersPlan.acts(onTheWay.filter { it !in stillSwiped }, notifier.showing(), canStart = true, limit = MOST_ORDERS)
            for (act in acts) {
                when (act) {
                    is LiveOrdersPlan.Act.Show -> {
                        val found = read(act.reference, tracking = true) as? Read.Found ?: continue
                        val card = OrderCardWords.card(app, found.detail, found.tracked) ?: continue
                        if (card.arrived) notifier.end(act.reference, card, now(), channel)
                        else notifier.show(act.reference, card, now(), channel)
                    }
                    is LiveOrdersPlan.Act.Settle -> when (val found = read(act.reference, tracking = false)) {
                        // Not read: left as it is, to say it is old when it is.
                        Read.Failed -> Unit
                        Read.Missing -> notifier.end(act.reference, null, now(), channel)
                        is Read.Found -> {
                            val card = OrderCardWords.card(app, found.detail, emptyList())
                            when {
                                // Cancelled: nothing left to follow.
                                card == null -> notifier.end(act.reference, null, now(), channel)
                                card.arrived -> notifier.end(act.reference, card, now(), channel)
                                else -> notifier.show(act.reference, card, now(), channel)
                            }
                        }
                    }
                }
            }
        } finally {
            syncing = false
        }
    }

    /** While the app stays open and a card is up, reads the orders again every `FOLLOW_EVERY_MS`. */
    fun follow(scope: CoroutineScope) {
        following?.cancel()
        following = scope.launch {
            while (true) {
                delay(FOLLOW_EVERY_MS)
                if (notifier.showing().isNotEmpty()) sync()
            }
        }
    }

    fun stopFollowing() {
        following?.cancel()
        following = null
    }

    private sealed interface Read {
        data class Found(val detail: OrderDetail, val tracked: List<TrackedParcel>) : Read
        data object Missing : Read
        data object Failed : Read
    }

    /** The order and, while it is on its way, the driver's position — asked together. */
    private suspend fun read(reference: String, tracking: Boolean): Read = coroutineScope {
        val parcels = async {
            if (!tracking) emptyList()
            else runCatching { app.client.call(AfterSalesApi.tracking, AfterSalesApi.Reference(reference)) }.getOrNull().orEmpty()
        }
        val detail = runCatching { app.client.call(AccountApi.order, AccountApi.Reference(reference)) }
        when {
            detail.isFailure -> { parcels.cancel(); Read.Failed }
            detail.getOrNull() == null -> { parcels.cancel(); Read.Missing }
            else -> Read.Found(detail.getOrThrow()!!, parcels.await())
        }
    }
}
