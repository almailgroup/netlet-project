package com.netlet.marketplace.ui.categories

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BrowseFilters
import com.netlet.marketplace.model.FacetValue
import com.netlet.marketplace.model.Facets
import com.netlet.marketplace.model.FilterGroupKey
import com.netlet.marketplace.model.FilterGroups
import com.netlet.marketplace.model.ProductSort
import com.netlet.marketplace.model.SpecField
import com.netlet.marketplace.model.SpecRules
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * Sort and filter on a shelf page, as the website's phone page and the
 * iPhone's draw them: a navy Sort | Filter pill at the top of the page, on the
 * owner's word ("move the sort and filter option to the top, not here at the
 * bottom … across all the pages"); a row of the other filters and Store,
 * Brand and Price under the title, each chip opening its own group; the
 * filters ticked as chips with a cross; and a sheet for the sort and one for
 * the filters.
 */

/** The browse controls' small pictures, lucide's (the website's icon set) on its 24 grid. */
internal enum class BrowseGlyph(private val paths: List<String>) {
    Sort(listOf("m21 16-4 4-4-4", "M17 20V4", "m3 8 4-4 4 4", "M7 4v16")),
    Filter(listOf("M3 6h18", "M7 12h10", "M10 18h4")),
    Chevron(listOf("m6 9 6 6 6-6")),
    Close(listOf("M18 6 6 18", "m6 6 12 12")),
    Check(listOf("M20 6 9 17l-5-5")),
    Store(
        listOf(
            "m2 7 4.41-4.41A2 2 0 0 1 7.83 2h8.34a2 2 0 0 1 1.42.59L22 7",
            "M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8",
            "M15 22v-4a2 2 0 0 0-2-2h-2a2 2 0 0 0-2 2v4",
            "M2 7h20",
            "M22 7v3a2 2 0 0 1-2 2a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 16 12a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 12 12a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 8 12a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 4 12a2 2 0 0 1-2-2V7",
        ),
    ),
    Tag(listOf("M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z", "M7.5 7.5h.01")),
    Banknote(listOf("M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", "M10 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0", "M6 12h.01", "M18 12h.01")),
    ;

    internal val drawn by lazy { paths.map { PathParser().parsePathString(it).toPath() } }
}

@Composable
internal fun BrowseGlyphMark(glyph: BrowseGlyph, size: Dp = 16.dp, tint: Color = Brand.navy, weight: Float = 2f) {
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            for (path in glyph.drawn) drawPath(path, tint, style = Stroke(width = weight, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The orange dot on Filter while anything is ticked, the web's `NoticeDot`. */
@Composable
private fun NoticeDot(modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).clip(CircleShape).background(Color.White).padding(1.5.dp).clip(CircleShape).background(Brand.deepNavy).padding(1.5.dp).clip(CircleShape).background(Brand.orange))
}

/**
 * Sort and Filter, one navy pill at the top of the page — at the end of the
 * count's line, or under it where the count leaves it no room — with the
 * orange dot on Filter while anything is ticked.
 */
@Composable
fun SortFilterPill(sort: ProductSort, ticked: Int, onSort: () -> Unit, onFilter: () -> Unit) {
    val app = LocalApp.current
    val filtersLabel = if (ticked > 0) app.t("browse.filtersWithCount", "count" to ticked) else app.t("browse.filters")
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(Brand.navyFill).testTag("sort-filter"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.fillMaxHeight().clickable(onClick = onSort).padding(start = 16.dp, end = 14.dp)
                .clearAndSetSemantics { role = Role.Button; contentDescription = app.t("browse.sortBy") + ": " + app.t(sort.labelKey) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(app.t("browse.sort"), style = inter(14.sp, 700, Color.White), maxLines = 1)
            BrowseGlyphMark(BrowseGlyph.Sort, 16.dp, Color.White)
        }
        Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.3f)))
        Box {
            Row(
                Modifier.fillMaxHeight().clickable(onClick = onFilter).padding(start = 14.dp, end = 16.dp)
                    .clearAndSetSemantics { role = Role.Button; contentDescription = filtersLabel },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(app.t("browse.filter"), style = inter(14.sp, 700, Color.White), maxLines = 1)
                BrowseGlyphMark(BrowseGlyph.Filter, 16.dp, Color.White)
            }
            if (ticked > 0) NoticeDot(Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = 7.dp))
        }
    }
}

