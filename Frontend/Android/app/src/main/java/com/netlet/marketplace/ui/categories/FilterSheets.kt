package com.netlet.marketplace.ui.categories

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BrowseFilters
import com.netlet.marketplace.model.FacetCounts
import com.netlet.marketplace.model.FacetValue
import com.netlet.marketplace.model.Facets
import com.netlet.marketplace.model.FilterGroupKey
import com.netlet.marketplace.model.FilterGroups
import com.netlet.marketplace.model.FilterTable
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.SpecRules
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Star
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * What the filters are called and what their answers say, in the page's
 * language — the web's `useFilterWords` and the iPhone's `FilterWords`: one
 * reader for the chips, the sheets and the row of filters that are on, so they
 * cannot name one filter two ways.
 */
class FilterWords(private val app: AppModel, private val fields: List<FilterTable.Field>) {
    fun field(key: FilterGroupKey): FilterTable.Field? = (key as? FilterGroupKey.Spec)?.let { spec -> fields.firstOrNull { it.key == spec.key } }

    /** What its chip says, short where the group's own name is long. */
    fun chip(key: FilterGroupKey): String = when (key) {
        is FilterGroupKey.Spec -> field(key)?.shown(app.language) ?: key.key
        is FilterGroupKey.Option -> key.name
        else -> app.t(key.chipLabelKey()!!)
    }

    /** Its full name, over its sheet and down the side of every filter's. */
    fun title(key: FilterGroupKey): String = key.titleKey()?.let { app.t(it) } ?: chip(key)

    fun answer(key: FilterGroupKey, value: String): String = when (key) {
        FilterGroupKey.Speed -> app.t("speed.$value")
        FilterGroupKey.Rating -> app.t("browse.ratingAndUp", "stars" to value)
        FilterGroupKey.Offers -> app.t(if (value == "stock") "browse.inStock" else if (value == "offer") "browse.onOffer" else "browse.expressOnly")
        is FilterGroupKey.Spec -> field(key)?.let { app.reference.filters.label(it, value, app.language) } ?: value
        else -> value
    }

    /**
     * A stretch of prices, in dinars whatever the shopper reads prices in: a
     * band is what the two boxes under it hold, and the shop charges dinars.
     */
    fun band(min: Double?, max: Double?): String {
        fun dinars(value: Double) = app.money(Money(Math.round(value * 1000)))
        return when {
            min != null && max != null -> app.t("browse.priceRange", "min" to dinars(min), "max" to dinars(max))
            min != null -> app.t("browse.priceFrom", "min" to dinars(min))
            else -> app.t("browse.priceUpTo", "max" to dinars(max ?: 0.0))
        }
    }

    /**
     * The one answer a chip is narrowed to — empty for a filter that is one
     * tick, whose chip is its own name — or null for none or several, which are
     * counted.
     */
    fun oneAnswer(group: FilterGroups.Group, filters: BrowseFilters): String? {
        if (group.active != 1) return null
        return when (val key = group.key) {
            is FilterGroupKey.Spec -> if (field(key)?.isTick == true) "" else filters.specs[key.key]?.firstOrNull()?.let { answer(key, it) }
            is FilterGroupKey.Option -> filters.options[key.name]?.firstOrNull()
            else -> null
        }
    }

    companion object {
        /** A seller may have written a sentence for an answer; a chip says its start. */
        fun short(text: String): String = if (text.length > 38) text.take(36).trim() + "…" else text
    }
}

/** What the answers read and change, handed down the sheet. */
private class Narrowing(
    val facets: Facets,
    val products: List<Product>,
    val filters: BrowseFilters,
    val words: FilterWords,
    val dealsPage: Boolean,
    val change: (BrowseFilters) -> Unit,
)

