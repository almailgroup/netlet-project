@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.LowStockPage
import com.netlet.marketplace.model.LowStockRow
import com.netlet.marketplace.model.ShelfHealth
import com.netlet.marketplace.model.ShelfState
import com.netlet.marketplace.model.StockMove
import com.netlet.marketplace.model.StockRules
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** A shelf state's look: the plate under its word and the word's ink, always beside the word itself. */
private fun shelfTone(state: ShelfState): Pair<Color, Color> = when (state) {
    ShelfState.OUT -> Color(0xFFFBE9E7) to Brand.danger
    ShelfState.LOW -> Color(0xFFFFF4DB) to Color(0xFF6E4400)
    ShelfState.PREORDER -> Brand.tint to Brand.navy
    ShelfState.HEALTHY -> Brand.successFill to Brand.success
}

/**
 * The stock page — the web's `/admin/stock` and the iPhone's
 * `PortalStockView`: the shelf's four states counted, what has run out or is
 * running low (narrowed by state and words on the server), each with its pace,
 * its reorder point set where it stands and a delivery received where it
 * stands, and every recent movement with its reason. Kept current while open.
 */
@Composable
fun PortalStock(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(1) }
    var shelfState by remember { mutableStateOf<ShelfState?>(null) }
    var query by remember { mutableStateOf("") }
    var low by remember { mutableStateOf<LoadState<LowStockPage>>(LoadState.Loading) }
    var health by remember { mutableStateOf<ShelfHealth?>(null) }
    var moves by remember { mutableStateOf<List<StockMove>?>(null) }
    var heard by remember { mutableStateOf<String?>(null) }
    val mayMove = app.sellerCan("stock.adjust")
    suspend fun load() {
        health = runCatching { app.client.call(PortalApi.stockHealth) }.getOrNull() ?: health
        moves = runCatching { app.client.call(PortalApi.stockHistory, PortalApi.Limit(30)) }.getOrNull() ?: moves ?: emptyList()
        low = try {
            val term = query.trim()
            LoadState.Loaded(app.client.call(PortalApi.lowStock, PortalApi.LowStockQuery(page = page, state = shelfState?.key, query = term.ifEmpty { null }))).also {
                heard = LocalTime.now(ZoneOffset.ofHours(3)).format(DateTimeFormatter.ofPattern("HH:mm"))
            }
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (low is LoadState.Loaded) low else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(page, shelfState, app.language) { load() }
    LaunchedEffect(query) {
        delay(300)
        if (page != 1) page = 1 else load()
    }
    // Kept current while the page is open.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            load()
        }
    }
    PortalFrame(go, app.t("admin.stockTitle"), app.t("admin.stockIntro")) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(heard?.let { app.t("stock.updated", "time" to "⁦$it⁩") } ?: "", style = inter(12.sp, 400, Brand.muted), modifier = Modifier.weight(1f))
                OutlineButton(app.t("stock.refresh")) { scope.launch { load() } }
            }
        }
        health?.let { shelf ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(ShelfState.OUT, ShelfState.PREORDER, ShelfState.LOW, ShelfState.HEALTHY).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { state -> StateTile(state, shelf.count(state), Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t("admin.lowStockTitle"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                Text(app.t("admin.lowStockNote"), style = inter(13.sp, 400, Brand.body))
                LabeledField(label = app.t("stock.searchLabel"), value = query, onChange = { query = it })
                // What the box finds, said under it rather than as a placeholder a phone's width would cut.
                Text(app.t(if (app.seller?.kind == "admin") "stock.searchHintNetlet" else "stock.searchHint"), style = inter(12.sp, 400, Brand.muted))
                val counts = (low as? LoadState.Loaded)?.data?.counts
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(app.t("stock.filterAll") + (counts?.let { " ${it.all}" } ?: ""), shelfState == null) { shelfState = null; page = 1 }
                    ShelfState.attention.forEach { option ->
                        Chip(app.t(option.label) + (counts?.let { " ${it.count(option)}" } ?: ""), shelfState == option) { shelfState = option; page = 1 }
                    }
                }
            }
        }
        when (val current = low) {
            is LoadState.Loaded -> {
                val list = current.data
                if (list.rows.isEmpty()) item {
                    val narrowed = shelfState != null || query.isNotBlank()
                    Column(PortalCard.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (narrowed) "stock.nothingMatches" else "admin.nothingLow"), style = inter(15.sp, 500, Brand.body), textAlign = TextAlign.Center)
                        if (narrowed) OutlineButton(app.t("stock.showAll")) { shelfState = null; query = ""; page = 1 }
                    }
                } else {
                    items(list.rows, key = { it.variantId }) { row -> LowRow(row, mayMove, go) { scope.launch { load() } } }
                    item { Pager(list.page, list.pageSize, list.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(150.dp)) }
        }
        item { Text(app.t("admin.recentMovements"), style = inter(16.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) }
        moves?.let { list ->
            item {
                if (list.isEmpty()) {
                    Text(app.t("admin.noMovements"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(16.dp))
                } else {
                    Column(PortalCard) {
                        list.forEachIndexed { index, move ->
                            if (index > 0) HorizontalDivider(color = Brand.cardLine)
                            MoveRow(move)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StateTile(state: ShelfState, count: Int, modifier: Modifier) {
    val app = LocalApp.current
    val (plate, ink) = shelfTone(state)
    Row(modifier.then(PortalCard).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(ink))
        Column {
            Text(count.toString(), style = inter(20.sp, 800, Brand.navy))
            Text(app.t(state.label), style = inter(12.sp, 600, Brand.muted), maxLines = 1)
        }
    }
}

/**
 * One shelf on the list: its photo, its state, what is left, how long it lasts
 * at its pace, the shoppers waiting for it, and — for whoever moves stock — its
 * reorder point and a delivery, each set where it stands.
 */
@Composable
private fun LowRow(row: LowStockRow, mayMove: Boolean, go: Go, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val (plate, ink) = shelfTone(row.state)
    var reorder by remember(row.variantId, row.lowStockAt) { mutableStateOf(row.lowStockAt?.toString().orEmpty()) }
    var arrived by remember(row.variantId) { mutableStateOf("") }
    var receiveTried by remember(row.variantId) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val parsed = reorder.toIntOrNull()
    val reorderValid = reorder.isEmpty() || (parsed != null && parsed in 0..StockRules.MAX_REORDER_POINT)
    val amount = arrived.toIntOrNull() ?: 0
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RemotePhoto(row.photoUrl, null, Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)))
            Text("⁨${row.productTitle}⁩", style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Text(app.t(row.state.label), style = inter(12.sp, 600, ink), modifier = Modifier.clip(RoundedCornerShape(50)).background(plate).padding(horizontal = 9.dp, vertical = 4.dp))
        }
        Text(
            listOfNotNull(row.variantTitle.takeIf { it != "Default" }?.let { "⁨$it⁩" }, app.t("admin.remaining", "count" to maxOf(0, row.stock)), row.vendorName?.let { "⁨$it⁩" })
                .joinToString(" · "),
            style = inter(13.sp, 400, Brand.muted),
        )
        row.lowStockAt?.let { at ->
            // How much of the reorder point is left: full at twice the point, empty at none.
            val share = (row.stock.toFloat() / maxOf(1, at * 2)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFFE6E9EF))) {
                Box(Modifier.fillMaxWidth(maxOf(0.02f, share)).height(6.dp).clip(RoundedCornerShape(50)).background(ink))
            }
        }
        val days = row.daysOfCover
        Text(
            days?.let { app.t("stock.daysLeft", "count" to maxOf(1, it)) } ?: app.t("stock.noPace"),
            style = inter(13.sp, if (days != null && days < 7) 600 else 400, if (days == null) Brand.muted else if (days < 7) Color(0xFF6E4400) else Brand.navy),
        )
        // Shoppers asked to hear when it is back: a reason to reorder sooner.
        if (row.waiting > 0) Text(app.t("admin.waitingForRestock", "count" to row.waiting), style = inter(13.sp, 600, Brand.navy))
        if (mayMove) {
            HorizontalDivider(color = Brand.cardLine)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("stock.reorderPoint"), style = inter(12.sp, 600, Brand.navy))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberBox(reorder, app.t("stock.reorderFor", "name" to row.name)) { reorder = it }
                    OutlineButton(app.t("stock.setReorder"), enabled = !busy) {
                        if (!reorderValid) return@OutlineButton
                        busy = true
                        scope.launch {
                            try {
                                val level = if (reorder.isEmpty()) null else parsed
                                app.client.call(PortalApi.setReorderPoint, PortalApi.reorderInput(row.variantId, level))
                                app.toast(app.t(if (level == null) "stock.reorderCleared" else "stock.reorderSaved"))
                                changed()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey.takeIf { it != "error.serverProblem" } ?: "admin.badReorderPoint"))
                            } finally { busy = false }
                        }
                    }
                }
                val suggested = row.suggestedReorderAt
                if (suggested != null && suggested != row.lowStockAt) {
                    Text(
                        app.t("stock.suggested", "count" to suggested), style = inter(12.sp, 600, Brand.navy),
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { reorder = suggested.toString() }.semantics { role = Role.Button }.padding(vertical = 4.dp),
                    )
                } else Text(app.t("stock.reorderHint"), style = inter(12.sp, 400, Brand.muted))
                if (!reorderValid) Text(app.t("admin.badReorderPoint"), style = inter(12.sp, 600, Brand.danger))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("stock.arrived"), style = inter(12.sp, 600, Brand.navy))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberBox(arrived, app.t("stock.receiveFor", "name" to row.name), placeholder = "0") { arrived = it }
                    OutlineButton(app.t("stock.receive"), enabled = !busy) {
                        if (amount !in 1..1_000_000) { receiveTried = true; return@OutlineButton }
                        busy = true
                        scope.launch {
                            try {
                                val now = app.client.call(PortalApi.adjustStock, PortalApi.StockChange(row.variantId, amount, "received"))
                                app.toast(app.t("stock.receivedNow", "count" to now))
                                arrived = ""; receiveTried = false
                                changed()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey))
                            } finally { busy = false }
                        }
                    }
                }
                if (receiveTried && amount !in 1..1_000_000) Text(app.t("stock.receiveNeedCount"), style = inter(12.sp, 600, Brand.danger))
            }
        } else {
            Text(row.lowStockAt?.let { app.t("admin.reorderAt", "count" to it) } ?: app.t("admin.noThreshold"), style = inter(13.sp, 400, Brand.muted))
        }
    }
}