/** The count, with Sort | Filter at the end of its line — or under it, where a long count leaves the pill no room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CountAndSortFilter(count: String, sort: ProductSort, ticked: Int, onSort: () -> Unit, onFilter: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(count, style = inter(14.sp, 400, Brand.body), modifier = Modifier.padding(end = 12.dp))
        SortFilterPill(sort, ticked, onSort, onFilter)
    }
}

/** What a chip says: short where the group's own name is long; a subcategory's own row by its name in the page's language. */
internal fun chipLabel(app: AppModel, key: FilterGroupKey, fields: List<SpecField>): String = when (key) {
    is FilterGroupKey.Spec -> fields.firstOrNull { it.key == key.key }?.shown(app.language) ?: key.key
    is FilterGroupKey.Option -> key.name
    else -> app.t(key.chipLabelKey()!!)
}

/** Its full name, over its sheet and its part of every filter's sheet. */
internal fun groupTitle(app: AppModel, key: FilterGroupKey, fields: List<SpecField>): String =
    key.titleKey()?.let { app.t(it) } ?: chipLabel(app, key, fields)

private fun glyphOf(key: FilterGroupKey): BrowseGlyph? = when (key) {
    FilterGroupKey.Seller -> BrowseGlyph.Store
    FilterGroupKey.Brand -> BrowseGlyph.Tag
    FilterGroupKey.Price -> BrowseGlyph.Banknote
    else -> null
}

/** How many are ticked, in a navy disc. */
@Composable
private fun TickedCount(count: Int) {
    Box(Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(RoundedCornerShape(50)).background(Brand.navyFill).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text("$count", style = inter(11.sp, 700, Color.White))
    }
}

/**
 * The two rows of chips under the title, on the owner's word: above, a
 * subcategory's own filters or elsewhere the other groups, compact in one
 * sideways line; below, always Store, Brand and Price, three equal chips —
 * `FilterGroups.rows`.
 */
@Composable
fun FilterChipRows(top: List<FilterGroups.Group>, main: List<FilterGroups.Group>, fields: List<SpecField>, topLabel: String, onOpen: (FilterGroupKey) -> Unit) {
    val app = LocalApp.current
    Column(Modifier.padding(bottom = 4.dp)) {
        if (top.isNotEmpty()) {
            LazyRow(
                Modifier.semantics { contentDescription = topLabel },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(top, key = { it.key.id }) { group ->
                    val on = group.active > 0
                    val name = chipLabel(app, group.key, fields)
                    Row(
                        Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(if (on) Brand.tint else Brand.surface)
                            .border(if (on) 1.5.dp else 1.dp, if (on) Brand.navy else Brand.line, RoundedCornerShape(50))
                            .clickable { onOpen(group.key) }.padding(start = 12.dp, end = 10.dp)
                            .testTag("filter-chip-${group.key.id}")
                            .clearAndSetSemantics { role = Role.Button; contentDescription = if (on) "$name, ${group.active}" else name },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(name, style = inter(13.sp, if (on) 700 else 600, Brand.navy), maxLines = 1)
                        if (on) TickedCount(group.active)
                        BrowseGlyphMark(BrowseGlyph.Chevron, 14.dp, Brand.muted)
                    }
                }
            }
        }
        val roomy = LocalConfiguration.current.screenWidthDp >= 360
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { contentDescription = app.t("browse.filterBy") },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (group in main) {
                val on = group.active > 0
                val name = chipLabel(app, group.key, fields)
                Row(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(50)).background(if (on) Brand.tint else Brand.surface)
                        .border(if (on) 1.5.dp else 1.dp, if (on) Brand.navy else Brand.line, RoundedCornerShape(50))
                        .clickable { onOpen(group.key) }.padding(horizontal = 10.dp)
                        .testTag("filter-chip-${group.key.id}")
                        .clearAndSetSemantics { role = Role.Button; contentDescription = if (on) "$name, ${group.active}" else name },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    if (roomy) glyphOf(group.key)?.let { BrowseGlyphMark(it, 14.dp, Brand.navy) }
                    Text(name, style = inter(13.sp, if (on) 700 else 600, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (on) TickedCount(group.active) else BrowseGlyphMark(BrowseGlyph.Chevron, 14.dp, Brand.muted)
                }
            }
        }
    }
}

/** One filter that is on, as a chip with a cross that takes it off. */
data class TickedChip(val id: String, val label: String, val remove: (BrowseFilters) -> BrowseFilters)

