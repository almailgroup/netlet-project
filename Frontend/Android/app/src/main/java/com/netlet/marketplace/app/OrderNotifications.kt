package com.netlet.marketplace.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.netlet.marketplace.R
import com.netlet.marketplace.widget.OrderCard
import com.netlet.marketplace.widget.WidgetLink
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * An order's card in the notifications and on the lock screen — the
 * iPhone's Live Activity drawn the way Android draws such things: where it
 * is in the title, the store and its estimate under it, the order's number
 * beside the app's name, how far along the four steps as a bar, and when it
 * was read as the notification's own time. Silent, and following the order
 * until it arrives; a press opens the order in the app. Half an hour after
 * the app read it, an alarm changes its words to say so (`LiveOrderReceiver`),
 * and a delivered order's last word stays an hour.
 */
class SystemOrderNotifier(
    private val context: Context,
    /** The app's preferences, where the cards put up are kept for the alarm and the receiver. */
    private val prefs: SharedPreferences,
) : OrderNotifier {
    companion object {
        const val CHANNEL = "orders_on_the_way"
        const val ID = 7101
        const val TAG_PREFIX = "order:"
        /** The cards put up, by order, with when they were read. */
        const val CARDS_KEY = "netlet.liveCards"
        private val json = Json { ignoreUnknownKeys = true }
        private val cardsSerializer = MapSerializer(String.serializer(), PostedCard.serializer())

        fun cards(prefs: SharedPreferences): Map<String, PostedCard> =
            prefs.getString(CARDS_KEY, null)?.let { runCatching { json.decodeFromString(cardsSerializer, it) }.getOrNull() }.orEmpty()

        fun keepCards(prefs: SharedPreferences, cards: Map<String, PostedCard>) {
            prefs.edit().putString(CARDS_KEY, json.encodeToString(cardsSerializer, cards)).apply()
        }

        /** The notification for a card; `stale` once it is half an hour old. */
        fun build(context: Context, reference: String, card: OrderCard, readAt: Long, stale: Boolean): android.app.Notification {
            val open = PendingIntent.getActivity(
                context, reference.hashCode(),
                WidgetLink.intent(context, WidgetLink.order(reference)),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val swiped = PendingIntent.getBroadcast(
                context, reference.hashCode(),
                Intent(context, LiveOrderReceiver::class.java).setAction(LiveOrderReceiver.DISMISSED).putExtra(LiveOrderReceiver.REFERENCE, reference),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val text = when {
                stale && !card.arrived -> card.staleLine
                else -> card.detail ?: card.labels.getOrNull(card.step).orEmpty()
            }
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.notification_logo)
                .setColor(0xFFF2683A.toInt())
                .setContentTitle(card.headline)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSubText(card.title)
                .setContentIntent(open)
                .setDeleteIntent(swiped)
                .setWhen(readAt)
                .setShowWhen(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .apply {
                    if (card.arrived) {
                        setOngoing(false).setAutoCancel(true).setTimeoutAfter(LiveOrders.KEEP_DELIVERED_MS)
                    } else {
                        // Four steps: the order placed fills a quarter, at the door the whole.
                        setOngoing(true).setProgress(card.labels.size, (card.step + 1).coerceIn(1, card.labels.size), false)
                    }
                }
                .build()
        }
    }

    @Serializable
    data class PostedCard(val card: OrderCard, val readAt: Long)

    private val system = context.getSystemService(NotificationManager::class.java)

    override val allowed: Boolean
        get() {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val channel = system.getNotificationChannel(CHANNEL) ?: return true
            return channel.importance != NotificationManager.IMPORTANCE_NONE
        }

    override fun showing(): List<String> =
        system.activeNotifications
            .filter { it.id == ID && it.tag?.startsWith(TAG_PREFIX) == true && it.isOngoing }
            .map { it.tag.removePrefix(TAG_PREFIX) }

    private fun ensureChannel(words: OrderChannel) {
        // Made again each time, so the channel's name follows the app's language.
        val channel = NotificationChannel(CHANNEL, words.name, NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = words.note
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        system.createNotificationChannel(channel)
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(reference: String, notification: android.app.Notification) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        runCatching { NotificationManagerCompat.from(context).notify(TAG_PREFIX + reference, ID, notification) }
    }

    override fun show(reference: String, card: OrderCard, readAt: Long, channel: OrderChannel) {
        ensureChannel(channel)
        post(reference, build(context, reference, card, readAt, stale = false))
        keepCards(prefs, cards(prefs) + (reference to PostedCard(card, readAt)))
        scheduleStale(readAt + LiveOrders.STALE_AFTER_MS)
    }

    override fun end(reference: String, last: OrderCard?, readAt: Long, channel: OrderChannel) {
        keepCards(prefs, cards(prefs) - reference)
        if (last != null && last.arrived) {
            ensureChannel(channel)
            post(reference, build(context, reference, last, readAt, stale = false))
        } else {
            NotificationManagerCompat.from(context).cancel(TAG_PREFIX + reference, ID)
        }
    }

    override fun endAll() {
        for (shown in system.activeNotifications) {
            if (shown.id == ID && shown.tag?.startsWith(TAG_PREFIX) == true) NotificationManagerCompat.from(context).cancel(shown.tag, ID)
        }
        keepCards(prefs, emptyMap())
        context.getSystemService(AlarmManager::class.java).cancel(LiveOrderReceiver.staleIntent(context))
    }

    /** One alarm for every card: they are all read together, so all go stale together. */
    private fun scheduleStale(at: Long) {
        // An inexact alarm, which needs no permission; the phone may hold it a little while it sleeps.
        context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, at, LiveOrderReceiver.staleIntent(context))
    }
}

/**
 * The two things that happen to a card while NetLet is not looking: the
 * shopper swipes it away, which keeps that order's card away while it is on
 * its way, and half an hour passes, which changes each card's words to say
 * the app should be opened to see where it is now.
 */
class LiveOrderReceiver : BroadcastReceiver() {
    companion object {
        const val DISMISSED = "com.netlet.marketplace.LIVE_DISMISSED"
        const val STALE = "com.netlet.marketplace.LIVE_STALE"
        const val REFERENCE = "reference"

        fun staleIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, LiveOrderReceiver::class.java).setAction(STALE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** The app's own preferences, which the notifications and the switch are kept in. */
        fun prefs(context: Context): SharedPreferences = context.getSharedPreferences("netlet", Context.MODE_PRIVATE)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = prefs(context)
        when (intent.action) {
            DISMISSED -> {
                val reference = intent.getStringExtra(REFERENCE) ?: return
                val cards = SystemOrderNotifier.cards(prefs)
                // A delivered order's last word swiped away is only that.
                if (cards[reference]?.card?.arrived == false) LiveOrders.dismissed(prefs, reference)
                SystemOrderNotifier.keepCards(prefs, cards - reference)
            }
            STALE -> {
                val system = context.getSystemService(NotificationManager::class.java)
                val up = system.activeNotifications
                    .filter { it.id == SystemOrderNotifier.ID && it.isOngoing }
                    .mapNotNull { it.tag?.removePrefix(SystemOrderNotifier.TAG_PREFIX) }
                    .toSet()
                val now = System.currentTimeMillis()
                for ((reference, posted) in SystemOrderNotifier.cards(prefs)) {
                    if (reference !in up || posted.card.arrived || now - posted.readAt < LiveOrders.STALE_AFTER_MS - 60_000L) continue
                    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) continue
                    @Suppress("MissingPermission")
                    runCatching {
                        NotificationManagerCompat.from(context).notify(
                            SystemOrderNotifier.TAG_PREFIX + reference, SystemOrderNotifier.ID,
                            SystemOrderNotifier.build(context, reference, posted.card, posted.readAt, stale = true),
                        )
                    }
                }
            }
        }
    }
}

/** Whether this phone asks for leave to post notifications: Android 13 and up. */
val asksForNotifications: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
