package com.netlet.marketplace.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LayoutDirection
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.RowScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.MainActivity
import com.netlet.marketplace.R
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.Phrasebook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Today's deals on the home screen — the iPhone's `DealsWidget`: the deepest
 * savings NetLet has now, one, three or four by the widget's size, each
 * opening its product in the app, and "View all" the Deals page. Deals are
 * public, so the widget asks NetLet itself (`commerce.products.list`), and a
 * saving is only what the server sends as one: it drops a was-price a store's
 * discount permit does not cover. The words are the dictionary's, in the
 * app's own language.
 */
class DealsWidget(private val loader: (suspend (Context, DealPicker.Size) -> DealsContent)? = null) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val chosen = if (loader != null) DealPicker.Size.entries.associateWith { loader(context, it) } else DealsLoader.loadAll(context)
        provideContent {
            val size = sizeOf(LocalSize.current)
            DealsFace(chosen[size] ?: chosen.values.first(), size)
        }
    }

    companion object {
        val SMALL = DpSize(150.dp, 150.dp)
        val MEDIUM = DpSize(320.dp, 150.dp)
        val LARGE = DpSize(320.dp, 330.dp)

        fun sizeOf(size: DpSize): DealPicker.Size = when {
            size.width < 250.dp -> DealPicker.Size.SMALL
            size.height < 250.dp -> DealPicker.Size.MEDIUM
            else -> DealPicker.Size.LARGE
        }
    }
}

class DealsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DealsWidget()
}

/** What the deals widget shows, every word composed. */
data class DealsContent(
    val title: String,
    val deals: List<Shown>,
    val seeAll: String,
    val emptyTitle: String,
    val emptyNote: String,
    val rightToLeft: Boolean,
) {
    data class Shown(val handle: String, val title: String, val price: String, val was: String, val percent: Int, val photo: Bitmap?)
}

/** Where a press on a widget goes, in the app (`AppLink.parse`): the iPhone's `WidgetLink`. */
object WidgetLink {
    fun product(handle: String): Uri = Uri.parse("netlet:///products/" + Uri.encode(handle))
    val deals: Uri get() = Uri.parse("netlet:///category/all?offer=1")
    val orders: Uri get() = Uri.parse("netlet:///account/orders")
    fun order(reference: String): Uri = Uri.parse("netlet:///account/orders?order=" + Uri.encode(reference))
    val account: Uri get() = Uri.parse("netlet:///account")

