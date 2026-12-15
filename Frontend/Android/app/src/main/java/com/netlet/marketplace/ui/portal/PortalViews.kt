package com.netlet.marketplace.ui.portal

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.model.ViewsReport
import com.netlet.marketplace.model.ViewsWords
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The portal's chart colours, in the order the web and the iPhone give them (indigo, amber, cyan, raspberry, green, violet). */
internal object Series {
    val indigo: Color get() = Brand.of(0xFF4F46E5, 0xFF7173F0)
    val amber = Color(0xFFD97706)
    val cyan = Color(0xFF0891B2)
    val green: Color get() = Brand.of(0xFF16A34A, 0xFF18B04F)
    val previous = Color(0xFF94A3B8)
    val grid: Color get() = Brand.of(0xFFE8ECF2, 0xFF344156)
    val up: Color get() = Brand.of(0xFF006300, 0xFFA5E9A5)
    val down: Color get() = Brand.of(0xFFB42318, 0xFFE9AAA5)

    /** Fixed per channel: the app indigo, the website on a phone cyan, on a computer amber. */
    fun channel(channel: String) = when (channel) {
        "app" -> indigo
        "web_phone" -> cyan
        else -> amber
    }
}

/**
 * How often a store's products were opened, in the app or on the website,
 * and whether people went on to buy — the web's `/admin/views` and the
 * iPhone's `PortalViewsView`: four figures against the period before, views
 * each day as a line over the period before's (a table a press away), the app
 * or the website, where they came from, and every product with its figures
 * and its demand said in words. An administrator sees every store's together
 * or picks one. The period is kept on the phone.
 */
@Composable
fun PortalViews(go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("netlet", Context.MODE_PRIVATE) }
    var range by remember { mutableStateOf(prefs.getInt(VIEWS_RANGE_KEY, 30).takeIf { it in VIEWS_RANGES } ?: 30) }
    var store by remember { mutableStateOf<Int?>(null) }
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var state by remember { mutableStateOf<LoadState<ViewsReport>>(LoadState.Loading) }
    val admin = app.seller?.kind == "admin"
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.productViews, DeskApi.ViewsQuery(range, vendorId = store)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(range, store) { load() }
    // Who is asking can arrive after the page opens: NetLet's choice of store once it is known.
    LaunchedEffect(admin) {
        if (admin && stores.isEmpty()) stores = runCatching { app.client.call(PortalApi.storeList, PortalApi.StoreQuery(pageSize = 200)).rows }.getOrDefault(emptyList())
    }
    PortalFrame(go, app.t("views.title"), app.t("views.intro")) {
        item(key = "range") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = app.t("dashboard.range") }) {
                VIEWS_RANGES.forEach { days ->
                    Chip(app.t("dashboard.range$days"), range == days) {
                        range = days
                        prefs.edit().putInt(VIEWS_RANGE_KEY, days).apply()
                    }
                }
            }
        }
        if (admin && stores.size > 1) item(key = "store") {
            val arabic = app.language == Language.AR
            val named = listOf<Pair<Int?, String>>(null to app.t("admin.statusAllStores")) +
                stores.map { it.id to (if (arabic) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name) }
            MenuChoice(named.firstOrNull { it.first == store }?.second ?: app.t("admin.statusAllStores"), app.t("admin.filterStore"), named) { store = it }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val report = current.data
                if (!report.ready) {
                    item(key = "closed") { ViewsNotice(app.t("views.unavailable")) }
                } else {
                    if (report.totals.views.current == 0) item(key = "none-yet") { ViewsNotice(app.t("views.noneYet")) }
                    item(key = "figures") { ViewsFigures(report) }
                    item(key = "trend-$range") { ViewsTrend(report) }
                    item(key = "channels") { ViewsChannels(report) }
                    item(key = "sources") { ViewsSources(report) }
                    item(key = "products") { ViewsProducts(report, go) }
                    item(key = "privacy") { Text(app.t("views.privacyNote"), style = inter(12.sp, 400, Brand.muted)) }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
    }
}

internal const val VIEWS_RANGE_KEY = "netlet.viewsRange"
internal val VIEWS_RANGES = listOf(7, 30, 90)

