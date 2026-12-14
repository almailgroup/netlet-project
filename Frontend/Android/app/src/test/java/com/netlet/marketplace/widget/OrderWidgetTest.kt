package com.netlet.marketplace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.OrderCardWords
import com.netlet.marketplace.app.WidgetFeed
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.TrackedParcel
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Your order on the home screen (option 8 of the owner's list), the
 * iPhone's order widget tests: what it shows from what the app left, the
 * card's words read off the recorded orders by the order page's own rules,
 * which order the app follows and what it leaves, and each size drawn in both
 * languages.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class OrderWidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val json = Json { ignoreUnknownKeys = true }
    private val book by lazy {
        Phrasebook.read(
            context.assets.open("dictionary.json").bufferedReader().use { it.readText() },
            context.assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
    }

    private fun recording(name: String): String = context.assets.open(name).bufferedReader().use { it.readText() }
    private fun payload(name: String) = json.parseToJsonElement(recording(name)).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!
    private fun detail(name: String): OrderDetail = json.decodeFromJsonElement(OrderDetail.serializer(), payload(name))
    private fun tracked(name: String): List<TrackedParcel> = json.decodeFromJsonElement(ListSerializer(TrackedParcel.serializer()), payload(name))

    /**
     * The demo's answers for a shopper, with the orders as a test says: the
     * list on its way (none, or the recorded order on its way), every order,
     * and whether the list can be read at all. It keeps what was asked.
     */
    private class Orders(context: Context, var onTheWay: Boolean = true, var listFails: Boolean = false) : Transport {
        private val demo = DemoTransport(context.assets, "shopper")
        private val assets = context.assets
        val asked = mutableListOf<String>()
        private fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }

        override suspend fun send(request: HttpRequest): HttpResponse {
            val procedure = request.url.substringAfter("/api/trpc/").substringBefore('?')
            asked += procedure
            val input = java.net.URLDecoder.decode(request.url.substringAfter("input=", ""), "UTF-8")
            return when (procedure) {
                "orders.list" -> {
                    if (listFails) return HttpResponse(500, """{"error":{"json":{"message":"error.serverProblem","code":-32603,"data":{"code":"INTERNAL_SERVER_ERROR","httpStatus":500}}}}""")
                    val page = Json.parseToJsonElement(read("demo.orders.list.json")).jsonObject
                    val list = page["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!.jsonObject
                    val rows = list["rows"]!!.jsonArray
                    val chosen = when {
                        !input.contains("onTheWay") -> rows
                        onTheWay -> JsonArray(listOf(JsonObject(rows[0].jsonObject + ("reference" to kotlinx.serialization.json.JsonPrimitive("NL-20261104-HMGQQ")))))
                        else -> JsonArray(emptyList())
                    }
                    HttpResponse(200, """{"result":{"data":{"json":${JsonObject(list + ("rows" to chosen))}}}}""")
                }
                "orders.get" -> HttpResponse(200, read(if (input.contains("HMGQQ")) "demo.orders.get.ontheway.json" else "demo.orders.get.json"))
                "orders.tracking" -> HttpResponse(200, read(if (input.contains("HMGQQ")) "demo.orders.tracking.ontheway.json" else "demo.orders.tracking.json"))
                else -> demo.send(request)
            }
        }
    }

    private fun model(transport: Transport, language: Language): AppModel {
        val prefs = context.getSharedPreferences("netlet.widgettest.${language.code}", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        return AppModel(TrpcClient("https://netlet.net", transport), Reference.read(context.assets), book, prefs, language, demo = true)
    }

    // What the widget shows from what the app left

    private fun snapshot(signedIn: Boolean = true, order: Boolean = true, arrived: Boolean = false, written: Long = 1_000_000L) = WidgetSnapshot(
        language = "en", signedIn = signedIn, written = written,
        order = if (!order) null else WidgetSnapshot.Order(
            "NL-1", OrderCard(step = 2, arrived = arrived, headline = "On the way", labels = listOf("a", "b", "c", "d"), rightToLeft = false, staleLine = "old", title = "Order NL-1"),
        ),
    )

    @Test
    fun theWidgetShowsWhatTheAppLeft() {
        val at = 1_000_000L
        assertEquals(OrderWidgetPlan.Showing.Open, OrderWidgetPlan.showing(null, at))
        assertEquals(OrderWidgetPlan.Showing.SignIn, OrderWidgetPlan.showing(snapshot(signedIn = false), at))
        assertEquals(OrderWidgetPlan.Showing.Nothing, OrderWidgetPlan.showing(snapshot(order = false), at))
        assertEquals(OrderWidgetPlan.Showing.Order(stale = false), OrderWidgetPlan.showing(snapshot(), at))
        // Half an hour after the app read it, the card says to open NetLet for where it is now.
        assertEquals(OrderWidgetPlan.Showing.Order(stale = false), OrderWidgetPlan.showing(snapshot(), at + OrderWidgetPlan.STALE_AFTER_MS - 1))
        assertEquals(OrderWidgetPlan.Showing.Order(stale = true), OrderWidgetPlan.showing(snapshot(), at + OrderWidgetPlan.STALE_AFTER_MS))
        // A delivered order is going nowhere, so never old.
        assertEquals(OrderWidgetPlan.Showing.Order(stale = false), OrderWidgetPlan.showing(snapshot(arrived = true), at + 24 * 60 * 60 * 1000L))
    }

    @Test
    fun aPressOpensWhatTheWidgetShows() {
        val words = WidgetWords(book, Language.EN)
        assertEquals(WidgetLink.orders, OrderWidgetContent.of(null, 0, words).link)
        assertEquals(WidgetLink.account, OrderWidgetContent.of(snapshot(signedIn = false), 0, words).link)
        assertEquals(WidgetLink.orders, OrderWidgetContent.of(snapshot(order = false), 0, words).link)
        val link = OrderWidgetContent.of(snapshot(), 1_000_000L, words).link
        assertEquals("netlet:///account/orders?order=NL-1", link.toString())
        assertEquals(com.netlet.marketplace.model.AppLink.Order("NL-1"), com.netlet.marketplace.model.AppLink.parse(link.toString()))
        assertEquals(book.text("ios.widget.signInTitle", Language.EN), OrderWidgetContent.of(snapshot(signedIn = false), 0, words).emptyTitle)
    }

    @Test
    fun theShelfKeepsTheSnapshot() {
        val prefs = context.getSharedPreferences("netlet.shelftest", Context.MODE_PRIVATE)
        assertNull(WidgetShelf.read(prefs))
        WidgetShelf.write(prefs, snapshot())
        assertEquals(snapshot(), WidgetShelf.read(prefs))
        prefs.edit().putString(WidgetShelf.KEY, "{not json").commit()
        assertNull("a snapshot that cannot be read is none", WidgetShelf.read(prefs))
    }

    @Test
    fun thePickersWordsAreTheDictionarys() {
        fun strings(folder: String): Map<String, String> {
            val text = File("src/main/res/$folder/strings.xml").readText()
            return Regex("<string name=\"([a-z_]+)\">(.*?)</string>").findAll(text)
                .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'") }
        }
        for ((folder, language) in listOf("values" to Language.EN, "values-ar" to Language.AR)) {
            val shown = strings(folder)
            assertEquals(book.text("ios.widget.orderName", language), shown["widget_order_name"])
            assertEquals(book.text("ios.widget.orderNote", language), shown["widget_order_note"])
        }
    }

    // The card's words, the order page's own

    @Test
    fun anOrderOnItsWayReadsAsTheLockScreensCard() {
        val app = model(Orders(context), Language.EN)
        val card = OrderCardWords.card(app, detail("demo.orders.get.ontheway.json"), tracked("demo.orders.tracking.ontheway.json"))!!
        assertEquals(2, card.step)
        assertFalse(card.arrived)
        assertEquals(app.t("tracking.band", "low" to 15, "high" to 20), card.headline)
        assertEquals(app.t("ios.live.minutes", "low" to 15, "high" to 20), card.minutes)
        assertEquals(app.t("track.from", "store" to "⁨Acme Electronics⁩"), card.detail)
        assertEquals(app.t("ios.live.title", "reference" to "NL-20261104-HMGQQ"), card.title)
        assertEquals(OrderCardWords.labelKeys.map { app.t(it) }, card.labels)
        assertFalse(card.rightToLeft)
    }

    @Test
    fun withNoDriverSharingTheStoresEstimateIsSaid() {
        val app = model(Orders(context), Language.EN)
        val card = OrderCardWords.card(app, detail("demo.orders.get.ontheway.json"), emptyList())!!
        assertEquals(app.t("track.onTheWay"), card.headline)
        assertNull(card.minutes)
        // The recorded order is later than its store's estimate, and says so.
        assertTrue(card.detail!!.contains(app.t("track.late", "date" to com.netlet.marketplace.ui.account.shopDate("2026-11-05T00:00:00.000Z", Language.EN))))
    }

    @Test
    fun aDeliveredOrderSaysTheDayOnKuwaitsClock() {
        val app = model(Orders(context), Language.EN)
        val card = OrderCardWords.card(app, detail("demo.orders.get.json"), emptyList())!!
        assertTrue(card.arrived)
        assertEquals(3, card.step)
        // Delivered at 22:33 on 17 October in UTC, which is the 18th in Kuwait.
        assertEquals(app.t("track.deliveredOn", "date" to "Sun 18 Oct"), card.headline)
        val arabic = model(Orders(context), Language.AR)
        val inArabic = OrderCardWords.card(arabic, detail("demo.orders.get.json"), emptyList())!!
        assertTrue(inArabic.rightToLeft)
        assertTrue(inArabic.headline, inArabic.headline.contains("18"))
    }

    // What the app follows and leaves

    @Test
    fun theFeedFollowsTheOrderOnItsWay() = runBlocking {
        assertEquals("on", WidgetFeed.reference(listOf("on"), listOf("newest")))
        assertEquals("newest", WidgetFeed.reference(emptyList(), listOf("newest")))
        assertNull(WidgetFeed.reference(emptyList(), emptyList()))

        val orders = Orders(context)
        val app = model(orders, Language.EN)
        app.session.restore()
        val prefs = context.getSharedPreferences("netlet.feedtest", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val drawn = mutableListOf<Boolean>()
        var clock = 5_000_000L
        val feed = WidgetFeed(app, prefs, redraw = { drawn += it }, now = { clock })
        feed.refresh()
        val left = WidgetShelf.read(prefs)!!
        assertTrue(left.signedIn)
        assertEquals("NL-20261104-HMGQQ", left.order!!.reference)
        assertEquals(app.t("ios.live.minutes", "low" to 15, "high" to 20), left.order!!.card.minutes)
        assertEquals(5_000_000L, left.written)
        assertEquals(listOf(true), drawn)
        assertTrue(feed.followsAnOrder)

        // Within a minute it rests, unless asked.
        orders.asked.clear()
        clock += 30_000
        feed.refresh()
        assertTrue(orders.asked.isEmpty())
        feed.refresh(force = true)
        assertTrue("orders.list" in orders.asked)
        assertEquals(listOf(true, false), drawn)
    }

    @Test
    fun withNothingOnItsWayTheFeedFollowsTheNewest() = runBlocking {
        val app = model(Orders(context, onTheWay = false), Language.EN)
        app.session.restore()
        val prefs = context.getSharedPreferences("netlet.feedtest2", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        WidgetFeed(app, prefs, redraw = {}).refresh()
        val left = WidgetShelf.read(prefs)!!
        assertEquals("NL-20261019-GNVRV", left.order!!.reference)
        assertTrue(left.order!!.card.arrived)
    }

    @Test
    fun aListThatCouldNotBeReadKeepsWhatTheWidgetHad() = runBlocking {
        val orders = Orders(context)
        val app = model(orders, Language.EN)
        app.session.restore()
        val prefs = context.getSharedPreferences("netlet.feedtest3", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val feed = WidgetFeed(app, prefs, redraw = {})
        feed.refresh()
        val before = WidgetShelf.read(prefs)
        assertNotNull(before)
        orders.listFails = true
        feed.refresh(force = true)
        assertEquals(before, WidgetShelf.read(prefs))
    }

    @Test
    fun signingOutTakesTheOrderOffAtOnce() = runBlocking {
        val app = model(Orders(context), Language.EN)
        app.session.restore()
        val prefs = context.getSharedPreferences("netlet.feedtest4", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val feed = WidgetFeed(app, prefs, redraw = {})
        feed.refresh()
        assertNotNull(WidgetShelf.read(prefs)!!.order)
        feed.signedOut()
        assertFalse(WidgetShelf.read(prefs)!!.signedIn)
        assertNull(WidgetShelf.read(prefs)!!.order)
    }

    @Test
    fun beforeTheSessionIsKnownTheFeedWaits() = runBlocking {
        val orders = Orders(context)
        val app = model(orders, Language.EN)
        val prefs = context.getSharedPreferences("netlet.feedtest5", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        orders.asked.clear()
        WidgetFeed(app, prefs, redraw = {}).refresh(force = true)
        assertNull("nothing is written while the app does not yet know who is signed in", WidgetShelf.read(prefs))
        assertFalse("orders.list" in orders.asked)
    }

    // Each size drawn in both languages

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun laidOut(content: OrderWidgetContent, size: DpSize): View {
        val result = runBlocking { GlanceRemoteViews().compose(context, size, content = { OrderFace(content, small = size.width.value < 250f) }) }
        val view = result.remoteViews.apply(context, FrameLayout(context))
        val density = context.resources.displayMetrics.density
        view.measure(
            View.MeasureSpec.makeMeasureSpec((size.width.value * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((size.height.value * density).toInt(), View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return view
    }

    private fun draw(content: OrderWidgetContent, size: DpSize, name: String) {
        val view = laidOut(content, size)
        val picture = Bitmap.createBitmap(view.measuredWidth + 48, view.measuredHeight + 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.rgb(0xE8, 0xEC, 0xF2))
        canvas.translate(24f, 24f)
        view.draw(canvas)
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun words(view: View): List<String> {
        val found = mutableListOf<String>()
        fun walk(v: View) {
            v.contentDescription?.toString()?.let { found += it }
            if (v is android.widget.TextView) found += v.text.toString()
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        return found
    }

    private fun cardIn(language: Language, arrived: Boolean): Pair<WidgetSnapshot, AppModel> {
        val app = model(Orders(context), language)
        val recorded = if (arrived) "demo.orders.get.json" else "demo.orders.get.ontheway.json"
        val card = OrderCardWords.card(app, detail(recorded), if (arrived) emptyList() else tracked("demo.orders.tracking.ontheway.json"))!!
        return WidgetSnapshot(language.code, true, WidgetSnapshot.Order("NL-20261104-HMGQQ", card), written = 1_000_000L) to app
    }

    @Test
    fun eachSizeSaysWhereTheOrderIs() {
        for (language in Language.entries) {
            val words = WidgetWords(book, language)
            val (moving, app) = cardIn(language, arrived = false)
            val fresh = OrderWidgetContent.of(moving, 1_000_000L, words)
            for ((size, name) in listOf(OrderWidget.SMALL to "small", OrderWidget.MEDIUM to "medium")) {
                val said = words(laidOut(fresh, size))
                assertTrue("$name ${language.code} says where it is", said.any { it.contains(moving.order!!.card.headline) })
                assertTrue("$name ${language.code} says the minutes", said.any { it.contains(app.t("ios.live.minutes", "low" to 15, "high" to 20)) })
                draw(fresh, size, "212-widget-order-$name-${language.code}")
            }
            val old = OrderWidgetContent.of(moving, 1_000_000L + OrderWidgetPlan.STALE_AFTER_MS, words)
            assertTrue(words(laidOut(old, OrderWidget.MEDIUM)).any { it.contains(app.t("ios.live.stale")) })
            draw(old, OrderWidget.MEDIUM, "212-widget-order-stale-${language.code}")
            val (delivered, _) = cardIn(language, arrived = true)
            draw(OrderWidgetContent.of(delivered, 1_000_000L, words), OrderWidget.MEDIUM, "212-widget-order-delivered-${language.code}")
            val signIn = OrderWidgetContent.of(WidgetSnapshot(language.code, false, null, 0), 0, words)
            assertTrue(words(laidOut(signIn, OrderWidget.SMALL)).any { it.contains(book.text("ios.widget.signInTitle", language)) })
            draw(signIn, OrderWidget.SMALL, "212-widget-order-signin-${language.code}")
        }
    }
}
