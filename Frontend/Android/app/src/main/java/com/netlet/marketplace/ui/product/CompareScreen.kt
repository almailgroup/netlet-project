package com.netlet.marketplace.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.BuildConfig
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.CompareRules
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.ColumnsGlyph
import com.netlet.marketplace.ui.components.CrossGlyph
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.ReminderPill
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.StarRow
import com.netlet.marketplace.ui.components.pastTheMargin
import com.netlet.marketplace.ui.components.shareProduct
import com.netlet.marketplace.ui.rememberKept
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val CARD = RoundedCornerShape(16.dp)
private val PILL = RoundedCornerShape(50)

/**
 * "Compare with similar products" under a product's buy buttons (the web's
 * `CompareButton`): the product joins this phone's comparison and the page
 * opens, where products like it are one press away. One already in it opens
 * the page as it stands and says how many are there. On the product page
 * alone, never on a card.
 */
@Composable
internal fun CompareButton(product: Product) {
    val app = LocalApp.current
    val go = com.netlet.marketplace.ui.LocalGo.current
    val list = app.comparison.entries
    val seeing = app.comparison.holds(product.id) && list.size > 1
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(12.dp))
            .clickable {
                if (!app.comparison.add(product)) app.toast(app.t("compare.full", "max" to CompareRules.MOST))
                go?.compare()
            }
            .semantics(mergeDescendants = true) { role = Role.Button }
            .testTag("compare-open")
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        ColumnsGlyph(16.dp)
        Text(if (seeing) app.t("compare.openCount", "count" to list.size) else app.t("compare.open"), style = inter(14.sp, 700, Brand.navy), textAlign = TextAlign.Center)
    }
}