/** The four figures, two by two: views, visitors, orders, and orders per hundred visitors, each against the period before. */
@Composable
private fun ViewsFigures(report: ViewsReport) {
    val app = LocalApp.current
    val totals = report.totals
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Figure(app.t("views.views"), totals.views.current.toString(), totals.views.change, report.range, Series.indigo, Modifier.weight(1f))
            Figure(app.t("views.visitors"), totals.visitors.current.toString(), totals.visitors.change, report.range, Series.cyan, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Figure(app.t("views.orders"), totals.orders.current.toString(), totals.orders.change, report.range, Series.green, Modifier.weight(1f))
            Figure(app.t("views.conversion"), report.conversion?.let(ViewsWords::decimal) ?: "—", ViewsWords.conversionChange(report), report.range, Series.amber, Modifier.weight(1f))
        }
    }
}

/** One figure: a mark in its colour, its name, its value, and how it moved against the period before (`DashboardFigure`). */
@Composable
private fun Figure(label: String, value: String, change: Double?, days: Int, colour: Color, modifier: Modifier) {
    val app = LocalApp.current
    Column(modifier.fillMaxHeight().then(PortalCard).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(colour))
            Spacer(Modifier.width(6.dp))
            Text(label, style = inter(12.sp, 500, Brand.muted), maxLines = 1)
        }
        Text(value, style = inter(22.sp, 700, Brand.ink))
        Change(change, days)
    }
}

/** Up or down by how much against the period before, or that there is nothing to compare (`DashboardChange`). */
@Composable
private fun Change(change: Double?, days: Int) {
    val app = LocalApp.current
    if (change == null) {
        Text(app.t("dashboard.noCompare"), style = inter(12.sp, 400, Brand.muted))
        return
    }
    val shown = ViewsWords.decimal(kotlin.math.abs(change))
    val (words, colour) = when {
        change > 0 -> app.t("dashboard.up", "change" to shown) to Series.up
        change < 0 -> app.t("dashboard.down", "change" to shown) to Series.down
        else -> app.t("dashboard.flat") to Brand.muted
    }
    Text(words, style = inter(12.sp, 600, colour), maxLines = 1)
    Text(app.t("dashboard.vsPrevious", "days" to days), style = inter(11.sp, 400, Brand.muted), maxLines = 2)
}

/** A titled card with a note under its title (`DashboardPanel`). */
@Composable
private fun Panel(title: String, note: String?, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = inter(15.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                note?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
            }
            action?.invoke()
        }
        content()
    }
}

/** A day as "9 Dec", in the page's language and Latin digits. */
private fun shortDay(day: String, language: Language): String = runCatching {
    LocalDate.parse(day.take(10)).format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")))
}.getOrElse { day }

