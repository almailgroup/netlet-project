package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.ViewedModel
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.net.MoreAccountApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.ChoiceCircle
import com.netlet.marketplace.ui.components.Chosen
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The products the shop answered for, in the order the phone holds them,
 * newest first; one the shop no longer shows is left out. A history the
 * phone holds and the shop could not read back is a failed read, never an
 * empty history (`BrowsingHistoryView.readBack`).
 */
fun historyInOrder(wanted: List<String>, found: List<Product>): List<Product> {
    val byId = found.associateBy { it.id }
    return wanted.mapNotNull { byId[it] }
}

/**
 * Browsing history, the web's `AccountHistory` and the iPhone's
 * `BrowsingHistoryView`: the products this phone opened, newest first, read
 * back by id so each carries today's price and photo. One comes off by its
 * own cross, after a question; several, or all of them, by the circles and
 * Delete (n), and every one chosen is clearing the history, which the
 * question says.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val wanted = app.viewed.ids
    var state by remember { mutableStateOf<LoadState<List<Product>>>(LoadState.Loading) }
    var chosen by remember { mutableStateOf<Set<String>>(emptySet()) }
    var asking by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Product?>(null) }
    suspend fun load() {
        val asked = app.viewed.ids
        if (asked.isEmpty()) { state = LoadState.Loaded(emptyList()); return }
        state = try {
            LoadState.Loaded(historyInOrder(asked, app.client.call(MoreAccountApi.productsByIds, MoreAccountApi.Ids(asked, app.language.code))))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) return else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(app.language) { load() }
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTop(app.t("history.title"), go, app.t("history.intro", "days" to ViewedModel.DAYS))
        when (val current = state) {
            is LoadState.Loaded -> {
                // What the phone still holds: a product taken off here goes at once.
                val products = current.data.filter { it.id in wanted }
                if (products.isEmpty()) {
                    Text(app.t("history.empty"), style = inter(15.sp, 400, Brand.muted), modifier = Card.padding(vertical = 20.dp))
                } else {
                    val picked = products.filter { it.id in chosen }
                    val all = picked.size == products.size
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        ChoiceCircle(
                            state = when { picked.isEmpty() -> Chosen.NONE; all -> Chosen.ALL; else -> Chosen.SOME },
                            label = app.t("select.all"),
                            word = app.t("cart.chooseAll"),
                        ) { yes -> chosen = if (yes) products.map { it.id }.toSet() else emptySet() }
                        if (picked.isNotEmpty()) OutlineButton(app.t("history.deleteChosen", "count" to picked.size)) { asking = true }
                    }
                    Column(Card) {
                        products.forEachIndexed { index, product ->
                            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                            HistoryRow(
                                product = product,
                                chosen = product.id in chosen,
                                onChoose = { yes -> chosen = if (yes) chosen + product.id else chosen - product.id },
                                onRemove = { removing = product },
                                onOpen = { go.product(product.handle) },
                            )
                        }
                    }
                    if (asking) AlertDialog(
                        onDismissRequest = { asking = false },
                        title = { Text(app.t(if (all) "history.clearAsk" else "history.deleteAsk"), style = inter(18.sp, 700, Brand.ink)) },
                        text = { Text(app.t(if (all) "history.clearBody" else "history.deleteBody"), style = inter(15.sp, 400, Brand.body)) },
                        confirmButton = {
                            TextButton({
                                asking = false
                                if (all) app.viewed.clear() else app.viewed.forget(picked.map { it.id })
                                app.toast(app.t(if (all) "history.cleared" else "history.removed"))
                                chosen = emptySet()
                            }) {
                                Text(if (all) app.t("history.clearAll") else app.t("history.deleteChosen", "count" to picked.size), style = inter(15.sp, 600, Brand.danger))
                            }
                        },
                        dismissButton = { TextButton({ asking = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
                        containerColor = Brand.surface,
                    )
                }
            }
            is LoadState.Failed -> LoadFailed(current.error, title = app.t("history.loadFailed")) { scope.launch { load() } }
            else -> Skeleton(Modifier.fillMaxWidth().height(240.dp))
        }
    }
    removing?.let { product ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(app.t("remove.historyTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("remove.historyBody", "name" to "⁨${product.title}⁩"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    app.viewed.forget(listOf(product.id))
                    chosen = chosen - product.id
                    app.toast(app.t("history.removed"))
                }) { Text(app.t("remove.confirm"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** One product: its circle, photo, name and price (the product's link), and its own cross. */
@Composable
private fun HistoryRow(product: Product, chosen: Boolean, onChoose: (Boolean) -> Unit, onRemove: () -> Unit, onOpen: () -> Unit) {
    val app = LocalApp.current
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceCircle(if (chosen) Chosen.ALL else Chosen.NONE, app.t("select.item", "name" to product.title)) { onChoose(it) }
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RemotePhoto(product.images.firstOrNull()?.url, null, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(product.title, style = inter(14.sp, 700, Brand.navy), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(app.price(product.priceRange.min), style = inter(13.sp, 400, Brand.muted))
            }
        }
        TextButton(onRemove, Modifier.semantics { contentDescription = app.t("history.remove", "name" to product.title) }) {
            Text("✕", style = inter(16.sp, 600, Brand.muted))
        }
    }
}
