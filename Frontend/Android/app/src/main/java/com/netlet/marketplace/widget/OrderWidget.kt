package com.netlet.marketplace.widget

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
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
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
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
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import com.netlet.marketplace.R
import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the order widget shows of one order, every word composed by the app
 * (`OrderCardWords`): the iPhone's Lock Screen card (`OrderActivityAttributes.ContentState`).
 */
@Serializable
data class OrderCard(
    /** How far along the four steps the parcel shown is, 0 to 3. */
    val step: Int,
    /** Everything in the order has arrived. */
    val arrived: Boolean,
    /** Where it is now, in large type: "On the way", "15–20 minutes away", "Delivered on Thu 5 Nov". */
    val headline: String,
    /** Under it: the store, and the store's own estimate while no driver shares a position. */
    val detail: String? = null,
    /** The driver's minutes, short ("15–20 min"). */
    val minutes: String? = null,
    /** The four steps' names. */
    val labels: List<String>,
    val rightToLeft: Boolean,
    /** What the card says once it is old. */
    val staleLine: String,
    /** Its name to TalkBack: "Order NL-20261104-HMGQQ". */
    val title: String,
)

/**
 * What the app leaves for the widgets (the iPhone's `WidgetSnapshot`): its
 * language, whether somebody is signed in, and the order to follow. A widget
 * is drawn in the app's own process, so it is kept in the app's preferences
 * (`WidgetShelf`), never anywhere another app could read.
 */
@Serializable
data class WidgetSnapshot(
    /** "en" or "ar". */
    val language: String,
    val signedIn: Boolean,
    val order: Order? = null,
    /** When the app wrote it, in milliseconds: the order's words are as old as this. */
    val written: Long,
) {
    @Serializable data class Order(val reference: String, val card: OrderCard)
}

/** Where the snapshot is kept: the app's own preferences, the same file as its language. */
object WidgetShelf {
    const val KEY = "netlet.widgetSnapshot"
    private val json = Json { ignoreUnknownKeys = true }

    fun read(prefs: SharedPreferences): WidgetSnapshot? =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(WidgetSnapshot.serializer(), it) }.getOrNull() }

    fun write(prefs: SharedPreferences, snapshot: WidgetSnapshot) {
        prefs.edit().putString(KEY, json.encodeToString(WidgetSnapshot.serializer(), snapshot)).apply()
    }

    fun read(context: Context): WidgetSnapshot? = read(context.getSharedPreferences("netlet", Context.MODE_PRIVATE))
}

/**
 * What the order widget shows from the snapshot alone (the iPhone's
 * `OrderWidgetPlan`): the order, said to be old half an hour after the app
 * last read it — the Lock Screen's rule — or one line saying why there is
 * none. A delivered order is going nowhere, so never old. The system draws
 * the widget again every half hour, which is when it can turn old.
 */
object OrderWidgetPlan {
    const val STALE_AFTER_MS = 30 * 60 * 1000L

    sealed interface Showing {
        /** The app has left nothing yet: open it once. */
        data object Open : Showing
        data object SignIn : Showing
        /** Signed in, and no order to follow. */
        data object Nothing : Showing
        data class Order(val stale: Boolean) : Showing
    }

    fun showing(snapshot: WidgetSnapshot?, now: Long): Showing {
        snapshot ?: return Showing.Open
        if (!snapshot.signedIn) return Showing.SignIn
        val order = snapshot.order ?: return Showing.Nothing
        if (order.card.arrived) return Showing.Order(stale = false)
        return Showing.Order(stale = now >= snapshot.written + STALE_AFTER_MS)
    }
}

/** The order widget's face, every word in it: an order's card, or a title and a line saying why there is none. */
data class OrderWidgetContent(
    val heading: String,
    val card: OrderCard?,
    val stale: Boolean,
    val emptyTitle: String,
    val emptyLine: String,
    val rightToLeft: Boolean,
    val link: Uri,
) {
    companion object {
        fun of(snapshot: WidgetSnapshot?, now: Long, words: WidgetWords): OrderWidgetContent {
            val heading = words.t("ios.widget.orderName")
            fun nothing(title: String, line: String, link: Uri) =
                OrderWidgetContent(heading, null, false, words.t(title), words.t(line), words.rightToLeft, link)
            return when (val showing = OrderWidgetPlan.showing(snapshot, now)) {
                OrderWidgetPlan.Showing.Open -> nothing("ios.widget.openTitle", "ios.widget.openNote", WidgetLink.orders)
                OrderWidgetPlan.Showing.SignIn -> nothing("ios.widget.signInTitle", "ios.widget.signInNote", WidgetLink.account)
                OrderWidgetPlan.Showing.Nothing -> nothing("ios.widget.nothingTitle", "ios.widget.nothingNote", WidgetLink.orders)
                is OrderWidgetPlan.Showing.Order -> {
                    val order = snapshot?.order ?: return nothing("ios.widget.nothingTitle", "ios.widget.nothingNote", WidgetLink.orders)
                    OrderWidgetContent(heading, order.card, showing.stale, "", "", words.rightToLeft, WidgetLink.order(order.reference))
                }
            }
        }
    }
}