/** Views each day, this period over the one before: a line, or the same as a table (`TrendPanel`). */
@Composable
private fun ViewsTrend(report: ViewsReport) {
    val app = LocalApp.current
    var table by remember { mutableStateOf(false) }
    val toggle = @Composable {
        Text(
            app.t(if (table) "dashboard.showChart" else "dashboard.showTable"), style = inter(13.sp, 600, Brand.navy),
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { table = !table }.semantics { role = Role.Button }.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
    Panel(app.t("views.trendTitle"), app.t("views.trendNote"), toggle) {
        if (table) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TableRow(app.t("dashboard.columnDay"), app.t("views.views"), app.t("views.visitors"), app.t("dashboard.columnBefore"), head = true)
                report.days.forEachIndexed { index, day ->
                    TableRow(shortDay(day.day, app.language), day.views.toString(), day.visitors.toString(), report.previousDays.getOrNull(index)?.views?.toString() ?: "—")
                }
            }
        } else {
            val summary = app.t(
                "views.chartLabel",
                "from" to shortDay(report.days.firstOrNull()?.day.orEmpty(), app.language),
                "to" to shortDay(report.days.lastOrNull()?.day.orEmpty(), app.language),
                "count" to report.totals.views.current,
            )
            val current = report.days.map { it.views.toFloat() }
            val before = report.previousDays.map { it.views.toFloat() }
            val peak = ((current + before).maxOrNull() ?: 0f).coerceAtLeast(1f)
            // A chart runs left to right on either page: time does not turn with the language.
            Canvas(Modifier.fillMaxWidth().height(150.dp).clearAndSetSemantics { contentDescription = summary }) {
                val width = size.width
                val height = size.height
                for (step in 0..3) {
                    val y = height * step / 3f
                    drawLine(Series.grid, Offset(0f, y), Offset(width, y), strokeWidth = 1.dp.toPx())
                }
                fun line(values: List<Float>, colour: Color, stroke: Float) {
                    if (values.size < 2) return
                    val last = (values.size - 1).coerceAtLeast(1)
                    val path = Path()
                    values.forEachIndexed { index, value ->
                        val x = width * index / last
                        val y = height - (value / peak) * (height - 4.dp.toPx())
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, colour, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                line(before, Series.previous, 1.5.dp.toPx())
                line(current, Series.indigo, 2.5.dp.toPx())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Legend(Series.indigo, app.t("views.trendTitle"))
                Legend(Series.previous, app.t("dashboard.columnBefore"))
            }
        }
    }
}

@Composable
private fun Legend(colour: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 14.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(colour))
        Spacer(Modifier.width(6.dp))
        Text(label, style = inter(12.sp, 400, Brand.muted), maxLines = 1)
    }
}

@Composable
private fun TableRow(day: String, views: String, visitors: String, before: String, head: Boolean = false) {
    val style = if (head) inter(12.sp, 600, Brand.muted) else inter(13.sp, 400, Brand.ink)
    Row(Modifier.fillMaxWidth()) {
        Text(day, style = style, modifier = Modifier.weight(1.3f))
        Text(views, style = style, modifier = Modifier.weight(1f))
        Text(visitors, style = style, modifier = Modifier.weight(1f))
        Text(before, style = style, modifier = Modifier.weight(1f))
    }
}

/** The app or the website: one bar in three fixed colours, and each channel's views and share (`ChannelsPanel`). */
@Composable
internal fun ViewsChannels(report: ViewsReport) {
    val app = LocalApp.current
    Panel(app.t("views.channelsTitle"), app.t("views.channelsNote")) {
        if (report.totals.views.current == 0) {
            Text(app.t("views.none"), style = inter(14.sp, 400, Brand.muted))
        } else {
            // The bar is drawn in the page's direction, so the first channel starts where the page does.
            Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Series.grid).clearAndSetSemantics { }) {
                report.channels.filter { it.views > 0 }.forEach { row ->
                    Box(Modifier.weight(row.views.toFloat()).fillMaxHeight().background(Series.channel(row.channel)))
                }
            }
            report.channels.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(Series.channel(row.channel)))
                    Spacer(Modifier.width(8.dp))
                    Text(app.t(ViewsWords.channel(row.channel)), style = inter(13.sp, 400, Brand.navy), modifier = Modifier.weight(1f))
                    Text(row.views.toString(), style = inter(13.sp, 600, Brand.navy))
                    Spacer(Modifier.width(8.dp))
                    Text(ViewsWords.share(row.percent, row.views > 0), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.width(38.dp))
                }
            }
        }
    }
}

/** Where they came from, most first, one hue: a ranking (`SourcesPanel`). */
@Composable
internal fun ViewsSources(report: ViewsReport, limit: Int? = null) {
    val app = LocalApp.current
    Panel(app.t("views.sourcesTitle"), app.t("views.sourcesNote")) {
        if (report.sources.isEmpty()) {
            Text(app.t("views.none"), style = inter(14.sp, 400, Brand.muted))
        } else {
            report.sources.let { if (limit != null) it.take(limit) else it }.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(app.t(ViewsWords.source(row.source)), style = inter(13.sp, 400, Brand.navy), modifier = Modifier.weight(1f))
                        Text(row.views.toString(), style = inter(13.sp, 600, Brand.navy))
                        Spacer(Modifier.width(8.dp))
                        Text(ViewsWords.share(row.percent, row.views > 0), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.width(38.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Series.grid).clearAndSetSemantics { }) {
                        Box(Modifier.fillMaxWidth((row.percent / 100f).coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Series.indigo))
                    }
                }
            }
        }
    }
}

