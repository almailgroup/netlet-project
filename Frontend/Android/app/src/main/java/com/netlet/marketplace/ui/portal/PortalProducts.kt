@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.BulkResult
import com.netlet.marketplace.model.PortalCategory
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.model.SellerProductPage
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.pausedWords
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/** The statuses the list narrows by, in the web's order. */
private val STATUSES = listOf("all", "draft", "pending_review", "published", "archived")

/** The bulk actions the app offers so far, each a single-product operation run on every one chosen. */
private val BULK = listOf("publish", "archive", "draft", "reprice", "restock")

/**
 * The portal's products — the web's `/admin/products` and the iPhone's
 * `PortalProductsView`: the store's whole shelf with the status a shopper
 * never sees, searched and narrowed on the server (a filter over the rows
 * already fetched searches one page), and many at once published, archived,
 * drafted, repriced or restocked through the single-product operation, so
 * every guard still applies and the answer names each one refused and why.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalProducts(go: Go, start: PortalPage.Products) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val arabic = app.language.isRightToLeft
    var search by rememberOwnState("PortalProducts.search") { start.query.orEmpty() }
    var status by rememberOwnState("PortalProducts.status") { "all" }
    var department by rememberOwnState<Int?>("PortalProducts.department") { null }
    var stock by rememberOwnState<String?>("PortalProducts.stock") { null }
    var sort by rememberOwnState<String?>("PortalProducts.sort") { null }
    var page by rememberOwnState("PortalProducts.page") { 1 }
    var categories by rememberOwnState<List<PortalCategory>>("PortalProducts.categories") { emptyList() }
    val stateAnswer = rememberOwn("PortalProducts.state") { Answer<SellerProductPage>() }
    var state by stateAnswer
    var selecting by rememberOwnState("PortalProducts.selecting") { false }
    var chosen by rememberOwnState("PortalProducts.chosen") { setOf<Int>() }
    var asking by remember { mutableStateOf<String?>(null) }
    var refused by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val own = app.seller?.ownVendor
    val mayBulk = app.sellerCan("product.edit")
    val words by pausedWords(search) { page = 1 }
    suspend fun load() {
        val term = words
        stateAnswer.ask(listOf(words, status, department, stock, sort, page, app.language)) {
                app.client.call(
                    PortalApi.products,
                    PortalApi.ProductList(
                        vendorId = start.vendorId ?: own, page = page, pageSize = 30, query = term.ifEmpty { null },
                        status = status.takeIf { it != "all" }, categoryId = department, stock = stock, sort = sort,
                    ),
                )
        }
    }
    LaunchedEffect(Unit) { categories = runCatching { app.client.call(PortalApi.categories) }.getOrDefault(categories) }
    LaunchedEffect(status, department, stock, sort, page, app.language, words) { load() }
    PortalFrame(go, app.t("admin.products"), null) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // A new product goes into the store an administrator came from.
                if (app.sellerCan("product.create", app.seller?.ownVendor)) {
                    com.netlet.marketplace.ui.components.NavyButton(app.t("admin.newProduct")) {
                        go.portal(start.vendorId?.let { "/admin/products/new?vendor=$it" } ?: "/admin/products/new")
                    }
                }
                LabeledField(label = app.t("admin.searchProducts"), value = search, onChange = { search = it })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    STATUSES.forEach { option ->
                        Chip(app.t(if (option == "all") "admin.statusAll" else "status.$option"), status == option) { status = option; page = 1 }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuChoice(
                        shown = department?.let { id -> categories.firstOrNull { it.id == id }?.let { if (arabic) it.nameAr ?: it.name else it.name } } ?: app.t("nav.allDepartments"),
                        label = app.t("admin.filterDepartment"),
                        options = listOf<Pair<Int?, String>>(null to app.t("nav.allDepartments")) + categories.map { it.id to (if (arabic) it.nameAr ?: it.name else it.name) },
                        modifier = Modifier.weight(1f),
                    ) { department = it; page = 1 }
                    MenuChoice(
                        shown = app.t(when (stock) { "out" -> "admin.stockOut"; "low" -> "admin.stockLow"; else -> "admin.stockAny" }),
                        label = app.t("admin.filterStock"),
                        options = listOf(null to app.t("admin.stockAny"), "low" to app.t("admin.stockLow"), "out" to app.t("admin.stockOut")),
                        modifier = Modifier.weight(1f),
                    ) { stock = it; page = 1 }
                }
                val sorts = SORTS
                MenuChoice(
                    shown = app.t("admin.productSort.${sort ?: sorts.first()}"),
                    label = app.t("admin.productSort"),
                    options = sorts.mapIndexed { index, option -> (if (index == 0) null else option) to app.t("admin.productSort.$option") },
                    modifier = Modifier.fillMaxWidth(),
                ) { sort = it; page = 1 }
            }
        }
        val loaded = (state as? LoadState.Loaded)?.data
        if (mayBulk && loaded?.rows?.isNotEmpty() == true) item {
            Text(
                app.t(if (selecting) "admin.bulkClear" else "admin.bulkActions"),
                style = inter(14.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { selecting = !selecting; if (!selecting) chosen = emptySet() }
                    .semantics { role = Role.Button }.padding(vertical = 8.dp, horizontal = 4.dp),
            )
        }
        if (selecting && chosen.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t("admin.selectedCount", "count" to chosen.size), style = inter(14.sp, 700, Brand.ink))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BULK.forEach { action -> OutlineButton(app.t(bulkWord(action))) { asking = action } }
                }
            }
        }
        if (refused.isNotEmpty()) item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.warningWash).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(app.t("admin.bulkRefusedTitle", "count" to refused.size), style = inter(14.sp, 700, Brand.ink))
                refused.forEach { (title, reason) -> Text("⁨$title⁩: $reason", style = inter(13.sp, 400, Brand.body)) }
                Text(
                    app.t("admin.bulkClear"), style = inter(13.sp, 600, Brand.navy),
                    modifier = Modifier.clickable { refused = emptyList() }.semantics { role = Role.Button }.padding(vertical = 6.dp),
                )
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val list = current.data
                if (list.rows.isEmpty()) item {
                    val bare = search.isBlank() && status == "all" && department == null && stock == null
                    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.t(if (bare) "admin.noProducts" else "admin.noMatches"), style = inter(15.sp, 700, Brand.ink))
                        if (bare) Text(app.t("admin.noProductsNote"), style = inter(13.sp, 400, Brand.body))
                    }
                } else {
                    item {
                        val words = when (list.total) { 0 -> app.t("browse.countNone"); 1 -> app.t("browse.countOne"); else -> app.t("browse.countMany", "count" to list.total) }
                        Text(words, style = inter(13.sp, 400, Brand.muted))
                    }
                    items(list.rows, key = { it.id }) { row ->
                        ProductRow(row, selecting, row.id in chosen, arabic, showStore = app.seller?.kind == "admin", open = { go.portal("/admin/products/${row.id}") }) {
                            chosen = if (row.id in chosen) chosen - row.id else chosen + row.id
                        }
                    }
                    item { Pager(list.page, list.pageSize, list.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(80.dp)) }
        }
    }
    asking?.let { action ->
        BulkQuestion(action, chosen.size, onCancel = { asking = null }) { percent, amount ->
            asking = null
            scope.launch {
                try {
                    val ids = chosen.toList()
                    val result: BulkResult = app.client.call(PortalApi.bulk, PortalApi.Bulk(ids, action, percent, amount))
                    val titles = (state as? LoadState.Loaded)?.data?.rows.orEmpty().associate { it.id to it.shownTitle(arabic) }
                    refused = result.refused.map { entry ->
                        (titles[entry.id] ?: "#${entry.id}") to (app.t(entry.reason).takeIf { it != entry.reason } ?: app.t("admin.bulkRefused"))
                    }
                    if (result.done > 0) app.toast(app.t("admin.bulkDone", "count" to result.done))
                    chosen = result.refused.map { it.id }.filter { it in ids }.toSet()
                    load()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t(failure.asApiError().sayKey.takeIf { it != "error.serverProblem" } ?: "admin.saveFailed"))
                }
            }
        }
    }
}

/** The orders the list can be read in, the shop's own list (`PRODUCT_SORTS`), the first its default. */
private val SORTS = listOf("updated", "newest", "oldest", "name", "priceLow", "priceHigh", "stockLow")

