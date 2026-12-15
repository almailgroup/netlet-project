package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.DashboardRules
import com.netlet.marketplace.model.PortalDashboard
import com.netlet.marketplace.model.ShelfHealth
import com.netlet.marketplace.model.ShelfState
import com.netlet.marketplace.model.total
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.pageEnd
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The portal's dashboard on Android — the web's `components/admin/Dashboard.tsx`
 * and the iPhone's `PortalDashboardViews`, card for card: four figures with how
 * each moved and its own line, the sales line with the period before and a
 * week's estimate, the shelf's health, revenue by department, who bought and
 * who joined, and what sold most. Every figure is the server's
 * (`inventory.dashboard`); a chart has a table a press away for TalkBack and
 * for anybody who would rather read the numbers. A chart runs left to right
 * on either page, as time does; a bar of shares runs the page's way.
 */

/** The portal's chart colours in the categorical order, light and dark (`PortalLook.series`). */
internal val DashboardSeries: List<Color>
    get() = listOf(
        Series.indigo, Series.amber, Series.cyan,
        Brand.of(0xFFBE185D, 0xFFD42A73), Series.green, Brand.of(0xFF9333EA, 0xFFA24EF0),
    )

/** "12 Oct", a Kuwaiti day in the page's language and Latin digits. */
internal fun dashboardDay(day: String, language: Language): String = runCatching {
    LocalDate.parse(day.take(10)).format(DateTimeFormatter.ofPattern("d MMM", dashboardLocale(language)))
}.getOrElse { day }

/** Today, spelled out, on Kuwait's calendar. */
internal fun dashboardToday(language: Language): String =
    LocalDate.now(ZoneId.of("Asia/Kuwait")).format(DateTimeFormatter.ofPattern("EEEE d MMMM y", dashboardLocale(language)))

private fun dashboardLocale(language: Language): Locale = Locale.forLanguageTag(if (language.isRightToLeft) "ar-KW-u-nu-latn" else "en-GB")

/** The period chooser: 7, 30 or 90 days. */
@Composable
internal fun DashboardRangeChoice(range: Int, onChange: (Int) -> Unit) {
    val app = LocalApp.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = app.t("dashboard.range") }) {
        DashboardRules.ranges.forEach { days -> Chip(app.t("dashboard.range$days"), range == days) { onChange(days) } }
    }
}

/** A card on the dashboard: a heading, a line on what it shows, perhaps a press at its end, and its body (`DashboardPanel`). */
@Composable
private fun DashboardCard(title: String, note: String?, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = inter(15.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                note?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
            }
            action?.let {
                Spacer(Modifier.width(8.dp))
                it()
            }
        }
        content()
    }
}

/** A small press at a card's end ("Show as a table", "Open stock"). */
@Composable
private fun SmallPress(label: String, onClick: () -> Unit) {
    Text(
        label, style = inter(13.sp, 600, Brand.navy),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.tint).clickable(onClick = onClick)
            .semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/**
 * How a figure moved against the period before, on a line of its own, then
 * what it is against (`DashboardChange`): in one row the comparison was cut on
 * a phone's half-width card.
 */
@Composable
private fun DashboardChange(change: Double?, days: Int) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (change == null) {
            Text(app.t("dashboard.noCompare"), style = inter(12.sp, 400, Brand.muted), minLines = 2, maxLines = 2)
            return@Column
        }
        val shown = DashboardRules.changeShown(change)
        val (words, colour) = when {
            change > 0 -> app.t("dashboard.up", "change" to shown) to Series.up
            change < 0 -> app.t("dashboard.down", "change" to shown) to Series.down
            else -> app.t("dashboard.flat") to Brand.muted
        }
        Text(words, style = inter(12.sp, 600, colour), maxLines = 1)
        Text(app.t("dashboard.vsPrevious", "days" to days), style = inter(11.sp, 400, Brand.muted), minLines = 2, maxLines = 2)
    }
}