    fun intent(context: Context, link: Uri): Intent =
        Intent(Intent.ACTION_VIEW, link, context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/** The widgets' words: the dictionary's, in the app's own language, else the phone's. */
class WidgetWords(private val book: Phrasebook, val language: Language) {
    fun t(key: String, vararg params: Pair<String, Any>): String =
        book.text(key, language, params.associate { (name, value) -> name to value.toString() })

    val rightToLeft: Boolean get() = language == Language.AR

    companion object {
        fun read(context: Context): WidgetWords {
            val assets = context.assets
            val book = Phrasebook.read(
                assets.open("dictionary.json").bufferedReader().use { it.readText() },
                assets.open("plurals.json").bufferedReader().use { it.readText() },
            )
            val stored = context.getSharedPreferences("netlet", Context.MODE_PRIVATE).getString("netlet.language", null)
            val language = Language.from(stored) ?: Language.preferred(Locale.getDefault().toLanguageTag())
            return WidgetWords(book, language)
        }
    }
}

/** Reads the catalogue, keeps what is on offer, deepest saving first, and fetches each one's photo small. */
object DealsLoader {
    /** How many products are read to find the deals among. */
    const val READING = 60
    /** A photo's longest side, in pixels: twice a large widget's tile. */
    const val PHOTO_PIXELS = 240

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http by lazy { OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build() }

    @Serializable private data class Answer(val result: Result) {
        @Serializable data class Result(val data: Payload)
        @Serializable data class Payload(val json: List<DealPicker.Listed>)
    }

    fun empty(words: WidgetWords) = DealsContent(
        title = words.t("home.heroDeals"),
        deals = emptyList(),
        seeAll = words.t("home.viewAll"),
        emptyTitle = words.t("browse.noDeals"),
        emptyNote = words.t("browse.noDealsNote"),
        rightToLeft = words.rightToLeft,
    )

    /** The catalogue as `commerce.products.list` answers it, or null for every way it did not come. */
    fun listed(answer: String): List<DealPicker.Listed>? = runCatching { json.decodeFromString<Answer>(answer).result.data.json }.getOrNull()

    /**
     * Every size's deals from one read of the catalogue and one fetch of each
     * photo: the large size's four are the deepest, and the smaller sizes
     * show the first of them.
     */
    suspend fun loadAll(context: Context): Map<DealPicker.Size, DealsContent> {
        val words = WidgetWords.read(context)
        val answer = fetch(catalogueUrl(words.language))?.decodeToString()
        val products = answer?.let(::listed)
        val full = if (products == null) unread(words) else content(words, products, DealPicker.Size.LARGE) { photo(it) }
        return eachSize(full)
    }

    /** What a catalogue that could not be read says: never "no deals", which would be a claim about the shop. */
    fun unread(words: WidgetWords) = empty(words).copy(emptyTitle = words.t("ios.widget.dealsUnread"), emptyNote = words.t("ios.widget.dealsUnreadNote"))

    /** The large size's deals cut to each size, so one read serves all three. */
    fun eachSize(full: DealsContent): Map<DealPicker.Size, DealsContent> =
        DealPicker.Size.entries.associateWith { size -> full.copy(deals = full.deals.take(DealPicker.count(size))) }

    /** The deals a widget of this size shows, each with its photo as [photo] fetches it. */
    suspend fun content(words: WidgetWords, products: List<DealPicker.Listed>, size: DealPicker.Size, photo: suspend (String?) -> Bitmap?): DealsContent {
        val chosen = DealPicker.deals(products).take(DealPicker.count(size))
        val photos = coroutineScope { chosen.map { async { runCatching { photo(it.photo) }.getOrNull() } }.awaitAll() }
        return empty(words).copy(
            deals = chosen.mapIndexed { index, deal ->
                DealsContent.Shown(
                    handle = deal.handle,
                    title = deal.title,
                    price = Money(deal.priceFils).formatted(words.language),
                    was = Money(deal.wasFils).formatted(words.language),
                    percent = deal.percent,
                    photo = photos[index],
                )
            },
        )
    }

    fun catalogueUrl(language: Language): String {
        val input = """{"json":{"first":$READING,"locale":"${if (language == Language.AR) "ar" else "en"}","onOffer":true}}"""
        return BuildConfig.API_BASE_URL.trimEnd('/') + "/api/trpc/commerce.products.list?input=" + URLEncoder.encode(input, "UTF-8").replace("+", "%20")
    }

    private suspend fun fetch(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
                if (response.code == 200) response.body?.bytes() else null
            }
        }.getOrNull()
    }

    /** A photo by its address — a path on the site or a full https one — decoded straight to the widget's size, never whole. */
    private suspend fun photo(reference: String?): Bitmap? {
        val path = reference?.takeIf { it.isNotBlank() } ?: return null
        val url = if (path.startsWith("/")) BuildConfig.API_BASE_URL.trimEnd('/') + path else path
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        val bytes = fetch(url) ?: return null
        return decodeSmall(bytes, PHOTO_PIXELS)
    }

    fun decodeSmall(bytes: ByteArray, longest: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= longest) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val long = maxOf(decoded.width, decoded.height)
        if (long <= longest) return decoded
        val scale = longest.toFloat() / long
        return Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
    }
}

/** The widgets' colours: white with navy words, the brand's orange badge, a photo always on white. */
internal object WidgetInk {
    val navy = Color(0xFF0A285A)
    val muted = Color(0xFF536B8C)
    val orange = Color(0xFFF2683A)
    val rim = Color(0xFFE3E7EE)
    val white = Color.White
    val deepNavy = Color(0xFF091A38)
}

/**
 * Lays a row out in the content's direction on whichever phone draws it: a
 * widget is laid out by the phone's own language, and the app's may differ.
 */
@Composable
internal fun flipped(rightToLeft: Boolean): Boolean {
    val phoneRtl = LocalContext.current.resources.configuration.layoutDirection == LayoutDirection.RTL
    return rightToLeft != phoneRtl
}

