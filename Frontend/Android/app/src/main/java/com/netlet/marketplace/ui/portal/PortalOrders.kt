@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.netlet.marketplace.ui.portal

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.DeskMoveResult
import com.netlet.marketplace.model.DeskOrder
import com.netlet.marketplace.model.DeskOrderDetail
import com.netlet.marketplace.model.DeskOrdersPage
import com.netlet.marketplace.model.DeskStages
import com.netlet.marketplace.model.Pin
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A reference, a SKU or a code: Latin, read left to right inside an Arabic line. */
internal fun latin(text: String) = "⁦$text⁩"

/**
 * The orders a seller has to act on — the web's `/admin/orders` and the
 * iPhone's `PortalOrdersView`. Fulfilment is per line, so each line carries
 * its own moves and the order only its payment. Where an order stands, the
 * search and the page are the server's (`sellerDesk.ts`): a store finds an
 * order by its reference, the name, a product or a SKU, and sees its own lines
 * alone; NetLet sees every order whole. Several orders move along at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalOrders(go: Go, start: PortalPage.Orders) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf(start.view ?: "all") }
    var search by remember { mutableStateOf(start.query.orEmpty()) }
    var page by remember { mutableStateOf(1) }
    var open by remember { mutableStateOf(start.open) }
    var state by remember { mutableStateOf<LoadState<DeskOrdersPage>>(LoadState.Loading) }
    var selecting by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(setOf<Int>()) }
    var moving by remember { mutableStateOf<String?>(null) }
    var refused by remember { mutableStateOf<List<DeskMoveResult.Refusal>>(emptyList()) }
    val mayMove = app.sellerCan("orders.manage")
    // Each order's risk, asked only by somebody who reads fraud watch: its signals name other accounts.
    var risk by remember { mutableStateOf<Map<Int, com.netlet.marketplace.model.OrderRisk>>(emptyMap()) }
    val readsRisk = app.sellerCan("fraud.view", null)
    LaunchedEffect(readsRisk) {
        // A high-risk order is a notice to the administrators as it is placed, and this desk is where it is looked at.
        if (readsRisk) try {
            app.client.call(com.netlet.marketplace.net.FraudApi.seen, com.netlet.marketplace.net.FraudApi.Desk("orders"))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }
    suspend fun load() {
        val term = search.trim().take(80)
        state = try {
            LoadState.Loaded(app.client.call(PortalApi.deskOrders, PortalApi.DeskPage(page = page, view = view.takeIf { it != "all" }, q = term.ifEmpty { null })))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
        val ids = (state as? LoadState.Loaded)?.data?.rows?.map { it.id }.orEmpty()
        if (readsRisk && ids.isNotEmpty()) try {
            risk = app.client.call(com.netlet.marketplace.net.FraudApi.orderRisk, com.netlet.marketplace.net.FraudApi.OrderIds(ids)).associateBy { it.orderId }
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }
    // The search waits for typing to pause; the stage and the page ask at once. Who is
    // asking can arrive after the page opens, so the page is read again once it is known.
    LaunchedEffect(view, page, app.language, readsRisk) { load() }
    LaunchedEffect(search) {
        delay(300)
        if (page != 1) page = 1 else load()
    }
    PortalFrame(go, app.t("admin.orders"), app.t("admin.ordersNote")) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LabeledField(
                    label = app.t("admin.deskSearch"), value = search, onChange = { search = it },
                    placeholder = app.t(if (app.seller?.kind == "admin") "admin.deskSearchHintNetlet" else "admin.deskSearchHint"),
                )
                val counts = (state as? LoadState.Loaded)?.data?.counts
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeskStages.views.forEach { stage ->
                        val label = app.t(DeskStages.label(stage)) + (counts?.get(stage)?.let { " $it" } ?: "")
                        Chip(label, view == stage) {
                            view = stage; page = 1; open = null; chosen = emptySet()
                        }
                    }
                }
            }
        }
        val loaded = (state as? LoadState.Loaded)?.data
        if (mayMove && loaded?.rows?.any { DeskStages.movable(it.stage) } == true) item {
            Text(
                app.t(if (selecting) "admin.bulkClear" else "admin.deskWithSelected"),
                style = inter(14.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { selecting = !selecting; if (!selecting) chosen = emptySet() }
                    .semantics { role = Role.Button }.padding(vertical = 8.dp, horizontal = 4.dp),
            )
        }
        if (selecting && chosen.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.t("admin.selectedCount", "count" to chosen.size), style = inter(14.sp, 700, Brand.ink))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeskStages.moves.forEach { step -> OutlineButton(app.t(DeskStages.move(step))) { moving = step } }
                }
            }
        }
        if (refused.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("admin.bulkRefusedTitle", "count" to refused.size), style = inter(14.sp, 700, Brand.ink))
                refused.forEach { entry ->
                    val reason = app.t(entry.reason).takeIf { it != entry.reason } ?: app.t("orders.badMove")
                    Text("${latin(entry.reference)}: $reason", style = inter(13.sp, 400, Brand.body))
                }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val desk = current.data
                if (desk.rows.isEmpty()) item {
                    Column(PortalCard.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val term = search.trim()
                        Text(
                            when {
                                term.isEmpty() && view == "all" -> app.t("admin.ordersEmpty")
                                term.isEmpty() -> app.t("admin.deskNoneHere")
                                else -> app.t("admin.deskNoMatch", "term" to "⁨$term⁩")
                            },
                            style = inter(15.sp, 500, Brand.body),
                        )
                        if (term.isNotEmpty() || view != "all") OutlineButton(app.t("admin.deskShowAll")) { search = ""; view = "all"; page = 1 }
                    }
                }
                items(desk.rows, key = { it.id }) { row ->
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (selecting) {
                            if (DeskStages.movable(row.stage)) {
                                val ticked = row.id in chosen
                                Box(
                                    Modifier.size(44.dp).clickable { chosen = if (ticked) chosen - row.id else chosen + row.id }
                                        .semantics { role = Role.Checkbox; selected = ticked; contentDescription = app.t("admin.selectProduct", "title" to row.reference) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (ticked) Brand.navyFill else Brand.surface)
                                            .border(2.dp, if (ticked) Brand.navy else Brand.line, RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) { if (ticked) Text("✓", style = inter(13.sp, 700, Color.White)) }
                                }
                            } else Box(Modifier.size(44.dp))
                        }
                        DeskOrderCard(row, risk[row.id], open == row.id, Modifier.weight(1f), toggle = { open = if (open == row.id) null else row.id }) {
                            scope.launch { load() }
                        }
                    }
                }
                if (desk.pages > 1 || desk.total > 0) item { Pager(desk.page, desk.pageSize, desk.total) { page = it; open = null } }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(92.dp)) }
        }
    }
    moving?.let { step ->
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text(app.t("admin.deskMoveTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = {
                Text(
                    app.t(if (app.seller?.kind == "admin") "admin.deskMoveBodyNetlet" else "admin.deskMoveBody", "step" to app.t(DeskStages.fulfilment(step))),
                    style = inter(15.sp, 400, Brand.body),
                )
            },
            confirmButton = {
                TextButton({
                    moving = null
                    scope.launch {
                        try {
                            val answer = app.client.call(PortalApi.moveOrders, PortalApi.OrdersMove(chosen.toList(), step))
                            refused = answer.refused
                            when {
                                answer.lines > 0 -> app.toast(app.t("admin.deskMoved", "count" to answer.lines))
                                answer.refused.isEmpty() -> app.toast(app.t("admin.deskMoveNone"))
                            }
                            chosen = emptySet(); selecting = false
                            load()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(app.t(failure.asApiError().sayKey.takeIf { it != "error.serverProblem" } ?: "admin.saveFailed"))
                        }
                    }
                }) { Text(app.t(DeskStages.move(step)), style = inter(15.sp, 600, Brand.navy)) }
            },
            dismissButton = { TextButton({ moving = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** Where the page is in the list, and the way to the next and the last (`PortalPager`). */