/** A small line of a figure's days with no axes, the shape of the period. */
@Composable
private fun Sparkline(values: List<Float>, colour: Color, modifier: Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier.clearAndSetSemantics { }) {
            if (values.size < 2) return@Canvas
            val peak = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
            val last = values.size - 1
            val inset = 2.dp.toPx()
            val line = Path()
            val area = Path()
            values.forEachIndexed { index, value ->
                val x = size.width * index / last
                val y = size.height - inset - (value / peak) * (size.height - inset * 2)
                if (index == 0) {
                    line.moveTo(x, y)
                    area.moveTo(x, size.height)
                    area.lineTo(x, y)
                } else {
                    line.lineTo(x, y)
                    area.lineTo(x, y)
                }
            }
            area.lineTo(size.width, size.height)
            area.close()
            drawPath(area, Brush.verticalGradient(listOf(colour.copy(alpha = 0.22f), colour.copy(alpha = 0f))))
            drawPath(line, colour, style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** One of the four figures: a mark in its colour, the label, the figure, how it moved, and its line at the foot. */
@Composable
private fun DashboardFigure(label: String, value: String, change: Double?, days: Int, series: List<Float>, colour: Color, modifier: Modifier) {
    Column(modifier.fillMaxHeight().then(PortalCard).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colour))
            Spacer(Modifier.width(8.dp))
            Text(label, style = inter(12.sp, 600, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // A long sum is drawn a step smaller rather than cut ("KWD 4,651.50" lost its last
        // digit at 390): the iPhone's `minimumScaleFactor(0.6)`.
        BasicText(
            value, style = inter(20.sp, 800, Brand.navy), maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp, stepSize = 1.sp),
        )
        DashboardChange(change, days)
        Spacer(Modifier.weight(1f))
        Sparkline(series, colour, Modifier.fillMaxWidth().height(26.dp))
    }
}

/** The four figures, two by two, each card as tall as the taller beside it. */
@Composable
internal fun DashboardFigures(board: PortalDashboard) {
    val app = LocalApp.current
    val totals = board.totals
    val colours = DashboardSeries
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("dashboard-figures")) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DashboardFigure(
                app.t("dashboard.sales"), app.money(totals.sales.current), totals.sales.change, board.range,
                board.days.map { it.sales.fils / 1000f }, colours[0], Modifier.weight(1f),
            )
            DashboardFigure(
                app.t("dashboard.orders"), totals.orders.current.toString(), totals.orders.change, board.range,
                board.days.map { it.orders.toFloat() }, colours[2], Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DashboardFigure(
                app.t("dashboard.averageOrder"), if (totals.orders.current > 0) app.money(totals.averageOrder.current) else "—",
                totals.averageOrder.change, board.range, board.days.map { it.averageOrder.fils / 1000f }, colours[1], Modifier.weight(1f),
            )
            DashboardFigure(
                app.t("dashboard.customers"), totals.customers.current.toString(), totals.customers.change, board.range,
                board.days.map { it.customers.toFloat() }, colours[4], Modifier.weight(1f),
            )
        }
    }
}

/**
 * The sales line (`DashboardTrend`): this period in indigo over its wash, the
 * period before in grey on the same axis, the next seven days dashed after it.
 * A tap on the chart says that day under it; "Show as a table" lists every
 * figure.
 */
@Composable
internal fun DashboardTrend(board: PortalDashboard) {
    val app = LocalApp.current
    var table by remember(board.range) { mutableStateOf(false) }
    var picked by remember(board.range) { mutableStateOf<Int?>(null) }
    val toggle = @Composable { SmallPress(app.t(if (table) "dashboard.showChart" else "dashboard.showTable")) { table = !table } }
    DashboardCard(app.t("dashboard.trendTitle"), app.t("dashboard.trendNote"), toggle) {
        if (table) {
            TrendTable(board)
        } else {
            TrendLegend()
            TrendChart(board, picked) { index -> picked = if (picked == index) null else index }
            picked?.let { TrendPicked(board, it) }
        }
        Text(app.t("dashboard.forecastNote"), style = inter(12.sp, 400, Brand.muted))
    }
}

@Composable
private fun TrendLegend() {
    val app = LocalApp.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clearAndSetSemantics { }) {
        LegendKey(app.t("dashboard.seriesThis"), DashboardSeries[0], dashed = false)
        LegendKey(app.t("dashboard.seriesBefore"), Series.previous, dashed = false)
        LegendKey(app.t("dashboard.seriesForecast"), DashboardSeries[0], dashed = true)
    }
}

@Composable
private fun LegendKey(label: String, colour: Color, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 16.dp, height = 4.dp)) {
            drawLine(
                colour, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())) else null,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = inter(12.sp, 600, Brand.body), maxLines = 1)
    }
}