/** What is ticked, each a chip with a cross, and Clear all after them. */
fun tickedChips(app: AppModel, filters: BrowseFilters, fields: List<SpecField>, dealsPage: Boolean): List<TickedChip> {
    val chips = mutableListOf<TickedChip>()
    if (filters.inStock) chips += TickedChip("stock", app.t("browse.inStock")) { it.copy(inStock = false) }
    if (filters.onOffer && !dealsPage) chips += TickedChip("offer", app.t("browse.onOffer")) { it.copy(onOffer = false) }
    if (filters.express) chips += TickedChip("express", app.t("browse.expressOnly")) { it.copy(express = false) }
    for (brand in filters.brands.sorted()) chips += TickedChip("brand:$brand", brand) { it.copy(brands = it.brands - brand) }
    for (seller in filters.sellers.sorted()) chips += TickedChip("seller:$seller", seller) { it.copy(sellers = it.sellers - seller) }
    for (speed in Facets.SPEED_ORDER) if (speed in filters.speeds) chips += TickedChip("speed:$speed", app.t("speed.$speed")) { it.copy(speeds = it.speeds - speed) }
    if (filters.minPrice != null || filters.maxPrice != null) chips += TickedChip("price", priceLabel(app, filters)) { it.copy(minPrice = null, maxPrice = null) }
    for ((name, values) in filters.options.toSortedMap()) {
        for (value in values.sorted()) chips += TickedChip("option:$name:$value", value) { it.copy(options = it.options + (name to (it.options[name].orEmpty() - value))) }
    }
    for ((key, values) in filters.specs.toSortedMap()) {
        val field = fields.firstOrNull { it.key == key }
        for (value in values.sorted()) {
            val label = field?.let { "${it.shown(app.language)}: ${it.shownOption(value, app.language)}" } ?: value
            chips += TickedChip("spec:$key:$value", label) { it.copy(specs = it.specs + (key to (it.specs[key].orEmpty() - value))) }
        }
    }
    filters.minRating?.let { stars -> chips += TickedChip("rating", app.t("browse.ratingAndUp", "stars" to stars)) { it.copy(minRating = null) } }
    return chips
}