/**
 * Your newest order on the home screen, on the owner's word (option 8 of the
 * list): where it is, in the Lock Screen card's words and navy, a press
 * opening it in the app. It shows what the app last left (`WidgetFeed`), and
 * once that is half an hour old it says to open NetLet for where it is now.
 */
class OrderWidget(private val now: () -> Long = System::currentTimeMillis) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetShelf.read(context)
        val words = WidgetWords.read(context)
        val content = OrderWidgetContent.of(snapshot, now(), words)
        provideContent {
            OrderFace(content, small = LocalSize.current.width < 250.dp)
        }
    }

    companion object {
        val SMALL = DpSize(150.dp, 150.dp)
        val MEDIUM = DpSize(320.dp, 150.dp)
    }
}

class OrderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OrderWidget()
}

private val stepIcons = listOf(R.drawable.widget_step_order, R.drawable.widget_step_box, R.drawable.widget_step_van, R.drawable.widget_step_house)

/** The navy face: an order's card, or why there is none. */
@Composable
internal fun OrderFace(content: OrderWidgetContent, small: Boolean) {
    val context = LocalContext.current
    val flip = flipped(content.rightToLeft)
    val align = if (content.rightToLeft) TextAlign.Right else TextAlign.Left
    val card = content.card
    val spoken = card?.let { listOfNotNull(it.title, it.headline, if (content.stale) it.staleLine else it.detail).joinToString(", ") }
        ?: listOf(content.emptyTitle, content.emptyLine).joinToString(", ")
    Column(
        GlanceModifier.fillMaxSize().background(WidgetInk.navy).cornerRadius(20.dp).padding(horizontal = 16.dp, vertical = 12.dp)
            .clickable(actionStartActivity(WidgetLink.intent(context, content.link)))
            .semantics { contentDescription = spoken },
    ) {
        when {
            card == null -> Nothing(content, small, flip, align)
            small -> SmallOrder(content, card, flip, align)
            else -> MediumOrder(content, card, flip, align)
        }
    }
}

private val white = ColorProvider(Color.White)
private val soft = ColorProvider(Color.White.copy(alpha = 0.8f))

/** NetLet's logo, and a word beside it when there is one, at the face's start. */
@Composable
private fun Mark(word: String?, flip: Boolean, align: TextAlign, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val pieces = buildList<@Composable RowScope.() -> Unit> {
        add { Image(ImageProvider(R.drawable.widget_logo_white), contentDescription = null, modifier = GlanceModifier.size(width = 29.dp, height = 13.dp)) }
        add { Spacer(GlanceModifier.width(7.dp)) }
        add {
            if (word == null) Spacer(GlanceModifier.defaultWeight())
            else Text(word, maxLines = 1, style = TextStyle(color = white, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = align), modifier = GlanceModifier.defaultWeight())
        }
        trailing?.let { add(it) }
    }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { (if (flip) pieces.reversed() else pieces).forEach { it() } }
}

/** The driver's minutes, navy on the brand orange. */
@Composable
private fun Minutes(minutes: String) {
    Box(GlanceModifier.background(WidgetInk.orange).cornerRadius(12.dp).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(minutes, maxLines = 1, style = TextStyle(color = ColorProvider(WidgetInk.deepNavy), fontSize = 12.sp, fontWeight = FontWeight.Bold))
    }
}