@Composable
internal fun Pager(page: Int, pageSize: Int, total: Int, go: (Int) -> Unit) {
    val app = LocalApp.current
    val pages = maxOf(1, (total + maxOf(pageSize, 1) - 1) / maxOf(pageSize, 1))
    Row(Modifier.fillMaxWidth().semantics { contentDescription = app.t("admin.pagination") }, verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (total == 0) app.t("admin.showingNone")
            else app.t("admin.showingRange", "first" to (page - 1) * pageSize + 1, "last" to minOf(page * pageSize, total), "total" to total),
            style = inter(13.sp, 400, Brand.muted), modifier = Modifier.weight(1f),
        )
        if (pages > 1) {
            OutlineButton(app.t("admin.previousPage"), enabled = page > 1) { go(page - 1) }
            Box(Modifier.size(8.dp))
            OutlineButton(app.t("admin.nextPage"), enabled = page < pages) { go(page + 1) }
        }
    }
}

/** One order on the desk, opened in place: an order is read in order to do something to one of its lines. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeskOrderCard(row: DeskOrder, risk: com.netlet.marketplace.model.OrderRisk?, open: Boolean, modifier: Modifier, toggle: () -> Unit, changed: () -> Unit) {
    val app = LocalApp.current
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, if (open) Brand.navy.copy(alpha = 0.3f) else Brand.cardLine, RoundedCornerShape(14.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = toggle).semantics { role = Role.Button; selected = open }.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // What is in it, by its first item's photo (the website's desk row); for the eye, the line beside it names the items.
            row.preview?.firstOrNull()?.let { first -> DeskOrderPhoto(first.photoUrl, row.morePictured) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(latin(row.reference), style = inter(15.sp, 700, Brand.navy))
                row.itemsLine(more = { app.t("admin.deskMoreItems", "count" to latin("$it")) }, join = app::list)?.let { line ->
                    Text(line, style = inter(13.sp, 600, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("desk-items"))
                }
                // When it was placed, the name it goes to, and how many stores are in it: each its own piece, so a date keeps its order.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val under = inter(13.sp, 400, Brand.muted)
                    Text(shopDate(row.placedAt, app.language), style = under)
                    row.deliverTo?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                        Text("·", style = under)
                        Text(app.t("admin.deskGoesTo", "name" to "\u2068$name\u2069"), style = under, modifier = Modifier.testTag("desk-goes-to"))
                    }
                    if (row.vendorCount > 1) {
                        Text("·", style = under)
                        Text(app.t("admin.orderSellers", "count" to row.vendorCount), style = under)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // What the order wants next, then how it is paid; a cancelled one, or one whose cash waits, says only that.
                    when (row.stage) {
                        "toDo" -> StatusPill(app.t("admin.deskToPack", "count" to (row.toPack ?: 0)), "warning")
                        "onTheWay" -> StatusPill(app.t("admin.deskOnTheWay"), "navy")
                        "toCollect" -> StatusPill(app.t("admin.deskToCollect"), "warning")
                        "cancelled" -> StatusPill(app.t("admin.deskCancelled"), "neutral")
                    }
                    if (row.stage != "cancelled" && row.stage != "toCollect") {
                        StatusPill(app.t(DeskStages.payment(row.status)), if (row.status == "paid") "good" else "neutral")
                    }
                    // A badge only when there is something to say: "low" on every row is an alert that never stops firing.
                    if (risk != null) com.netlet.marketplace.model.FraudWords.risk(risk.risk)?.let { StatusPill(app.t(it), if (risk.risk == "high") "danger" else "warning") }
                }
            }
            val (amount, struck) = DeskStages.total(row.orderTotal, row.placedTotal)
            Text(
                app.money(amount),
                style = inter(15.sp, if (struck) 600 else 700, if (struck) Brand.muted else Brand.navy).copy(textDecoration = if (struck) TextDecoration.LineThrough else null),
            )
        }
        if (open) {
            if (risk != null && risk.flags.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().background(Brand.accentInk.copy(alpha = 0.06f)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    risk.flags.forEach { flag ->
                        Text(
                            "· " + signalWords(app, flag, com.netlet.marketplace.model.FraudWords.orderSignal(flag.signal)),
                            style = inter(13.sp, if (flag.serious) 600 else 400, if (flag.serious) Brand.danger else Brand.accentInk),
                        )
                    }
                }
            }
            HorizontalDivider(color = Brand.cardLine)
            Box(Modifier.padding(14.dp)) { DeskOrderDetailView(row.id, row.reference, changed) }
        }
    }
}

/**
 * A desk row's picture: the first item's photo fitted whole on white, with
 * how many more items there are on its corner; the shop's own stand-in
 * where the product has no photo.
 */