/** "5 – 20", "From 5" or "Up to 20", the web's chip. */
private fun priceLabel(app: AppModel, filters: BrowseFilters): String {
    val low = filters.minPrice?.let(SpecRules::rangeText)
    val high = filters.maxPrice?.let(SpecRules::rangeText)
    return when {
        low != null && high != null -> "⁦$low – $high⁩"
        low != null -> app.t("browse.priceFrom", "min" to low)
        else -> app.t("browse.priceUpTo", "max" to (high ?: "0"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TickedChipRow(chips: List<TickedChip>, onChange: (TickedChip) -> Unit, onClearAll: () -> Unit) {
    if (chips.isEmpty()) return
    val app = LocalApp.current
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (chip in chips) {
            Row(
                Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(Brand.tint).clickable { onChange(chip) }.padding(horizontal = 12.dp)
                    .clearAndSetSemantics { role = Role.Button; contentDescription = app.t("browse.remove", "name" to chip.label) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(chip.label, style = inter(13.sp, 700, Brand.navy), maxLines = 1)
                BrowseGlyphMark(BrowseGlyph.Close, 12.dp, Brand.navy, weight = 2.5f)
            }
        }
        Text(
            app.t("browse.clearAll"),
            style = inter(13.sp, 700, Brand.accentInk),
            modifier = Modifier.height(36.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClearAll).padding(horizontal = 8.dp, vertical = 9.dp)
                .semantics { role = Role.Button },
        )
    }
}

/** A sheet's head: its name, Clear while something in it is ticked, and Close. */
@Composable
private fun SheetHead(title: String, closeLabel: String, clearLabel: String?, onClear: () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = inter(17.sp, 800, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        if (clearLabel != null) {
            Text(
                clearLabel,
                style = inter(14.sp, 700, Brand.accentInk),
                modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClear).padding(horizontal = 10.dp, vertical = 12.dp)
                    .semantics { role = Role.Button },
            )
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).clearAndSetSemantics { role = Role.Button; contentDescription = closeLabel },
            contentAlignment = Alignment.Center,
        ) { BrowseGlyphMark(BrowseGlyph.Close, 16.dp, Brand.navy) }
    }
}

/** The orders, as a sheet: the current one ticked, and a press sorts and puts it away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortSheet(current: ProductSort, onChoose: (ProductSort) -> Unit, onClose: () -> Unit) {
    val app = LocalApp.current
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            SheetHead(app.t("browse.sortBy"), app.t("common.close"), null, {}, onClose)
            for (sort in ProductSort.entries) {
                val chosen = sort == current
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(chosen, role = Role.RadioButton) { onChoose(sort) }.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(app.t(sort.labelKey), style = inter(15.sp, if (chosen) 700 else 500, Brand.navy), modifier = Modifier.weight(1f))
                    if (chosen) BrowseGlyphMark(BrowseGlyph.Check, 18.dp, Brand.navy, weight = 2.5f)
                }
            }
        }
    }
}

/**
 * Every filter, or one group alone from its chip: ticks, values with how many
 * carry each, the price range and the stars, and "Show N results". Store,
 * Brand and Price are always offered, and a subcategory's own filters always
 * drawn, so their sheets open on something to say.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    only: FilterGroupKey?,
    facets: Facets,
    filters: BrowseFilters,
    fields: List<SpecField>,
    dealsPage: Boolean,
    resultCount: Int,
    onChange: (BrowseFilters) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
) {
    val app = LocalApp.current
    val groups = FilterGroups.of(facets, filters)
    val shown = if (only == null) groups else groups.filter { it.key == only }.ifEmpty {
        when (only) {
            FilterGroupKey.Seller, FilterGroupKey.Brand, FilterGroupKey.Price, is FilterGroupKey.Spec -> listOf(FilterGroups.Group(only, 0))
            else -> emptyList()
        }
    }
    val ticked = shown.sumOf { it.active }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Brand.ground) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetHead(
                only?.let { groupTitle(app, it, fields) } ?: app.t("browse.filters"),
                app.t("browse.closeFilters"),
                if (ticked > 0) app.t(if (only == null) "browse.clearAll" else "browse.clearGroup") else null,
                onClear = { if (only == null) onClearAll() else onChange(FilterGroups.clear(only, filters)) },
                onClose = onClose,
            )
            HorizontalDivider(color = Brand.line)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                for (group in shown) {
                    if (only == null) {
                        Text(groupTitle(app, group.key, fields), style = inter(15.sp, 800, Brand.navy), modifier = Modifier.padding(top = 18.dp, bottom = 4.dp).semantics { heading() })
                    } else {
                        Spacer(Modifier.height(8.dp))
                    }
                    GroupContent(group.key, facets, filters, fields, dealsPage, onChange)
                }
            }
            HorizontalDivider(color = Brand.line)
            Box(Modifier.padding(16.dp)) {
                NavyButton(app.t("browse.showResults", "count" to resultCount), Modifier.fillMaxWidth(), onClick = onClose)
            }
        }
    }
}

@Composable
private fun GroupContent(key: FilterGroupKey, facets: Facets, filters: BrowseFilters, fields: List<SpecField>, dealsPage: Boolean, onChange: (BrowseFilters) -> Unit) {
    val app = LocalApp.current
    when (key) {
        FilterGroupKey.Offers -> {
            if (facets.narrows(facets.inStock) || filters.inStock) Tick(app.t("browse.inStock"), facets.inStock, filters.inStock) { onChange(filters.copy(inStock = it)) }
            if (!dealsPage && (facets.narrows(facets.onOffer) || filters.onOffer)) Tick(app.t("browse.onOffer"), facets.onOffer, filters.onOffer) { onChange(filters.copy(onOffer = it)) }
            if (facets.narrows(facets.express) || filters.express) Tick(app.t("browse.expressOnly"), facets.express, filters.express) { onChange(filters.copy(express = it)) }
        }
        FilterGroupKey.Brand -> {
            Values(facets.brands, filters.brands, { it }) { onChange(filters.copy(brands = it)) }
            if (facets.brands.isEmpty()) Nothing(app.t("browse.nothingToChoose"))
        }
        FilterGroupKey.Seller -> {
            Values(facets.sellers, filters.sellers, { it }) { onChange(filters.copy(sellers = it)) }
            if (facets.sellers.isEmpty()) Nothing(app.t("browse.nothingToChoose"))
        }
        FilterGroupKey.Speed -> Values(facets.speeds, filters.speeds, { app.t("speed.$it") }) { onChange(filters.copy(speeds = it)) }
        is FilterGroupKey.Spec -> {
            val spec = facets.specs.firstOrNull { it.field.key == key.key }
            val selected = filters.specs[key.key].orEmpty()
            val known = spec?.values.orEmpty()
            if (known.isEmpty() && selected.isEmpty()) {
                val name = spec?.field?.shown(app.language) ?: key.key
                Nothing(app.t("browse.specNone", "name" to if (app.language == com.netlet.marketplace.core.Language.AR) name else name.lowercase()))
            } else {
                val values = known.ifEmpty { selected.sorted().map { FacetValue(it, 0) } }
                Values(values, selected, { value -> spec?.field?.shownOption(value, app.language) ?: value }) {
                    onChange(filters.copy(specs = if (it.isEmpty()) filters.specs - key.key else filters.specs + (key.key to it)))
                }
            }
        }
        is FilterGroupKey.Option -> {
            val known = facets.options.firstOrNull { it.name == key.name }?.values.orEmpty()
            val selected = filters.options[key.name].orEmpty()
            Values(known.ifEmpty { selected.sorted().map { FacetValue(it, 0) } }, selected, { it }) {
                onChange(filters.copy(options = if (it.isEmpty()) filters.options - key.name else filters.options + (key.name to it)))
            }
        }
        FilterGroupKey.Price -> PriceRange(filters, facets.priceBounds, onChange)
        FilterGroupKey.Rating -> {
            for (rating in facets.ratings) {
                val stars = rating.value.toIntOrNull() ?: 0
                val chosen = filters.minRating == stars
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(chosen, role = Role.RadioButton) {
                        onChange(filters.copy(minRating = if (chosen) null else stars))
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = chosen, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Brand.navy, unselectedColor = Brand.muted))
                    Text(app.t("browse.ratingAndUp", "stars" to stars), style = inter(15.sp, 500, Brand.ink), modifier = Modifier.padding(start = 10.dp).weight(1f))
                    Text("${rating.count}", style = inter(13.sp, 500, Brand.muted))
                }
            }
        }
    }
}

/** A tick that turns one filter on or off, with how many products carry it. */
@Composable
private fun Tick(label: String, count: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = on, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Brand.navyFill, uncheckedColor = Brand.muted, checkmarkColor = Color.White))
        Text(label, style = inter(15.sp, 500, Brand.ink), modifier = Modifier.padding(start = 10.dp).weight(1f))
        if (count > 0) Text("$count", style = inter(13.sp, 500, Brand.muted))
    }
}

