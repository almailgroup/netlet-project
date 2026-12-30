package com.netlet.marketplace.ui.categories

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.model.StoreCard
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.components.PageSearchRow
import com.netlet.marketplace.ui.shopFootRoom
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.home.DepartmentTile
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * Categories, as the owner drew it: the departments as a grid of pictures,
 * three to a row; a press opens that department's subcategories directly
 * under its row, ending on View all; a subcategory opens its products. One
 * department is open at a time, and a second press folds it.
 */
@Composable
fun CategoriesScreen(go: Go, startOpen: String? = null) {
    // Switched to NetLet Groceries, the tab is the grocery categories instead, on the owner's word.
    if (LocalApp.current.inGroceries) com.netlet.marketplace.ui.home.GroceryCategories(go) else ShopCategories(go, startOpen)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShopCategories(go: Go, startOpen: String?) {
    val app = LocalApp.current
    val departments = app.reference.shopDepartments
    var open by rememberSaveable { mutableStateOf(startOpen) }
    val rows = departments.chunked(3)
    val list = rememberLazyListState()
    // The page's own search: departments, subcategories and stores, never the shop's suggestions.
    var term by rememberSaveable { mutableStateOf("") }
    val searching = app.reference.search.queryWords(term).isNotEmpty()
    var stores by remember { mutableStateOf<List<StoreCard>?>(null) }
    var subCounts by remember { mutableStateOf<Map<String, Map<String, Int>>?>(null) }
    LaunchedEffect(app.language) { app.home.load(app.language) }
    // The stores and the subcategories' counts are asked the first time the page is searched.
    LaunchedEffect(searching, app.language) {
        if (!searching) return@LaunchedEffect
        if (stores == null) stores = runCatching { app.client.call(Api.stores, Api.StoreList(app.language.code, 200)) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; emptyList() }
        if (subCounts == null) subCounts = runCatching { app.client.call(Api.subcategoryCounts) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = shopFootRoom())) {
        stickyHeader(key = "search") { PageSearchRow(term, { term = it }, app.t("search.inCategories"), topInset = true) }
        item(key = "title") {
            Text(app.t("nav.categories"), style = inter(24.sp, 700, Brand.ink), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp))
        }
        if (searching) {
            item(key = "results") {
                CategoriesResults(term, stores, subCounts, go) { slug -> term = ""; open = slug }
            }
            return@LazyColumn
        }
        rows.forEachIndexed { index, row ->
            item(key = "row$index") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (department in row) {
                        val chosen = open == department.slug
                        DepartmentTile(
                            app.t(department.label),
                            app.reference.departmentArt(department.slug),
                            Modifier.weight(1f).semantics {
                                stateDescription = if (chosen) "open" else ""
                                contentDescription = app.t(department.label) + ", " + app.t("categories.opensSubcategories")
                            },
                            chosen = chosen,
                        ) { open = if (chosen) null else department.slug }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            item(key = "subs$index") {
                val department = row.firstOrNull { it.slug == open }
                AnimatedVisibility(department != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    department?.let { chosen -> SubcategoryList(go, chosen.slug) }
                }
            }
        }
        // The refurbished section, a shop of its own, under the departments — drawn only while it holds something.
        if (app.home.refurbishedSummary.total > 0) {
            item(key = "refurbished") {
                com.netlet.marketplace.ui.components.RefurbishedEntry(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp)) { go.refurbished() }
            }
        }
    }
    LaunchedEffect(open) {
        val index = rows.indexOfFirst { row -> row.any { it.slug == open } }
        // The press brings the opened department's row up under the search, so its list unfolds into view.
        if (index >= 0) list.animateScrollToItem(2 + index * 2)
    }
}

@Composable
private fun SubcategoryList(go: Go, slug: String) {
    val app = LocalApp.current
    val department = app.reference.department(slug) ?: return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp)).background(Color.F1F3F6).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (sub in department.subcategories) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go.department(slug, sub.slug) }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface), contentAlignment = Alignment.Center) {
                    assetBitmap(app.reference.subcategoryArt(slug, sub.slug))?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                }
                Spacer(Modifier.width(12.dp))
                Text(sub.name(app.language), style = inter(15.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
            }
        }
        Text(
            app.t("home.viewAll"),
            style = inter(15.sp, 600, Brand.navy),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go.department(slug) }.padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}

private object Color {
    val F1F3F6: androidx.compose.ui.graphics.Color get() = Brand.wash
}