/** The chart itself: grid, the period's wash and line, the period before, the dashed estimate, and the day picked. */
@Composable
private fun TrendChart(board: PortalDashboard, picked: Int?, onPick: (Int) -> Unit) {
    val app = LocalApp.current
    val current = board.days.map { it.sales.fils / 1000f }
    val before = board.previousDays.map { it.sales.fils / 1000f }
    val ahead = board.forecast.map { it.sales.fils / 1000f }
    // The estimate starts from today's figure, so the dashed line carries on from the solid one.
    val dashed = (current.lastOrNull()?.let { listOf(it) } ?: emptyList()) + ahead
    val peak = ((current + before + ahead).maxOrNull() ?: 0f).coerceAtLeast(1f) * 1.12f
    val last = (current.size + ahead.size - 1).coerceAtLeast(1)
    val summary = app.t(
        "dashboard.chartLabel",
        "from" to dashboardDay(board.days.firstOrNull()?.day.orEmpty(), app.language),
        "to" to dashboardDay(board.days.lastOrNull()?.day.orEmpty(), app.language),
    )
    val indigo = DashboardSeries[0]
    val grid = Series.grid
    val rule = Brand.navy.copy(alpha = 0.25f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(
                Modifier.fillMaxWidth().height(200.dp).testTag("dashboard-trend")
                    .pointerInput(last) {
                        detectTapGestures { offset ->
                            val index = Math.round(offset.x / size.width * last).coerceIn(0, last)
                            onPick(index)
                        }
                    }
                    .clearAndSetSemantics { contentDescription = summary },
            ) {
                val width = size.width
                val height = size.height
                fun x(index: Int) = width * index / last
                fun y(value: Float) = height - (value / peak) * height
                for (step in 0..3) {
                    val lineY = height * step / 3f
                    drawLine(grid, Offset(0f, lineY), Offset(width, lineY), strokeWidth = 1.dp.toPx())
                }
                if (current.isNotEmpty()) {
                    val area = Path().apply {
                        moveTo(x(0), height)
                        current.forEachIndexed { index, value -> lineTo(x(index), y(value)) }
                        lineTo(x(current.size - 1), height)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(indigo.copy(alpha = 0.24f), indigo.copy(alpha = 0.02f))))
                }
                fun line(values: List<Float>, start: Int, colour: Color, stroke: Float, effect: PathEffect? = null) {
                    if (values.size < 2) return
                    val path = Path()
                    values.forEachIndexed { index, value ->
                        if (index == 0) path.moveTo(x(start + index), y(value)) else path.lineTo(x(start + index), y(value))
                    }
                    drawPath(path, colour, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
                }
                line(before, 0, Series.previous, 1.5.dp.toPx())
                line(dashed, (current.size - 1).coerceAtLeast(0), indigo.copy(alpha = 0.75f), 2.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
                line(current, 0, indigo, 2.25.dp.toPx())
                picked?.let { index ->
                    val value = if (index < current.size) current[index] else ahead.getOrNull(index - current.size)
                    drawLine(rule, Offset(x(index), 0f), Offset(x(index), height), strokeWidth = 1.dp.toPx())
                    if (value != null) drawCircle(indigo, radius = 4.5.dp.toPx(), center = Offset(x(index), y(value)))
                }
            }
            // Three days named under the chart: the first, the middle and the last. The chart is drawn
            // left to right on either page, so the last is set Right, never End: an Arabic date runs
            // right to left, and End put it at its third's left.
            if (board.days.isNotEmpty()) Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                val middle = board.days.size / 2
                Text(dashboardDay(board.days.first().day, app.language), style = inter(11.sp, 400, Brand.muted), modifier = Modifier.weight(1f))
                Text(dashboardDay(board.days[middle].day, app.language), style = inter(11.sp, 400, Brand.muted), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(dashboardDay(board.days.last().day, app.language), style = inter(11.sp, 400, Brand.muted), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Right)
            }
        }
    }
}

/** What the day picked on the chart was: its sales, the period before's, its orders — or the estimate. */
@Composable
private fun TrendPicked(board: PortalDashboard, index: Int) {
    val app = LocalApp.current
    val day = board.days.getOrNull(index)
    val estimate = if (day == null) board.forecast.getOrNull(index - board.days.size) else null
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PortalGround).padding(10.dp).testTag("dashboard-picked"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (day != null) {
            Text(dashboardDay(day.day, app.language), style = inter(11.sp, 600, Brand.muted))
            Text(app.money(day.sales), style = inter(14.sp, 700, Brand.navy))
            board.previousDays.getOrNull(index)?.let { Text("${app.t("dashboard.seriesBefore")}: ${app.money(it.sales)}", style = inter(12.sp, 400, Brand.muted)) }
            Text(app.t("dashboard.ordersOn", "count" to day.orders), style = inter(12.sp, 400, Brand.muted))
        } else if (estimate != null) {
            Text(dashboardDay(estimate.day, app.language), style = inter(11.sp, 600, Brand.muted))
            Text(app.money(estimate.sales), style = inter(14.sp, 700, Brand.navy))
            Text(app.t("dashboard.seriesForecast"), style = inter(12.sp, 400, Brand.muted))
        }
    }
}