/** A group's values, each a tick, with how many carry it. */
@Composable
private fun Values(values: List<FacetValue>, selected: Set<String>, shown: (String) -> String, onChange: (Set<String>) -> Unit) {
    for (value in values) {
        val on = value.value in selected
        Tick(shown(value.value), value.count, on) { onChange(if (it) selected + value.value else selected - value.value) }
    }
}

/** A line saying a group has nothing to choose from yet. */
@Composable
private fun Nothing(text: String) {
    Text(text, style = inter(14.sp, 400, Brand.muted), modifier = Modifier.padding(vertical = 10.dp))
}

/** The price range in dinars, either end open: the page's cheapest and dearest as a hint, two boxes and Apply. */
@Composable
private fun PriceRange(filters: BrowseFilters, bounds: Pair<Int, Int>?, onChange: (BrowseFilters) -> Unit) {
    val app = LocalApp.current
    var low by remember { mutableStateOf(filters.minPrice?.let(SpecRules::rangeText).orEmpty()) }
    var high by remember { mutableStateOf(filters.maxPrice?.let(SpecRules::rangeText).orEmpty()) }
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (bounds != null) {
            Text(
                app.t("browse.priceRange", "min" to app.money(Money(bounds.first * 1000L)), "max" to app.money(Money(bounds.second * 1000L))),
                style = inter(13.sp, 400, Brand.muted),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            LabeledField(app.t("browse.priceMin"), low, { low = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true)
            LabeledField(app.t("browse.priceMax"), high, { high = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, ltr = true)
        }
        NavyButton(app.t("browse.priceApply"), Modifier.fillMaxWidth()) {
            var min = FilterGroups.typedPrice(low)
            var max = FilterGroups.typedPrice(high)
            if (min != null && max != null && min > max) { val swap = min; min = max; max = swap }
            onChange(filters.copy(minPrice = min, maxPrice = max))
        }
    }
}