/** A short number box: digits alone, an Arabic keyboard's read as digits. */
@Composable
internal fun NumberBox(value: String, label: String, placeholder: String = "", onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = { typed -> onChange(typed.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.filter { it.isDigit() }.joinToString("").take(7)) },
        textStyle = inter(15.sp, 600, Brand.ink).copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.width(72.dp).height(40.dp).clip(RoundedCornerShape(10.dp)).background(PortalGround)
            .border(1.dp, Brand.line, RoundedCornerShape(10.dp)).semantics { contentDescription = label }.padding(horizontal = 8.dp, vertical = 10.dp),
        decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { if (value.isEmpty()) Text(placeholder, style = inter(15.sp, 400, Brand.muted)); inner() } },
    )
}

@Composable
private fun MoveRow(move: StockMove) {
    val app = LocalApp.current
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RemotePhoto(move.photoUrl, null, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
            Text("⁨${move.productTitle}⁩", style = inter(14.sp, 600, Brand.navy), maxLines = 2, modifier = Modifier.weight(1f))
            Text(latin(if (move.delta > 0) "+${move.delta}" else "${move.delta}"), style = inter(15.sp, 700, if (move.delta > 0) Brand.success else Brand.danger))
        }
        val who = if (move.actorEmail != null) app.t("admin.movedBy", "name" to "⁨${move.actorName ?: move.actorEmail}⁩") else app.t("admin.movedBySystem")
        Text(
            listOf(StockMove.reasonKey(move.reason)?.let { app.t(it) } ?: move.reason, who, com.netlet.marketplace.ui.account.shopDate(move.createdAt, app.language)).joinToString(" · "),
            style = inter(12.sp, 400, Brand.muted),
        )
        Text("${app.t("admin.columnAfter")}: ${move.resulting}", style = inter(12.sp, 400, Brand.muted))
    }
}