private fun bulkWord(action: String): String = when (action) {
    "publish" -> "admin.publish"
    "archive" -> "admin.bulkArchive"
    "draft" -> "admin.bulkDraft"
    "reprice" -> "admin.bulkReprice"
    else -> "admin.bulkRestock"
}

/**
 * The question a bulk action asks before it runs: a yes for a change of
 * status, a figure for a reprice or a restock — said under its box with the
 * press when the server would refuse it (`productBulk.ts`'s bounds).
 */
@Composable
private fun BulkQuestion(action: String, count: Int, onCancel: () -> Unit, run: (Double?, Int?) -> Unit) {
    val app = LocalApp.current
    var figure by remember { mutableStateOf(if (action == "reprice") "10" else if (action == "restock") "1" else "") }
    var tried by remember { mutableStateOf(false) }
    val reprice = action == "reprice"
    val restock = action == "restock"
    val percent = figure.replace('−', '-').replace('٫', '.').toDoubleOrNull()
    val amount = figure.filter { it.isDigit() }.toIntOrNull()
    val problem = when {
        reprice && (percent == null || percent == 0.0 || percent < -90 || percent > 1000) -> app.t("admin.bulkPercentInvalid")
        restock && (amount == null || amount < 1 || amount > 100_000) -> app.t("admin.bulkRestockInvalid")
        else -> null
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                app.t(when (action) {
                    "publish" -> "admin.bulkPublishTitle"
                    "archive" -> "admin.bulkArchiveTitle"
                    "draft" -> "admin.bulkDraftTitle"
                    "reprice" -> "admin.bulkRepriceTitle"
                    else -> "admin.bulkRestockTitle"
                }, "count" to count),
                style = inter(18.sp, 700, Brand.ink),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(app.t(if (reprice) "admin.bulkRepriceBody" else if (restock) "admin.bulkRestockBody" else "admin.bulkStatusBody"), style = inter(15.sp, 400, Brand.body))
                if (reprice || restock) {
                    // A plain box: a field inside a dialog is the one shape the screen tests cannot settle.
                    androidx.compose.foundation.text.BasicTextField(
                        value = figure,
                        onValueChange = { figure = it.take(8) },
                        textStyle = inter(16.sp, 600, Brand.ink),
                        keyboardOptions = KeyboardOptions(keyboardType = if (restock) KeyboardType.Number else KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint)
                            .semantics { contentDescription = app.t(if (reprice) "admin.bulkPercent" else "admin.bulkAmount") }
                            .padding(12.dp),
                    )
                    Text(app.t(if (reprice) "admin.bulkPercent" else "admin.bulkAmount"), style = inter(12.sp, 500, Brand.muted))
                    if (tried && problem != null) Text(problem, style = inter(13.sp, 600, Brand.danger))
                }
            }
        },
        confirmButton = {
            TextButton({
                tried = true
                if (problem == null) run(if (reprice) percent else null, if (restock) amount else null)
            }) { Text(app.t(if (reprice || restock) "admin.bulkApply" else bulkWord(action)), style = inter(15.sp, 600, Brand.navy)) }
        },
        dismissButton = { TextButton(onCancel) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
        containerColor = Brand.surface,
    )
}

