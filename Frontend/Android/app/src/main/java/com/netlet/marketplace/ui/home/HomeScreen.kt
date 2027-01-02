package com.netlet.marketplace.ui.home

import com.netlet.marketplace.model.FrontBanner
import com.netlet.marketplace.model.AppLink
import com.netlet.marketplace.BuildConfig
import coil3.compose.AsyncImage
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.components.arrives
import com.netlet.marketplace.ui.components.tilePress
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import com.netlet.marketplace.model.HeroFrame
import com.netlet.marketplace.model.HeroGrid
import com.netlet.marketplace.model.HeroLayout
import com.netlet.marketplace.ui.components.ChevronGlyph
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
import com.netlet.marketplace.ui.homeFootRoom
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
    // The paid shelves, Picked for you and the guides: held by the page, asked as it appears.
    val extras = remember { HomeExtras() }
    LaunchedEffect(language) { extras.load(app) }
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
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = homeFootRoom())) {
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
        item(key = "hero") { HomeHero(go, extras.frontBanners) }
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
            // What arrives after the outline fades in (the iPhone's `Arrival`);
            // shelves the page opened with, or scrolled to, hold still.
            is LoadState.Loaded -> {
                // Nothing on sale anywhere yet: said, with a way on, where the page used to end in a blank.
                if (home.shopEmpty) item(key = "opening") {
                    Box(arrives().padding(horizontal = 16.dp, vertical = 20.dp)) {
                        com.netlet.marketplace.ui.components.ShopOpening(go, onHome = true)
                    }
                }
                // The products stores sponsored lead the shelves, as the website's do — the
                // place a store asks and pays for — then the paid banners; each labelled,
                // and absent when none runs today.
                if (extras.sponsored.isNotEmpty()) item(key = "sponsored") { Box(arrives()) { HomeSponsoredShelf(extras.sponsored, go) } }
                if (extras.banners.isNotEmpty()) item(key = "banners") { Box(arrives()) { HomeBanners(extras.banners, go) } }
                if (shelves.mega.isNotEmpty()) item(key = "mega") { Box(arrives()) { DealsBand(app.t("rail.mega.title"), shelves.mega, go) } }
                item(key = "deals-for-me") { Box(arrives()) { RecommendedRail(extras.dealsForMe, go, quiet = true, deals = true) } }
                if (shelves.deals.isNotEmpty()) item(key = "deals") { Box(arrives()) { TabbedShelf(app.t("rail.deals.title"), shelves.deals, go) { go.tab(Tab.DEALS) } } }
                item(key = "for-me") { Box(arrives()) { RecommendedRail(extras.forMe, go, quiet = true) } }
                // The seasons and the occasions whose shopping is on today.
                for (occasion in shelves.occasions) item(key = "occasion-${occasion.slug}") { Box(arrives()) { OccasionBand(occasion, go) } }
                if (shelves.trending.isNotEmpty()) item(key = "trending") { Box(arrives()) { TabbedShelf(app.t("rail.trending.title"), shelves.trending, go) } }
                if (shelves.bestsellers.isNotEmpty()) item(key = "best") { Box(arrives()) { TabbedShelf(app.t("rail.bestsellers.title"), shelves.bestsellers, go, ranked = true) } }
                // The refurbished section's own shelf, never mixed into the new shop's, from the shelves' floor up.
                if (home.refurbished.size >= Shelves.FLOOR) item(key = "refurbished") { Box(arrives()) {
                    TabbedShelf(app.t("refurbished.title"), home.refurbished, go, note = app.t("refurbished.shelfNote")) { go.refurbished() }
                } }
                if (app.viewed.ids.isNotEmpty()) item(key = "viewed") { Box(arrives()) { PreviouslyViewed(go) } }
                if (shelves.newest.isNotEmpty()) item(key = "newest") { Box(arrives()) { TabbedShelf(app.t("rail.newest.title"), shelves.newest, go) { go.department("all") } } }
                if (extras.guides.isNotEmpty()) item(key = "guides") { Box(arrives()) { HomeGuidesRow(extras.guides, go) } }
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
internal fun PreviouslyViewed(go: Go) {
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

/**
 * The front door, the website's `HomeHero` (and the iPhone's), on the owner's
 * word: a grid of three tiles, each a way into the shop. The large one is the
 * pictures NetLet's administrator uploaded (`homeBanner.list`, the portal's
 * Home banner), each opening the page it was given, else Categories; with
 * none it is the shop's story — the street, the van on the road, a parcel at
 * the door. It carries no words, on the owner's word ("remove the All
 * departments text from the banner"): what a picture is, is said to TalkBack
 * alone. One picture holds still; several change every three seconds, the
 * next fading in over the last, which stays whole underneath. The small ones
 * are New arrivals and Deals, each with its own picture and its name in a
 * white pill at its foot (`HeroTileName`). Which story picture is which tile
 * is its file's name (`HeroLayout`), and the geometry is the web's at the
 * width it is given (`HeroGrid`). With the phone's animations off it holds
 * still.
 */
@Composable
private fun HomeHero(go: Go, uploaded: List<FrontBanner>) {
    val app = LocalApp.current
    val slides = app.reference.assets.heroSlides
    val layout = remember(slides) { HeroLayout.of(slides) }
    if (layout.story.isEmpty() && uploaded.isEmpty()) return
    val count = if (uploaded.isNotEmpty()) uploaded.size else layout.story.size
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var current by rememberSaveable { mutableIntStateOf(0) }
    var previous by remember { mutableStateOf<Int?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(layout, uploaded, still) {
        // Another set of pictures starts again from its first.
        previous = null
        fade.snapTo(1f)
        if (current >= count) current = 0
        if (count < 2 || still) return@LaunchedEffect
        while (true) {
            delay(HERO_SLIDE_MS)
            val next = (current + 1) % count
            previous = current
            fade.snapTo(0f)
            current = next
            fade.animateTo(1f, tween(1000, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)))
            previous = null
        }
    }
    val heading = app.t("home.heading")
    val banner = uploaded.getOrNull(current % count)
    val largeLabel = banner?.let { it.name(app.language) ?: app.t(if (it.link == null) "category.all" else "home.bannerFallback") }
        ?: app.t(HeroLayout.Kind.DEPARTMENTS.label)
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { heading(); contentDescription = heading }) {
        val size = HeroGrid.size(maxWidth.value)
        val (frames, height) = HeroGrid.frames(maxWidth.value, 1 + layout.tiles.size)
        Box(Modifier.fillMaxWidth().height(height.dp)) {
            HeroTile(frames[0], large = true, size = size, label = largeLabel, tag = HeroLayout.Kind.DEPARTMENTS.tag, named = false, onClick = {
                val target = banner?.link?.let { AppLink.parse(it, app.reference::hiddenFromShop) }
                if (target != null) go.open(target) else go.tab(Tab.CATEGORIES)
            }) {
                if (uploaded.isNotEmpty()) {
                    previous?.let { BannerPicture(uploaded[it % count].picture) }
                    BannerPicture(uploaded[current % count].picture, Modifier.graphicsLayer { alpha = fade.value })
                } else {
                    previous?.let { HeroPicture(layout.story[it % layout.story.size], frames[0]) }
                    HeroPicture(layout.story[current % layout.story.size], frames[0], Modifier.graphicsLayer { alpha = fade.value })
                }
            }
            layout.tiles.forEachIndexed { index, tile ->
                frames.getOrNull(index + 1)?.let { frame ->
                    HeroTile(frame, large = false, size = size, label = app.t(tile.kind.label), tag = tile.kind.tag, onClick = {
                        when (tile.kind) {
                            HeroLayout.Kind.NEW_ARRIVALS -> go.department("all")
                            HeroLayout.Kind.DEALS -> go.tab(Tab.DEALS)
                            HeroLayout.Kind.DEPARTMENTS -> go.tab(Tab.CATEGORIES)
                        }
                    }) { HeroPicture(tile.slide, frame) }
                }
            }
        }
    }
}

/** An uploaded banner picture, filling the tile as the web's `object-cover` does; a path is NetLet's own `/media`. */
@Composable
private fun BannerPicture(picture: String, modifier: Modifier = Modifier) {
    val address = if (picture.startsWith("/")) BuildConfig.API_BASE_URL + picture else picture
    AsyncImage(model = address, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.fillMaxSize())
}

/** How long each picture stays before the next fades in (the web's `SLIDE_MS`). */
private const val HERO_SLIDE_MS = 3000L

/** One tile: its picture on navy, rounded, its name at its foot (not on the large one, which says it to TalkBack alone), a press opening where it goes. */
@Composable
private fun HeroTile(frame: HeroFrame, large: Boolean, size: HeroGrid.Size, label: String, tag: String, named: Boolean = true, onClick: () -> Unit, picture: @Composable () -> Unit) {
    val corner = when (size) {
        HeroGrid.Size.PHONE -> if (large) 18 else 14
        HeroGrid.Size.ROOMY -> if (large) 22 else 18
        HeroGrid.Size.WIDE -> if (large) 28 else 22
    }
    val shape = RoundedCornerShape(corner.dp)
    Box(
        Modifier.offset(frame.x.dp, frame.y.dp).size(frame.width.dp, frame.height.dp)
            .tilePress(shape, Role.Button, onClick).background(Brand.navyFill)
            .then(if (named) Modifier else Modifier.semantics { contentDescription = label })
            .testTag("hero-tile-$tag"),
    ) {
        picture()
        if (named) HeroTileName(label, large, size, Modifier.align(Alignment.BottomStart))
    }
}

/** A tile's picture, filling it the way the web's `object-cover` does, with its subject where the web frames it. */
@Composable
private fun HeroPicture(name: String, frame: HeroFrame, modifier: Modifier = Modifier) {
    val (across, down) = HeroLayout.focus(name)
    // Decoded only as large as the tile needs: a small tile is a third of a phone's width.
    val density = LocalDensity.current.density
    assetBitmap(name, (frame.width * density).toInt(), (frame.height * density).toInt())?.let {
        Image(it, null, modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(across * 2 - 1, down * 2 - 1))
    }
}

/**
 * A tile's name, a white pill at its foot on the page's start side with the
 * chevron after it saying it opens — the web's `TileName`. Navy on white, so
 * it reads over any picture, the dark street and the bright room alike.
 */
@Composable
private fun HeroTileName(label: String, large: Boolean, size: HeroGrid.Size, modifier: Modifier = Modifier) {
    val inset = when (size) {
        HeroGrid.Size.PHONE -> 8
        HeroGrid.Size.ROOMY -> 12
        HeroGrid.Size.WIDE -> if (large) 20 else 16
    }
    val font = when (size) {
        HeroGrid.Size.PHONE -> if (large) 14 else 12
        HeroGrid.Size.ROOMY -> if (large) 15 else 13
        HeroGrid.Size.WIDE -> if (large) 16 else 15
    }
    val across = if (large) (if (size == HeroGrid.Size.WIDE) 16 else 14) else (if (size == HeroGrid.Size.PHONE) 10 else 12)
    val down = if (large) (if (size == HeroGrid.Size.WIDE) 10 else 8) else (if (size == HeroGrid.Size.PHONE) 6 else 8)
    Box(modifier.padding(inset.dp)) {
        Row(
            Modifier.shadow(6.dp, CircleShape, ambientColor = Brand.shadow, spotColor = Brand.shadow)
                .background(Color.White.copy(alpha = 0.95f), CircleShape)
                .padding(horizontal = across.dp, vertical = down.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = inter(font.sp, 600, Brand.deepNavy), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            ChevronGlyph(size = if (large) 16.dp else 14.dp, tint = Brand.deepNavy)
        }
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
    Column(modifier.tilePress(RoundedCornerShape(16.dp), onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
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
    Column(Modifier.padding(top = 24.dp).fillMaxWidth().background(Brand.navyFill).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
    var chosen by rememberKeptState<String?>("TabbedShelf.chosen", title) { null }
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
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (chosen) Brand.navyFill else Brand.surface)
            .border(1.dp, if (chosen) Brand.navy else Brand.line, RoundedCornerShape(50))
            .clickable(onClick = onClick).semantics { role = Role.Button; selected = chosen }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** A row of cards scrolled sideways from the page's start, every card the row's height. */
@Composable
fun ProductStrip(products: List<Product>, go: Go, ranked: Boolean = false, note: (Product) -> String? = { null }) {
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
                ProductCard(product, Modifier.width(164.dp), note(product)) { go.product(it.handle) }
            }
        }
    }
}
