package com.netlet.marketplace.ui.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.SearchResult
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.SavingBadge
import com.netlet.marketplace.ui.components.SparkleGlyph
import com.netlet.marketplace.ui.components.StoreGlyph
import com.netlet.marketplace.ui.components.TagGlyph
import com.netlet.marketplace.ui.components.tilePress
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.store.StoreMark
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/*
 * What the search offers an empty field and what it found while the words are
 * typed — the website's `SearchPanel` and the iPhone's search sheet. Both
 * scroll, and end at the keyboard's top: as plain columns they ran on behind
 * it, where the last products and "See all" could not be reached.
 */

/** How many trending products the row holds, and how few draw none (`TRENDING_SHOWN`, `TRENDING_FLOOR` on the web). */
private const val TRENDING_SHOWN = 8
private const val TRENDING_FLOOR = 3

/** How many stores lead the suggestions, and how many products follow (`SUGGESTED_STORES`, `SUGGESTED_PRODUCTS`). */
private const val SUGGESTED_STORES = 2
private const val SUGGESTED_PRODUCTS = 6

internal fun counted(app: AppModel, count: Int): String = when (count) {
    0 -> app.t("browse.countNone")
    1 -> app.t("browse.countOne")
    else -> app.t("browse.countMany", "count" to count)
}

/** The quick links, what this phone searched for, what is trending, and the departments. */
@Composable
internal fun SearchStart(go: Go, recent: List<String>, onChoose: (String) -> Unit, onClear: () -> Unit) {
    val app = LocalApp.current
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = shopFootRoom()).testTag("search-start")) {
        Sideways(Modifier.padding(top = 6.dp)) {
            val shelves = app.home.shelves
            if (shelves.mega.isNotEmpty() || shelves.deals.isNotEmpty()) Shortcut(app.t("home.heroDeals"), { TagGlyph(16.dp, Brand.accentInk) }) { go.tab(Tab.DEALS) }
            Shortcut(app.t("footer.newArrivals"), { SparkleGlyph(16.dp, Brand.accentInk) }) { go.department("all", view = "newest") }
            Shortcut(app.t("stores.title"), { StoreGlyph(16.dp, Brand.accentInk) }) { go.stores() }
        }
        if (recent.isNotEmpty()) {
            Heading(app.t("header.recentSearches"), app.t("header.clearRecent"), app.t("header.clearRecentAria"), onClear)
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { for (term in recent) Chip(term, false) { onChoose(term) } }
        }
        val trending = app.home.trending.take(TRENDING_SHOWN)
        if (trending.size >= TRENDING_FLOOR) {
            Heading(app.t("rail.trending.title"))
            Sideways { for (product in trending) TrendingCard(product) { go.product(product.handle) } }
        }
        Heading(app.t("header.shopByDepartment"), app.t("nav.allDepartments"), null) { go.tab(Tab.CATEGORIES) }
        Departments(go)
    }
}

/** A row that runs to the screen's edges and scrolls sideways, every piece as tall as the tallest. */
@Composable
private fun Sideways(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun Heading(title: String, act: String? = null, actName: String? = null, onAct: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = inter(16.sp, 700, Brand.ink), modifier = Modifier.weight(1f).semantics { heading() })
        if (act != null) {
            Text(
                act,
                style = inter(14.sp, 600, Brand.accentInk),
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAct)
                    .semantics { role = Role.Button; if (actName != null) contentDescription = actName }.padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun Shortcut(label: String, mark: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Brand.surface).clickable(role = Role.Button, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        mark()
        Text(label, style = inter(14.sp, 700, Brand.navy), maxLines = 1)
    }
}

@Composable
private fun TrendingCard(product: Product, onOpen: () -> Unit) {
    Column(
        Modifier.width(132.dp).fillMaxHeight().tilePress(RoundedCornerShape(16.dp), onClick = onOpen)
            .background(Brand.surface, RoundedCornerShape(16.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)))
        Text(product.title, style = inter(13.sp, 500, Brand.ink, lineHeight = 17.sp), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        FoundPrice(product)
    }
}

/** The departments by their pictures, as many across as the screen has room for: three on the smallest phone, four on most. */
@Composable
private fun Departments(go: Go) {
    val app = LocalApp.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val across = departmentsAcross(maxWidth)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in app.reference.shopDepartments.chunked(across)) {
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (department in row) {
                        Column(
                            Modifier.weight(1f).fillMaxHeight().tilePress(RoundedCornerShape(14.dp)) { go.department(department.slug) }
                                .background(Brand.surface, RoundedCornerShape(14.dp)).padding(horizontal = 2.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f), contentAlignment = Alignment.Center) {
                                assetBitmap(app.reference.departmentArt(department.slug))?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                            }
                            Text(app.t(department.label), style = inter(12.sp, 700, Brand.navy, lineHeight = 14.sp), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** At least 76 to a tile and never more than six: the iPhone's adaptive grid. */
internal fun departmentsAcross(width: Dp): Int = ((width.value + 8) / 84).toInt().coerceIn(3, 6)

/** What a product costs, what it was and the saving, each whole and going to the next line where there is no room. */
@Composable
private fun FoundPrice(product: Product) {
    val app = LocalApp.current
    val variant = product.variants.firstOrNull { it.availableForSale } ?: product.variants.firstOrNull()
    val several = product.priceRange.max > product.priceRange.min
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        val now = app.price(if (several) product.priceRange.min else variant?.price ?: product.priceRange.min)
        Text(if (several) app.t("browse.priceFrom", "min" to now) else now, style = inter(14.sp, 700, Brand.navy), maxLines = 1)
        val was = variant?.compareAtPrice?.takeIf { !several && variant.saving != null }
        if (was != null) {
            Text(app.price(was), style = inter(12.sp, 400, Brand.muted).copy(textDecoration = TextDecoration.LineThrough), maxLines = 1)
            variant.savingPercent?.takeIf { it > 0 }?.let { SavingBadge(it) }
        }
    }
}

/**
 * What the words found: one row of ways to narrow them that scrolls sideways —
 * the stores that sell it first, on the owner's word, then a department the
 * words name, the same words inside the departments that hold them, and a
 * brand — and the products under it. One under another those rows pushed
 * every product below the keyboard.
 */
@Composable
internal fun SearchFound(
    go: Go,
    term: String,
    /** The server's answer to these very words; null while it is asked. */
    answer: SearchResult?,
    /** What the app already holds that answers them, shown until it lands. */
    held: List<Product>,
    onSubmit: (String) -> Unit,
    onOpened: () -> Unit,
    refine: @Composable () -> Unit,
) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = shopFootRoom()).testTag("search-found"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Ways(go, term, answer, onOpened)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            answer?.correctedTo?.let { Text(app.t("search.showingFor", "term" to it), style = inter(13.sp, 500, Brand.body)) }
            for (product in (answer?.products ?: held).take(SUGGESTED_PRODUCTS)) FoundRow(product, term) { onOpened(); go.product(product.handle) }
            if (answer != null && answer.products.isEmpty()) Text(app.t("header.noMatchYet"), style = inter(14.sp, 400, Brand.body), modifier = Modifier.padding(vertical = 8.dp))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(Brand.navyFill).clickable(role = Role.Button) { onSubmit(term) }
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp).testTag("search-see-all"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                Text(
                    if (answer != null && answer.total > 0) app.t("header.seeAllCount", "count" to answer.total, "query" to term) else app.t("header.seeAllResults", "query" to term),
                    style = inter(14.sp, 700, Color.White),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f, fill = false),
                )
                ChevronGlyph(12.dp, Color.White)
            }
            refine()
        }
    }
}