@Composable
internal fun DealsFace(content: DealsContent, size: DealPicker.Size) {
    val context = LocalContext.current
    val flip = flipped(content.rightToLeft)
    val align = if (content.rightToLeft) TextAlign.Right else TextAlign.Left
    Column(
        GlanceModifier.fillMaxSize().background(WidgetInk.white).padding(12.dp)
            .clickable(actionStartActivity(WidgetLink.intent(context, if (size == DealPicker.Size.SMALL) content.deals.firstOrNull()?.let { WidgetLink.product(it.handle) } ?: WidgetLink.deals else WidgetLink.deals))),
        horizontalAlignment = if (flip) Alignment.End else Alignment.Start,
    ) {
        Header(content, size, flip, align)
        Spacer(GlanceModifier.height(if (size == DealPicker.Size.SMALL) 6.dp else 8.dp))
        when {
            content.deals.isEmpty() -> Empty(content, size, align)
            size == DealPicker.Size.SMALL -> Single(content.deals[0], flip, align)
            size == DealPicker.Size.MEDIUM -> ThreeAcross(content, flip, align)
            else -> FourDown(content, flip, align)
        }
    }
}

@Composable
private fun Header(content: DealsContent, size: DealPicker.Size, flip: Boolean, align: TextAlign) {
    val context = LocalContext.current
    val pieces = buildList<@Composable RowScope.() -> Unit> {
        add { Image(ImageProvider(R.drawable.widget_logo), contentDescription = null, modifier = GlanceModifier.size(width = 29.dp, height = 13.dp)) }
        add { Spacer(GlanceModifier.width(6.dp)) }
        add {
            Text(
                content.title, maxLines = 1,
                style = TextStyle(color = ColorProvider(WidgetInk.navy), fontSize = if (size == DealPicker.Size.SMALL) 12.sp else 13.sp, fontWeight = FontWeight.Bold, textAlign = align),
                modifier = GlanceModifier.defaultWeight(),
            )
        }
        if (size != DealPicker.Size.SMALL && content.deals.isNotEmpty()) {
            add {
                Text(
                    content.seeAll, maxLines = 1,
                    style = TextStyle(color = ColorProvider(WidgetInk.muted), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    modifier = GlanceModifier.clickable(actionStartActivity(WidgetLink.intent(context, WidgetLink.deals))),
                )
            }
        }
    }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        (if (flip) pieces.reversed() else pieces).forEach { it() }
    }
}