/**
 * Up to four products of one kind, side by side (the web's `/compare`, the
 * iPhone's `CompareView`).
 *
 * Opened with ids it shows those, as from somebody's link, and this phone's
 * own list is left alone until something here is changed; opened bare it is
 * this phone's. What is drawn is what the sellers recorded
 * (`CompareRules.rows`), a dash where one said nothing, and "Only show what
 * differs" leaves the rows worth reading. Each row's name stands over it, so
 * the products share the whole width: three fit a phone, and a fourth
 * scrolls in sideways inside the table.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareScreen(go: Go, asked: List<String>) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var ids by rememberKeptState("CompareScreen.ids") { asked.ifEmpty { app.comparison.ids } }
    val answer = rememberKept("CompareScreen.products", app.language) { Answer<List<Product>>() }
    var added by rememberKeptState<List<Product>>("CompareScreen.added", app.language) { emptyList() }
    var related by rememberKeptState<List<Product>>("CompareScreen.related", app.language) { emptyList() }
    var viewed by rememberKeptState<List<Product>>("CompareScreen.viewed", app.language) { emptyList() }
    var onlyDiffers by rememberKeptState("CompareScreen.differs") { false }

    suspend fun byId(wanted: List<String>): List<Product> =
        if (wanted.isEmpty()) emptyList() else app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(wanted, app.language.code))
    suspend fun load() = answer.ask { byId(ids) }
    LaunchedEffect(app.language) { load() }
    // Ones this phone looked at: an offer, so a read that fails draws nothing.
    LaunchedEffect(app.language) {
        val lately = app.viewed.ids
        viewed = try {
            com.netlet.marketplace.ui.account.historyInOrder(lately, byId(lately))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            viewed
        }
    }
    val state = answer.value
    val held = (state as? LoadState.Loaded)?.data.orEmpty() + added
    // In the order they were asked for, whatever the server's.
    val shown = ids.mapNotNull { id -> held.firstOrNull { it.id == id } }
    val first = shown.firstOrNull()?.id
    LaunchedEffect(first, app.language) {
        related = if (first == null) emptyList() else try {
            app.client.call(Api.related, Api.RelatedTo(first, app.language.code))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            related
        }
    }

    // What is compared is this page, and from now on this phone's own list.
    fun write(list: List<CompareRules.Entry>) {
        ids = list.map { it.id }
        app.comparison.keep(list)
    }
    fun add(product: Product) {
        val next = CompareRules.with(shown.map(CompareRules::entry), CompareRules.entry(product))
        if (next.full) return
        added = added.filter { it.id != product.id } + product
        write(next.list)
        view.announceForAccessibility(app.t("compare.added", "name" to product.title))
    }
    fun remove(product: Product) {
        write(shown.filter { it.id != product.id }.map(CompareRules::entry))
        view.announceForAccessibility(app.t("compare.removed", "name" to product.title))
    }

    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("compare.title"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        }
        Text(app.t("compare.note", "max" to CompareRules.MOST), style = inter(15.sp, 400, Brand.body))
        if (shown.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shown.size > 1) Tool(app.t("compare.share")) {
                    shareProduct(context, app.t("compare.share"), app.t("compare.title"), BuildConfig.API_BASE_URL.trimEnd('/') + CompareRules.path(shown.map { it.id }))
                }
                Tool(app.t("browse.clearAll"), "compare-clear") { write(emptyList()) }
            }
        }
        val gone = if (state is LoadState.Loaded) ids.size - shown.size else 0
        if (gone > 0) Text(app.t("compare.gone", "count" to gone), style = inter(14.sp, 400, Brand.muted))
        when {
            shown.size > 1 -> CompareTable(shown, go, onlyDiffers, { onlyDiffers = it }, ::remove)
            shown.size == 1 -> OneProduct(shown[0], go) { remove(shown[0]) }
            ids.isNotEmpty() && state is LoadState.Loading -> Skeleton(Modifier.fillMaxWidth().height(360.dp).clip(CARD))
            ids.isNotEmpty() && state is LoadState.Failed -> LoadFailed(state.error, app.t("compare.loadFailed")) { scope.launch { load() } }
            else -> Column(
                Modifier.fillMaxWidth().clip(CARD).background(Brand.surface).border(1.dp, Brand.cardLine, CARD).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ColumnsGlyph(32.dp, Brand.muted)
                Text(app.t("compare.emptyTitle"), style = inter(18.sp, 700, Brand.ink), textAlign = TextAlign.Center)
                Text(app.t("compare.emptyNote"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
                Box(
                    Modifier.heightIn(min = 48.dp).clip(PILL).background(Brand.navyFill).clickable { go.tab(Tab.CATEGORIES) }
                        .semantics { role = Role.Button }.padding(horizontal = 22.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(app.t("compare.browse"), style = inter(15.sp, 700, Color.White)) }
            }
        }
        if (shown.size >= CompareRules.MOST) Text(app.t("compare.full", "max" to CompareRules.MOST), style = inter(14.sp, 400, Brand.muted))
        else Suggestions(shown, CompareRules.suggestions(shown, related + viewed), go, ::add)
    }
}

@Composable
private fun Tool(words: String, tag: String = "", onPress: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clip(PILL).background(Brand.surface).border(1.dp, Brand.line, PILL)
            .clickable(onClick = onPress).semantics { role = Role.Button }.testTag(tag).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(words, style = inter(14.sp, 600, Brand.navy)) }
}

/** The cross that takes a product out. Nothing is lost by it, so it asks nothing. */
@Composable
private fun RemoveCross(title: String, modifier: Modifier = Modifier, onRemove: () -> Unit) {
    val app = LocalApp.current
    Box(
        modifier.size(44.dp).clip(CircleShape).clickable(onClick = onRemove)
            .semantics { role = Role.Button; contentDescription = app.t("compare.remove", "name" to "\u2068$title\u2069") },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Brand.surface).border(1.dp, Brand.cardLine, CircleShape), contentAlignment = Alignment.Center) {
            CrossGlyph(14.dp, Brand.navy)
        }
    }
}

/** One product chosen so far: what it is, and that one more makes it a comparison. */
@Composable
private fun OneProduct(product: Product, go: Go, onRemove: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(CARD).background(Brand.surface).border(1.dp, Brand.cardLine, CARD).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).clickable { go.product(product.handle) })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(product.title, style = inter(15.sp, 700, Brand.navy), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { go.product(product.handle) })
            Text(app.price(product.priceRange.min), style = inter(15.sp, 800, Brand.navy))
            Text(app.t("compare.oneMore"), style = inter(14.sp, 400, Brand.body))
        }
        RemoveCross(product.title, onRemove = onRemove)
    }
}

