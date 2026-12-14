package com.netlet.marketplace.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import com.netlet.marketplace.model.FitFeedback
import com.netlet.marketplace.model.PastSizeLine
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.PurchaseSuggestion
import com.netlet.marketplace.model.SizeAnswer
import com.netlet.marketplace.model.SizeChart
import com.netlet.marketplace.model.measureLabelKey
import com.netlet.marketplace.model.measureNumber
import com.netlet.marketplace.net.FollowApi
import com.netlet.marketplace.net.SizeGuideApi
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * The size guide's link and its sheet — the website's `SizeGuide`, the
 * iPhone's `SizeGuideButton`: the seller's chart, how the product's returned
 * sizes lean, the size the shopper's own past orders suggest, and "find my
 * size" worked out on the phone, the numbers kept here only when asked.
 */
@Composable
fun SizeGuideLink(product: Product, chart: SizeChart, choose: (String) -> Unit) {
    val app = LocalApp.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }
            .semantics { role = Role.Button }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RulerGlyph()
        Text(app.t("sizeGuide.open"), style = inter(14.sp, 700, Brand.navy).copy(textDecoration = TextDecoration.Underline))
    }
    if (open) SizeGuideSheet(product, chart, onClose = { open = false }) { size -> open = false; choose(size) }
}

/** A ruler: a navy bar with its marks. */
@Composable
private fun RulerGlyph() {
    androidx.compose.foundation.Canvas(Modifier.size(width = 20.dp, height = 12.dp)) {
        val stroke = 1.6.dp.toPx()
        drawRoundRect(
            Brand.navy, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        for (step in 1..4) {
            val x = size.width * step / 5f
            val tall = if (step % 2 == 0) size.height * 0.55f else size.height * 0.35f
            drawLine(Brand.navy, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, tall), stroke)
        }
    }
}