@Composable
private fun ColumnScope.Empty(content: DealsContent, size: DealPicker.Size, align: TextAlign) {
    Column(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
        Text(content.emptyTitle, maxLines = 2, style = TextStyle(color = ColorProvider(WidgetInk.navy), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
        Spacer(GlanceModifier.height(4.dp))
        Text(content.emptyNote, maxLines = if (size == DealPicker.Size.SMALL) 3 else 2, style = TextStyle(color = ColorProvider(WidgetInk.muted), fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
    }
}

/** The small size: one deal, its photo large. */
@Composable
private fun ColumnScope.Single(deal: DealsContent.Shown, flip: Boolean, align: TextAlign) {
    Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
        Photo(deal, GlanceModifier.fillMaxWidth().defaultWeight(), badge = true, flip = flip)
        Spacer(GlanceModifier.height(4.dp))
        Text(deal.title, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.navy), fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
        Prices(deal, align = align)
    }
}

/** The medium size: three deals side by side, each opening its product. */
@Composable
private fun ColumnScope.ThreeAcross(content: DealsContent, flip: Boolean, align: TextAlign) {
    val context = LocalContext.current
    val cells = buildList<@Composable RowScope.() -> Unit> {
        content.deals.take(3).forEachIndexed { index, deal ->
            if (index > 0) add { Spacer(GlanceModifier.width(10.dp)) }
            add {
                Column(
                    GlanceModifier.defaultWeight().fillMaxHeight()
                        .clickable(actionStartActivity(WidgetLink.intent(context, WidgetLink.product(deal.handle))))
                        .semantics { contentDescription = spoken(deal) },
                ) {
                    Photo(deal, GlanceModifier.fillMaxWidth().defaultWeight(), badge = true, flip = flip)
                    Spacer(GlanceModifier.height(4.dp))
                    Prices(deal, align = align)
                }
            }
        }
        // A short list keeps each deal the width three would have.
        repeat(3 - content.deals.take(3).size) {
            add { Spacer(GlanceModifier.width(10.dp)) }
            add { Spacer(GlanceModifier.defaultWeight()) }
        }
    }
    Row(GlanceModifier.fillMaxWidth().defaultWeight()) { (if (flip) cells.reversed() else cells).forEach { it() } }
}

/** The large size: four deals as rows, a name beside each photo. */
@Composable
private fun ColumnScope.FourDown(content: DealsContent, flip: Boolean, align: TextAlign) {
    val context = LocalContext.current
    Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
        // A Glance column keeps ten children and drops the rest, so each deal
        // is one child: its separator and its row together.
        content.deals.take(4).forEachIndexed { index, deal ->
            Column(GlanceModifier.fillMaxWidth()) {
                if (index > 0) {
                    Spacer(GlanceModifier.height(6.dp))
                    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(WidgetInk.rim)) {}
                    Spacer(GlanceModifier.height(6.dp))
                }
                // Two lines of words beside a 48dp photo, so four rows fit the
                // large size in Arabic too, whose lines stand taller.
                val pieces = listOf<@Composable RowScope.() -> Unit>(
                    { Photo(deal, GlanceModifier.size(48.dp), badge = false, flip = flip) },
                    { Spacer(GlanceModifier.width(10.dp)) },
                    {
                        Column(GlanceModifier.defaultWeight()) {
                            Text(deal.title, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.navy), fontSize = 13.sp, fontWeight = FontWeight.Medium, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
                            PricesInLine(deal, flip)
                        }
                    },
                    { Spacer(GlanceModifier.width(6.dp)) },
                    { Badge(deal.percent) },
                )
                Row(
                    GlanceModifier.fillMaxWidth().clickable(actionStartActivity(WidgetLink.intent(context, WidgetLink.product(deal.handle))))
                        .semantics { contentDescription = spoken(deal) },
                    verticalAlignment = Alignment.CenterVertically,
                ) { (if (flip) pieces.reversed() else pieces).forEach { it() } }
            }
        }
    }
}

@Composable
private fun Photo(deal: DealsContent.Shown, modifier: GlanceModifier, badge: Boolean, flip: Boolean) {
    // The saving sits at the photo's start corner in the page's direction;
    // TopStart alone would follow the phone's own language.
    Box(modifier.background(WidgetInk.white).cornerRadius(12.dp), contentAlignment = if (flip) Alignment.TopEnd else Alignment.TopStart) {
        Box(GlanceModifier.fillMaxSize().padding(1.dp).background(WidgetInk.rim).cornerRadius(12.dp)) {
            Box(GlanceModifier.fillMaxSize().padding(1.dp).background(WidgetInk.white).cornerRadius(11.dp), contentAlignment = Alignment.Center) {
                deal.photo?.let { Image(ImageProvider(it), contentDescription = null, contentScale = ContentScale.Fit, modifier = GlanceModifier.fillMaxSize().padding(6.dp)) }
            }
        }
        if (badge) Box(GlanceModifier.padding(5.dp)) { Badge(deal.percent) }
    }
}

/** The saving, navy on the brand orange (4.65:1), as the card draws it. */
@Composable
private fun Badge(percent: Int) {
    Box(GlanceModifier.background(WidgetInk.orange).cornerRadius(10.dp).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text("−$percent%", style = TextStyle(color = ColorProvider(WidgetInk.deepNavy), fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun Prices(deal: DealsContent.Shown, align: TextAlign) {
    Text(deal.price, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.navy), fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
    Text(deal.was, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.muted), fontSize = 11.sp, textDecoration = TextDecoration.LineThrough, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
}

/** The price and the struck was-price on one line, the price first in the page's direction. */
@Composable
private fun PricesInLine(deal: DealsContent.Shown, flip: Boolean) {
    val pieces = listOf<@Composable RowScope.() -> Unit>(
        { Text(deal.price, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.navy), fontSize = 14.sp, fontWeight = FontWeight.Bold)) },
        { Spacer(GlanceModifier.width(6.dp)) },
        { Text(deal.was, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.muted), fontSize = 12.sp, textDecoration = TextDecoration.LineThrough)) },
        { Spacer(GlanceModifier.defaultWeight()) },
    )
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { (if (flip) pieces.reversed() else pieces).forEach { it() } }
}

/** What TalkBack reads for a deal that is a press of its own: its name, its price and the saving. */
internal fun spoken(deal: DealsContent.Shown): String = listOf(deal.title, deal.price, "−${deal.percent}%").joinToString(", ")