@Composable
private fun ProductRow(row: SellerProduct, selecting: Boolean, ticked: Boolean, arabic: Boolean, showStore: Boolean, open: () -> Unit, toggle: () -> Unit) {
    val app = LocalApp.current
    Row(
        // A press on the row opens its editor; while choosing several, it chooses this one.
        PortalCard.clickable { if (selecting) toggle() else open() }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selecting) {
            Box(
                Modifier.size(44.dp).clickable(onClick = toggle).semantics { role = Role.Checkbox; selected = ticked; contentDescription = app.t("admin.selectProduct", "title" to row.title) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (ticked) Brand.navyFill else Brand.surface)
                        .border(2.dp, if (ticked) Brand.navy else Brand.line, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) { if (ticked) Text("✓", style = inter(13.sp, 700, Color.White)) }
            }
        }
        RemotePhoto(row.cover, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("⁨${row.shownTitle(arabic)}⁩", style = inter(14.sp, 600, Brand.ink), maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(app.t("status.${row.status}"), statusTone(row.status))
                Text(row.cheapest?.let { app.money(it) } ?: "—", style = inter(12.sp, 600, Brand.navy))
                Text(
                    if (row.stock == 0) app.t("admin.outOfStock") else "${app.t("admin.columnStock")}: ${row.stock}",
                    style = inter(12.sp, if (row.stock == 0) 600 else 400, if (row.stock == 0) Brand.danger else Brand.muted),
                )
            }
            val place = listOfNotNull(if (showStore) row.vendorName else null, row.categoryName?.let { departmentName(it, app) })
            if (place.isNotEmpty()) Text(place.joinToString(" · "), style = inter(12.sp, 400, Brand.muted), maxLines = 1)
            row.reviewNote?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(12.sp, 400, Brand.danger), maxLines = 2) }
        }
    }
}

/** A department in the page's language, by its English name as the server sends it. */
private fun departmentName(name: String, app: com.netlet.marketplace.app.AppModel): String =
    app.reference.departmentNamed(name)?.let { app.t(it.label) } ?: name

internal fun statusTone(status: String): String = when (status) {
    "published" -> "good"
    "pending_review" -> "navy"
    "archived" -> "neutral"
    else -> "warning"
}

/** A choice from a short list: what is chosen, and the list a press opens. */
@Composable
internal fun <T> MenuChoice(shown: String, label: String, options: List<Pair<T, String>>, modifier: Modifier = Modifier, choose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(12.dp))
                .clickable { open = true }.semantics { role = Role.Button; contentDescription = "$label: $shown" }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown, style = inter(14.sp, 500, Brand.ink), maxLines = 1, modifier = Modifier.weight(1f))
            Text("▾", style = inter(13.sp, 500, Brand.muted))
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Brand.surface) {
            options.forEach { (value, word) ->
                DropdownMenuItem(text = { Text(word, style = inter(15.sp, 500, Brand.ink)) }, onClick = { open = false; choose(value) })
            }
        }
    }
}