/** What one row says of each product, drawn and read out. */
private class Fact(val key: String, val label: String, val said: List<String?>, val differs: Boolean, val draw: (@Composable (Int) -> Unit)? = null)

/** Narrower than this a price and its button no longer fit, so a fourth column scrolls. */
private val NARROWEST: Dp = 112.dp

@Composable
private fun CompareTable(products: List<Product>, go: Go, onlyDiffers: Boolean, onOnlyDiffers: (Boolean) -> Unit, onRemove: (Product) -> Unit) {
    val app = LocalApp.current
    val specs = remember(products, app.language) { CompareRules.rows(app.reference, products, app.language) }
    fun differs(values: List<String?>) = CompareRules.differs(app.reference, values)
    val facts = buildList {
        val stars = products.map { it.reviewSummary }
        if (stars.any { it != null }) {
            val said = stars.map { star -> star?.let { String.format(java.util.Locale.US, "%.1f", it.average) } }
            add(Fact("rating", app.t("browse.rating"), said, differs(said)) { index ->
                stars[index]?.let { StarRow(it.average, it.count, figures = false) } ?: Nothing()
            })
        }
        val stock = products.map { stockWords(it) }
        add(Fact("stock", app.t("compare.stock"), stock.map { it.first }, differs(stock.map { it.first })) { index ->
            Text(stock[index].first, style = inter(13.sp, 700, stock[index].second))
        })
        val speeds = products.map { product -> product.deliverySpeed?.let { app.t("speed.$it") } }
        if (speeds.any { it != null }) add(Fact("speed", app.t("browse.deliverySpeed"), speeds, differs(speeds)))
        val sellers = products.map { product -> product.vendor?.takeIf { it.isNotEmpty() } }
        if (sellers.any { it != null }) add(Fact("seller", app.t("browse.seller"), sellers, differs(sellers)))
        for (row in specs) add(Fact(row.key, row.label, row.values, row.differs))
    }
    val drawn = if (onlyDiffers) facts.filter { it.differs } else facts
    val least = CompareRules.cheapest(products)
    if (facts.any { !it.differs }) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .toggleable(onlyDiffers, role = Role.Switch, onValueChange = onOnlyDiffers).testTag("compare-only-differs"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.t("compare.onlyDiffers"), style = inter(14.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
            Switch(checked = onlyDiffers, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(CARD).background(Brand.surface).border(1.dp, Brand.cardLine, CARD).testTag("compare-table")) {
        val column = maxOf(NARROWEST, maxWidth / products.size)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Strip(products.size, column) { index -> Head(products[index], index in least, go) { onRemove(products[index]) } }
            for (fact in drawn) {
                Text(
                    fact.label,
                    style = inter(12.sp, 600, Brand.muted),
                    modifier = Modifier.width(column * products.size).background(Brand.well).padding(horizontal = 10.dp, vertical = 7.dp).clearAndSetSemantics { },
                )
                Strip(products.size, column) { index ->
                    val said = fact.said[index]
                    Box(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${products[index].title}. ${fact.label}: ${said ?: app.t("compare.notSaid")}" }) {
                        when {
                            said == null -> Nothing()
                            fact.draw != null -> fact.draw.invoke(index)
                            else -> Text(said, style = inter(14.sp, 400, Brand.ink))
                        }
                    }
                }
            }
        }
    }
    if (onlyDiffers && drawn.isEmpty()) Text(app.t("compare.allSame"), style = inter(14.sp, 400, Brand.body))
    if (specs.isEmpty()) Text(app.t("compare.noDetails"), style = inter(14.sp, 400, Brand.muted))
}

/** Its seller said nothing. */
@Composable
private fun Nothing() = Box(Modifier.padding(vertical = 9.dp).size(12.dp, 2.dp).background(Brand.muted))

/** One line of columns, all as tall as the tallest, a hairline between them. */
@Composable
private fun Strip(count: Int, column: Dp, cell: @Composable (Int) -> Unit) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        for (index in 0 until count) {
            Row(Modifier.width(column).fillMaxHeight()) {
                if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Brand.cardLine))
                Box(Modifier.weight(1f).fillMaxHeight().padding(10.dp)) { cell(index) }
            }
        }
    }
}

