package com.netlet.marketplace.ui.home

import androidx.compose.animation.Crossfade
import com.netlet.marketplace.ui.components.PageSearchRow
import com.netlet.marketplace.ui.components.tilePress
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.model.GroceryShelf
import com.netlet.marketplace.core.Subcategory
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.GroceryAisles
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.PageSearchMissed
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The grocery button, on top of "Need help?" in the home page's end corner,
 * gone while the page scrolls down — the iPhone's `GroceriesSwitch`: NetLet's
 * logo in green with "Grocery" under it, on the owner's word ("green NetLet
 * logo for NetLet grocery, Grocery text below the icon"; it was a green disc
 * with a carrot), on a white plate in a frosted card; a press switches the
 * home tab to NetLet Groceries, where it is NetLet's own logo and "Back".
 */
@Composable
fun GroceriesSwitch(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val haptics = LocalHapticFeedback.current
    val on = app.inGroceries
    val outer = RoundedCornerShape(18.dp)
    val plate = RoundedCornerShape(14.dp)
    Box(
        modifier.shadow(10.dp, outer, ambientColor = Brand.shadow.copy(alpha = 0.2f), spotColor = Brand.shadow.copy(alpha = 0.2f))
            .background(Brand.surface.copy(alpha = 0.95f), outer).border(0.5.dp, Brand.cardLine, outer)
            .clip(outer)
            .clickable(onClickLabel = if (on) null else app.t("ios.groceries.hint")) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                app.switchGroceries(!on)
            }
            .semantics { contentDescription = app.t(if (on) "ios.groceries.back" else "ios.groceries.title"); role = Role.Button }
            .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(on, label = "groceries") { inGroceries ->
            // A white plate in either appearance: Brand.grocery is 5.4:1 on it.
            Column(
                Modifier.background(Color.White, plate).padding(horizontal = 9.dp, vertical = 6.dp).width(56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(16.dp), contentAlignment = Alignment.Center) {
                    if (inGroceries) LogoGlyph() else GreenLogo()
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    app.t(if (inGroceries) "nav.back" else "ios.groceries.button"),
                    style = inter(11.sp, 700, if (inGroceries) Brand.deepNavy else Brand.grocery),
                    maxLines = 1,
                    modifier = Modifier.testTag("groceries-switch-word"),
                )
            }
        }
    }
}

/** NetLet's logo in green, 16dp tall: the grocery button's (`grocery_logo.png`). */
@Composable
private fun GreenLogo() {
    Image(
        androidx.compose.ui.res.painterResource(com.netlet.marketplace.R.drawable.grocery_logo), null,
        Modifier.height(16.dp).testTag("groceries-green-logo"), contentScale = ContentScale.Fit,
    )
}

/**
 * A carrot: NetLet Groceries' own mark, on the owner's word ("use an icon of a
 * vegetable"), on the 24 grid the shop's small pictures use — the body and its
 * leaves filled in [tint], two grooves across the body in [groove], the colour
 * under it. The iPhone's is the system's `carrot.fill`.
 */
@Composable
fun CarrotGlyph(size: Dp, tint: Color, groove: Color) = Canvas(Modifier.size(size)) {
    scale(this.size.width / 24f, pivot = Offset.Zero) {
        for (shape in CARROT_SHAPES) {
            drawPath(shape, tint)
            drawPath(shape, tint, style = Stroke(1.4f, join = StrokeJoin.Round))
        }
        for (line in CARROT_GROOVES) drawPath(line, groove, style = Stroke(1.6f, cap = StrokeCap.Round))
    }
}

private val CARROT_SHAPES by lazy {
    listOf(
        "M2.27 21.7s9.87-3.5 12.73-6.36a4.5 4.5 0 0 0-6.36-6.37C5.77 11.84 2.27 21.7 2.27 21.7z",
        "M22 9s-1.33-2-3.5-2C16.86 7 15 9 15 9s1.33 2 3.5 2S22 9 22 9z",
        "M15 2s-2 1.33-2 3.5S15 9 15 9s2-1.84 2-3.5C17 3.33 15 2 15 2z",
    ).map { PathParser().parsePathString(it).toPath() }
}

