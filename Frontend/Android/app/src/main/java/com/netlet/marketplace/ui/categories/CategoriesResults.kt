package com.netlet.marketplace.ui.categories

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.StoreCard
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.PageSearchMissed
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.store.StoreMark
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter

/**
 * What the Categories page's own search finds — the iPhone's
 * `CategoriesResults`: the departments by name, the subcategories by name and
 * the words their products are called by (each saying which department it is
 * in, with its count), and the stores by either name. A department opens the
 * page on it; a subcategory and a store open their pages.
 */
@Composable
fun CategoriesResults(term: String, stores: List<StoreCard>?, subCounts: Map<String, Map<String, Int>>?, go: Go, chooseDepartment: (String) -> Unit) {
    val app = LocalApp.current
    val departments = app.reference.shopDepartments
    val foundDepartments = departments.filter { app.reference.search.textsMatch(listOf(it.name, it.nameAr, app.t(it.label)), term) }
    val foundSubs = departments.flatMap { department ->
        department.subcategories.filter { app.reference.search.textsMatch(listOf(it.name, it.nameAr) + it.words, term) }.map { department to it }
    }
    val foundStores = stores.orEmpty().filter { app.reference.search.textsMatch(listOf(it.name, it.otherName), term) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (foundDepartments.isNotEmpty()) {
            Section(app.t("categories.resultsDepartments")) {
                foundDepartments.forEach { department ->
                    ResultRow(
                        art = { assetBitmap(app.reference.departmentArt(department.slug))?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) } },
                        title = app.t(department.label),
                        note = app.home.counts?.let { countWords(app, it[department.slug] ?: 0) },
                    ) { chooseDepartment(department.slug) }
                }
            }
        }
        if (foundSubs.isNotEmpty()) {
            Section(app.t("categories.subcategories")) {
                foundSubs.forEach { (department, sub) ->
                    val within = app.t("search.within", "place" to app.t(department.label))
                    val count = subCounts?.get(department.slug)?.get(sub.slug)
                    ResultRow(
                        art = { assetBitmap(app.reference.subcategoryArt(department.slug, sub.slug))?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) } },
                        title = sub.name(app.language),
                        note = count?.let { "$within · ${countWords(app, it)}" } ?: within,
                    ) { go.department(department.slug, sub.slug) }
                }
            }
        }
        if (foundStores.isNotEmpty()) {
            Section(app.t("stores.title")) {
                foundStores.forEach { store ->
                    ResultRow(
                        art = { StoreMark(store.name, store.logoUrl) },
                        title = store.name,
                        note = countWords(app, store.products),
                        framed = false,
                    ) { go.store(store.slug) }
                }
            }
        }
        if (foundDepartments.isEmpty() && foundSubs.isEmpty() && foundStores.isEmpty() && stores != null) {
            PageSearchMissed(term.trim(), go)
        }
    }
}

private fun countWords(app: AppModel, count: Int) = when (count) {
    0 -> app.t("browse.countNone")
    1 -> app.t("browse.countOne")
    else -> app.t("browse.countMany", "count" to count)
}

@Composable
private fun Section(title: String, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = inter(15.sp, 800, Brand.navy), modifier = Modifier.semantics { heading() })
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface)
                .border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        ) { rows() }
    }
}

@Composable
private fun ResultRow(art: @Composable () -> Unit, title: String, note: String?, framed: Boolean = true, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = open)
            .semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(44.dp).then(
                if (framed) Modifier.clip(RoundedCornerShape(12.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp)) else Modifier,
            ),
            contentAlignment = Alignment.Center,
        ) { art() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = inter(15.sp, 700, Brand.navy))
            note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
        }
        ChevronGlyph(12.dp, Brand.muted)
    }
}
