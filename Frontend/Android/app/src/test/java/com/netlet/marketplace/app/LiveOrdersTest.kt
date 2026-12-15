package com.netlet.marketplace.app

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.R
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.widget.OrderCard
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Orders on their way on the lock screen (the iPhone's `LiveTrackingTests`):
 * which orders are followed, what each card says from the recorded order,
 * how one ends, and the system's notifications themselves — what is posted,
 * a press opening the order, half an hour making it old, a swipe keeping it
 * away.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveOrdersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val book by lazy {
        Phrasebook.read(
            context.assets.open("dictionary.json").bufferedReader().use { it.readText() },
            context.assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
    }

    // Which orders are followed

    @Test
    fun theNewestOrdersOnTheirWayAreFollowedAndTheRestSettled() {
        assertEquals(
            listOf(
                LiveOrdersPlan.Act.Show("A", start = true), LiveOrdersPlan.Act.Show("B", start = false),
                LiveOrdersPlan.Act.Show("C", start = true), LiveOrdersPlan.Act.Settle("Z"),
            ),
            LiveOrdersPlan.acts(listOf("A", "B", "C", "D"), listOf("B", "Z"), canStart = true, limit = 3),
        )
        // Where nothing new may start, what is up is still brought up to date.
        assertEquals(listOf(LiveOrdersPlan.Act.Show("B", start = false)), LiveOrdersPlan.acts(listOf("A", "B"), listOf("B"), canStart = false, limit = 3))
        // An order listed twice is shown once, and one past the limit is settled rather than left.
        assertEquals(
            listOf(LiveOrdersPlan.Act.Show("A", start = true), LiveOrdersPlan.Act.Settle("C")),
            LiveOrdersPlan.acts(listOf("A", "A", "B"), listOf("C"), canStart = true, limit = 1),
        )
        assertTrue(LiveOrdersPlan.acts(emptyList(), emptyList(), canStart = true, limit = 3).isEmpty())
    }

    // What the app puts up, from the recorded orders

    /** The demo's answers for a shopper, with the orders on their way as a test says. */
    private class Orders(context: Context, var onTheWay: Boolean = true, var listFails: Boolean = false, var orderFails: Boolean = false) : Transport {
        private val demo = DemoTransport(context.assets, "shopper")
        private val assets = context.assets
        private fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }
        private val failure = """{"error":{"json":{"message":"error.serverProblem","code":-32603,"data":{"code":"INTERNAL_SERVER_ERROR","httpStatus":500}}}}"""

        override suspend fun send(request: HttpRequest): HttpResponse {
            val procedure = request.url.substringAfter("/api/trpc/").substringBefore('?')
            val input = java.net.URLDecoder.decode(request.url.substringAfter("input=", ""), "UTF-8")
            return when (procedure) {
                "orders.list" -> {
                    if (listFails) return HttpResponse(500, failure)
                    val list = Json.parseToJsonElement(read("demo.orders.list.json")).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!.jsonObject
                    val rows = list["rows"]!!.jsonArray
                    val chosen = if (onTheWay) JsonArray(listOf(JsonObject(rows[0].jsonObject + ("reference" to JsonPrimitive("NL-20261104-HMGQQ"))))) else JsonArray(emptyList())
                    HttpResponse(200, """{"result":{"data":{"json":${JsonObject(list + ("rows" to chosen))}}}}""")
                }
                "orders.get" -> when {
                    orderFails -> HttpResponse(500, failure)
                    // No longer on its way: delivered, as the plain recording is.
                    !onTheWay -> HttpResponse(200, read("demo.orders.get.json"))
                    else -> HttpResponse(200, read("demo.orders.get.ontheway.json"))
                }
                "orders.tracking" -> HttpResponse(200, read(if (input.contains("HMGQQ")) "demo.orders.tracking.ontheway.json" else "demo.orders.tracking.json"))
                else -> demo.send(request)
            }
        }
    }

    /** A stand-in for the system's notifications, which says what was asked of it. */
    private class Notices : OrderNotifier {
        override var allowed = true
        val up = linkedMapOf<String, OrderCard>()
        val ended = mutableListOf<Pair<String, OrderCard?>>()
        var endedAll = 0
        override fun showing() = up.keys.toList()
        override fun show(reference: String, card: OrderCard, readAt: Long, channel: OrderChannel) { up[reference] = card }
        override fun end(reference: String, last: OrderCard?, readAt: Long, channel: OrderChannel) { up.remove(reference); ended += reference to last }
        override fun endAll() { up.clear(); endedAll += 1 }
    }

    private fun follow(orders: Orders, language: Language = Language.EN, notices: Notices = Notices()): Triple<AppModel, LiveOrders, Notices> {
        val prefs = context.getSharedPreferences("netlet.livetest.${language.code}", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val app = AppModel(TrpcClient("https://netlet.net", orders), Reference.read(context.assets), book, prefs, language, demo = true)
        return Triple(app, LiveOrders(app, prefs, notices), notices)
    }

    @Test
    fun anOrderOnItsWayIsPutUpInTheShopsWords() = runBlocking {
        for (language in Language.entries) {
            val (app, live, notices) = follow(Orders(context), language)
            app.session.restore()
            live.sync()
            val card = notices.up["NL-20261104-HMGQQ"]
            assertNotNull(card)
            assertFalse(card!!.arrived)
            assertEquals(app.t("ios.live.title", "reference" to "NL-20261104-HMGQQ"), card.title)
            // The recording's driver shares a position: the minutes lead.
            assertEquals(app.t("tracking.band", "low" to 15, "high" to 20), card.headline)
        }
    }

    @Test
    fun anOrderNoLongerOnItsWaySaysHowItEnded() = runBlocking {
        val orders = Orders(context)
        val (app, live, notices) = follow(orders)
        app.session.restore()
        live.sync()
        assertTrue("NL-20261104-HMGQQ" in notices.up)
        // Delivered: its last word stays (the notifier keeps it an hour).
        orders.onTheWay = false
        live.sync()
        assertTrue(notices.up.isEmpty())
        val (reference, last) = notices.ended.single()
        assertEquals("NL-20261104-HMGQQ", reference)
        assertTrue(last!!.arrived)
    }

    @Test
    fun aReadThatFailsChangesNothing() = runBlocking {
        val orders = Orders(context)
        val (app, live, notices) = follow(orders)
        app.session.restore()
        live.sync()
        val before = notices.up.toMap()
        orders.listFails = true
        live.sync()
        assertEquals(before, notices.up)
        // The list read, the order not: left as it is, to say it is old when it is.
        orders.listFails = false
        orders.onTheWay = false
        orders.orderFails = true
        live.sync()
        assertEquals(before, notices.up)
        assertTrue(notices.ended.isEmpty())
    }

    @Test
    fun theSwitchOffOrTheSystemsNoOrASignOutTakesEveryCardAway() = runBlocking {
        val (app, live, notices) = follow(Orders(context))
        app.session.restore()
        live.sync()
        assertEquals(1, notices.up.size)
        live.setSwitchedOn(false)
        assertTrue(notices.up.isEmpty())
        assertFalse(live.switchedOn)
        live.setSwitchedOn(true)
        assertEquals(1, notices.up.size)
        // The phone keeps NetLet's notifications out: nothing stays up.
        notices.allowed = false
        live.sync()
        assertTrue(notices.up.isEmpty())
        notices.allowed = true
        live.sync()
        assertEquals(1, notices.up.size)
        app.session.signOut()
        live.sync()
        assertTrue(notices.up.isEmpty())
    }

    @Test
    fun aCardSwipedAwayStaysAwayWhileItsOrderIsOnItsWay() = runBlocking {
        val orders = Orders(context)
        val (app, live, notices) = follow(orders)
        app.session.restore()
        val prefs = context.getSharedPreferences("netlet.livetest.en", Context.MODE_PRIVATE)
        LiveOrders.dismissed(prefs, "NL-20261104-HMGQQ")
        live.sync()
        assertTrue(notices.up.isEmpty())
        // Once it is no longer on its way, the swipe is forgotten.
        orders.onTheWay = false
        live.sync()
        assertTrue(prefs.getStringSet(LiveOrders.DISMISSED_KEY, emptySet()).orEmpty().isEmpty())
    }

    // The system's notifications

    private val card = OrderCard(
        step = 2, arrived = false, headline = "15–20 minutes away", detail = "From Gadget Hub", minutes = "15–20 min",
        labels = listOf("Placed", "Being prepared", "On the way", "Delivered"), rightToLeft = false,
        staleLine = "Open NetLet to see where it is now", title = "Order NL-1",
    )
    private val channel = OrderChannel("Orders on their way", "Where an order on its way is.")

    private fun notifier(): Pair<SystemOrderNotifier, android.content.SharedPreferences> {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val prefs = LiveOrderReceiver.prefs(context).also { it.edit().clear().commit() }
        return SystemOrderNotifier(context, prefs) to prefs
    }

    private val system get() = context.getSystemService(NotificationManager::class.java)
    private fun posted(reference: String): Notification? =
        system.activeNotifications.firstOrNull { it.tag == SystemOrderNotifier.TAG_PREFIX + reference }?.notification

    @Test
    fun aCardIsASilentNotificationThatFollowsTheOrder() {
        val (notifier, _) = notifier()
        notifier.show("NL-1", card, readAt = 1_000L, channel = channel)
        val shown = posted("NL-1")!!
        assertEquals("15–20 minutes away", shown.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("From Gadget Hub", shown.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals("Order NL-1", shown.extras.getCharSequence(Notification.EXTRA_SUB_TEXT).toString())
        assertTrue(shown.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(3, shown.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(4, shown.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(1_000L, shown.`when`)
        assertEquals(Notification.VISIBILITY_PUBLIC, shown.visibility)
        assertEquals(NotificationCompat.CATEGORY_STATUS, shown.category)
        // Its small icon is NetLet's whole logo, the name under the roof, on the
        // owner's word: a silhouette clearly wider than tall, not the roof alone.
        assertEquals(R.drawable.notification_logo, shown.smallIcon.resId)
        val logo = (context.getDrawable(R.drawable.notification_logo) as BitmapDrawable).bitmap
        var left = logo.width; var right = -1; var top = logo.height; var bottom = -1
        for (y in 0 until logo.height) for (x in 0 until logo.width) {
            if (Color.alpha(logo.getPixel(x, y)) > 128) {
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
            }
        }
        assertTrue("the logo is drawn", right >= 0)
        assertTrue("the logo is wider than tall", (right - left + 1) > 2 * (bottom - top + 1))
        // The channel is named in the app's language, makes no sound and shows on the lock screen.
        val made = system.getNotificationChannel(SystemOrderNotifier.CHANNEL)
        assertEquals("Orders on their way", made.name.toString())
        assertNull(made.sound)
        assertEquals(Notification.VISIBILITY_PUBLIC, made.lockscreenVisibility)
        // A press opens the order in the app.
        val opened = shadowOf(shown.contentIntent).savedIntent
        assertEquals("netlet:///account/orders?order=NL-1", opened.data.toString())
        assertEquals(listOf("NL-1"), notifier.showing())
        assertTrue(notifier.allowed)
    }

    @Test
    fun halfAnHourOnTheCardSaysToOpenNetLet() {
        val (notifier, _) = notifier()
        val readAt = System.currentTimeMillis() - LiveOrders.STALE_AFTER_MS - 1_000
        notifier.show("NL-1", card, readAt = readAt, channel = channel)
        // The alarm is set for half an hour after the read.
        val alarm = shadowOf(context.getSystemService(android.app.AlarmManager::class.java)).nextScheduledAlarm!!
        assertEquals(readAt + LiveOrders.STALE_AFTER_MS, alarm.triggerAtTime)
        LiveOrderReceiver().onReceive(context, Intent(LiveOrderReceiver.STALE))
        assertEquals(card.staleLine, posted("NL-1")!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        // A card read a minute ago is not old.
        notifier.show("NL-2", card, readAt = System.currentTimeMillis(), channel = channel)
        LiveOrderReceiver().onReceive(context, Intent(LiveOrderReceiver.STALE))
        assertEquals("From Gadget Hub", posted("NL-2")!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun aSwipeIsRememberedAndADeliveredOrderStaysAnHour() {
        val (notifier, prefs) = notifier()
        notifier.show("NL-1", card, readAt = 1_000L, channel = channel)
        LiveOrderReceiver().onReceive(context, Intent(LiveOrderReceiver.DISMISSED).putExtra(LiveOrderReceiver.REFERENCE, "NL-1"))
        assertEquals(setOf("NL-1"), prefs.getStringSet(LiveOrders.DISMISSED_KEY, emptySet()))
        assertFalse("NL-1" in SystemOrderNotifier.cards(prefs))
        // Delivered: no longer following, swept away by a press, gone after an hour.
        notifier.end("NL-3", card.copy(arrived = true, step = 3, headline = "Delivered on Thu 5 Nov"), readAt = 2_000L, channel = channel)
        val delivered = posted("NL-3")!!
        assertEquals(0, delivered.flags and Notification.FLAG_ONGOING_EVENT)
        assertTrue(delivered.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals(LiveOrders.KEEP_DELIVERED_MS, delivered.timeoutAfter)
        assertFalse("NL-3" in notifier.showing())
        // Its last word swiped away is only that.
        LiveOrderReceiver().onReceive(context, Intent(LiveOrderReceiver.DISMISSED).putExtra(LiveOrderReceiver.REFERENCE, "NL-3"))
        assertFalse("NL-3" in prefs.getStringSet(LiveOrders.DISMISSED_KEY, emptySet()).orEmpty())
        // Cancelled: taken away at once; signing out takes the rest.
        notifier.show("NL-4", card, readAt = 3_000L, channel = channel)
        notifier.end("NL-4", null, readAt = 3_000L, channel = channel)
        assertNull(posted("NL-4"))
        notifier.endAll()
        assertTrue(system.activeNotifications.isEmpty())
    }

    @Test
    fun withoutLeaveNothingIsPostedAndTheNotifierSaysSo() {
        val prefs = LiveOrderReceiver.prefs(context).also { it.edit().clear().commit() }
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(system).setNotificationsEnabled(false)
        val notifier = SystemOrderNotifier(context, prefs)
        assertFalse(notifier.allowed)
        notifier.show("NL-1", card, readAt = 1_000L, channel = channel)
        assertNull(posted("NL-1"))
    }
}