/** The medium size: the iPhone's Lock Screen card, the four steps named under their dots. */
@Composable
private fun ColumnScope.MediumOrder(content: OrderWidgetContent, card: OrderCard, flip: Boolean, align: TextAlign) {
    val minutes = card.minutes?.takeIf { !card.arrived }
    // Four lines and the steps in 150dp, Arabic's taller lines included.
    // The logo says NetLet itself, so no word beside it: the iPhone's Lock Screen card.
    Mark(null, flip, align, minutes?.let { { Minutes(it) } })
    Spacer(GlanceModifier.height(4.dp))
    Text(card.headline, maxLines = 1, style = TextStyle(color = white, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
    (if (content.stale) card.staleLine else card.detail)?.let {
        Text(it, maxLines = 1, style = TextStyle(color = soft, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
    }
    Spacer(GlanceModifier.defaultWeight())
    Steps(card, flip, labels = true)
}

/**
 * The small size: the heading, the minutes, where it is and the four steps
 * without their names. The words share what the steps leave, so a long
 * Arabic headline gives way at its foot rather than pushing the steps off.
 */
@Composable
private fun ColumnScope.SmallOrder(content: OrderWidgetContent, card: OrderCard, flip: Boolean, align: TextAlign) {
    Mark(content.heading, flip, align)
    Column(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.Bottom) {
        card.minutes?.takeIf { !card.arrived }?.let { minutes ->
            val pieces = listOf<@Composable RowScope.() -> Unit>({ Minutes(minutes) }, { Spacer(GlanceModifier.defaultWeight()) })
            Row(GlanceModifier.fillMaxWidth()) { (if (flip) pieces.reversed() else pieces).forEach { it() } }
            Spacer(GlanceModifier.height(4.dp))
        }
        Text(card.headline, maxLines = 2, style = TextStyle(color = white, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
        (if (content.stale) card.staleLine else card.detail)?.let {
            Text(it, maxLines = 1, style = TextStyle(color = soft, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
        }
    }
    Spacer(GlanceModifier.height(6.dp))
    Steps(card, flip, labels = false)
}

/** Why there is no order: open NetLet, sign in, or nothing to follow. */
@Composable
private fun ColumnScope.Nothing(content: OrderWidgetContent, small: Boolean, flip: Boolean, align: TextAlign) {
    Mark(content.heading, flip, align)
    Spacer(GlanceModifier.defaultWeight())
    // The small size gives the box's room to the words, which are what say why.
    if (!small) {
        val box = listOf<@Composable RowScope.() -> Unit>(
            { Image(ImageProvider(R.drawable.widget_step_box), contentDescription = null, colorFilter = ColorFilter.tint(ColorProvider(WidgetInk.orange)), modifier = GlanceModifier.size(24.dp)) },
            { Spacer(GlanceModifier.defaultWeight()) },
        )
        Row(GlanceModifier.fillMaxWidth()) { (if (flip) box.reversed() else box).forEach { it() } }
        Spacer(GlanceModifier.height(6.dp))
    }
    Text(content.emptyTitle, maxLines = 2, style = TextStyle(color = white, fontSize = if (small) 14.sp else 15.sp, fontWeight = FontWeight.Bold, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
    Text(content.emptyLine, maxLines = 3, style = TextStyle(color = soft, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = align), modifier = GlanceModifier.fillMaxWidth())
}

/**
 * The four steps on one road — the order, the box, the van, the house —
 * those passed white, the one it is at in the brand's orange, those ahead
 * faint. In the content's direction: an Arabic face runs right to left, the
 * van turned to face the house.
 */
@Composable
private fun Steps(card: OrderCard, flip: Boolean, labels: Boolean) {
    val reached = card.step.coerceIn(0, stepIcons.size - 1)
    val cells = stepIcons.indices.map { index ->
        val road = { into: Int? -> if (into == null) Color.Transparent else Color.White.copy(alpha = if (into <= reached) 0.9f else 0.22f) }
        // In the page's direction the road runs from the step before to the one after.
        val before = road(if (index == 0) null else index)
        val after = road(if (index == stepIcons.size - 1) null else index + 1)
        val done = index < reached || (index == reached && card.arrived)
        val now = index == reached && !done
        val dot = when {
            done -> Color.White
            now -> WidgetInk.orange
            else -> Color(0xFF334D78)
        }
        val ink = if (done || now) WidgetInk.deepNavy else Color.White.copy(alpha = 0.65f)
        val icon = if (stepIcons[index] == R.drawable.widget_step_van && card.rightToLeft) R.drawable.widget_step_van_rtl else stepIcons[index]
        val cell: @Composable RowScope.() -> Unit = {
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                    val halves = listOf<@Composable RowScope.() -> Unit>(
                        { Box(GlanceModifier.defaultWeight().height(3.dp).background(before)) {} },
                        { Box(GlanceModifier.defaultWeight().height(3.dp).background(after)) {} },
                    )
                    Row(GlanceModifier.fillMaxWidth().height(3.dp)) { (if (flip) halves.reversed() else halves).forEach { it() } }
                    Box(GlanceModifier.size(24.dp).background(dot).cornerRadius(12.dp), contentAlignment = Alignment.Center) {
                        Image(ImageProvider(icon), contentDescription = null, colorFilter = ColorFilter.tint(ColorProvider(ink)), modifier = GlanceModifier.size(13.dp))
                    }
                }
                if (labels) {
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        card.labels.getOrElse(index) { "" }, maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(Color.White.copy(alpha = if (index <= reached) 0.95f else 0.6f)),
                            fontSize = 9.sp, fontWeight = if (index == reached) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center,
                        ),
                        modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 1.dp),
                    )
                }
            }
        }
        cell
    }
    Row(GlanceModifier.fillMaxWidth()) { (if (flip) cells.reversed() else cells).forEach { it() } }
}
