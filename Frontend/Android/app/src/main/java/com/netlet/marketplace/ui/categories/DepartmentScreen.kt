package com.netlet.marketplace.ui.categories

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.Shelves
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchRow
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.ProductCard
import com.netlet.marketplace.ui.components.ProductPair
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * A department's products, a subcategory's, the whole shop, or Deals — the
 * department page's newest hundred from the server, in a grid of two. A
 * department leads with its subcategories as chips; the Deals page is
 * everything on offer, deepest saving first.
 */
@Composable
fun DepartmentScreen(go: Go, slug: String?, sub: String?, dealsOnly: Boolean = false) {
    val app = LocalApp.current
    val language = app.language
    val department = app.reference.department(slug)
    val subcategory = department?.subcategories?.firstOrNull { it.slug == sub }
    var state by remember(slug, sub, language) { mutableStateOf<LoadState<List<Product>>>(LoadState.Loading) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        state = try {
            val products = app.client.call(
                Api.productList,
                Api.ProductList(first = 100, collectionHandle = slug, locale = language.code, subcategory = sub),
            )
            LoadState.Loaded(if (dealsOnly) Shelves.byDiscount(products.filter { Shelves.isOnOffer(it) }) else products.asReversed())
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(slug, sub, language) { load() }
    // "Shop by store": the stores selling in this department or subcategory lead its products.
    var stores by remember(slug, sub, language) { mutableStateOf<List<com.netlet.marketplace.model.StoreCard>>(emptyList()) }
    LaunchedEffect(slug, sub, language) {
        if (department == null || dealsOnly) return@LaunchedEffect
        stores = try {
            app.client.call(Api.storesSelling, Api.StoresSelling(department.slug, sub, language.code))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            emptyList()
        }
    }
    val title = when {
        dealsOnly -> app.t("nav.deals")
        subcategory != null -> subcategory.name(language)
        department != null -> app.t(department.label)
        else -> app.t("browse.allProducts")
    }
    LazyVerticalGrid(
        GridCells.Fixed(2),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(Modifier.padding(horizontal = 0.dp)) {
                SearchRowFull(go, onBack = if (dealsOnly) null else ({ go.back() }))
                Text(title, style = inter(24.sp, 700, Brand.ink), modifier = Modifier.padding(top = 4.dp))
                state.value?.let { products ->
                    Text(
                        when (products.size) { 0 -> app.t("browse.countNone"); 1 -> app.t("browse.countOne"); else -> app.t("browse.countMany", "count" to products.size) },
                        style = inter(13.sp, 400, Brand.muted),
                        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                    )
                }
            }
        }
        if (department != null && department.subcategories.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                    item { Chip(app.t("categories.allSub"), sub == null) { if (sub != null) go.department(department.slug) } }
                    items(department.subcategories, key = { it.slug }) { item ->
                        Chip(item.name(language), item.slug == sub) { if (item.slug != sub) go.department(department.slug, item.slug) }
                    }
                }
            }
        }
        if (stores.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) {
                com.netlet.marketplace.ui.store.StoresSellingRow(stores, go, Modifier.padding(bottom = 4.dp))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Text(app.t(if (dealsOnly) "browse.noDeals" else "browse.emptyCategory"), style = inter(17.sp, 700, Brand.ink), textAlign = TextAlign.Center)
                            if (!dealsOnly) Text(app.t("browse.emptyCategoryNote"), style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
                            NavyButton(app.t("browse.browseEverything")) { go.department("all") }
                        }
                    }
                } else {
                    items(current.data.chunked(2), key = { it.first().id }, span = { GridItemSpan(2) }) { pair -> ProductPair(pair) { go.product(it.handle) } }
                }
            }
            is LoadState.Failed -> item(span = { GridItemSpan(2) }) { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(270.dp)) }
        }
    }
}

@Composable
private fun SearchRowFull(go: Go, onBack: (() -> Unit)?) = SearchRow(go, onBack = onBack, topInset = true, horizontal = 0.dp)
