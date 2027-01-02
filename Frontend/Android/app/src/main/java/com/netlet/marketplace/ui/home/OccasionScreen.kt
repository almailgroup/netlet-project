package com.netlet.marketplace.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.BrowseShelf
import com.netlet.marketplace.model.BrowseFilters
import com.netlet.marketplace.model.Facets
import com.netlet.marketplace.model.FilterGroups
import com.netlet.marketplace.model.OccasionPage
import com.netlet.marketplace.model.ProductSort
import com.netlet.marketplace.model.ShelfAsk
import com.netlet.marketplace.ui.categories.BrowseSheet
import com.netlet.marketplace.ui.categories.CountAndSortFilter
import com.netlet.marketplace.ui.categories.FilterChipRows
import com.netlet.marketplace.ui.categories.FilterSheet
import com.netlet.marketplace.ui.categories.SortSheet
import com.netlet.marketplace.ui.categories.TickedChipRow
import com.netlet.marketplace.ui.categories.tickedChips
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.rememberKept
import com.netlet.marketplace.ui.rememberKeptState
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A season's or an occasion's page (the web's `/category/all?occasion=`):
 * one NetLet curated is its banner, its name and what it chose in that order,
 * then what the stores tagged for it; the calendar's is what the stores
 * tagged; an address naming no occasion, or one switched off, is nothing —
 * never everything.
 */
@Composable
fun OccasionScreen(go: Go, slug: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    // What the stores tagged for it, looked for by the server over everything on sale.
    val tagged = rememberKept("shelf", slug, app.language) { BrowseShelf(app.client, ShelfAsk(occasion = slug), app.language) }
    val shelf = tagged.page
    var page by rememberKeptState<OccasionPage?>("page", slug, app.language) { null }
    suspend fun load() = coroutineScope {
        // With no answer about NetLet's own, the calendar's own rule decides, as it did before there was a desk.
        val asked = async {
            try { app.client.call(Api.occasionPage, Api.OccasionSlug(slug, app.language.code)) } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                null
            }
        }
        tagged.load()
        page = asked.await() ?: page ?: OccasionPage()
    }
    LaunchedEffect(slug, app.language) { load() }
    val calendar = app.reference.occasions.firstOrNull { it.slug == slug }
    val curated = page?.occasion
    val name = curated?.name(app.language) ?: calendar?.let { app.t(it.label) }
    val products: List<Product> = when {
        curated != null -> curated.products(page?.products.orEmpty(), shelf.value.orEmpty(), app.reference.occasions)
        page?.hidden == true || calendar == null -> emptyList()
        else -> shelf.value.orEmpty().filter { calendar.matches(it.tags) }
    }
    // Sort and filter at the top, as every browse page has them; Recommended keeps the occasion's own order.
    var filters by rememberKeptState("filters", slug) { BrowseFilters() }
    var sort by rememberKeptState("sort", slug) { ProductSort.RELEVANCE }
    var sheet by remember { mutableStateOf<BrowseSheet?>(null) }
    val facets = remember(products) { Facets(products) }
    val shown = sort.apply(products.filter { filters.admits(it) })
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = shopFootRoom()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "top") {
            Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BackChevron { go.back() }
                Spacer(Modifier.width(12.dp))
                Text(name ?: app.t("browse.allProducts"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            }
        }
        curated?.imageUrl?.let { banner ->
            item(key = "banner") { RemotePhoto(banner, null, Modifier.fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(14.dp)), fill = true) }
        }
        val current = shelf
        when {
            current is LoadState.Failed -> item(key = "failed") { LoadFailed(current.error) { scope.launch { load() } } }
            current !is LoadState.Loaded || page == null -> items(2, key = { "loading-$it" }) { Skeleton(Modifier.fillMaxWidth().height(260.dp)) }
            products.isEmpty() -> item(key = "empty") {
                if (com.netlet.marketplace.ui.components.shopIsEmpty()) {
                    com.netlet.marketplace.ui.components.ShopOpening(go)
                } else Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(app.t("browse.countNone"), style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center)
                    NavyButton(app.t("browse.browseEverything")) { go.department("all") }
                }
            }
            else -> {
                item(key = "note") {
                    Text(app.t(if (curated == null) "rail.occasion.note" else "rail.occasion.noteNetLet"), style = inter(14.sp, 400, Brand.body))
                }
                item(key = "count") {
                    val count = shown.size
                    CountAndSortFilter(
                        count = when (count) { 0 -> app.t("browse.countNone"); 1 -> app.t("browse.countOne"); else -> app.t("browse.countMany", "count" to count) },
                        sort = sort,
                        ticked = filters.activeCount,
                        onSort = { sheet = BrowseSheet.Sort },
                        onFilter = { sheet = BrowseSheet.Filters(null) },
                    )
                }
                item(key = "filter-chips") {
                    val (top, main) = FilterGroups.rows(FilterGroups.of(facets, filters), filters, FilterGroups.Page.OTHER)
                    FilterChipRows(top, main, filters, emptyList(), app.t("browse.moreFilters")) { sheet = BrowseSheet.Filters(it) }
                }
                val ticked = tickedChips(app, filters, emptyList(), dealsPage = false)
                if (ticked.isNotEmpty()) {
                    item(key = "ticked") { TickedChipRow(ticked, onChange = { filters = it.remove(filters) }, onClearAll = { filters = BrowseFilters() }) }
                }
                if (shown.isEmpty()) {
                    item(key = "filtered-out") {
                        Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(app.t("browse.empty"), style = inter(17.sp, 700, Brand.ink))
                            Text(app.t("browse.emptyNote"), style = inter(14.sp, 400, Brand.body))
                            NavyButton(app.t("browse.clearAll")) { filters = BrowseFilters() }
                        }
                    }
                }
                items(shown.chunked(2), key = { it.first().id }) { pair -> ProductPair(pair) { go.product(it.handle) } }
            }
        }
    }
    when (val open = sheet) {
        BrowseSheet.Sort -> SortSheet(sort, onChoose = { sort = it; sheet = null }, onClose = { sheet = null })
        is BrowseSheet.Filters -> FilterSheet(
            only = open.only, facets = facets, products = products, filters = filters, fields = emptyList(), dealsPage = false,
            resultCount = shown.size,
            onChange = { filters = it }, onClearAll = { filters = BrowseFilters() }, onClose = { sheet = null },
        )
        null -> Unit
    }
}