/**
 * The filters: every group down the side with the chosen one's answers beside
 * it, or — opened from a chip — that one group alone, under its own name; a
 * Clear for what it shows, and a button saying how many results are left. The
 * web's phone sheet and the iPhone's `FilterSheet`. `products` is the page's
 * shelf, what `facets` was given.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    only: FilterGroupKey?,
    facets: Facets,
    products: List<Product>,
    filters: BrowseFilters,
    fields: List<FilterTable.Field>,
    dealsPage: Boolean,
    resultCount: Int,
    onChange: (BrowseFilters) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
) {
    val app = LocalApp.current
    val words = FilterWords(app, fields)
    val groups = FilterGroups.of(facets, filters)
    val ticked = groups.filter { only == null || it.key == only }.sumOf { it.active }
    val narrowing = Narrowing(facets, products, filters, words, dealsPage, onChange)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.ground) {
        // Every filter is as tall as the screen allows, so the list beside the answers holds still; one group is its own height.
        Column((if (only == null) Modifier.fillMaxHeight(0.92f) else Modifier).fillMaxWidth().navigationBarsPadding()) {
            SheetHead(
                only?.let(words::title) ?: app.t("browse.filters"),
                app.t("browse.closeFilters"),
                if (ticked > 0) app.t(if (only == null) "browse.clearAll" else "browse.clearGroup") else null,
                onClear = { if (only == null) onClearAll() else onChange(FilterGroups.clear(only, filters)) },
                onClose = onClose,
            )
            HorizontalDivider(color = Brand.line)
            if (only == null) {
                FilterPanes(narrowing, groups, Modifier.weight(1f))
            } else {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                    GroupAnswers(narrowing, only)
                }
            }
            HorizontalDivider(color = Brand.line)
            Box(Modifier.padding(16.dp)) {
                NavyButton(app.t("browse.showResults", "count" to resultCount), Modifier.fillMaxWidth(), onClick = onClose)
            }
        }
    }
}

/**
 * Every filter at once: the groups down the side and the chosen one's answers
 * beside them, so moving from storage to colour is one press and never a
 * scroll past everything between.
 */
@Composable
private fun FilterPanes(narrowing: Narrowing, groups: List<FilterGroups.Group>, modifier: Modifier) {
    val app = LocalApp.current
    val ordered = FilterGroups.panel(groups, narrowing.facets)
    // It opens on what is already narrowed, else on the first.
    var at by remember { mutableStateOf((ordered.firstOrNull { it.active > 0 } ?: ordered.firstOrNull())?.key) }
    val current = (ordered.firstOrNull { it.key == at } ?: ordered.firstOrNull())?.key
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val side = (maxWidth * 0.36f).coerceIn(112.dp, 240.dp)
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(side).fillMaxHeight().background(Brand.tileField).verticalScroll(rememberScrollState())
                    .semantics { contentDescription = app.t("browse.filterGroups") },
            ) {
                for (group in ordered) SideRow(narrowing.words.title(group.key), group, group.key == current) { at = group.key }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (current == null) {
                    Nothing(app.t("browse.nothingToChoose"), Modifier.padding(20.dp))
                } else {
                    // Each group starts at its own top, its search box empty.
                    key(current.id) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp)) {
                            GroupAnswers(narrowing, current)
                        }
                    }
                }
            }
        }
    }
}

/** One group in the list down the side: its name, how many are ticked in it, and a navy edge once chosen. */
@Composable
private fun SideRow(title: String, group: FilterGroups.Group, chosen: Boolean, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 52.dp).background(if (chosen) Brand.ground else Color.Transparent)
            .selectable(chosen, role = Role.Tab, onClick = onChoose).testTag("filter-side-${group.key.id}")
            .clearAndSetSemantics { contentDescription = if (group.active > 0) "$title, ${group.active}" else title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().padding(vertical = 10.dp).clip(RoundedCornerShape(50)).background(if (chosen) Brand.navy else Color.Transparent))
        Text(
            title,
            style = inter(14.sp, if (chosen) 700 else 500, Brand.navy),
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        )
        if (group.active > 0) {
            TickedCount(group.active)
            Spacer(Modifier.width(10.dp))
        }
    }
}