/** Every product with its figures and its demand, searched and sorted (`ProductsPanel`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewsProducts(report: ViewsReport, go: Go) {
    val app = LocalApp.current
    var term by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("views") }
    val rows = ViewsWords.sorted(report.products.filter { ViewsWords.matches(it, term) }, sort)
    val note = app.t("views.productsNote", "min" to ViewsWords.MIN_VISITORS) +
        (report.conversion?.let { " " + app.t("views.averageNote", "rate" to ViewsWords.decimal(it)) } ?: "")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("views.productsTitle"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(note, style = inter(12.sp, 400, Brand.muted))
        }
        LabeledField(label = app.t("views.search"), value = term, onChange = { term = it })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = app.t("views.sort") }) {
            listOf("views" to "views.sortViews", "orders" to "views.sortOrders", "attention" to "views.sortAttention").forEach { (option, key) ->
                Chip(app.t(key), sort == option) { sort = option }
            }
        }
        if (rows.isEmpty()) {
            Text(app.t(if (report.products.isEmpty()) "views.noProducts" else "views.noMatch"), style = inter(15.sp, 500, Brand.body), modifier = PortalCard.padding(18.dp))
        } else {
            rows.forEach { row -> ProductViewsRow(row, go) }
            if (report.products.size < report.productCount) {
                Text(app.t("views.shown", "shown" to report.products.size, "count" to report.productCount), style = inter(12.sp, 400, Brand.muted))
            }
        }
    }
}

/** A product nobody looked at is one line rather than four zeros, so the list stays short. */
@Composable
private fun ProductViewsRow(row: ViewsReport.ProductRow, go: Go) {
    val app = LocalApp.current
    Column(PortalCard.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { go.portal("/admin/products/${row.productId}") }.semantics { role = Role.Button }, verticalAlignment = Alignment.CenterVertically) {
                RemotePhoto(row.image, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val title = if (app.language == Language.AR) row.titleAr?.takeIf(String::isNotBlank) ?: row.title else row.title
                    Text("⁨$title⁩", style = inter(15.sp, 700, Brand.navy), maxLines = 2)
                    row.vendorName?.let { Text("⁨$it⁩", style = inter(12.sp, 400, Brand.muted)) }
                    if (!row.published) StatusPill(app.t("views.notOnSale"), "neutral")
                }
            }
            if (row.views == 0) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPill(app.t(ViewsWords.demand(row.demand)), ViewsWords.tone(row.demand))
                    if (row.inCarts > 0) Text(app.t("views.inCartsCount", "count" to row.inCarts), style = inter(12.sp, 400, Brand.muted))
                }
            }
        }
        if (row.views > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SmallFigure(app.t("views.views"), row.views, Modifier.weight(1f))
                SmallFigure(app.t("views.visitors"), row.visitors, Modifier.weight(1f))
                SmallFigure(app.t("views.orders"), row.orders, Modifier.weight(1f))
                SmallFigure(app.t("views.inCarts"), row.inCarts, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val split = app.t("views.splitLabel", "app" to row.channels.app, "phone" to row.channels.webPhone, "computer" to row.channels.webComputer)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = split }) {
                    ViewsWords.CHANNELS.forEach { channel ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(Series.channel(channel)))
                            Spacer(Modifier.width(4.dp))
                            Text(row.channels.value(channel).toString(), style = inter(12.sp, 400, Brand.muted))
                        }
                    }
                }
                StatusPill(app.t(ViewsWords.demand(row.demand)), ViewsWords.tone(row.demand))
            }
        }
    }
}

@Composable
private fun SmallFigure(label: String, value: Int, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(PortalGround).padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = inter(11.sp, 400, Brand.muted), maxLines = 1)
        Text(value.toString(), style = inter(15.sp, 700, Brand.navy))
    }
}

@Composable
internal fun ViewsNotice(text: String) {
    Text(text, style = inter(13.sp, 500, Brand.navy), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp))
}