/** A measurement as it is typed: an Arabic keyboard's digits and decimal comma read as digits and a point. */
internal fun typedMeasure(raw: String): String = buildString {
    for (character in raw) {
        when (character) {
            in '0'..'9' -> append(character)
            in '٠'..'٩' -> append('0' + (character - '٠'))
            in '۰'..'۹' -> append('0' + (character - '۰'))
            '.', '٫', ',' -> if ('.' !in this) append('.')
        }
    }
}.take(6)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SizeGuideSheet(product: Product, chart: SizeChart, onClose: () -> Unit, choose: (String) -> Unit) {
    val app = LocalApp.current
    val stored = remember { app.measurements.read() }
    val values = remember { mutableStateMapOf<String, String>().apply { putAll(stored) } }
    var remember by remember { mutableStateOf(stored.isNotEmpty()) }
    var answer by remember { mutableStateOf<SizeAnswer?>(null) }
    var fit by remember { mutableStateOf<FitFeedback?>(null) }
    var past by remember { mutableStateOf<List<PastSizeLine>>(emptyList()) }
    // What can be chosen now: the chart's axis values on sale, else the variants' names.
    val available = remember(product.id) {
        val onSale = product.variants.filter { it.availableForSale }
        onSale.mapNotNull { it.value(chart.axis) }.ifEmpty { onSale.map { it.title } }
    }
    fun canChoose(size: String) = available.any { it.equals(size, ignoreCase = true) }
    LaunchedEffect(product.id) {
        fit = quietly { app.client.call(SizeGuideApi.fit, FollowApi.ProductId(product.id)) }
    }
    // The shopper's own past lines in this department, read for them alone and weighed here — read
    // again once who is signed in is known, since the sheet can open before the session has answered.
    val signedIn = app.session.user
    LaunchedEffect(product.id, signedIn) {
        past = if (signedIn == null) emptyList() else quietly { app.client.call(SizeGuideApi.mySizes, FollowApi.ProductId(product.id)) }.orEmpty()
    }
    // On a phone the answer comes up below the fields, off the screen, so Find puts the keyboard away
    // and brings it into view — a jump rather than a glide, which never settles under the screen tests.
    val scroll = rememberScrollState()
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    var asked by remember { mutableIntStateOf(0) }
    var answerTop by remember { mutableIntStateOf(-1) }
    LaunchedEffect(asked) {
        if (asked == 0) return@LaunchedEffect
        val top = snapshotFlow { answerTop }.first { it >= 0 }
        scroll.scrollTo((top - gap).coerceAtLeast(0))
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = Brand.ground) {
        // The sheet is a window of its own, with its own focus: the page's manager cannot clear it.
        val focus = LocalFocusManager.current
        Column(
            Modifier.verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("sizeGuide.title"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
                Text(
                    app.t("common.close"), style = inter(15.sp, 600, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClose)
                        .semantics { role = Role.Button; contentDescription = app.t("sizeGuide.close") }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            Text(app.t("sizeGuide.chartCaption"), style = inter(13.sp, 400, Brand.muted))
            ChartTable(chart, answer?.size)
            fit?.tendency?.let { tendency ->
                val small = tendency == FitFeedback.Tendency.RUNS_SMALL
                Text(
                    app.t(if (small) "sizeGuide.runsSmall" else "sizeGuide.runsLarge",
                        "count" to (if (small) fit!!.tooSmall else fit!!.tooLarge), "total" to (fit!!.tooSmall + fit!!.tooLarge)),
                    style = inter(13.sp, 600, Brand.accentInk),
                )
            }
            PurchaseSuggestion.from(chart, past)?.let { suggestion ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.tint).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(app.t("sizeGuide.fromPurchasesTitle"), style = inter(14.sp, 700, Brand.navy))
                    Text(app.t("sizeGuide.fromPurchases", "size" to suggestion.size), style = inter(13.sp, 400, Brand.navy))
                    Text(
                        app.t("sizeGuide.fromPurchasesBasis", "kept" to suggestion.kept, "tooSmall" to suggestion.tooSmall, "tooLarge" to suggestion.tooLarge),
                        style = inter(12.sp, 400, Brand.muted),
                    )
                    if (canChoose(suggestion.size)) {
                        NavyButton(app.t("sizeGuide.choose", "size" to suggestion.size), Modifier.padding(top = 4.dp)) { choose(suggestion.size) }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
                    .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(app.t("sizeGuide.findMine"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t("sizeGuide.private"), style = inter(12.sp, 400, Brand.muted))
                for (measure in chart.measures) {
                    LabeledField(
                        label = app.t("sizeGuide.yourMeasure", "measure" to app.t(measureLabelKey(measure))),
                        value = values[measure].orEmpty(),
                        onChange = { values[measure] = typedMeasure(it) },
                        keyboard = KeyboardType.Decimal,
                        ltr = true,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(remember, role = Role.Switch) { remember = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(app.t("sizeGuide.remember"), style = inter(13.sp, 400, Brand.ink), modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    Switch(checked = remember, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
                }
                NavyButton(app.t("sizeGuide.find"), Modifier.fillMaxWidth()) {
                    val numbers = chart.measures.mapNotNull { measure -> values[measure]?.toDoubleOrNull()?.takeIf { it > 0 }?.let { measure to it } }.toMap()
                    answer = SizeAnswer.recommend(chart, numbers)
                    app.measurements.keep(values.toMap(), remember)
                    focus.clearFocus()
                    asked++
                }
            }
            answer?.let { found ->
                Column(
                    Modifier.fillMaxWidth().onGloballyPositioned { answerTop = it.positionInParent().y.toInt() }
                        .clip(RoundedCornerShape(16.dp)).background(Brand.surface)
                        .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (found) {
                        SizeAnswer.NothingToCompare -> Text(app.t("sizeGuide.nothing"), style = inter(14.sp, 400, Brand.body))
                        SizeAnswer.BelowChart -> Text(app.t("sizeGuide.below"), style = inter(14.sp, 400, Brand.body))
                        SizeAnswer.AboveChart -> Text(app.t("sizeGuide.above"), style = inter(14.sp, 400, Brand.body))
                        is SizeAnswer.Fits, is SizeAnswer.Closest -> {
                            val size = found.size!!
                            val comparisons = if (found is SizeAnswer.Fits) found.comparisons else (found as SizeAnswer.Closest).comparisons
                            Text(
                                app.t(if (found is SizeAnswer.Fits) "sizeGuide.fits" else "sizeGuide.closest", "size" to size),
                                style = inter(16.sp, 700, Brand.navy),
                            )
                            for (entry in comparisons) {
                                val key = when (entry.verdict) {
                                    SizeAnswer.Verdict.WITHIN -> "sizeGuide.verdictWithin"
                                    SizeAnswer.Verdict.BELOW -> "sizeGuide.verdictBelow"
                                    SizeAnswer.Verdict.ABOVE -> "sizeGuide.verdictAbove"
                                }
                                Text(
                                    "· " + app.t(
                                        key, "measure" to app.t(measureLabelKey(entry.measure)), "value" to measureNumber(entry.value),
                                        "low" to measureNumber(entry.low), "high" to measureNumber(entry.high),
                                    ),
                                    style = inter(13.sp, 400, Brand.body),
                                )
                            }
                            val advice = fit?.advice(chart, found)
                            if (advice != null) {
                                Text(
                                    app.t(if (fit?.tendency == FitFeedback.Tendency.RUNS_SMALL) "sizeGuide.adviseUp" else "sizeGuide.adviseDown", "size" to advice),
                                    style = inter(13.sp, 600, Brand.accentInk),
                                )
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (canChoose(size)) NavyButton(app.t("sizeGuide.choose", "size" to size)) { choose(size) }
                                if (advice != null && canChoose(advice)) OutlineButton(app.t("sizeGuide.choose", "size" to advice)) { choose(advice) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The seller's chart, a row a size; the answer's size in green. Scrolls sideways when a chart is wider than the phone. */
@Composable
private fun ChartTable(chart: SizeChart, picked: String?) {
    val app = LocalApp.current
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(14.dp))
            .semantics { contentDescription = app.t("sizeGuide.chartLabel") },
    ) {
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(chart.axis, style = inter(13.sp, 700, Brand.navy), modifier = Modifier.widthIn(min = 44.dp))
                for (measure in chart.measures) {
                    Text(app.t("sizeGuide.rangeCm", "measure" to app.t(measureLabelKey(measure))), style = inter(13.sp, 700, Brand.navy), modifier = Modifier.widthIn(min = 72.dp))
                }
            }
            HorizontalDivider(color = Brand.line)
            for (row in chart.rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text(row.size, style = inter(13.sp, 700, if (row.size == picked) Brand.success else Brand.ink), modifier = Modifier.widthIn(min = 44.dp))
                    for (measure in chart.measures) {
                        val range = row.range(measure)
                        Text(
                            range?.let { "⁦${measureNumber(it.start)}–${measureNumber(it.endInclusive)}⁩" } ?: "—",
                            style = inter(13.sp, 400, Brand.body), modifier = Modifier.widthIn(min = 72.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A read the guide can do without: its absence says nothing, and a cancelled read is not a failure. */
private suspend fun <T> quietly(read: suspend () -> T): T? = try {
    read()
} catch (failure: Throwable) {
    if (failure is kotlinx.coroutines.CancellationException) throw failure
    null
}
