package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.ReviewFlag
import com.netlet.marketplace.model.SellerProduct
import com.netlet.marketplace.model.SellerProductPage
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.net.ListingReviewApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The review queue — the web's `/admin/review` and the iPhone's
 * `PortalReviewView`: listings a store asked to publish that need a person.
 * Each carries what the shop's checks found in it, and a model's opinion
 * when one is asked for, one listing at a time since it costs money.
 * Sending one back needs a note, because the seller reads it.
 */
@Composable
fun PortalReview(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val arabic = app.language.isRightToLeft
    val admin = app.seller?.kind == "admin"
    var page by remember { mutableStateOf(1) }
    var search by remember { mutableStateOf("") }
    var store by remember { mutableStateOf<Int?>(null) }
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var state by remember { mutableStateOf<LoadState<SellerProductPage>>(LoadState.Loading) }
    var flags by remember { mutableStateOf<Map<Int, List<ReviewFlag>>>(emptyMap()) }
    var modelOn by remember { mutableStateOf(false) }
    suspend fun load() {
        val words = search.trim()
        state = try {
            val answer = app.client.call(PortalApi.products, PortalApi.ProductList(vendorId = store, page = page, query = words.ifEmpty { null }, status = "pending_review"))
            val ids = answer.rows.map { it.id }
            if (ids.isNotEmpty()) {
                runCatching { app.client.call(ListingReviewApi.flags, ListingReviewApi.Ids(ids)) }.getOrNull()?.let { found ->
                    flags = found.associate { it.productId to it.flags }
                }
            }
            modelOn = runCatching { app.client.call(ListingReviewApi.modelAvailable).available }.getOrDefault(false)
            LoadState.Loaded(answer)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(admin) {
        if (admin && stores.isEmpty()) stores = runCatching { app.client.call(PortalApi.storeList, PortalApi.StoreQuery(pageSize = 200)).rows }.getOrDefault(emptyList())
    }
    LaunchedEffect(page, store, app.language) { load() }
    LaunchedEffect(search) {
        // The first load is at once (above); a search waits for typing to pause, and starts again at the first page.
        delay(300)
        if (page != 1) page = 1 else load()
    }
    val narrowed = search.isNotBlank() || store != null
    PortalFrame(go, app.t("admin.review"), app.t("admin.reviewIntro")) {
        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LabeledField(label = app.t("admin.searchProducts"), value = search, onChange = { search = it })
                if (admin && stores.size > 1) {
                    val named = listOf<Pair<Int?, String>>(null to app.t("admin.statusAllStores")) +
                        stores.map { it.id to (if (arabic) it.nameAr?.takeIf(String::isNotBlank) ?: it.name else it.name) }
                    MenuChoice(named.firstOrNull { it.first == store }?.second ?: app.t("admin.statusAllStores"), app.t("admin.filterStore"), named) {
                        store = it
                        page = 1
                    }
                }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val list = current.data
                if (list.total > 0) item(key = "waiting") {
                    Row { StatusPill(app.t("admin.reviewWaiting", "count" to list.total), "warning") }
                }
                if (list.rows.isEmpty()) item(key = "empty") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(app.t(if (narrowed) "admin.reviewNoMatch" else "admin.nothingToReview"), style = inter(15.sp, 500, Brand.body))
                        if (narrowed) OutlineButton(app.t("admin.reviewShowAll")) {
                            search = ""
                            store = null
                        }
                    }
                } else {
                    items(list.rows, key = { it.id }) { row ->
                        ReviewCard(row, flags[row.id].orEmpty(), modelOn, go) { scope.launch { load() } }
                    }
                    item(key = "pager") { Pager(list.page, list.pageSize, list.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(180.dp)) }
        }
        // Catalogues stores put under their products, waiting on NetLet; drawn only while something waits.
        if (app.sellerCan("product.review")) item(key = "catalogues") { CataloguesWaitingSection(round = 0) }
    }
}

/** One listing: its photo, name and summary, what the checks found, a model's reading on request, and the decision. */
@Composable
private fun ReviewCard(row: SellerProduct, flags: List<ReviewFlag>, modelOn: Boolean, go: Go, decided: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var note by remember(row.id) { mutableStateOf("") }
    var unsaid by remember(row.id) { mutableStateOf(false) }
    var busy by remember(row.id) { mutableStateOf(false) }
    var asking by remember(row.id) { mutableStateOf(false) }
    var asked by remember(row.id) { mutableStateOf(false) }
    var extra by remember(row.id) { mutableStateOf<ReviewFlag?>(null) }
    fun decide(approve: Boolean) {
        busy = true
        scope.launch {
            try {
                app.client.call(ListingReviewApi.decide, ListingReviewApi.Decision(row.id, approve, note.trim().ifEmpty { null }))
                app.toast(app.t("admin.saved"))
                decided()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally {
                busy = false
            }
        }
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            RemotePhoto(row.cover, null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(PortalGround))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "⁨${row.shownTitle(app.language.isRightToLeft)}⁩", style = inter(15.sp, 700, Brand.navy),
                    modifier = Modifier.clickable { go.portal("/admin/products/${row.id}") },
                )
                Text(
                    listOfNotNull(
                        row.vendorName?.let { "⁨$it⁩" },
                        if (row.variants.size == 1) app.t("admin.variantOne") else app.t("admin.variantCount", "count" to row.variants.size),
                        row.cheapest?.let { app.money(it) },
                        row.updatedAt?.let { shopDate(it, app.language) },
                    ).joinToString(" · "),
                    style = inter(12.sp, 400, Brand.muted),
                )
            }
        }
        val all = flags + listOfNotNull(extra)
        Column(Modifier.semantics { contentDescription = app.t("admin.reviewFindings") }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (all.isEmpty()) {
                Text("✓ " + app.t("admin.flagsNone"), style = inter(13.sp, 600, Brand.success))
            } else {
                all.forEach { flag ->
                    val colour = if (flag.serious) Brand.danger else Brand.ink
                    Text(
                        (if (flag.serious) "⚠ " else "• ") + app.t(flag.label) + (flag.detail?.let { " · ⁨$it⁩" } ?: ""),
                        style = inter(13.sp, if (flag.serious) 600 else 400, colour),
                    )
                }
            }
            // A model is asked only when somebody presses, and the button is absent while none can be asked.
            if (modelOn) {
                OutlineButton(app.t(if (asked) "admin.flagModelAsked" else "admin.flagModelAsk"), enabled = !asking && !asked) {
                    asking = true
                    scope.launch {
                        try {
                            val answer = app.client.call(ListingReviewApi.modelFlag, ListingReviewApi.Id(row.id))
                            asked = true
                            extra = answer.flag
                            if (answer.flag == null) app.toast(app.t("admin.flagModelNothing"))
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally {
                            asking = false
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Brand.cardLine)
        LabeledField(
            label = app.t("admin.reviewNote"), value = note, onChange = { note = it.take(2000) },
            problem = if (unsaid && note.isBlank()) app.t("admin.reviewNeedNote") else null,
        )
        Text(app.t("admin.reviewNoteHint"), style = inter(12.sp, 400, Brand.muted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Pressable always: sending one back with no note says so under the box.
            OutlineButton(app.t("admin.reject"), enabled = !busy) {
                if (note.isBlank()) {
                    unsaid = true
                    return@OutlineButton
                }
                decide(approve = false)
            }
            Spacer(Modifier.weight(1f))
            NavyButton(app.t("admin.approve"), enabled = !busy) { decide(approve = true) }
        }
    }
}