@Composable
private fun stockWords(product: Product): Pair<String, Color> {
    val app = LocalApp.current
    val variant = product.variants.firstOrNull { it.availableForSale } ?: return app.t("product.soldOut") to Brand.danger
    val preorder = variant.preorder ?: return app.t("product.inStock") to Brand.success
    val words = preorder.releaseAt?.let { app.t("product.preorderShips", "date" to com.netlet.marketplace.ui.account.shopDay(it.take(10), app.language)) }
    return (words ?: app.t("product.preorderShipsUnknown")) to Brand.navy
}

/** A column's head: the photo, the name, what it costs, and the way to buy it. */
@Composable
private fun Head(product: Product, lowest: Boolean, go: Go, onRemove: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val variant = product.variants.firstOrNull { it.availableForSale }
    val was = if (product.variants.size == 1) product.variants[0].compareAtPrice else null
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth()) {
            RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { go.product(product.handle) })
            RemoveCross(product.title, Modifier.align(Alignment.TopEnd), onRemove)
        }
        Text(
            product.title, style = inter(13.sp, 700, Brand.navy), minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable { go.product(product.handle) },
        )
        // Three to a phone leave a long price no room: it is drawn smaller, never broken inside its number.
        BasicText(
            app.price(product.priceRange.min), style = inter(15.sp, 800, Brand.navy), maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp, stepSize = 0.5.sp),
        )
        if (was != null) Text(app.price(was), style = inter(12.sp, 400, Brand.muted).copy(textDecoration = TextDecoration.LineThrough))
        if (lowest) {
            Text(
                app.t("compare.lowest"), style = inter(11.sp, 700, Brand.success),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Brand.success.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        when {
            variant == null -> ReminderPill(product)
            product.needsChoice -> Press(app.t("product.chooseOption"), filled = false) { go.product(product.handle) }
            else -> Press(app.t("product.addToCart"), filled = true, said = "${app.t("product.addToCart")}: ${product.title}") {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    if (app.cart.add(variant.id, 1).isFailure) app.toast(app.t("cart.addFailed"))
                    else view.announceForAccessibility(app.t("cart.added", "name" to product.title))
                }
            }
        }
    }
}

@Composable
private fun Press(words: String, filled: Boolean, said: String? = null, onPress: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(PILL)
            .then(if (filled) Modifier.background(Brand.navyFill) else Modifier.border(1.dp, Brand.navy.copy(alpha = 0.25f), PILL))
            .clickable(onClick = onPress)
            .semantics(mergeDescendants = true) { role = Role.Button; if (said != null) contentDescription = said }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(words, style = inter(13.sp, 700, if (filled) Color.White else Brand.navy), textAlign = TextAlign.Center) }
}

/** What can be added: products like the first, then ones of its kind this phone looked at. */
@Composable
private fun Suggestions(compared: List<Product>, offered: List<Product>, go: Go, onAdd: (Product) -> Unit) {
    if (offered.isEmpty()) return
    val app = LocalApp.current
    Column(Modifier.pastTheMargin(16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            app.t(if (compared.isEmpty()) "compare.viewedTitle" else "compare.suggestTitle"),
            style = inter(20.sp, 700, Brand.ink), modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (product in offered) Column(
                Modifier.width(152.dp).fillMaxHeight().clip(CARD).background(Brand.surface).border(1.dp, Brand.cardLine, CARD).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { go.product(product.handle) })
                Text(product.title, style = inter(13.sp, 700, Brand.navy), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable { go.product(product.handle) })
                Text(app.price(product.priceRange.min), style = inter(14.sp, 800, Brand.navy))
                Spacer(Modifier.weight(1f))
                Box(Modifier.testTag("compare-add-${product.id}")) {
                    Press(app.t("compare.add"), filled = false, said = app.t("compare.addName", "name" to "\u2068${product.title}\u2069")) { onAdd(product) }
                }
            }
        }
    }
}