@Composable
private fun Ways(go: Go, term: String, answer: SearchResult?, onOpened: () -> Unit) {
    val app = LocalApp.current
    val typed = term.lowercase()
    val stores = answer?.stores.orEmpty().take(SUGGESTED_STORES)
    val named = app.reference.shopDepartments.filter { department ->
        val names = listOf(app.t(department.label), department.name, department.nameAr).map { it.lowercase() }
        (app.home.counts?.get(department.slug) ?: 1) > 0 && names.any { it.startsWith(typed) || typed.startsWith(it) }
    }
    val within = answer?.departments.orEmpty().mapNotNull { found -> app.reference.department(found.slug)?.let { it to found.count } }
    val brand = app.home.brands.firstOrNull { it.name.lowercase().startsWith(typed) }
    if (stores.isEmpty() && named.isEmpty() && within.isEmpty() && brand == null) return
    Sideways(Modifier.testTag("search-ways")) {
        for (store in stores) {
            Way(store.name, app.t("search.kindStore") + " · " + counted(app, store.matching ?: store.products), { StoreMark(store.name, store.logoUrl) }) { onOpened(); go.store(store.slug) }
        }
        for (department in named) {
            Way(app.t(department.label), app.t("search.kindDepartment"), { Art(app.reference.departmentArt(department.slug)) }) { go.department(department.slug) }
        }
        for ((department, count) in within) {
            // The words take their own direction: "lamp في المنزل والمطبخ" read backwards without it.
            val title = "\u2068$term\u2069 " + app.t("search.inDepartment", "department" to app.t(department.label))
            Way(title, counted(app, count), { Art(app.reference.departmentArt(department.slug)) }) { onOpened(); go.search(term, department.slug) }
        }
        if (brand != null) {
            Way(brand.name, app.t("search.kindBrand"), { Box(Modifier.size(36.dp).background(Brand.well, CircleShape), contentAlignment = Alignment.Center) { TagGlyph(16.dp) } }) { go.brand(brand.name) }
        }
    }
}

@Composable
private fun Art(asset: String?) {
    Box(Modifier.size(40.dp)) { assetBitmap(asset)?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) } }
}

@Composable
private fun Way(title: String, line: String, mark: @Composable () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxHeight().widthIn(max = 260.dp).tilePress(RoundedCornerShape(16.dp), Role.Button, onOpen)
            .background(Brand.surface, RoundedCornerShape(16.dp)).heightIn(min = 52.dp).padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        mark()
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, style = inter(14.sp, 700, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = inter(12.sp, 400, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FoundRow(product: Product, term: String, onOpen: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().tilePress(RoundedCornerShape(16.dp), onClick = onOpen).background(Brand.surface, RoundedCornerShape(16.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(highlighted(product.title, term), style = inter(14.sp, 500, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
            FoundPrice(product)
            val department = app.reference.departments.firstOrNull { it.name.equals(product.productType, ignoreCase = true) }
            if (product.variants.none { it.availableForSale }) Text(app.t("product.soldOut"), style = inter(12.sp, 700, Brand.danger))
            else if (department != null) Text(app.t(department.label), style = inter(12.sp, 400, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The title with the words searched for in bold. */
internal fun highlighted(title: String, term: String) = buildAnnotatedString {
    val words = term.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) { append(title); return@buildAnnotatedString }
    var from = 0
    for (match in Regex(words.joinToString("|") { Regex.escape(it) }, RegexOption.IGNORE_CASE).findAll(title)) {
        append(title.substring(from, match.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(match.value) }
        from = match.range.last + 1
    }
    append(title.substring(from))
}
