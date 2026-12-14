package com.netlet.marketplace.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import com.netlet.marketplace.ui.components.PageSearchRow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.LogoRow
import com.netlet.marketplace.ui.SearchRow
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.ProductCard
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.ShelfTitle
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The home page, as the iPhone app draws it: the front door, the departments
 * as a sideways row, then the shelves in the owner's order — Mega deals on a
 * navy band, Deals, Trending, Bestsellers and New arrivals — each a row that
 * scrolls sideways, each drawn only when it has something true to show.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(go: Go) {
    val app = LocalApp.current
    val home = app.home
    val language = app.language
    LaunchedEffect(language) { home.load(language) }
    val shelves = home.shelves
    val inGroceries = app.inGroceries
    val list = rememberLazyListState()
    // NetLet Groceries, asked for the first time the button is pressed and again in another language.
    LaunchedEffect(inGroceries, language) { if (inGroceries) app.groceries.load(language) }
    // Switched to NetLet Groceries or back: the other shop opens at its top.
    var switchedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(inGroceries) {
        if (switchedOnce) list.scrollToItem(0) else switchedOnce = true
    }
    // Back from NetLet Groceries is back to NetLet, never out of the app.
    BackHandler(enabled = inGroceries) { app.switchGroceries(false) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = shopFootRoom())) {
        item(key = "logo") { LogoRow(go) }
        if (inGroceries) {
            // The header's field searches NetLet Groceries alone.
            stickyHeader(key = "grocery-search") {
                PageSearchRow(app.groceries.term, { app.groceries.term = it }, app.t("ios.groceries.search"))
            }
            groceriesHome(app, go)
            return@LazyColumn
        }
        stickyHeader(key = "search") { SearchRow(go) }
        item(key = "hero") { HomeHero() }
        item(key = "departments") {
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ShelfTitle(app.t("home.shopByCategory"))
                DepartmentRow(go)
            }
        }
        when (val state = home.catalogue) {
            is LoadState.Failed -> item(key = "failed") {
                LoadFailed(state.error, title = app.t("home.catalogSlow")) { app.scope.launch { home.load(app.language, force = true) } }
            }
            is LoadState.Loaded -> {
                if (shelves.mega.isNotEmpty()) item(key = "mega") { DealsBand(app.t("rail.mega.title"), shelves.mega, go) }
                if (shelves.deals.isNotEmpty()) item(key = "deals") { TabbedShelf(app.t("rail.deals.title"), shelves.deals, go) { go.tab(Tab.DEALS) } }
                // The seasons and the occasions whose shopping is on today.
                for (occasion in shelves.occasions) item(key = "occasion-${occasion.slug}") { OccasionBand(occasion, go) }
                if (shelves.trending.isNotEmpty()) item(key = "trending") { TabbedShelf(app.t("rail.trending.title"), shelves.trending, go) }
                if (shelves.bestsellers.isNotEmpty()) item(key = "best") { TabbedShelf(app.t("rail.bestsellers.title"), shelves.bestsellers, go, ranked = true) }
                // The refurbished section's own shelf, never mixed into the new shop's, from the shelves' floor up.
                if (home.refurbished.size >= Shelves.FLOOR) item(key = "refurbished") {
                    TabbedShelf(app.t("refurbished.title"), home.refurbished, go, note = app.t("refurbished.shelfNote")) { go.refurbished() }
                }
                if (app.viewed.ids.isNotEmpty()) item(key = "viewed") { PreviouslyViewed(go) }
                if (shelves.newest.isNotEmpty()) item(key = "newest") { TabbedShelf(app.t("rail.newest.title"), shelves.newest, go) { go.department("all") } }
            }
            else -> item(key = "loading") {
                Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ShelfTitle(app.t("rail.deals.title"))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = false) {
                        items(3) { Skeleton(Modifier.width(164.dp).height(270.dp)) }
                    }
                }
            }
        }
    }
}

/**
 * Previously viewed: this phone's own history read back by id, so the cards
 * carry today's price and photo, drawn from one product (it is this shopper's
 * own list), with "Manage history" opening the account's page. It is read as
 * the page appears, so a product opened from the shelf joins it on the next
 * visit and not under the finger.
 */
@Composable
private fun PreviouslyViewed(go: Go) {
    val app = LocalApp.current
    val wanted = remember { app.viewed.ids }
    var products by remember { mutableStateOf<List<Product>>(emptyList()) }
    LaunchedEffect(app.language) {
        products = runCatching {
            com.netlet.marketplace.ui.account.historyInOrder(
                wanted,
                app.client.call(com.netlet.marketplace.net.MoreAccountApi.productsByIds, com.netlet.marketplace.net.MoreAccountApi.Ids(wanted, app.language.code)),
            )
        }.getOrElse { failure -> if (failure is kotlinx.coroutines.CancellationException) throw failure else products }
    }
    // A product taken off the history goes from the shelf at once.
    val shown = products.filter { it.id in app.viewed.ids }
    if (shown.isNotEmpty()) {
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShelfTitle(app.t("rail.viewed.title"), { go.history() }, viewAllKey = "history.manage")
            ProductStrip(shown, go)
        }
    }
}

