package com.netlet.marketplace.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Today's deals on the home screen (option 8 of the owner's list), the
 * iPhone's `HomeWidgetTests`: which products are deals, what the widget says
 * of a catalogue it could not read, the picker's words held to the
 * dictionary, and each size drawn in both languages from the iPhone probe's
 * own four sample deals, with the departments' art standing in for photos.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class HomeWidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val book by lazy {
        Phrasebook.read(
            context.assets.open("dictionary.json").bufferedReader().use { it.readText() },
            context.assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
    }

    private fun listed(json: String): List<DealPicker.Listed> =
        kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(json)

    @Test
    fun theDeepestSavingsComeFirstAndOnlyWhatCanBeBought() {
        val products = listed(
            """
            [
              {"handle": "plain", "title": "No saving", "variants": [{"price": {"amount": "5.000"}, "compareAtPrice": null, "availableForSale": true}]},
              {"handle": "fifth", "title": "A fifth off", "images": [{"url": "/media/a.webp"}], "variants": [{"price": {"amount": "8.000"}, "compareAtPrice": {"amount": "10.000"}, "availableForSale": true}]},
              {"handle": "half", "title": "Half off, sold out", "variants": [
                {"price": {"amount": "5.000"}, "compareAtPrice": {"amount": "10.000"}, "availableForSale": false},
                {"price": {"amount": "9.000"}, "compareAtPrice": {"amount": "10.000"}, "availableForSale": true}
              ]},
              {"handle": "third", "title": "A third off", "variants": [{"price": {"amount": "20"}, "compareAtPrice": {"amount": "30.000"}, "availableForSale": true}]},
              {"handle": "same", "title": "Was the same", "variants": [{"price": {"amount": "4.000"}, "compareAtPrice": {"amount": "4.000"}}]},
              {"handle": "broken", "title": "Unreadable price", "variants": [{"price": {"amount": "four"}, "compareAtPrice": {"amount": "9.000"}}]},
              {"title": "No address", "variants": [{"price": {"amount": "1.000"}, "compareAtPrice": {"amount": "9.000"}}]},
              {"handle": "fifth-too", "title": "Another fifth off", "variants": [{"price": {"amount": "4.000"}, "compareAtPrice": {"amount": "5.000"}}]}
            ]
            """,
        )
        val deals = DealPicker.deals(products)
        assertEquals("deepest first, the catalogue's order between equals", listOf("third", "fifth", "fifth-too", "half"), deals.map { it.handle })
        assertEquals(listOf(33, 20, 20, 10), deals.map { it.percent })
        // The sold-out option's half off is not offered; the one in stock is.
        assertEquals(9_000L, deals.last().priceFils)
        assertEquals(DealPicker.Deal("fifth", "A fifth off", 8_000, 10_000, 20, "/media/a.webp"), deals[1])
    }

    @Test
    fun aPriceIsReadInWholeFilsOrNotAtAll() {
        assertEquals(4_750L, DealPicker.fils("4.750"))
        assertEquals(72_000L, DealPicker.fils("72"))
        assertEquals(500L, DealPicker.fils("0.5"))
        assertNull(DealPicker.fils("4.7501"))
        assertNull(DealPicker.fils("-1.000"))
        assertNull("the server writes Latin digits; anything else is not a price", DealPicker.fils("٤.٧٥٠"))
        assertNull(DealPicker.fils(null))
        assertNull(DealPicker.fils("1.2.3"))
    }

    /** The recorded catalogue reads as the widget reads it, and its one deal is the dates. */
    @Test
    fun theRecordedCatalogueReadsAsTheWidgetReadsIt() {
        val products = DealsLoader.listed(context.assets.open("demo.commerce.products.list.json").bufferedReader().use { it.readText() })
        assertTrue(products!!.isNotEmpty())
        assertTrue(products.all { !it.handle.isNullOrEmpty() })
        val deals = DealPicker.deals(products)
        assertEquals(listOf("medjool-dates"), deals.map { it.handle })
        assertTrue(deals.all { it.wasFils > it.priceFils })
        assertNull("an answer that is not the catalogue is no catalogue", DealsLoader.listed("{\"error\":{}}"))
    }

    @Test
    fun aWidgetShowsOneThreeOrFourBySize() {
        assertEquals(listOf(1, 3, 4), DealPicker.Size.entries.map { DealPicker.count(it) })
        assertEquals(DealPicker.Size.SMALL, DealsWidget.sizeOf(DealsWidget.SMALL))
        assertEquals(DealPicker.Size.MEDIUM, DealsWidget.sizeOf(DealsWidget.MEDIUM))
        assertEquals(DealPicker.Size.LARGE, DealsWidget.sizeOf(DealsWidget.LARGE))
    }

    @Test
    fun aPressOpensTheRightPage() {
        assertEquals("netlet:///products/medjool-dates", WidgetLink.product("medjool-dates").toString())
        assertEquals(com.netlet.marketplace.model.AppLink.Product("medjool-dates"), com.netlet.marketplace.model.AppLink.parse(WidgetLink.product("medjool-dates").toString()))
        assertEquals(com.netlet.marketplace.model.AppLink.Tab("deals"), com.netlet.marketplace.model.AppLink.parse(WidgetLink.deals.toString()))
        /* The app already open takes the link in `onNewIntent`, keeping its pages behind it. */
        val flags = WidgetLink.intent(context, WidgetLink.deals).flags
        assertTrue(flags and android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
        assertEquals(com.netlet.marketplace.MainActivity::class.java.name, WidgetLink.intent(context, WidgetLink.deals).component?.className)
    }

    /** The widget picker reads only a resource; its words are the dictionary's own, in both languages. */
    @Test
    fun thePickersWordsAreTheDictionarys() {
        fun strings(folder: String): Map<String, String> {
            val text = File("src/main/res/$folder/strings.xml").readText()
            return Regex("<string name=\"([a-z_]+)\">(.*?)</string>").findAll(text)
                .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'") }
        }
        for ((folder, language) in listOf("values" to Language.EN, "values-ar" to Language.AR)) {
            val shown = strings(folder)
            assertEquals(book.text("home.heroDeals", language), shown["widget_deals_name"])
            assertEquals(book.text("ios.widget.dealsNote", language), shown["widget_deals_note"])
        }
    }

    /** The iPhone probe's four sample deals, with the departments' art for photos. */
    private fun samples(language: Language, size: DealPicker.Size): DealsContent {
        val samples = listOf(
            listOf("electronics", "Wireless earbuds", "17.500", "25.000"),
            listOf("home-and-kitchen", "Air fryer, 5 litres", "29.900", "39.900"),
            listOf("beauty", "Rose face oil", "6.250", "8.500"),
            listOf("style", "Linen shirt", "9.000", "12.000"),
        )
        val products = samples.map { (slug, title, now, was) ->
            DealPicker.Listed(slug, title, listOf(DealPicker.Listed.Picture(slug)), listOf(DealPicker.Listed.Variant(DealPicker.Listed.Amount(now), DealPicker.Listed.Amount(was), true)))
        }
        return runBlocking {
            DealsLoader.content(WidgetWords(book, language), products, size) { slug ->
                context.assets.open("department-$slug.webp").use { DealsLoader.decodeSmall(it.readBytes(), DealsLoader.PHOTO_PIXELS) }
            }
        }
    }

    @Test
    fun theSampleDealsAreTheDeepestFirst() {
        val content = samples(Language.EN, DealPicker.Size.LARGE)
        assertEquals(listOf("electronics", "beauty", "home-and-kitchen", "style"), content.deals.map { it.handle })
        assertEquals(listOf(30, 26, 25, 25), content.deals.map { it.percent })
        assertTrue(content.deals.all { it.photo != null })
        assertEquals("Wireless earbuds, ${content.deals[0].price}, −30%", spoken(content.deals[0]))
        assertTrue(content.deals[0].price.contains("17.500"))
    }

    @Test
    fun oneReadServesEverySize() {
        val all = DealsLoader.eachSize(samples(Language.EN, DealPicker.Size.LARGE))
        assertEquals(listOf("electronics"), all.getValue(DealPicker.Size.SMALL).deals.map { it.handle })
        assertEquals(listOf("electronics", "beauty", "home-and-kitchen"), all.getValue(DealPicker.Size.MEDIUM).deals.map { it.handle })
        assertEquals(4, all.getValue(DealPicker.Size.LARGE).deals.size)
        val unread = DealsLoader.eachSize(DealsLoader.unread(WidgetWords(book, Language.EN)))
        assertTrue(unread.values.all { it.deals.isEmpty() && it.emptyTitle == book.text("ios.widget.dealsUnread", Language.EN) })
    }

    @Test
    fun choosingALanguageDrawsTheWidgetsAgain() {
        val model = com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true)
        var told: Language? = null
        model.languageChosen = { told = it }
        val other = if (model.language == Language.EN) Language.AR else Language.EN
        model.choose(other)
        assertEquals(other, told)
        told = null
        model.choose(other)
        assertEquals(null, told)
    }

    @Test
    fun aCatalogueThatCouldNotBeReadSaysSo() {
        val words = WidgetWords(book, Language.EN)
        val empty = DealsLoader.empty(words)
        assertTrue(empty.deals.isEmpty())
        assertEquals(book.text("browse.noDeals", Language.EN), empty.emptyTitle)
        assertFalse(empty.rightToLeft)
        assertTrue(WidgetWords(book, Language.AR).rightToLeft)
    }

    private fun dpOf(size: DealPicker.Size) = when (size) {
        DealPicker.Size.SMALL -> DealsWidget.SMALL
        DealPicker.Size.MEDIUM -> DealsWidget.MEDIUM
        DealPicker.Size.LARGE -> DealsWidget.LARGE
    }

    /** The widget as the launcher would lay it out: its RemoteViews applied and measured. */
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun laidOut(content: DealsContent, size: DealPicker.Size): View {
        val dp = dpOf(size)
        val result = runBlocking { GlanceRemoteViews().compose(context, dp, content = { DealsFace(content, size) }) }
        val view = result.remoteViews.apply(context, FrameLayout(context))
        val density = context.resources.displayMetrics.density
        val width = (dp.width.value * density).toInt()
        val height = (dp.height.value * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        return view
    }

    private fun spokenIn(view: View): List<String> {
        val found = mutableListOf<String>()
        fun walk(v: View) {
            v.contentDescription?.toString()?.let { found += it }
            if (v is android.widget.TextView) found += v.text.toString()
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        return found
    }

    @Test
    fun eachSizeDrawsEveryDealItHolds() {
        for (size in DealPicker.Size.entries) {
            val content = samples(Language.EN, size)
            assertEquals(DealPicker.count(size), content.deals.size)
            val spoken = spokenIn(laidOut(content, size))
            for (deal in content.deals) assertTrue("${size.name} draws ${deal.title}", spoken.any { it.contains(deal.title) })
        }
    }

    private fun draw(content: DealsContent, size: DealPicker.Size, name: String) {
        val dp = dpOf(size)
        val view = laidOut(content, size)
        val density = context.resources.displayMetrics.density
        val width = (dp.width.value * density).toInt()
        val height = (dp.height.value * density).toInt()
        val picture = Bitmap.createBitmap(width + 48, height + 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(android.graphics.Color.rgb(0x3B, 0x4A, 0x66))
        canvas.translate(24f, 24f)
        view.draw(canvas)
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun eachSizeIsDrawnInBothLanguages() {
        for (language in Language.entries) {
            for (size in DealPicker.Size.entries) {
                draw(samples(language, size), size, "211-widget-deals-${size.name.lowercase()}-${language.code}")
            }
            draw(DealsLoader.empty(WidgetWords(book, language)), DealPicker.Size.MEDIUM, "211-widget-deals-none-${language.code}")
        }
    }
}