/** Every day as a row: its sales, the period before's, and the estimate's days after. */
@Composable
private fun TrendTable(board: PortalDashboard) {
    val app = LocalApp.current
    Column(Modifier.testTag("dashboard-table")) {
        TrendRow(app.t("dashboard.columnDay"), app.t("dashboard.columnSales"), app.t("dashboard.columnBefore"), head = true)
        board.days.forEachIndexed { index, day ->
            HorizontalDivider(color = Brand.cardLine)
            TrendRow(dashboardDay(day.day, app.language), app.money(day.sales), board.previousDays.getOrNull(index)?.let { app.money(it.sales) } ?: "—")
        }
        board.forecast.forEach { day ->
            HorizontalDivider(color = Brand.cardLine)
            TrendRow("${dashboardDay(day.day, app.language)} (${app.t("dashboard.columnEstimate")})", app.money(day.sales), "—", estimate = true)
        }
    }
}

@Composable
private fun TrendRow(day: String, sales: String, before: String, head: Boolean = false, estimate: Boolean = false) {
    val style = if (head) inter(12.sp, 600, Brand.muted) else inter(13.sp, 400, Brand.ink)
    Row(
        Modifier.fillMaxWidth().then(if (estimate) Modifier.background(Brand.of(0xFFEEF0FF, 0xFF20224A)) else Modifier).padding(vertical = 7.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Text(day, style = style, modifier = Modifier.weight(1.3f))
        Text(sales, style = if (head) style else inter(13.sp, 600, Brand.navy), modifier = Modifier.weight(1f), textAlign = pageEnd())
        Text(before, style = if (head) style else inter(13.sp, 400, Brand.muted), modifier = Modifier.weight(1f), textAlign = pageEnd())
    }
}

/** One part of a bar of shares. */
internal data class SharePart(val id: String, val label: String, val value: String, val percent: Int, val colour: Color, val some: Boolean)

/** One bar in parts, each its share with a 2dp gap, and the parts listed under it with their figures (`DashboardSegments`). */
@Composable
private fun ShareBar(label: String, parts: List<SharePart>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.semantics { contentDescription = label }) {
        val shown = parts.filter { it.percent > 0 }
        // In the page's direction, so the first part starts where the page does.
        Row(Modifier.fillMaxWidth().height(12.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            shown.forEach { part -> Box(Modifier.weight(part.percent.toFloat()).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(part.colour)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            parts.forEach { part ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { }) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(part.colour))
                    Spacer(Modifier.width(8.dp))
                    Text(part.label, style = inter(13.sp, 600, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    Text(part.value, style = inter(13.sp, 600, Brand.navy), maxLines = 1)
                    Text(
                        DashboardRules.shareLabel(part.percent, part.some), style = inter(12.sp, 400, Brand.muted), maxLines = 1,
                        modifier = Modifier.width(42.dp), textAlign = pageEnd(),
                    )
                }
            }
        }
    }
}

/** The colour each shelf state is marked in, with a word beside it: never colour alone. */
private fun shelfColour(state: ShelfState): Color = when (state) {
    ShelfState.HEALTHY -> Color(0xFF0CA30C)
    ShelfState.LOW -> Color(0xFFFAB219)
    ShelfState.OUT -> Color(0xFFD03B3B)
    ShelfState.PREORDER -> Color(0xFF64748B)
}

/** The shelf's four states (`DashboardShelf`), with the stock page a press away. */
@Composable
internal fun DashboardShelf(stock: ShelfHealth, go: Go) {
    val app = LocalApp.current
    val open = @Composable { SmallPress(app.t("dashboard.openStock")) { go.portal("/admin/stock") } }
    DashboardCard(app.t("dashboard.stockTitle"), app.t("dashboard.stockNote"), open) {
        if (stock.total == 0) {
            Text(app.t("dashboard.stockNone"), style = inter(14.sp, 400, Brand.muted))
        } else {
            val states = listOf(ShelfState.HEALTHY, ShelfState.LOW, ShelfState.OUT, ShelfState.PREORDER)
            val percents = DashboardRules.wholePercents(states.map { stock.count(it).toLong() })
            ShareBar(app.t("dashboard.stockTitle"), states.mapIndexed { index, state ->
                SharePart(state.key, app.t(state.label), stock.count(state).toString(), percents[index], shelfColour(state), stock.count(state) > 0)
            })
        }
    }
}

/** Revenue by department, each in the categorical order by its place, never by rank (`DashboardDepartments`). */
@Composable
internal fun DashboardDepartments(board: PortalDashboard) {
    val app = LocalApp.current
    DashboardCard(app.t("dashboard.departmentsTitle"), app.t("dashboard.departmentsNote")) {
        if (board.departments.isEmpty()) {
            Text(app.t("dashboard.noSales"), style = inter(14.sp, 400, Brand.muted))
        } else {
            val colours = DashboardSeries
            ShareBar(app.t("dashboard.departmentsTitle"), board.departments.mapIndexed { index, entry ->
                val label = when {
                    entry.other == true -> app.t("dashboard.otherDepartments")
                    else -> app.reference.departments.firstOrNull { it.slug == entry.slug }?.let { app.t(it.label) } ?: app.t("dashboard.unfiled")
                }
                SharePart(if (entry.other == true) "other" else entry.slug ?: "unfiled", label, app.money(entry.sales), entry.percent, colours[index % colours.size], !entry.sales.isZero)
            })
        }
    }
}

/** Customers who bought and accounts opened, per day (`DashboardActivity`). */
@Composable
internal fun DashboardActivity(board: PortalDashboard) {
    val app = LocalApp.current
    DashboardCard(app.t("dashboard.activityTitle"), app.t("dashboard.activityNote")) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            ActivityBars(app.t("dashboard.activityCustomers"), board.totals.customers.current, board.days.map { it.customers }, DashboardSeries[2])
            board.newAccounts?.let { accounts ->
                ActivityBars(app.t("dashboard.activityAccounts"), accounts.sumOf { it.count }, accounts.map { it.count }, DashboardSeries[5])
            }
        }
    }
}