/** One group's controls: its answers with how many each would leave. */
@Composable
private fun GroupAnswers(at: Narrowing, key: FilterGroupKey) {
    val app = LocalApp.current
    val counts = remember(at.products, at.filters, key) { FacetCounts(at.products, at.filters).of(key, at.facets.priceBands) }
    val filters = at.filters
    val facets = at.facets
    when (key) {
        // Each row where it can narrow the page or is ticked. On the Deals page "On offer" is the page, so it is not among them.
        FilterGroupKey.Offers -> {
            if (facets.narrows(facets.inStock) || filters.inStock) {
                AnswerRow(at.words.answer(key, "stock"), counts["stock"] ?: 0, filters.inStock) { at.change(filters.copy(inStock = !filters.inStock)) }
            }
            if (!at.dealsPage && (facets.narrows(facets.onOffer) || filters.onOffer)) {
                AnswerRow(at.words.answer(key, "offer"), counts["offer"] ?: 0, filters.onOffer) { at.change(filters.copy(onOffer = !filters.onOffer)) }
            }
            if (facets.narrows(facets.express) || filters.express) {
                AnswerRow(at.words.answer(key, "express"), counts["express"] ?: 0, filters.express) { at.change(filters.copy(express = !filters.express)) }
            }
        }
        FilterGroupKey.Brand -> Choices(at, key, counts, facets.brands, filters.brands) { at.change(filters.copy(brands = it)) }
        FilterGroupKey.Seller -> Choices(at, key, counts, facets.sellers, filters.sellers) { at.change(filters.copy(sellers = it)) }
        FilterGroupKey.Speed -> Choices(at, key, counts, facets.speeds, filters.speeds) { at.change(filters.copy(speeds = it)) }
        FilterGroupKey.Rating -> {
            val rows = facets.ratings.map { it.value }.ifEmpty { listOfNotNull(filters.minRating?.toString()) }
            if (rows.isEmpty()) Nothing(app.t("browse.nothingToChoose"))
            for (value in rows) {
                val stars = value.toIntOrNull() ?: 0
                val on = filters.minRating == stars
                AnswerRow(at.words.answer(key, value), counts[value] ?: 0, on, stars = stars) { at.change(filters.copy(minRating = if (on) null else stars)) }
            }
        }
        // Bands cut from the page's own prices, and two boxes for a range of the shopper's own. Pressing a chosen band again takes it off.
        FilterGroupKey.Price -> {
            for (band in facets.priceBands) {
                val on = filters.minPrice == band.min && filters.maxPrice == band.max
                AnswerRow(at.words.band(band.min, band.max), counts[band.id] ?: 0, on, Modifier.testTag("filter-answer-${band.id}")) {
                    at.change(filters.copy(minPrice = if (on) null else band.min, maxPrice = if (on) null else band.max))
                }
            }
            PriceRange(at, facets.priceBounds.takeIf { facets.priceBands.isEmpty() })
        }
        is FilterGroupKey.Spec -> {
            val spec = facets.specs.firstOrNull { it.field.key == key.key }
            if (spec != null && spec.values.all { it.count == 0 }) Nothing(app.t("browse.specNone", "name" to at.words.title(key)))
            Choices(at, key, counts, spec?.values.orEmpty(), filters.specs[key.key].orEmpty(), spec?.field?.look ?: FilterTable.Look.LIST) {
                at.change(filters.copy(specs = if (it.isEmpty()) filters.specs - key.key else filters.specs + (key.key to it)))
            }
        }
        is FilterGroupKey.Option -> Choices(at, key, counts, facets.options.firstOrNull { it.name == key.name }?.values.orEmpty(), filters.options[key.name].orEmpty()) {
            at.change(filters.copy(options = if (it.isEmpty()) filters.options - key.name else filters.options + (key.name to it)))
        }
    }
}

/** An answer a list draws: what it says and how many it would leave. */
private data class FilterAnswer(val value: String, val label: String, val count: Int, val swatch: String?)

/** A group of plain values: the page's, or the ones ticked where the page has none any more. */
@Composable
private fun Choices(
    at: Narrowing,
    key: FilterGroupKey,
    counts: Map<String, Int>,
    values: List<FacetValue>,
    ticked: Set<String>,
    look: FilterTable.Look = FilterTable.Look.LIST,
    onChange: (Set<String>) -> Unit,
) {
    val app = LocalApp.current
    val drawn = values.map { it.value }.ifEmpty { ticked.sorted() }
    if (drawn.isEmpty()) {
        Nothing(app.t("browse.nothingToChoose"))
        return
    }
    val field = at.words.field(key)
    val answers = drawn.map { FilterAnswer(it, at.words.answer(key, it), counts[it] ?: 0, field?.swatch(it)) }
    fun toggle(answer: FilterAnswer) = onChange(if (answer.value in ticked) ticked - answer.value else ticked + answer.value)
    when (look) {
        // Short sizes stand closer than the longer ones, "3 seats".
        FilterTable.Look.TILES -> AnswerGrid(answers, if (answers.any { it.label.length > 7 }) 82.dp else 66.dp, 8.dp) { answer, modifier ->
            AnswerTile(answer, answer.value in ticked, modifier) { toggle(answer) }
        }
        FilterTable.Look.SWATCHES -> AnswerGrid(answers, 64.dp, 4.dp) { answer, modifier ->
            AnswerSwatch(answer, answer.value in ticked, modifier) { toggle(answer) }
        }
        FilterTable.Look.LIST -> AnswerList(at.words.title(key), answers, ticked, ::toggle)
    }
}

