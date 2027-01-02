package com.netlet.marketplace.ui.categories

import com.netlet.marketplace.ui.components.arrives
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.BrowseShelf
import com.netlet.marketplace.model.BrowseFilters
import com.netlet.marketplace.model.Facets
import com.netlet.marketplace.model.FilterGroupKey
import com.netlet.marketplace.model.FilterGroups
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductSort
import com.netlet.marketplace.model.ShelfAsk
import com.netlet.marketplace.model.ShelfCount
import com.netlet.marketplace.model.isOnOffer
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchRow
import com.netlet.marketplace.ui.dealRise
import com.netlet.marketplace.ui.rememberKept
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.PageSearchMissed
import com.netlet.marketplace.ui.components.PageSearchRow
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * A department's products, a subcategory's, the whole shop, a brand's, the
 * refurbished section or Deals — each the newest hundred of what the page is
 * about, looked for by the server over everything on sale (`ShelfAsk`), in a
 * grid of two. A department leads with its subcategories as chips; the Deals
 * page is everything on offer, deepest saving first. [view] is how a link
 * opens it: narrowed to what is on offer, or newest first.
 */
@Composable
fun DepartmentScreen(go: Go, slug: String?, sub: String?, dealsOnly: Boolean = false, refurbished: Boolean = false, brand: String? = null, view: String? = null) {
    val app = LocalApp.current
    val language = app.language
    val department = app.reference.department(slug)
    val subcategory = department?.subcategories?.firstOrNull { it.slug == sub }
    val scope = rememberCoroutineScope()
    // The Deals page and the refurbished section each search themselves, narrowing what they hold.
    val searchesItself = dealsOnly || refurbished
    var pageTerm by rememberSaveable(slug, dealsOnly, refurbished) { mutableStateOf("") }
    val pageWords = if (searchesItself) app.reference.search.queryWords(pageTerm) else emptyList()
    // Sort and filter, at the top of the page (`BrowseControls`): the filters
    // are read off the products the page holds; a subcategory has its own rows.
    var filters by rememberKeptState("filters", slug, sub, dealsOnly, refurbished, brand) { BrowseFilters(onOffer = view == "offer") }
    var sort by rememberKeptState("sort", slug, sub, dealsOnly, refurbished, brand) {
        when {
            dealsOnly -> ProductSort.DISCOUNT
            view == "newest" -> ProductSort.NEWEST
            else -> ProductSort.RELEVANCE
        }
    }
    // The page's own shelf, and what the whole of it holds of a brand or "On offer" ticked over a full one.
    val shelf = rememberKept("shelf", slug, sub, dealsOnly, refurbished, brand, language) {
        BrowseShelf(
            app.client,
            ShelfAsk(slug, sub.takeUnless { refurbished }, refurbished, onOffer = dealsOnly, brands = listOfNotNull(brand)),
            language,
        )
    }
    LaunchedEffect(shelf) { shelf.load() }
    LaunchedEffect(shelf, shelf.narrowing(filters)) { shelf.loadNarrowed(filters) }
    var sheet by remember { mutableStateOf<BrowseSheet?>(null) }
    val fields = remember(slug, sub, refurbished) {
        if (refurbished || sub == null) emptyList() else app.reference.filters.page(department?.slug, sub)
    }
    val base: List<Product> = shelf.held(filters).let { products ->
        when {
            dealsOnly -> products.filter { it.isOnOffer }
            // Everything of one brand: the Brand row a seller wrote, the rule the brands are counted by.
            brand != null -> products.filter { it.brand == brand }
            else -> products
        }
    }
    // Nothing on the page before anything is ticked: nothing to sort and nothing to filter by, so neither is drawn.
    val bare = shelf.page is LoadState.Loaded && base.isEmpty() && filters.activeCount == 0 && !shelf.looking && shelf.narrowFailure == null
    val shopEmpty = if (bare) com.netlet.marketplace.ui.components.shopIsEmpty() else false
    val facets = remember(base, fields) { Facets(base, fields) }
    val shownState: LoadState<List<Product>> = when (val read = shelf.page) {
        is LoadState.Loaded -> {
            // The page's own order is the server's: the deepest saving first on
            // the Deals page, the newest first everywhere else.
            val ordered = sort.apply(base.filter { filters.admits(it) })
            LoadState.Loaded(if (pageWords.isEmpty()) ordered else ordered.filter { app.reference.search.score(app.reference.search.doc(it), pageWords) > 0 })
        }
        else -> read
    }
    val groups = FilterGroups.of(facets, filters)
    val page = when {
        fields.isNotEmpty() -> FilterGroups.Page.SUBCATEGORY
        department != null && sub == null && department.subcategories.isNotEmpty() && !refurbished && brand == null && !dealsOnly -> FilterGroups.Page.DEPARTMENT
        else -> FilterGroups.Page.OTHER
    }
    val (topChips, mainChips) = FilterGroups.rows(groups, filters, page)
    // The refurbished section's departments, each with how much is refurbished in it.
    var summary by remember { mutableStateOf(app.home.refurbishedSummary) }
    LaunchedEffect(refurbished) {
        if (!refurbished) return@LaunchedEffect
        summary = try { app.client.call(Api.refurbishedSummary) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            summary
        }
    }
    // A department's paid placements, a strip of their own above its grid: only on the
    // department's own page, never on a subcategory, a search, Deals, refurbished or a brand.
    val sponsoredHere = slug != null && slug != "all" && department != null && sub == null && !dealsOnly && !refurbished && brand == null
    var sponsored by remember(slug, language, sponsoredHere) { mutableStateOf<List<Product>>(emptyList()) }
    LaunchedEffect(slug, language, sponsoredHere) {
        if (!sponsoredHere) return@LaunchedEffect
        sponsored = com.netlet.marketplace.ui.home.quietly(emptyList()) {
            app.client.call(Api.sponsored, Api.SponsoredQuery("department", departmentSlug = slug, locale = language.code))
        }
    }
    // The pictures an administrator kept (`subcategoryPictures.list`), by
    // `department/slug`; a chip with none draws its own file.
    var keptPictures by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(department?.slug) {
        if (department == null || refurbished || brand != null || keptPictures.isNotEmpty()) return@LaunchedEffect
        keptPictures = com.netlet.marketplace.ui.home.quietly(emptyMap()) { app.client.call(com.netlet.marketplace.net.SubcategoryPictureApi.list) }
    }
    // "Shop by store": the stores selling in this department or subcategory lead its products.
    var stores by remember(slug, sub, language) { mutableStateOf<List<com.netlet.marketplace.model.StoreCard>>(emptyList()) }
    LaunchedEffect(slug, sub, language) {
        if (department == null || dealsOnly || refurbished || brand != null) return@LaunchedEffect
        stores = try {
            app.client.call(Api.storesSelling, Api.StoresSelling(department.slug, sub, language.code))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            emptyList()
        }
    }
    val title = when {
        dealsOnly -> app.t("nav.deals")
        brand != null -> brand
        refurbished -> department?.let { app.t("refurbished.inDepartment", "name" to app.t(it.label)) } ?: app.t("refurbished.title")
        subcategory != null -> subcategory.name(language)
        department != null -> app.t(department.label)
        else -> app.t("browse.allProducts")
    }
    LazyVerticalGrid(
        GridCells.Fixed(2),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(Modifier.padding(horizontal = 0.dp)) {
                if (searchesItself) {
                    PageSearchRow(
                        pageTerm, { pageTerm = it }, app.t(if (dealsOnly) "search.inDeals" else "search.inRefurbished"),
                        onBack = if (dealsOnly) null else ({ go.back() }), topInset = true, horizontal = 0.dp,
                    )
                } else {
                    SearchRowFull(go, onBack = { go.back() })
                }
                Text(title, style = inter(24.sp, 700, Brand.ink), modifier = Modifier.padding(top = 4.dp))
                // The count, with Sort | Filter at the end of its line, on the owner's word.
                val term = pageTerm.trim()
                val products = shownState.value
                CountAndSortFilter(
                    count = when {
                        products == null -> "\u00a0"
                        pageWords.isNotEmpty() -> app.t(
                            if (dealsOnly) "deals.searchShown" else "refurbished.searchShown",
                            "term" to "\u2068$term\u2069", "count" to products.size,
                        )
                        products.isEmpty() -> app.t("browse.countNone")
                        products.size == 1 -> app.t("browse.countOne")
                        // A full shelf says which hundred it is, the website's rule.
                        else -> when (
                            val line = ShelfCount.line(
                                products.size,
                                whole = !searchesItself && brand == null && sub == null && filters.activeCount == 0,
                                department?.slug, app.home.counts,
                            )
                        ) {
                            is ShelfCount.NewestOf -> app.t("browse.countNewestOf", "count" to line.shown, "total" to line.total)
                            is ShelfCount.Newest -> app.t("browse.countNewest", "count" to line.shown)
                            is ShelfCount.Plain -> app.t("browse.countMany", "count" to line.shown)
                        }
                    },
                    sort = sort,
                    ticked = filters.activeCount,
                    bare = bare,
                    onSort = { sheet = BrowseSheet.Sort },
                    onFilter = { sheet = BrowseSheet.Filters(null) },
                )
            }
        }
        if (refurbished) {
            item(span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    com.netlet.marketplace.ui.components.RefurbishedNote(app.t("refurbished.note"))
                    val counts = summary.departments
                    val shown = app.reference.shopDepartments.filter { (counts[it.slug] ?: 0) > 0 || it.slug == slug }
                    if (shown.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.semantics { contentDescription = app.t("refurbished.departments") },
                        ) {
                            item { Chip(app.t("categories.allSub") + " · " + summary.total, slug == null) { if (slug != null) go.refurbished() } }
                            items(shown, key = { it.slug }) { item ->
                                Chip(app.t(item.label) + " · " + (counts[item.slug] ?: 0), item.slug == slug) { if (item.slug != slug) go.refurbished(item.slug) }
                            }
                        }
                    }
                }
            }
        }
        // A department's own page alone: a subcategory's is about that
        // subcategory, with its own filters and none of its siblings, as on the
        // website and the iPhone. Back returns to the department.
        if (page == FilterGroups.Page.DEPARTMENT && department != null) {
            item(span = { GridItemSpan(2) }) {
                // Each chip led by its picture, on the owner's word ("icons
                // shown in the subcategories at the top"); All, the department's own.
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                    item { SubChip(app.t("categories.allSub"), true, "all", art = app.reference.departmentArt(department.slug)) {} }
                    items(department.subcategories, key = { it.slug }) { item ->
                        SubChip(
                            item.name(language), false, item.slug,
                            art = app.reference.subcategoryArt(department.slug, item.slug),
                            kept = keptPictures["${department.slug}/${item.slug}"],
                        ) { go.department(department.slug, item.slug) }
                    }
                }
            }
        }
        if (!bare) item(span = { GridItemSpan(2) }, key = "filter-chips") {
            FilterChipRows(
                topChips, mainChips, filters, fields,
                topLabel = if (page == FilterGroups.Page.SUBCATEGORY) app.t("browse.subFilters", "name" to title) else app.t("browse.moreFilters"),
            ) { sheet = BrowseSheet.Filters(it) }
        }
        if (stores.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) {
                com.netlet.marketplace.ui.store.StoresSellingRow(stores, go, Modifier.padding(bottom = 4.dp))
            }
        }
        val ticked = tickedChips(app, filters, fields, dealsOnly)
        if (ticked.isNotEmpty()) {
            item(span = { GridItemSpan(2) }, key = "ticked") {
                TickedChipRow(ticked, onChange = { filters = it.remove(filters) }, onClearAll = { filters = BrowseFilters() })
            }
        }
        when (val current = shownState) {
            is LoadState.Loaded -> {
                if (sponsored.isNotEmpty()) item(span = { GridItemSpan(2) }, key = "sponsored") {
                    com.netlet.marketplace.ui.home.DepartmentSponsoredStrip(sponsored, go)
                }
                val unread = shelf.narrowFailure
                if (current.data.isEmpty() && shelf.looking) {
                    // The rest of the shelf is still being looked through: "nothing matches" may not be said yet.
                    items(4) { Skeleton(Modifier.fillMaxWidth().height(270.dp)) }
                } else if (current.data.isEmpty() && unread != null) {
                    item(span = { GridItemSpan(2) }) { LoadFailed(unread) { scope.launch { shelf.loadNarrowed(filters) } } }
                } else if (bare && shopEmpty) {
                    item(span = { GridItemSpan(2) }, key = "opening") { com.netlet.marketplace.ui.components.ShopOpening(go, Modifier.padding(top = 8.dp)) }
                } else if (current.data.isEmpty() && filters.activeCount > 0 && base.isNotEmpty()) {
                    // The filters leave nothing: say so, and offer to take them off.
                    item(span = { GridItemSpan(2) }) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Text(app.t("browse.empty"), style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center)
                            Text(app.t("browse.emptyNote"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
                            NavyButton(app.t("browse.clearAll")) { filters = BrowseFilters() }
                        }
                    }
                } else if (current.data.isEmpty() && pageWords.isNotEmpty()) {
                    // The page's own search found nothing here: say so, and offer the whole shop.
                    item(span = { GridItemSpan(2) }) { PageSearchMissed(pageTerm.trim(), go) }
                } else if (current.data.isEmpty() && refurbished) {
                    // Nothing refurbished yet: the section is not a filter the shopper set.
                    item(span = { GridItemSpan(2) }) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Text(
                                department?.let { app.t("refurbished.emptyIn", "name" to app.t(it.label)) } ?: app.t("refurbished.empty"),
                                style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center,
                            )
                            Text(app.t("refurbished.emptyNote"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
                            NavyButton(app.t("refurbished.shopNew")) { go.department(slug ?: "all") }
                        }
                    }
                } else if (current.data.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Text(
                                if (dealsOnly) app.t("browse.noDeals") else app.t("browse.emptyIn", "name" to "\u2068$title\u2069"),
                                style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center,
                            )
                            if (!dealsOnly) Text(app.t("browse.emptyInNote"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
                            // An empty subcategory's nearest shelf is its own department; the page of everything has none wider.
                            if (sub != null && department != null && (app.home.counts?.get(department.slug) ?: 0) > 0) {
                                NavyButton(app.t("browse.seeDepartment", "name" to app.t(department.label))) { go.department(department.slug) }
                            } else if (dealsOnly || department != null || brand != null) {
                                NavyButton(app.t("browse.browseEverything")) { go.department("all") }
                            }
                        }
                    }
                } else {
                    itemsIndexed(current.data.chunked(2), key = { _, pair -> pair.first().id }, span = { _, _ -> GridItemSpan(2) }) { row, pair ->
                        // The Deals page's rows rise in as the tab's ribbon opens, one after another.
                        ProductPair(pair, modifier = if (dealsOnly) arrives().dealRise(minOf(row, 5)) else arrives()) { go.product(it.handle) } }
                }
            }
            is LoadState.Failed -> item(span = { GridItemSpan(2) }) { LoadFailed(current.error) { scope.launch { shelf.load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(270.dp)) }
        }
    }
    when (val open = sheet) {
        BrowseSheet.Sort -> SortSheet(sort, onChoose = { sort = it; sheet = null }, onClose = { sheet = null })
        is BrowseSheet.Filters -> FilterSheet(
            only = open.only, facets = facets, products = base, filters = filters, fields = fields, dealsPage = dealsOnly,
            resultCount = shownState.value?.size ?: 0,
            onChange = { filters = it }, onClearAll = { filters = BrowseFilters() }, onClose = { sheet = null },
        )
        null -> Unit
    }
}

