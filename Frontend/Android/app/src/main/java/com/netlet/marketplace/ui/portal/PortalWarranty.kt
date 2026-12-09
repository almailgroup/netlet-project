package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.netlet.marketplace.model.WarrantyDeskClaim
import com.netlet.marketplace.model.WarrantyWords
import com.netlet.marketplace.net.DeskApi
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

/**
 * The warranty desk (migration 0072) — the web's `/admin/warranty` and the
 * iPhone's `PortalWarrantyView`: a store's claims, or every store's for
 * NetLet, waiting ones first. Each card is what the shopper filed — the
 * item, their words and photos, the store's own warranty words beside it —
 * and the buttons the server allows: accept with a remedy, or decline with a
 * reason the shopper reads; a repair accepted is the store's to mark done. A
 * replacement or a refund becomes an approved return on Returns, which
 * collects the item and settles it.
 */
@Composable
fun PortalWarranty(go: Go, start: String?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    // A search the portal's own search pointed at is found among every claim.
    var waitingOnly by remember { mutableStateOf(start == null) }
    var search by remember { mutableStateOf(start.orEmpty()) }
    var state by remember { mutableStateOf<LoadState<List<WarrantyDeskClaim>>>(LoadState.Loading) }
    val admin = app.seller?.kind == "admin"
    suspend fun load() {
        val term = search.trim().take(160)
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.warrantyDesk, DeskApi.WarrantyDesk(waiting = waitingOnly, query = term.ifEmpty { null })))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(waitingOnly, app.language) { load() }
    LaunchedEffect(search) {
        // The first load is at once (above); a search waits for typing to pause.
        delay(300)
        load()
    }
    PortalFrame(go, app.t("warranty.deskTitle"), app.t("warranty.deskNote")) {
        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(app.t("admin.returnsTabOpen"), waitingOnly) { waitingOnly = true }
                    Chip(app.t("admin.returnsTabAll"), !waitingOnly) { waitingOnly = false }
                }
                LabeledField(label = app.t("warranty.deskSearch"), value = search, onChange = { search = it })
                Text(app.t(if (admin) "admin.returnsSearchHintNetLet" else "admin.returnsSearchHint"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val rows = current.data
                if (rows.isEmpty()) item(key = "empty") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (search.isBlank()) "warranty.deskNone" else "warranty.deskNoMatch"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    val page = app.reference.portal.warrantyDeskPage
                    if (rows.size >= page) item(key = "capped") {
                        Text(app.t("admin.returnsCapped", "count" to page), style = inter(13.sp, 400, Brand.body))
                    }
                    items(rows, key = { it.id }) { row -> ClaimCard(row, admin, go) { scope.launch { load() } } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
        }
    }
}

/** One claim: what the shopper filed and the store's warranty, its answer so far, and the acts that come next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClaimCard(row: WarrantyDeskClaim, admin: Boolean, go: Go, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.afterSales.warranty
    // accept, decline or complete, with its words on the card itself.
    var mode by remember(row.id) { mutableStateOf<String?>(null) }
    var remedy by remember(row.id) { mutableStateOf(rules.remedies.firstOrNull() ?: "repair") }
    var words by remember(row.id) { mutableStateOf("") }
    var tried by remember(row.id) { mutableStateOf(false) }
    var busy by remember(row.id) { mutableStateOf(false) }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("⁨${row.productTitle}⁩" + if (row.quantity > 1) " ×${row.quantity}" else "", style = inter(15.sp, 700, Brand.navy))
                val line = listOfNotNull(latin(row.reference), row.vendorName?.takeIf { admin }?.let { "⁨$it⁩" }, row.shopper?.let { "⁨$it⁩" }, shopDate(row.createdAt, app.language))
                Text(line.joinToString(" · "), style = inter(12.sp, 400, Brand.muted))
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(WarrantyWords.stage(row.stage)), WarrantyWords.tone(row.stage))
        }
        row.deliveredAt?.let { Text(app.t("warranty.deskDelivered", "date" to shopDate(it, app.language)), style = inter(12.sp, 400, Brand.muted)) }
        Text(
            row.terms?.takeIf(String::isNotBlank)?.let { app.t("warranty.storeTerms") + " ⁨$it⁩" } ?: app.t("warranty.deskNoTerms"),
            style = inter(12.sp, 400, Brand.muted),
        )
        Text(
            "⁨${row.problem}⁩", style = inter(14.sp, 400, Brand.ink),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PortalGround).padding(12.dp),
        )
        if (row.photos.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                row.photos.forEach { photo ->
                    RemotePhoto(photo, app.t("warranty.deskPhoto"), Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)))
                }
            }
        }
        row.response?.takeIf(String::isNotBlank)?.let {
            Text(app.t("warranty.deskAnswer") + " ⁨$it⁩", style = inter(13.sp, 400, Brand.body))
        }
        if (row.stage == "returning") OutlineButton(app.t("warranty.deskOpenReturn")) { go.portal("/admin/returns?q=${row.reference}") }
        val open = mode
        if (open != null) {
            HorizontalDivider(color = Brand.cardLine)
            if (open == "accept") {
                Text(app.t("warranty.deskRemedy"), style = inter(13.sp, 600, Brand.navy))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = app.t("warranty.deskRemedy") }) {
                    rules.remedies.forEach { option -> Chip(app.t(WarrantyWords.remedy(option)), remedy == option) { remedy = option } }
                }
                if (remedy != "repair") Text(app.t("warranty.deskBecomesReturn"), style = inter(12.sp, 400, Brand.muted))
            }
            val problem = if (tried) WarrantyWords.responseProblem(open == "decline", words, rules.maxResponse) else null
            LabeledField(
                label = app.t(when (open) { "decline" -> "warranty.deskWhy"; "complete" -> "warranty.deskDoneNote"; else -> "warranty.deskHow" }),
                value = words, onChange = { words = it.take(rules.maxResponse) }, problem = problem?.let { app.t(it) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlineButton(app.t("claims.cancel")) { mode = null }
                // Pressable always: a decline with no reason says so under its box rather than greying out.
                NavyButton(app.t(when (open) { "decline" -> "warranty.deskDecline"; "complete" -> "warranty.deskComplete"; else -> "warranty.deskAccept" }), enabled = !busy) {
                    tried = true
                    if (WarrantyWords.responseProblem(open == "decline", words, rules.maxResponse) != null) return@NavyButton
                    busy = true
                    scope.launch {
                        try {
                            val text = words.trim()
                            when (open) {
                                "complete" -> app.client.call(DeskApi.completeWarranty, DeskApi.CompleteWarranty(row.id, text))
                                "accept" -> app.client.call(DeskApi.decideWarranty, DeskApi.DecideWarranty(row.id, accept = true, remedy = remedy, response = text))
                                else -> app.client.call(DeskApi.decideWarranty, DeskApi.DecideWarranty(row.id, accept = false, response = text))
                            }
                            app.toast(app.t("warranty.deskSaved"))
                            mode = null
                            changed()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        } else if (row.actions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fun start(next: String) {
                    words = ""
                    tried = false
                    mode = next
                }
                if ("accept" in row.actions) NavyButton(app.t("warranty.deskAccept")) { start("accept") }
                if ("decline" in row.actions) OutlineButton(app.t("warranty.deskDecline")) { start("decline") }
                if ("complete" in row.actions) NavyButton(app.t("warranty.deskComplete")) { start("complete") }
            }
        }
    }
}