/** Longer than this and a list has a box to find an answer by typing. */
private const val SEARCH_FROM = 9

/**
 * A list of answers, with a box that narrows it as it is typed once it is long
 * enough to hunt through. **The number beside an answer is what ticking it
 * would leave**, so one that would leave nothing is drawn faint and cannot be
 * ticked: it is still there, because "512 GB: none today" is an answer to
 * somebody looking for one. One already ticked can always be unticked.
 */
@Composable
private fun AnswerList(title: String, answers: List<FilterAnswer>, ticked: Set<String>, onToggle: (FilterAnswer) -> Unit) {
    val app = LocalApp.current
    var typed by remember { mutableStateOf("") }
    if (answers.size >= SEARCH_FROM) Finder(typed, app.t("browse.findIn", "name" to title)) { typed = it }
    val term = app.reference.search.fold(typed).trim()
    val found = if (term.isEmpty()) answers else answers.filter { term in app.reference.search.fold(it.label) }
    for (answer in found) {
        AnswerRow(answer.label, answer.count, answer.value in ticked, Modifier.testTag("filter-answer-${answer.value}")) { onToggle(answer) }
    }
    if (found.isEmpty()) Nothing(app.t("browse.findNone"))
}

@Composable
private fun Finder(text: String, label: String, onText: (String) -> Unit) {
    val app = LocalApp.current
    val focus = LocalFocusManager.current
    Box(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).height(44.dp).clip(RoundedCornerShape(10.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (text.isEmpty()) Text(app.t("browse.findPlaceholder"), style = inter(14.sp, 400, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(
            value = text,
            onValueChange = onText,
            singleLine = true,
            textStyle = inter(15.sp, 400, Brand.navy),
            cursorBrush = SolidColor(Brand.navy),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().testTag("filter-find").semantics { contentDescription = label },
        )
    }
}

/** Answers in as many equal columns as fit, each row as tall as its tallest. */
@Composable
private fun AnswerGrid(answers: List<FilterAnswer>, least: Dp, gap: Dp, cell: @Composable (FilterAnswer, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val columns = ((maxWidth + gap) / (least + gap)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in answers.chunked(columns)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (answer in row) cell(answer, Modifier.weight(1f).fillMaxHeight().testTag("filter-answer-${answer.value}"))
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A press on an answer, named by what it says and how many it leaves; faint and not pressable at none. */
private fun Modifier.answers(label: String, count: Int, on: Boolean, act: () -> Unit): Modifier =
    toggleable(on, enabled = count > 0 || on, role = Role.Checkbox) { act() }.clearAndSetSemantics { contentDescription = "$label, $count" }

/** One answer in a list: its box, its words and how many it leaves. */
@Composable
private fun AnswerRow(label: String, count: Int, on: Boolean, modifier: Modifier = Modifier, stars: Int? = null, onToggle: () -> Unit) {
    val off = count == 0 && !on
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).answers(label, count, on, onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        val shape = RoundedCornerShape(5.dp)
        Box(
            Modifier.size(21.dp).clip(shape).background(if (on) Brand.navyFill else if (off) Brand.well else Brand.surface)
                .border(1.5.dp, if (on) Brand.navyFill else if (off) Brand.line else Brand.chevron, shape),
            contentAlignment = Alignment.Center,
        ) { if (on) BrowseGlyphMark(BrowseGlyph.Check, 14.dp, Color.White, weight = 3f) }
        if (stars != null) Row { for (star in 1..5) Star(if (star <= stars) 1f else 0f, 15.dp) }
        Text(label, style = inter(15.sp, if (on) 600 else 400, if (off) Brand.faint else if (on) Brand.navy else Brand.body), modifier = Modifier.weight(1f))
        Text("$count", style = inter(12.sp, 400, if (off) Brand.faint else Brand.muted))
    }
}

/** One size in a grid — "128 GB", "XL", "42": navy-rimmed once chosen, dashed where nothing would be left. */
@Composable
private fun AnswerTile(answer: FilterAnswer, on: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val off = answer.count == 0 && !on
    val rim = if (on) Brand.navy else Brand.line
    Column(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Brand.tint else if (off) Color.Transparent else Brand.surface)
            .answers(answer.label, answer.count, on, onToggle)
            .drawBehind {
                val width = (if (on) 2.dp else 1.dp).toPx()
                drawRoundRect(
                    rim, topLeft = Offset(width / 2, width / 2), size = Size(size.width - width, size.height - width),
                    cornerRadius = CornerRadius(10.dp.toPx() - width / 2),
                    style = Stroke(width, pathEffect = if (off) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null),
                )
            }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            answer.label,
            style = inter(if (answer.label.length < 8) 14.sp else 13.sp, if (on) 700 else if (off) 400 else 600, if (off) Brand.faint else Brand.navy),
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text("${answer.count}", style = inter(12.sp, 400, if (off) Brand.faint else Brand.muted))
    }
}

/** One colour: its dot with its name under it, a ring and a tick once chosen. */
@Composable
private fun AnswerSwatch(answer: FilterAnswer, on: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val off = answer.count == 0 && !on
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).answers(answer.label, answer.count, on, onToggle).padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).then(if (on) Modifier.border(2.dp, Brand.navy, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
            SwatchDot(answer.swatch, Modifier.size(36.dp).alpha(if (off) 0.35f else 1f))
            if (on) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(16.dp).clip(CircleShape).background(Brand.navyFill)
                        .border(1.5.dp, Brand.ground, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { BrowseGlyphMark(BrowseGlyph.Check, 9.dp, Color.White, weight = 4f) }
            }
        }
        Text(
            answer.label, style = inter(12.sp, if (on) 700 else 400, if (off) Brand.faint else if (on) Brand.navy else Brand.body),
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (!off) Text("${answer.count}", style = inter(12.sp, 400, Brand.muted))
    }
}

private fun swatchColour(hex: String?): Color? =
    hex?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

private val MIX = listOf("#d6201f", "#f2a93b", "#f4dc3f", "#3f9b52", "#2f6fd0", "#7a3fb0", "#d6201f").mapNotNull(::swatchColour)

/** A colour's dot: its own hex, a chequer for clear, every colour for a mix. */
@Composable
private fun SwatchDot(swatch: String?, modifier: Modifier) {
    val plain = swatchColour(swatch) ?: Brand.line
    val rim = Brand.ink.copy(alpha = 0.22f)
    Canvas(modifier.clip(CircleShape)) {
        when (swatch) {
            "clear" -> {
                drawRect(Color.White)
                val side = 5.dp.toPx()
                for (row in 0..(size.height / side).toInt()) {
                    for (column in 0..(size.width / side).toInt()) {
                        if ((row + column) % 2 == 0) drawRect(Color(0xFFD5DBE4), Offset(column * side, row * side), Size(side, side))
                    }
                }
            }
            "multi" -> drawCircle(Brush.sweepGradient(MIX))
            else -> drawCircle(plain)
        }
        drawCircle(rim, radius = size.minDimension / 2 - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}

/** A line saying a group has nothing to choose from, or nothing yet. */
@Composable
private fun Nothing(text: String, modifier: Modifier = Modifier) {
    Text(text, style = inter(13.sp, 400, Brand.muted), modifier = modifier.padding(top = 4.dp, bottom = 10.dp))
}

/**
 * A price range of the shopper's own: a lowest and a highest typed, and Apply
 * — a range filtered as it is typed would narrow the grid to nothing at the
 * first digit. Ends given the wrong way round are swapped rather than refused.
 * In dinars throughout, what the boxes take and the shop charges. The page's
 * cheapest and dearest are said where it has no bands.
 */
@Composable
private fun PriceRange(at: Narrowing, bounds: Pair<Int, Int>?) {
    val app = LocalApp.current
    val filters = at.filters
    // A band pressed over the boxes is what they hold.
    var low by remember(filters.minPrice) { mutableStateOf(filters.minPrice?.let(SpecRules::rangeText).orEmpty()) }
    var high by remember(filters.maxPrice) { mutableStateOf(filters.maxPrice?.let(SpecRules::rangeText).orEmpty()) }
    Column(Modifier.padding(top = if (bounds == null) 12.dp else 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (bounds != null) Text(at.words.band(bounds.first.toDouble(), bounds.second.toDouble()), style = inter(13.sp, 400, Brand.muted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            LabeledField(app.t("browse.priceMin"), low, { low = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true)
            LabeledField(app.t("browse.priceMax"), high, { high = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true)
        }
        OutlineButton(app.t("browse.priceApply"), Modifier.fillMaxWidth()) {
            var min = FilterGroups.typedPrice(low)
            var max = FilterGroups.typedPrice(high)
            if (min != null && max != null && min > max) { val swap = min; min = max; max = swap }
            at.change(filters.copy(minPrice = min, maxPrice = max))
        }
    }
}