@Composable
private fun ActivityBars(title: String, total: Int, values: List<Int>, colour: Color) {
    val app = LocalApp.current
    val said = app.t("dashboard.activityTotal", "count" to total)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colour))
            Spacer(Modifier.width(8.dp))
            Text(title, style = inter(13.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
            Text(said, style = inter(12.sp, 400, Brand.muted))
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(Modifier.fillMaxWidth().height(56.dp).clearAndSetSemantics { contentDescription = "$title: $said" }) {
                if (values.isEmpty()) return@Canvas
                val peak = (values.maxOrNull() ?: 0).coerceAtLeast(1)
                val slot = size.width / values.size
                val bar = slot * 0.7f
                values.forEachIndexed { index, value ->
                    if (value <= 0) return@forEachIndexed
                    val tall = size.height * value / peak
                    drawRoundRect(
                        colour, topLeft = Offset(slot * index + (slot - bar) / 2, size.height - tall),
                        size = androidx.compose.ui.geometry.Size(bar, tall), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                    )
                }
            }
        }
    }
}

/** What sold most, by takings (`DashboardTop`): a place, the title to its editor, a share bar and how many sold. */
@Composable
internal fun DashboardTop(board: PortalDashboard, go: Go) {
    val app = LocalApp.current
    DashboardCard(app.t("dashboard.topTitle"), app.t("dashboard.topNote")) {
        if (board.top.isEmpty()) {
            Text(app.t("dashboard.noSales"), style = inter(14.sp, 400, Brand.muted))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                board.top.forEachIndexed { index, entry -> TopRow(index, entry, go) }
            }
        }
    }
}

@Composable
private fun TopRow(index: Int, entry: PortalDashboard.Top, go: Go) {
    val app = LocalApp.current
    val opens = entry.productId?.let { id -> Modifier.clickable { go.portal("/admin/products/$id") }.semantics { role = Role.Button } } ?: Modifier
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).then(opens).semantics(mergeDescendants = true) { }.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(PortalGround), contentAlignment = Alignment.Center) {
            Text((index + 1).toString(), style = inter(12.sp, 700, Brand.navy))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.title, style = inter(14.sp, 600, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                Text(app.money(entry.sales), style = inter(14.sp, 700, Brand.navy), maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Series.grid).clearAndSetSemantics { }) {
                    Box(Modifier.fillMaxWidth((entry.percent / 100.0).toFloat().coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(DashboardSeries[0]))
                }
                Spacer(Modifier.width(10.dp))
                Text(app.t("dashboard.topUnits", "count" to entry.units), style = inter(12.sp, 400, Brand.muted), maxLines = 1)
            }
        }
        if (entry.productId != null) {
            Spacer(Modifier.width(6.dp))
            ChevronGlyph(12.dp, Brand.muted)
        }
    }
}

/** The dashboard's shape while it is read, so nothing moves when the figures land. */
@Composable
internal fun DashboardSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Skeleton(Modifier.weight(1f).height(150.dp))
                Skeleton(Modifier.weight(1f).height(150.dp))
            }
        }
        Skeleton(Modifier.fillMaxWidth().height(320.dp))
    }
}