private val CARROT_GROOVES by lazy {
    listOf("M8.64 14l-2.05-2.04", "M12.34 16.4l-1.7-1.7").map { PathParser().parsePathString(it).toPath() }
}

/** A basket, on the 24 grid the shop's small pictures use: a wishlist's photo that has gone. */
@Composable
fun BasketGlyph(size: Dp, tint: Color) = Canvas(Modifier.size(size)) {
    fun u(value: Float) = this.size.width * value / 24f
    val body = Path().apply {
        moveTo(u(2.5f), u(10f)); lineTo(u(21.5f), u(10f)); lineTo(u(19.2f), u(20f)); lineTo(u(4.8f), u(20f)); close()
    }
    drawPath(body, tint)
    val handle = Path().apply { moveTo(u(7f), u(10f)); cubicTo(u(7f), u(3.5f), u(17f), u(3.5f), u(17f), u(10f)) }
    drawPath(handle, tint, style = Stroke(u(2.2f), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** NetLet's logo, small, on the disc's white: the way back to NetLet from NetLet Groceries. */
@Composable
private fun LogoGlyph() {
    val app = LocalApp.current
    assetBitmap(app.reference.assets.logo)?.let { Image(it, null, Modifier.height(16.dp), contentScale = ContentScale.Fit) }
        ?: Text("netlet", style = inter(12.sp, 800, Brand.deepNavy))
}

/**
 * NetLet Groceries, what the home tab shows once the grocery button is
 * pressed — the iPhone's `GroceriesHome`: grocery products alone
 * (`commerce.groceries`) under a green band naming it, a row of the grocery
 * department's own categories ("All" first, there before the products are
 * read and when there are none) and the page's own search, which the header's
 * field becomes.
 */
fun LazyListScope.groceriesHome(app: AppModel, go: Go) {
    val model = app.groceries
    val state = model.state
    item(key = "groceries-band") { GroceriesBand(state.value?.products?.size) }
    item(key = "groceries-categories") { AisleRow(state.value) }
    when (state) {
        is LoadState.Failed -> item(key = "groceries-failed") {
            Box(Modifier.padding(16.dp)) { LoadFailed(state.error) { app.scope.launch { model.load(app.language, force = true) } } }
        }
        is LoadState.Loaded -> {
            val shelf = state.data
            if (shelf.products.isEmpty()) {
                item(key = "groceries-empty") { GroceriesEmpty(app) }
            } else {
                val shown = GroceryAisles.products(shelf, model.aisle, model.term, app.reference.search)
                if (shown.isEmpty() && model.term.isBlank()) {
                    item(key = "groceries-category-empty") { CategoryEmpty(app) }
                } else if (shown.isEmpty()) {
                    item(key = "groceries-missed") { Box(Modifier.padding(16.dp)) { PageSearchMissed(model.term, go, shopWide = false) } }
                } else {
                    items(shown.chunked(2), key = { "grocery-" + it.first().id }) { pair ->
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { ProductPair(pair) { go.product(it.handle) } }
                    }
                }
            }
        }
        else -> item(key = "groceries-loading") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Skeleton(Modifier.weight(1f).height(260.dp))
                        Skeleton(Modifier.weight(1f).height(260.dp))
                    }
                }
            }
        }
    }
}

/** NetLet Groceries named, on its green, with how many products it holds. */
@Composable
private fun GroceriesBand(count: Int?) {
    val app = LocalApp.current
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.grocery)
            .semantics(mergeDescendants = true) { heading() }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(48.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) { CarrotGlyph(26.dp, Brand.grocery, Color.White) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t("ios.groceries.title"), style = inter(22.sp, 800, Color.White))
            if (count != null && count > 0) {
                Text(if (count == 1) app.t("browse.countOne") else app.t("browse.countMany", "count" to count), style = inter(14.sp, 500, Color.White.copy(alpha = 0.92f)))
            }
        }
    }
}