/** Which sheet a shelf page has open: every filter, one group of them, or the sort. */
sealed class BrowseSheet {
    data object Sort : BrowseSheet()
    data class Filters(val only: FilterGroupKey?) : BrowseSheet()
}

@Composable
private fun SearchRowFull(go: Go, onBack: (() -> Unit)?) = SearchRow(go, onBack = onBack, topInset = true, horizontal = 0.dp)

/**
 * A subcategory chip: its picture in a white disc at its start (the one kept
 * from the portal, else its own file), then its name — the web's and the
 * iPhone's chip. The picture is for the eye; the name is what TalkBack says.
 */
@Composable
private fun SubChip(label: String, chosen: Boolean, slug: String, art: String?, kept: String? = null, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    val bitmap = if (kept == null) com.netlet.marketplace.ui.components.assetBitmap(art) else null
    androidx.compose.foundation.layout.Row(
        Modifier.clip(shape).background(if (chosen) Brand.navyFill else Brand.surface)
            .border(1.dp, if (chosen) Brand.navy else Brand.line, shape)
            .clickable(onClick = onClick).semantics { role = Role.Button; selected = chosen }
            .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)
            .testTag("sub-chip-$slug"),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(Brand.photoFrame).border(1.dp, Brand.cardLine, CircleShape)
                .testTag("sub-chip-picture-$slug").clearAndSetSemantics { },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            when {
                kept != null -> com.netlet.marketplace.ui.components.RemotePhoto(kept, null, Modifier.size(22.dp))
                bitmap != null -> androidx.compose.foundation.Image(bitmap, null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.size(22.dp))
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
        Text(label, style = inter(13.sp, 500, if (chosen) androidx.compose.ui.graphics.Color.White else Brand.navy))
    }
}
