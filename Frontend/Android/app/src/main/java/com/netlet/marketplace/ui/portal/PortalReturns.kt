package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.ReturnCase
import com.netlet.marketplace.model.ReturnWords
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.pausedWords
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/** How long a seller's or NetLet's reason may be (`returns.decide`'s `reason`, at most 400). */
private const val REASON_MAX = 400

/**
 * Returns and exchanges on the seller's desk — the web's `/admin/returns` and
 * the iPhone's `PortalReturnsView`. Most decide themselves; what is left is
 * collecting, receiving and paying back, and each card offers only the acts
 * the server says come next. Receiving is the refund or the exchange, so it
 * asks first; restocking is a question for whoever holds the item, asked
 * beside the button rather than inside the confirmation.
 */
@Composable
fun PortalReturns(go: Go, start: String?) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    // A search the portal's own search pointed at is found among every request, a finished one included.
    var openOnly by rememberOwnState("PortalReturns.openOnly") { start == null }
    var search by rememberOwnState("PortalReturns.search") { start.orEmpty() }
    val stateAnswer = rememberOwn("PortalReturns.state") { Answer<List<ReturnCase>>() }
    var state by stateAnswer
    var readOn by rememberOwnState("PortalReturns.readOn") { false }
    val admin = app.seller?.kind == "admin"
    val words by pausedWords(search)
    suspend fun load() {
        val term = words.take(160)
        stateAnswer.ask(listOf(words, openOnly, app.language)) { app.client.call(DeskApi.returns, DeskApi.ReturnFilter(open = openOnly, query = term.ifEmpty { null })) }
    }
    LaunchedEffect(openOnly, app.language, words) { load() }
    LaunchedEffect(Unit) { readOn = runCatching { app.client.call(DeskApi.returnReadAvailable) }.getOrDefault(false) }
    PortalFrame(go, app.t("admin.returns"), app.t("admin.returnsNote")) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(app.t("admin.returnsTabOpen"), openOnly) { openOnly = true }
                    Chip(app.t("admin.returnsTabAll"), !openOnly) { openOnly = false }
                }
                LabeledField(label = app.t("admin.returnsSearch"), value = search, onChange = { search = it })
                // What the search finds is said under the box, not as a placeholder a phone would cut.
                Text(app.t(if (admin) "admin.returnsSearchHintNetLet" else "admin.returnsSearchHint"), style = inter(13.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val rows = current.data
                if (rows.isEmpty()) item {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (search.isBlank()) "admin.returnsNone" else "admin.returnsNoMatch"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    // The desk reads at most this many at once; it says so, and the search finds the rest.
                    if (rows.size >= app.reference.portal.returnDeskPage) item {
                        Text(app.t("admin.returnsCapped", "count" to app.reference.portal.returnDeskPage), style = inter(13.sp, 400, Brand.body))
                    }
                    items(rows, key = { it.id }) { row -> ReturnCaseCard(row, readOn) { scope.launch { load() } } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
    }
}

/** One request: what it is, why, what was said about it, and the acts that come next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReturnCaseCard(row: ReturnCase, readOn: Boolean, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var declining by remember(row.id) { mutableStateOf(false) }
    var reason by remember(row.id) { mutableStateOf("") }
    var reasonUnsaid by remember(row.id) { mutableStateOf(false) }
    var receiving by remember(row.id) { mutableStateOf(false) }
    var restock by remember(row.id) { mutableStateOf(true) }
    var busy by remember(row.id) { mutableStateOf(false) }
    var reading by remember(row.id) { mutableStateOf(false) }
    // A seller's answer goes to NetLet to confirm (3.5.2); an administrator's is final.
    val seller = app.seller?.kind != "admin"
    val decidedKey = if (seller) "admin.returnsSentToNetlet" else "admin.returnsSaved"
    val declineLabel = when {
        "dispute" in row.actions -> "admin.returnsDispute"
        seller -> "admin.returnsProposeDecline"
        else -> "admin.returnsDecline"
    }
    fun act(done: String = "admin.returnsSaved", work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
                app.toast(app.t(done))
                declining = false
                changed()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    buildAnnotatedString {
                        append("⁨${row.productTitle}⁩")
                        if (row.quantity > 1) withStyle(SpanStyle(color = Brand.muted)) { append(" ×${row.quantity}") }
                    },
                    style = inter(15.sp, 700, Brand.navy),
                )
                Text(
                    listOfNotNull(latin(row.reference), if (!seller) row.vendorName?.let { "⁨$it⁩" } else null, shopDate(row.createdAt, app.language)).joinToString(" · "),
                    style = inter(12.sp, 400, Brand.muted),
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(ReturnWords.status(row.status)), ReturnWords.tone(row.status))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            StatusPill(app.t(if (row.kind == "exchange") "returns.kindExchange" else "returns.kindRefund"), "navy")
            Text(app.t(ReturnWords.reason(row.reason)), style = inter(13.sp, 400, Brand.body))
            if (row.decidedBy == "auto") Text("· " + app.t("returns.decidedAutomatically"), style = inter(13.sp, 400, Brand.muted))
        }
        row.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(14.sp, 400, Brand.ink)) }
        // What a model read in the note (3.5.2): a suggestion, labelled as one.
        val summary = row.aiSummary
        if (summary != null) {
            Column(
                Modifier.fillMaxWidth().border(1.dp, Brand.line, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("✦ " + app.t("admin.returnsAiRead"), style = inter(13.sp, 600, Brand.navy))
                    row.aiSuggestion?.let { StatusPill(app.t(ReturnWords.suggestion(it)), "navy") }
                }
                Text(summary, style = inter(13.sp, 400, Brand.body))
                Text(app.t("admin.returnsAiNote"), style = inter(12.sp, 400, Brand.muted))
            }
        } else if (row.reason == "other" && (row.status == "requested" || row.status == "review") && readOn) {
            OutlineButton("✦ " + app.t(if (reading) "admin.returnsReading" else "admin.returnsReadNote"), enabled = !reading) {
                reading = true
                scope.launch {
                    try {
                        val answer = app.client.call(DeskApi.readReturn, DeskApi.ReturnId(row.id))
                        if (answer == null) app.toast(app.t("admin.returnsReadFailed")) else changed()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(saveRefusal(app, failure))
                    } finally { reading = false }
                }
            }
        }
        // The seller's answer, while NetLet confirms it or after.
        if (row.vendorResponse != null || row.proposal != null) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                row.proposal?.let {
                    Text(app.t(if (it == "approve") "admin.returnsSellerProposesApprove" else "admin.returnsSellerProposesDecline"), style = inter(13.sp, 600, Brand.navy))
                }
                // In first-strong isolates, so a Latin answer on the Arabic page keeps its quotes.
                row.vendorResponse?.let { Text(app.t("admin.returnsSellerSaid", "words" to "⁨$it⁩"), style = inter(13.sp, 400, Brand.body)) }
                if (row.status == "review" && seller) Text(app.t("admin.returnsWaitingNetlet"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        row.declineReason?.takeIf { it.isNotBlank() && row.status != "review" }?.let {
            Text(if (app.isWord(it)) app.t(it) else "⁨$it⁩", style = inter(13.sp, 400, Brand.danger))
        }
        if (row.status == "approved") {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { append(app.t("admin.returnsCollectFrom") + " ") }
                    append(row.collectFrom)
                },
                style = inter(13.sp, 400, Brand.navy),
            )
        }
        if (row.status == "refunded") {
            val paid = row.refundPaidAt != null
            Text(
                com.netlet.marketplace.ui.account.refundWords(app, row.refundAmount, row.storedBack, paid, owed = "admin.returnsRefundOwed", write = app::money),
                style = inter(13.sp, 600, if (paid) Brand.success else Brand.accentInk),
            )
        }
        if (row.status == "exchanged") row.replacementReference?.let {
            Text("${app.t("returns.replacementSent")} ${latin(it)}", style = inter(13.sp, 400, Brand.body))
        }
        if (row.actions.isNotEmpty()) {
            HorizontalDivider(color = Brand.cardLine)
            if ("receive" in row.actions) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(app.t("admin.returnsRestock"), style = inter(14.sp, 500, Brand.ink), modifier = Modifier.weight(1f))
                    Switch(checked = restock, onCheckedChange = { restock = it }, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if ("decline" in row.actions || "dispute" in row.actions) {
                    OutlineButton(app.t(declineLabel), enabled = !busy) {
                        if (!declining && row.status == "review") reason = row.declineReason.orEmpty()
                        declining = !declining
                    }
                }
                if ("approve" in row.actions) {
                    NavyButton(app.t(if (seller) "admin.returnsProposeApprove" else "admin.returnsApprove"), enabled = !busy) {
                        act(decidedKey) { app.client.call(DeskApi.decideReturn, DeskApi.ReturnDecision(row.id, approve = true)) }
                    }
                }
                if ("collect" in row.actions) {
                    NavyButton(app.t("admin.returnsCollected"), enabled = !busy) { act { app.client.call(DeskApi.collectReturn, DeskApi.ReturnId(row.id)) } }
                }
                if ("receive" in row.actions) {
                    NavyButton(app.t(if (row.kind == "exchange") "admin.returnsReceiveExchange" else "admin.returnsReceiveRefund"), enabled = !busy) { receiving = true }
                }
                if ("markRefundPaid" in row.actions) {
                    NavyButton(app.t("admin.returnsMarkPaid"), enabled = !busy) { act { app.client.call(DeskApi.refundPaid, DeskApi.ReturnId(row.id)) } }
                }
            }
            if (declining) {
                LabeledField(
                    label = app.t(if ("dispute" in row.actions) "admin.returnsDisputeWhy" else "admin.returnsDeclineWhy"),
                    value = reason,
                    onChange = { reason = it.take(REASON_MAX) },
                    problem = if (reasonUnsaid && reason.isBlank()) app.t("admin.returnsNeedReason") else null,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlineButton(app.t(declineLabel), enabled = !busy) {
                        // Pressed over an empty reason: said under the box, never greyed out.
                        if (reason.isBlank()) { reasonUnsaid = true; return@OutlineButton }
                        act(decidedKey) { app.client.call(DeskApi.decideReturn, DeskApi.ReturnDecision(row.id, approve = false, reason = reason.trim())) }
                    }
                }
            }
        }
    }
    if (receiving) {
        // What receiving it gives back, as the server works it out.
        val back = row.willRefund?.takeIf { row.kind == "refund" }
        val notes = back?.deskNotes(row.lineTotal).orEmpty().map { (key, amounts) ->
            app.t(key, *amounts.map { (name, amount) -> name to app.money(amount) }.toTypedArray())
        }
        AlertDialog(
            onDismissRequest = { receiving = false },
            title = {
                Text(
                    app.t(if (row.kind == "exchange") "admin.returnsConfirmExchange" else "admin.returnsConfirmRefund", "amount" to app.money(back?.total ?: row.lineTotal)),
                    style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() },
                )
            },
            text = {
                Text(
                    (notes + app.t("admin.returnsConfirmBody") + app.t(if (restock) "admin.returnsWillRestock" else "admin.returnsWillNotRestock")).joinToString(" "),
                    style = inter(15.sp, 400, Brand.body),
                )
            },
            confirmButton = {
                TextButton({ receiving = false; receive(app, row, restock, scope, { busy = it }, changed) }) {
                    Text(app.t(if (row.kind == "exchange") "admin.returnsReceiveExchange" else "admin.returnsReceiveRefund"), style = inter(15.sp, 600, Brand.navy))
                }
            },
            dismissButton = { TextButton({ receiving = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** Receiving is the refund or the exchange: the toast says which it came to. */
private fun receive(app: AppModel, row: ReturnCase, restock: Boolean, scope: kotlinx.coroutines.CoroutineScope, busy: (Boolean) -> Unit, changed: () -> Unit) {
    busy(true)
    scope.launch {
        try {
            val answer = app.client.call(DeskApi.receiveReturn, DeskApi.ReturnReceipt(row.id, restock))
            app.toast(
                if (answer.outcome == "exchanged") app.t("admin.returnsExchanged", "reference" to answer.replacementReference.orEmpty())
                else app.t("admin.returnsRefunded", "amount" to app.money((answer.refundAmount ?: com.netlet.marketplace.core.Money.ZERO) + (answer.storedBack ?: com.netlet.marketplace.core.Money.ZERO))),
            )
            changed()
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            app.toast(saveRefusal(app, failure))
        } finally { busy(false) }
    }
}