/** No groceries yet: said, with the way back to NetLet. */
@Composable
private fun GroceriesEmpty(app: AppModel) = GroceriesNote(app, app.t("ios.groceries.empty"), app.t("ios.groceries.back")) { app.switchGroceries(false) }

/** The category chosen holds nothing yet: said, with the way to every grocery. */
@Composable
private fun CategoryEmpty(app: AppModel) {
    val name = groceryCategories(app).firstOrNull { it.slug == app.groceries.aisle }?.name(app.language) ?: app.t("ios.groceries.title")
    GroceriesNote(app, app.t("ios.groceries.categoryEmpty", "category" to name), app.t("ios.groceries.all")) { app.groceries.aisle = null }
}

@Composable
private fun GroceriesNote(app: AppModel, title: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
            .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CarrotGlyph(32.dp, Brand.muted, Brand.surface)
        Text(title, style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center)
        Text(app.t("ios.groceries.emptyNote"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
        NavyButton(action, onClick = onAction)
    }
}

/** NetLet Groceries' categories: the grocery department's own subcategories. */
private fun groceryCategories(app: AppModel) = app.reference.department("grocery")?.subcategories.orEmpty()

private fun countWords(app: AppModel, count: Int) = when (count) {
    0 -> app.t("browse.countNone")
    1 -> app.t("browse.countOne")
    else -> app.t("browse.countMany", "count" to count)
}

/**
 * The categories as a sideways row of picture tiles — the grocery
 * department's own subcategory pictures, "All" first on a pale green — the
 * one chosen rimmed in NetLet Groceries' green and brought into view.
 */
@Composable
private fun AisleRow(shelf: GroceryShelf?) {
    val app = LocalApp.current
    val subs = groceryCategories(app)
    val counts = shelf?.let { held -> GroceryAisles.counted(held, subs.map { it.slug }).associate { it.slug to it.count } }
    val row = rememberLazyListState()
    val chosen = app.groceries.aisle
    // One chosen on the Categories tab may be past the row's edge.
    LaunchedEffect(chosen) {
        val index = subs.indexOfFirst { it.slug == chosen } + 1
        val seen = row.layoutInfo.visibleItemsInfo.any { it.index == index && it.offset >= 0 && it.offset + it.size <= row.layoutInfo.viewportEndOffset }
        if (!seen) row.scrollToItem(index)
    }
    LazyRow(
        Modifier.padding(top = 16.dp).semantics { contentDescription = app.t("ios.groceries.categories") },
        state = row,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "all") { AisleTile(null, app.t("categories.allSub"), shelf?.products?.size) }
        items(subs, key = { it.slug }) { sub -> AisleTile(sub.slug, sub.name(app.language), counts?.get(sub.slug)) }
    }
}

@Composable
private fun AisleTile(slug: String?, title: String, count: Int?) {
    val app = LocalApp.current
    val model = app.groceries
    val picked = model.aisle == slug
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.width(80.dp).clip(RoundedCornerShape(12.dp)).clickable { model.aisle = slug }
            .semantics(mergeDescendants = true) {
                contentDescription = if (count == null) title else "$title, ${countWords(app, count)}"
                selected = picked
                role = Role.Tab
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(68.dp).clip(shape).background(if (slug == null) Brand.groceryWash else Color.White)
                .border(if (picked) 2.5.dp else 1.dp, if (picked) Brand.grocery else Brand.cardLine, shape),
            contentAlignment = Alignment.Center,
        ) { CategoryArt(slug, 4.dp, 28.dp) }
        Text(title, style = inter(12.sp, if (picked) 700 else 500, if (picked) Brand.groceryInk else Brand.navy), textAlign = TextAlign.Center, maxLines = 2)
        Spacer(Modifier.height(2.dp))
    }
}