@Composable
private fun DeskOrderPhoto(url: String?, more: Int) {
    Box(Modifier.clearAndSetSemantics { }) {
        val shape = RoundedCornerShape(10.dp)
        RemotePhoto(url, null, Modifier.size(48.dp).clip(shape).border(1.dp, Brand.cardLine, shape))
        if (more > 0) Text(
            latin("+${minOf(more, 99)}"),
            style = inter(10.sp, 800, Color.White),
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).clip(RoundedCornerShape(50)).background(Brand.navyFill).padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/** The opened order: where it goes, the cash when it is owed, and each line with the moves it may make. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeskOrderDetailView(orderId: Int, reference: String, changed: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(orderId) { mutableStateOf<LoadState<DeskOrderDetail?>>(LoadState.Loading) }
    var busy by remember { mutableStateOf<Int?>(null) }
    var cancelling by remember { mutableStateOf<DeskOrderDetail.Line?>(null) }
    var collecting by remember { mutableStateOf(false) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(PortalApi.deskOrder, PortalApi.OrderId(orderId))) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(orderId, app.language) { load() }
    fun move(line: DeskOrderDetail.Line, next: String) {
        busy = line.id
        cancelling = null
        scope.launch {
            try {
                app.client.call(PortalApi.moveLine, PortalApi.LineMove(line.id, next))
                app.toast(app.t("admin.fulfilmentSaved"))
                load()
                changed()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey.takeIf { it != "error.serverProblem" } ?: "admin.saveFailed"))
            } finally {
                busy = null
            }
        }
    }
    when (val current = state) {
        is LoadState.Loaded -> {
            val detail = current.data
            if (detail == null) {
                Text(app.t("admin.orderGone"), style = inter(14.sp, 400, Brand.muted))
                return
            }
            val order = detail.order
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (order.subscriptionId != null) StatusPill(app.t("subscriptions.repeatOrder"), "navy")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.t("admin.orderDeliverTo"), style = inter(13.sp, 600, Brand.muted))
                    Text(order.contactName?.let { "⁨$it⁩" } ?: app.t("admin.orderNoName"), style = inter(14.sp, 600, Brand.navy))
                    // The number the shopper gave the driver: NetLet's, and a store's that carries its own parcels.
                    DeskStages.dialable(order.contactPhone)?.let { number ->
                        Text(
                            latin(DeskStages.shown(number)),
                            style = inter(14.sp, 600, Brand.navy),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }.semantics { role = Role.Button }.padding(vertical = 6.dp),
                        )
                    }
                    if (detail.scope == "admin") order.email?.takeIf { it.isNotBlank() }?.let {
                        Text(latin(it), style = inter(14.sp, 400, Brand.navy))
                    }
                    Text(order.addressLine?.let { "⁨$it⁩" } ?: app.t("admin.orderNoAddress"), style = inter(14.sp, 400, Brand.navy))
                    order.addressNotes?.takeIf { it.isNotBlank() }?.let { Text("⁨$it⁩", style = inter(13.sp, 400, Brand.muted)) }
                    order.deliveryPin?.let { PinLink(it) }
                }
                // Cash is collected once, for the basket. It asks first: it settles the order and issues the invoice.
                if (order.mayRecordCash) NavyButton(app.t("admin.markCollected"), Modifier.fillMaxWidth()) { collecting = true }
                Text(app.t("admin.orderLines"), style = inter(14.sp, 700, Brand.navy))
                Column(Modifier.fillMaxWidth().border(1.dp, Brand.cardLine, RoundedCornerShape(12.dp))) {
                    detail.lines.forEachIndexed { index, line ->
                        if (index > 0) HorizontalDivider(color = Brand.cardLine)
                        // Off NetLet's shelf, NetLet picks and packs it: the seller is told rather than offered buttons the server would refuse.
                        val netletPacks = app.seller?.let { it.kind != "customer" && !(line.centreId == null || it.kind == "admin") } ?: false
                        // A cancelled line on a closed order stays cancelled: what paid for it has gone back.
                        val moves = if (order.status == "cancelled" && line.fulfilment == "cancelled") emptyList() else app.reference.portal.nextStates(line.fulfilment)
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text("⁨${line.productTitle}⁩", style = inter(14.sp, 600, Brand.navy))
                                    line.variantLabel?.let { Text("⁨$it⁩", style = inter(13.sp, 400, Brand.muted)) }
                                }
                                Text("${latin("${line.quantity} ×")} ${app.money(line.unitPrice)}", style = inter(14.sp, 700, Brand.navy))
                            }
                            // What was bought with it: the seller is who turns up to fit the thing.
                            line.addons.forEach { Text("+ ⁨${it.label}⁩ · ${app.money(it.price)}", style = inter(13.sp, 400, Brand.accentInk)) }
                            // Where this one went, when not where the rest went: two doors are two parcels.
                            line.destination?.let { destination ->
                                Text(
                                    app.t("address.lineWent", "label" to "⁨${destination.label}⁩") + (destination.addressLine?.let { " · ⁨$it⁩" } ?: ""),
                                    style = inter(13.sp, 500, Brand.accentInk),
                                )
                                destination.pin?.let { PinLink(it) }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(app.t(DeskStages.fulfilment(line.fulfilment)), fulfilmentTone(line.fulfilment))
                                line.deliveredAt?.let { Text(app.t("admin.deliveredOn", "date" to shopDate(it, app.language)), style = inter(12.sp, 400, Brand.muted)) }
                            }
                            if (netletPacks) {
                                Text(app.t("fulfilment.netletPacks"), style = inter(12.sp, 600, Brand.muted))
                            } else if (moves.isNotEmpty() && app.sellerCan("orders.manage")) {
                                // Each move its own button: a seller marking twenty parcels shipped presses twenty times, not forty.
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    moves.forEach { next ->
                                        val word = app.t(if (next == "pending" && line.fulfilment == "cancelled") "admin.moveToRestore" else DeskStages.move(next))
                                        Text(
                                            word,
                                            style = inter(13.sp, 600, if (next == "cancelled") Brand.danger else Brand.navy),
                                            modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                                                .border(1.dp, if (next == "cancelled") Brand.danger.copy(alpha = 0.4f) else Brand.line, RoundedCornerShape(50))
                                                .clickable(enabled = busy != line.id) { if (next == "cancelled") cancelling = line else move(line, next) }
                                                .semantics { role = Role.Button }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            cancelling?.let { line ->
                // An administrator sees every line, so knows when this one is the last still coming and the order will close.
                val closes = detail.scope == "admin" && detail.lines.count { it.fulfilment != "cancelled" } == 1
                AlertDialog(
                    onDismissRequest = { cancelling = null },
                    title = { Text(app.t("admin.cancelLineTitle", "product" to "⁨${line.productTitle}⁩"), style = inter(18.sp, 700, Brand.ink)) },
                    text = { Text(app.t(if (closes) "admin.cancelLastLineBody" else "admin.cancelLineBody"), style = inter(15.sp, 400, Brand.body)) },
                    confirmButton = { TextButton({ move(line, "cancelled") }) { Text(app.t("admin.moveToCancelled"), style = inter(15.sp, 600, Brand.danger)) } },
                    dismissButton = { TextButton({ cancelling = null }) { Text(app.t("admin.keepLine"), style = inter(15.sp, 600, Brand.navy)) } },
                    containerColor = Brand.surface,
                )
            }
            if (collecting) AlertDialog(
                onDismissRequest = { collecting = false },
                title = { Text(app.t("admin.collectedTitle", "reference" to latin(reference)), style = inter(18.sp, 700, Brand.ink)) },
                text = { Text(app.t("admin.collectedBody"), style = inter(15.sp, 400, Brand.body)) },
                confirmButton = {
                    TextButton({
                        collecting = false
                        scope.launch {
                            try {
                                val answer = app.client.call(PortalApi.recordCash, PortalApi.OrderId(orderId))
                                // `recorded: false` is a real answer — somebody pressed it first — and is said rather than shown as a success.
                                app.toast(app.t(if (answer.recorded) "admin.collectedSaved" else "admin.collectedAlready"))
                                load()
                                changed()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey.takeIf { it != "error.serverProblem" } ?: "admin.saveFailed"))
                            }
                        }
                    }) { Text(app.t("admin.markCollected"), style = inter(15.sp, 600, Brand.navy)) }
                },
                dismissButton = { TextButton({ collecting = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
                containerColor = Brand.surface,
            )
        }
        is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
        else -> Skeleton(Modifier.fillMaxWidth().height(60.dp))
    }
}

private fun fulfilmentTone(state: String): String = when (state) {
    "pending" -> "warning"
    "preparing", "shipped" -> "navy"
    "delivered" -> "good"
    "returned" -> "danger"
    else -> "neutral"
}

/** Where the door is, opened in whichever maps app the phone has. */
@Composable
private fun PinLink(pin: Pin) {
    val app = LocalApp.current
    val context = LocalContext.current
    Text(
        app.t("pin.openInMaps"),
        style = inter(13.sp, 600, Brand.navy),
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${pin.lat},${pin.lng}?q=${pin.lat},${pin.lng}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }.semantics { role = Role.Button }.padding(vertical = 6.dp),
    )
}
