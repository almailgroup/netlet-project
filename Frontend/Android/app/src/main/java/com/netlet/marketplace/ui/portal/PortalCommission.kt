package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.CommissionProposal
import com.netlet.marketplace.model.CommissionProposalPage
import com.netlet.marketplace.model.CommissionStore
import com.netlet.marketplace.model.CommissionStorePage
import com.netlet.marketplace.model.CommissionWords
import com.netlet.marketplace.model.UploadPlan
import com.netlet.marketplace.net.CommissionDeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The commission desk — the web's `/admin/commission` and the iPhone's
 * `PortalCommissionView` (3.3.2, 3.3.9): stores' proposals waiting for an
 * answer, and every store's rate. Open to an administrator and to an
 * employee granted `vendor.setCommission` alone, which is why it is a page of
 * its own: that employee sees each store's rate and not its IBAN, contacts
 * or team. Every change goes through the audited door any commission edit
 * takes.
 */
@Composable
fun PortalCommission(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(true) }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<CommissionProposalPage>>(LoadState.Loading) }
    var search by remember { mutableStateOf("") }
    var storePage by remember { mutableStateOf(1) }
    var stores by remember { mutableStateOf<CommissionStorePage?>(null) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(CommissionDeskApi.proposals, CommissionDeskApi.ProposalQuery(if (waiting) "pending" else null, page)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    suspend fun loadStores() {
        val term = search.trim()
        try {
            stores = app.client.call(CommissionDeskApi.stores, CommissionDeskApi.StoreQuery(term.ifEmpty { null }, storePage))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
        }
    }
    LaunchedEffect(waiting, page, app.language) { load() }
    LaunchedEffect(storePage) { loadStores() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        if (stores != null) delay(300)
        if (storePage != 1) storePage = 1 else loadStores()
    }
    PortalFrame(go, app.t("commission.deskTitle"), app.t("commission.deskNote")) {
        item(key = "views") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.t("commission.viewWaiting"), waiting) { waiting = true; page = 1 }
                Chip(app.t("commission.viewDecided"), !waiting) { waiting = false; page = 1 }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                // The answered view is everything not waiting, as the iPhone's and the web's are.
                val rows = current.data.rows.filter { if (waiting) it.status == "pending" else it.status != "pending" }
                if (rows.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (waiting) "commission.noneWaiting" else "commission.noneDecided"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    items(rows, key = { it.id }) { row -> ProposalCard(row) { scope.launch { load(); loadStores() } } }
                    item(key = "pager") { Pager(current.data.page, current.data.pageSize, current.data.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
        item(key = "rates") {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("commission.storesTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                Text(app.t("commission.storesNote"), style = inter(13.sp, 400, Brand.muted))
                LabeledField(label = app.t("commission.searchStores"), value = search, onChange = { search = it })
            }
        }
        stores?.let { list ->
            if (list.rows.isEmpty()) item(key = "noStores") {
                Text(app.t("admin.noVendors"), style = inter(14.sp, 400, Brand.body))
            } else {
                items(list.rows, key = { "rate-${it.id}" }) { row -> RateCard(row) { scope.launch { loadStores() } } }
                item(key = "storePager") { Pager(list.page, list.pageSize, list.total) { storePage = it } }
            }
        }
    }
}

/** What a figure says: a percentage, or an amount per sale. */
internal fun figure(app: AppModel, percent: String?, fixed: String?): String =
    if (percent != null) app.t("commission.figurePercent", "rate" to CommissionWords.trimmedNumber(percent))
    else app.t("commission.figureFixed", "amount" to app.money(Money.parse(fixed ?: "0") ?: Money(0)))

/** What a store is charged now: its percentage and its amount, whichever it has. */
private fun currentFigure(app: AppModel, percent: String?, fixed: String?): String {
    val parts = listOfNotNull(
        percent?.takeIf { (it.toDoubleOrNull() ?: 0.0) > 0 }?.let { app.t("commission.figurePercent", "rate" to CommissionWords.trimmedNumber(it)) },
        fixed?.let { app.t("commission.figureFixed", "amount" to app.money(Money.parse(it) ?: Money(0))) },
    )
    return if (parts.isEmpty()) app.t("commission.figurePercent", "rate" to "0") else parts.joinToString(" + ")
}

/** One proposal: what it is for, what it asks against what is charged now, the store's reason, and the answer. */
@Composable
private fun ProposalCard(row: CommissionProposal, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var declining by remember(row.id) { mutableStateOf(false) }
    var note by remember(row.id) { mutableStateOf("") }
    var unsaid by remember(row.id) { mutableStateOf(false) }
    var busy by remember(row.id) { mutableStateOf(false) }
    fun decide(accept: Boolean) {
        busy = true
        scope.launch {
            try {
                app.client.call(CommissionDeskApi.decide, CommissionDeskApi.Decide(row.id, accept, if (accept) null else note.trim()))
                app.toast(app.t(if (accept) "commission.acceptedDone" else "commission.declinedDone"))
                declining = false
                changed()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally {
                busy = false
            }
        }
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val store = "⁨${row.vendorName}⁩"
                Text(
                    row.productTitle?.let { app.t("commission.forProduct", "product" to "⁨$it⁩", "store" to store) } ?: app.t("commission.forStore", "store" to store),
                    style = inter(15.sp, 700, Brand.navy),
                )
                Text(shopDate(row.createdAt, app.language), style = inter(12.sp, 400, Brand.muted))
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(CommissionWords.status(row.status)), CommissionWords.tone(row.status))
        }
        Text(
            "${app.t("commission.asks", "figure" to figure(app, row.percent, row.fixed))} · ${app.t("commission.chargedNow", "figure" to currentFigure(app, row.current.percent, row.current.fixed))}",
            style = inter(14.sp, 400, Brand.ink),
        )
        row.reason?.takeIf(String::isNotBlank)?.let { Text("“⁨$it⁩”", style = inter(13.sp, 400, Brand.body)) }
        row.decisionNote?.takeIf(String::isNotBlank)?.let { Text(app.t("commission.noteWas", "note" to "⁨$it⁩"), style = inter(13.sp, 400, Brand.muted)) }
        if (row.status == "pending") {
            if (declining) {
                // The reason sits on the card, never in a dialog; the store reads it.
                HorizontalDivider(color = Brand.cardLine)
                Text(app.t("commission.declineBody"), style = inter(13.sp, 400, Brand.body))
                LabeledField(
                    label = app.t("commission.declineNote"), value = note,
                    onChange = { note = it.take(CommissionWords.MAX_DECISION_NOTE) },
                    problem = if (unsaid && note.isBlank()) app.t("commission.needNote") else null,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton(app.t("common.cancel")) { declining = false }
                    NavyButton(app.t("commission.decline"), enabled = !busy) {
                        if (note.isBlank()) {
                            unsaid = true
                            return@NavyButton
                        }
                        decide(accept = false)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavyButton(app.t("commission.accept"), enabled = !busy) { decide(accept = true) }
                    OutlineButton(app.t("commission.decline"), enabled = !busy) {
                        note = ""
                        unsaid = false
                        declining = true
                    }
                }
            }
        }
    }
}

/** One store's rate, saved on its own and only once changed. */
@Composable
private fun RateCard(row: CommissionStore, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val startPercent = CommissionWords.trimmedNumber(row.commissionPercent)
    val startFixed = row.commissionFixed.orEmpty()
    var percent by remember(row.id, row.commissionPercent) { mutableStateOf(startPercent) }
    var fixed by remember(row.id, row.commissionFixed) { mutableStateOf(startFixed) }
    var tried by remember(row.id) { mutableStateOf(false) }
    var busy by remember(row.id) { mutableStateOf(false) }
    val changed = percent != startPercent || fixed != startFixed
    val percentProblem = if (tried) CommissionWords.percentProblem(percent) else null
    val fixedProblem = if (tried) CommissionWords.fixedProblem(fixed) else null
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("⁨${if (app.language.isRightToLeft) row.nameAr?.takeIf(String::isNotBlank) ?: row.name else row.name}⁩", style = inter(15.sp, 700, Brand.navy))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledField(
                label = app.t("admin.commissionPercent"), value = percent, onChange = { percent = it },
                keyboard = KeyboardType.Decimal, ltr = true, problem = percentProblem?.let { app.t(it) }, modifier = Modifier.weight(1f),
            )
            LabeledField(
                label = app.t("admin.commissionFixed"), value = fixed, onChange = { fixed = it },
                keyboard = KeyboardType.Decimal, ltr = true, placeholder = "0.000", problem = fixedProblem?.let { app.t(it) }, modifier = Modifier.weight(1f),
            )
        }
        if (changed) {
            NavyButton(app.t("admin.save"), enabled = !busy) {
                tried = true
                if (CommissionWords.percentProblem(percent) != null || CommissionWords.fixedProblem(fixed) != null) return@NavyButton
                busy = true
                scope.launch {
                    try {
                        val rate = UploadPlan.figure(percent.trim()).ifEmpty { "0" }
                        val amount = UploadPlan.figure(fixed.trim()).ifEmpty { null }
                        app.client.call(CommissionDeskApi.setStoreRate, CommissionDeskApi.storeRate(row.id, rate, amount))
                        app.toast(app.t("admin.saved"))
                        tried = false
                        saved()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(saveRefusal(app, failure))
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
}