/** A category's own picture, or the carrot for every grocery and for one that cannot be read. */
@Composable
private fun CategoryArt(slug: String?, inset: Dp, glyph: Dp) {
    val app = LocalApp.current
    val art = slug?.let { assetBitmap(app.reference.subcategoryArt("grocery", it)) }
    if (art != null) Image(art, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(inset))
    else CarrotGlyph(glyph, Brand.grocery, if (slug == null) Brand.groceryWash else Color.White)
}

/**
 * NetLet Groceries' categories on the Categories tab, in place of the shop's
 * departments while the app is switched to it, on the owner's word ("the
 * categories shown should be different for NetLet groceries") — the iPhone's
 * `GroceryCategories`: the grocery department's own, each its picture, its
 * name and how many products it holds, a press opening NetLet Groceries
 * narrowed to it; "All groceries" last, and the way back to NetLet's own
 * departments under them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroceryCategories(go: Go) {
    val app = LocalApp.current
    var term by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(app.language) { app.groceries.load(app.language) }
    val subs = groceryCategories(app)
    val shelf = app.groceries.state.value
    val counts = shelf?.let { held -> GroceryAisles.counted(held, subs.map { it.slug }).associate { it.slug to it.count } }
    val found = GroceryAisles.matching(subs, term, app.reference.search).map<_, Subcategory?> { it }
    fun open(slug: String?) {
        app.openGroceries(slug)
        go.tab(Tab.HOME)
    }
    LazyColumn(Modifier.fillMaxSize().testTag("grocery-categories"), contentPadding = PaddingValues(bottom = shopFootRoom())) {
        stickyHeader(key = "search") { PageSearchRow(term, { term = it }, app.t("ios.groceries.searchCategories"), topInset = true) }
        item(key = "title") {
            Text(app.t("ios.groceries.categories"), style = inter(24.sp, 700, Brand.ink), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp))
        }
        if (found.isEmpty()) {
            item(key = "missed") { Box(Modifier.padding(16.dp)) { PageSearchMissed(term, go, shopWide = false) } }
        }
        // "All groceries" (null) ends the grid, and is not something a search finds.
        val tiles = if (term.isBlank()) found + null else found
        items(tiles.chunked(3), key = { it.first()?.slug ?: "all" }) { row ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (sub in row) {
                    CategoryTile(sub?.slug, sub?.name(app.language) ?: app.t("ios.groceries.all"), if (sub == null) shelf?.products?.size else counts?.get(sub.slug), Modifier.weight(1f)) { open(sub?.slug) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item(key = "back") {
            Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
                Text(
                    app.t("ios.groceries.back"),
                    style = inter(14.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(50))
                        .clickable(role = Role.Button) { app.switchGroceries(false) }.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun CategoryTile(slug: String?, title: String, count: Int?, modifier: Modifier, onClick: () -> Unit) {
    val app = LocalApp.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.tilePress(RoundedCornerShape(16.dp), onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = if (count == null) title else "$title, ${countWords(app, count)}" },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(if (slug == null) Brand.groceryWash else Color.White).border(1.dp, Brand.cardLine, shape),
            contentAlignment = Alignment.Center,
        ) {
            val art = if (slug == null) assetBitmap(app.reference.departmentArt("grocery")) else null
            if (art != null) Image(art, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp)) else CategoryArt(slug, 8.dp, 40.dp)
        }
        Spacer(Modifier.height(6.dp))
        // In from the edge and up from the foot, or the tile's rounded corner cuts the count's first digit.
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp)) {
            Text(title, style = inter(13.sp, 700, Brand.groceryInk, lineHeight = 17.sp), maxLines = 3)
            if (count != null) Text(countWords(app, count), style = inter(12.sp, 400, Brand.muted))
        }
    }
}