/** The front door: NetLet's own pictures, one after another every three seconds, fading into the page at the foot. */
@Composable
private fun HomeHero() {
    val app = LocalApp.current
    val slides = app.reference.assets.heroSlides
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(slides) {
        while (slides.size > 1) {
            delay(3000)
            index = (index + 1) % slides.size
        }
    }
    Box(Modifier.fillMaxWidth().height(220.dp)) {
        Crossfade(targetState = slides.getOrNull(index), animationSpec = tween(1000), label = "hero") { name ->
            assetBitmap(name)?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Brand.ground))),
        )
    }
}

/** The departments as a row of tiles, each opening Categories with that department open. */
@Composable
private fun DepartmentRow(go: Go) {
    val app = LocalApp.current
    val departments = app.reference.shopDepartments
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(departments, key = { it.slug }) { department ->
            DepartmentTile(app.t(department.label), app.reference.departmentArt(department.slug), Modifier.width(96.dp)) {
                go.department(department.slug)
            }
        }
        item(key = "all") {
            DepartmentTile(app.t("nav.allDepartments"), app.reference.departmentArt("all"), Modifier.width(96.dp)) { go.tab(Tab.CATEGORIES) }
        }
    }
}

@Composable
fun DepartmentTile(name: String, art: String?, modifier: Modifier = Modifier, chosen: Boolean = false, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Brand.tileField)
                .then(if (chosen) Modifier.border(2.dp, Brand.navy, RoundedCornerShape(18.dp)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            assetBitmap(art)?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = inter(12.sp, 500, Brand.ink, lineHeight = 15.sp), textAlign = TextAlign.Center, maxLines = 2, minLines = 2)
    }
}

/** Mega deals: a navy band led by the deepest saving. */
@Composable
private fun DealsBand(title: String, products: List<Product>, go: Go) {
    Column(Modifier.padding(top = 24.dp).fillMaxWidth().background(Brand.navy).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, style = inter(20.sp, 700, Color.White), modifier = Modifier.padding(horizontal = 16.dp))
        ProductStrip(products, go)
    }
}

/**
 * A season's or an occasion's shelf — Back to school, Ramadan, the New Year —
 * on a panel of the brand's pale orange (the iPhone's `OccasionBand`): the
 * calendar's under the dictionary's name and the stores' picks, one NetLet
 * curated under its own name with its banner across the top. "View all" is
 * the occasion's page.
 */
@Composable
private fun OccasionBand(shelf: Shelves.OccasionShelf, go: Go) {
    val app = LocalApp.current
    val name = shelf.curated?.name(app.language) ?: shelf.calendar?.let { app.t(it.label) }.orEmpty()
    Column(
        Modifier.padding(top = 24.dp).fillMaxWidth().background(Brand.accentWash).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        shelf.curated?.imageUrl?.let { banner ->
            RemotePhoto(banner, null, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(14.dp)), fill = true)
        }
        ShelfTitle(name, onViewAll = { go.occasion(shelf.slug) })
        Text(app.t(if (shelf.curated == null) "rail.occasion.note" else "rail.occasion.noteNetLet"), style = inter(14.sp, 400, Brand.body), modifier = Modifier.padding(horizontal = 16.dp))
        ProductStrip(shelf.products, go)
    }
}

/** A shelf with its row of department tabs: "All" leads, a department is a tab with two of the shelf in it. */
@Composable
private fun TabbedShelf(title: String, products: List<Product>, go: Go, ranked: Boolean = false, note: String? = null, onViewAll: (() -> Unit)? = null) {
    val app = LocalApp.current
    val tabs = remember(products) { Shelves.departmentTabs(products, app.reference.shopDepartments) }
    var chosen by remember(products) { mutableStateOf<String?>(null) }
    val shown = tabs.firstOrNull { it.slug == chosen }?.products ?: products
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ShelfTitle(title, onViewAll)
        if (note != null) Text(note, style = inter(13.sp, 400, Brand.body), modifier = Modifier.padding(horizontal = 16.dp).padding(top = 0.dp))
        if (tabs.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip(app.t("categories.allSub"), chosen == null) { chosen = null } }
                items(tabs, key = { it.slug }) { tab -> Chip(app.t(tab.label), chosen == tab.slug) { chosen = tab.slug } }
            }
        }
        ProductStrip(shown.take(Shelves.MOST), go, ranked)
    }
}

@Composable
fun Chip(label: String, chosen: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = inter(13.sp, 500, if (chosen) Color.White else Brand.navy),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (chosen) Brand.navy else Brand.surface)
            .border(1.dp, if (chosen) Brand.navy else Brand.line, RoundedCornerShape(50))
            .clickable(onClick = onClick).semantics { role = Role.Button; selected = chosen }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** A row of cards scrolled sideways from the page's start, every card the row's height. */
@Composable
fun ProductStrip(products: List<Product>, go: Go, ranked: Boolean = false) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(products.size, key = { products[it].id }) { index ->
            val product = products[index]
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.Bottom) {
                if (ranked) {
                    Text(
                        "${index + 1}",
                        style = inter(56.sp, 800, Brand.navy.copy(alpha = 0.16f)),
                        modifier = Modifier.width(36.dp),
                        textAlign = TextAlign.Center,
                    )
                }
                ProductCard(product, Modifier.width(164.dp)) { go.product(it.handle) }
            }
        }
    }
}
