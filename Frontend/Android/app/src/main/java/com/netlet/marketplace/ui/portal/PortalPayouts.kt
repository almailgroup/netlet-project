package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BankFile
import com.netlet.marketplace.model.BankFiles
import com.netlet.marketplace.model.PayoutBatch
import com.netlet.marketplace.model.PayoutDue
import com.netlet.marketplace.model.PayoutRun
import com.netlet.marketplace.model.PayoutRunPage
import com.netlet.marketplace.model.PayoutWords
import com.netlet.marketplace.model.PreparedRun
import com.netlet.marketplace.model.PreparedRuns
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.shopDateTime
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.components.shareFile
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** One question before money moves, and what pressing yes does. */
private data class MoneyQuestion(val title: String, val body: String, val verb: String, val destructive: Boolean = false, val run: suspend () -> Unit)

/**
 * Payouts — the web's `/admin/payouts` and the iPhone's `PortalPayoutsView`.
 * Nobody assembles a batch: it is every order the schedule says has come due
 * and has not been paid. A run is frozen before the money moves and never
 * recomputed after, so preparing, filing and marking sent are three presses,
 * each asked first. A store reads its own; NetLet prepares, files and records.
 */
@Composable
fun PortalPayouts(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val admin = app.seller?.kind == "admin"
    val context = LocalContext.current
    val batchesAnswer = rememberOwn("PortalPayouts.batches") { Answer<List<PayoutBatch>>() }
    var batches by batchesAnswer
    var prepared by rememberOwnState<PreparedRuns?>("PortalPayouts.prepared") { null }
    var files by rememberOwnState<BankFiles?>("PortalPayouts.files") { null }
    var due by rememberOwnState<List<PayoutDue>?>("PortalPayouts.due") { null }
    var history by rememberOwnState<PayoutRunPage?>("PortalPayouts.history") { null }
    var historyPage by rememberOwnState("PortalPayouts.historyPage") { 1 }
    var preparedPage by rememberOwnState("PortalPayouts.preparedPage") { 1 }
    var filesPage by rememberOwnState("PortalPayouts.filesPage") { 1 }
    var busy by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf<MoneyQuestion?>(null) }
    suspend fun load() = coroutineScope {
        val dueRows = async { runCatching { app.client.call(DeskApi.payoutsDue, DeskApi.PageOnly()) }.getOrNull() }
        val runs = async { runCatching { app.client.call(DeskApi.payoutHistory, DeskApi.PageOnly(historyPage)) }.getOrNull() }
        batchesAnswer.ask(listOf(historyPage, preparedPage, filesPage, app.language, admin)) { app.client.call(DeskApi.payoutBatches) }
        if (admin) {
            prepared = runCatching { app.client.call(DeskApi.preparedPayouts, DeskApi.PageOnly(preparedPage)) }.getOrNull() ?: prepared
            files = runCatching { app.client.call(DeskApi.payoutFiles, DeskApi.PageOnly(filesPage)) }.getOrNull() ?: files
        }
        due = dueRows.await() ?: due ?: emptyList()
        history = runs.await() ?: history
    }
    /** An act on the money: busy while it runs, its refusal said, everything read again after. */
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
                load()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }
    // Who is asking can arrive after the page opens: NetLet's sections are read once it is known.
    LaunchedEffect(historyPage, preparedPage, filesPage, app.language, admin) { load() }
    PortalFrame(go, app.t("admin.payoutsPage"), app.t(if (admin) "admin.payoutsNoteAdmin" else "admin.payoutsNoteStore")) {
        when (val ready = batches) {
            is LoadState.Failed -> item { LoadFailed(ready.error) { scope.launch { load() } } }
            is LoadState.Loaded -> {
                val rows = ready.data
                val payable = rows.count { it.preparable }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(app.t("admin.payoutsReady"), Modifier.weight(1f))
                        if (admin && payable >= 2) NavyButton(app.t("admin.payoutPrepareAll", "count" to payable), enabled = !busy) {
                            question = MoneyQuestion(app.t("admin.payoutPrepareAllTitle", "count" to payable), app.t("admin.payoutPrepareAllBody"), app.t("admin.payoutPrepare")) {
                                act {
                                    val answer = app.client.call(DeskApi.prepareAllPayouts)
                                    app.toast(app.t("admin.payoutPreparedAll", "count" to answer.prepared))
                                    if (answer.skipped.isNotEmpty()) app.toast(app.t("admin.payoutSkipped", "names" to app.list(answer.skipped)))
                                }
                            }
                        }
                    }
                }
                if (rows.isEmpty()) item { Empty(app.t("admin.payoutsNothingReady")) }
                rows.forEach { batch ->
                    item(key = "batch-${batch.vendorId}") {
                        BatchCard(batch, admin, busy) {
                            val amount = app.money(batch.total)
                            question = MoneyQuestion(app.t("admin.payoutPrepareTitle", "amount" to amount, "name" to batch.vendorName), app.t("admin.payoutPrepareBody"), app.t("admin.payoutPrepare")) {
                                act {
                                    val answer = app.client.call(DeskApi.preparePayout, DeskApi.StoreId(batch.vendorId))
                                    app.toast(app.t("admin.payoutPrepared", "amount" to app.money(answer.total), "name" to batch.vendorName))
                                }
                            }
                        }
                    }
                }
                if (admin) {
                    val waiting = prepared
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle(app.t("admin.payoutsWaiting"), Modifier.weight(1f), app.t("admin.payoutsWaitingNote"))
                            val unfiled = waiting?.unfiled ?: 0
                            if (unfiled > 0) NavyButton(app.t("admin.payoutMakeFile", "count" to unfiled), enabled = !busy) {
                                act {
                                    val answer = app.client.call(DeskApi.makePayoutFile)
                                    app.toast(app.t("admin.payoutFileMade", "reference" to answer.reference, "count" to answer.transfers))
                                }
                            }
                        }
                    }
                    if (waiting != null) {
                        if (waiting.rows.isEmpty()) item { Empty(app.t("admin.payoutsNoneWaiting")) }
                        waiting.rows.forEach { run ->
                            item(key = "prepared-${run.id}") {
                                PreparedCard(run, busy, markSent = { reference ->
                                    val amount = app.money(run.total)
                                    question = MoneyQuestion(app.t("admin.payoutMarkSentTitle", "amount" to amount, "name" to run.vendorName), app.t("admin.payoutMarkSentBody", "reference" to reference), app.t("admin.payoutMarkSent")) {
                                        act {
                                            val answer = app.client.call(DeskApi.markPayoutSent, DeskApi.RunSent(runId = run.id, bankReference = reference))
                                            app.toast(app.t("admin.payoutMarkedSent", "count" to answer.runs))
                                        }
                                    }
                                }) {
                                    val amount = app.money(run.total)
                                    question = MoneyQuestion(app.t("admin.payoutCancelTitle", "amount" to amount, "name" to run.vendorName), app.t("admin.payoutCancelBody"), app.t("admin.payoutCancel"), destructive = true) {
                                        act {
                                            app.client.call(DeskApi.cancelPayout, DeskApi.RunId(run.id))
                                            app.toast(app.t("admin.payoutCancelled"))
                                        }
                                    }
                                }
                            }
                        }
                        if (waiting.total > waiting.pageSize) item { Pager(waiting.page, waiting.pageSize, waiting.total) { preparedPage = it } }
                    }
                    item { SectionTitle(app.t("admin.payoutFiles"), Modifier, app.t("admin.payoutFilesNote")) }
                    files?.let { bank ->
                        bank.pain001?.let { problem ->
                            item {
                                Text(
                                    "${app.t("admin.payoutXmlUnavailable")} ${if (app.isWord(problem)) app.t(problem) else ""}".trim(),
                                    style = inter(13.sp, 400, Brand.accentInk),
                                )
                            }
                        }
                        if (bank.rows.isEmpty()) item { Empty(app.t("admin.payoutNoFiles")) }
                        bank.rows.forEach { file ->
                            item(key = "file-${file.id}") {
                                FileCard(file, xmlReady = bank.pain001 == null, busy = busy, download = { format -> act { download(app, context, file, format) } }) { reference ->
                                    question = MoneyQuestion(app.t("admin.payoutMarkFileTitle", "file" to file.reference), app.t("admin.payoutMarkFileBody", "reference" to reference), app.t("admin.payoutMarkSent")) {
                                        act {
                                            val answer = app.client.call(DeskApi.markPayoutSent, DeskApi.RunSent(fileId = file.id, bankReference = reference))
                                            app.toast(app.t("admin.payoutMarkedSent", "count" to answer.runs))
                                        }
                                    }
                                }
                            }
                        }
                        if (bank.total > bank.pageSize) item { Pager(bank.page, bank.pageSize, bank.total) { filesPage = it } }
                    }
                }
                item { DueSection(due) }
                item { SectionTitle(app.t("admin.payoutsHistory"), Modifier) }
                history?.let { page ->
                    if (page.rows.isEmpty()) item { Empty(app.t("admin.payoutsNoHistory")) }
                    page.rows.forEach { run -> item(key = "run-${run.id}") { HistoryCard(run) } }
                    if (page.total > page.pageSize) item { Pager(page.page, page.pageSize, page.total) { historyPage = it } }
                }
            }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
        }
    }
    question?.let { asked ->
        AlertDialog(
            onDismissRequest = { question = null },
            title = { Text(asked.title, style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() }) },
            text = { Text(asked.body, style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({ question = null; scope.launch { asked.run() } }) {
                    Text(asked.verb, style = inter(15.sp, 600, if (asked.destructive) Brand.danger else Brand.navy))
                }
            },
            dismissButton = { TextButton({ question = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** The file is handed to the share sheet, from which it goes to the bank's app or to Files; the page never decides where. */
private suspend fun download(app: AppModel, context: android.content.Context, file: BankFile, format: String) {
    val content = app.client.call(DeskApi.downloadPayoutFile, DeskApi.FileFormat(file.id, format))
    if (!shareFile(context, app.t(if (format == "csv") "admin.payoutDownloadCsv" else "admin.payoutDownloadXml"), content.filename, content.mimeType, content.content)) {
        app.toast(app.t("admin.saveFailed"))
    }
}

@Composable
private fun SectionTitle(title: String, modifier: Modifier, note: String? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
    }
}

@Composable
private fun Empty(text: String) {
    Column(PortalCard.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}

/** A word on a pale plate beside a line: what kind of line it is. */
@Composable
private fun LineTag(text: String) {
    Text(text, style = inter(11.sp, 600, Brand.muted), modifier = Modifier.clip(RoundedCornerShape(50)).background(Brand.tint).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun BatchCard(batch: PayoutBatch, admin: Boolean, busy: Boolean, prepare: () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⁨${batch.vendorName}⁩", style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Text(app.money(batch.total), style = inter(15.sp, 700, if (batch.total.fils < 0) Brand.danger else Brand.navy))
        }
        val iban = batch.iban
        if (iban != null) Text("${app.t("admin.payoutTo")} ${latin(iban)}", style = inter(13.sp, 400, Brand.muted))
        else Text(app.t("admin.payoutNoIban"), style = inter(13.sp, 600, Brand.danger))
        // A batch that nets negative sends nothing and says what the store owes.
        if (!batch.payable) Text(app.t("admin.payoutOwedBack", "amount" to app.money(Money(kotlin.math.abs(batch.total.fils)))), style = inter(13.sp, 600, Brand.danger))
        // A new payout account waits 72 hours, for an owner who did not expect the email to call NetLet.
        batch.heldUntil?.let { held ->
            Text(app.t("admin.payoutHeldUntil", "when" to shopDateTime(held, app.language)), style = inter(13.sp, 600, Brand.warningInk),
                modifier = Modifier.testTag("payout-held"))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            batch.lines.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(latin(line.reference), style = inter(13.sp, 400, Brand.body))
                    if (line.kind == "clawback") LineTag(app.t("admin.payoutClawback"))
                    if (line.kind == "fee") LineTag(app.t(if (line.reference.startsWith("FF-")) "fulfilment.packingFee" else "admin.payoutPlacementFee"))
                    Spacer(Modifier.weight(1f))
                    Text(app.money(line.amount), style = inter(13.sp, 600, if (line.amount.fils < 0) Brand.danger else Brand.navy))
                }
            }
        }
        if (admin && batch.preparable) {
            if (iban != null) NavyButton(app.t("admin.payoutPrepare"), enabled = !busy, onClick = prepare)
            else Text(app.t("admin.payoutNeedsIban"), style = inter(13.sp, 400, Brand.body))
        }
    }
}

@Composable
private fun PreparedCard(run: PreparedRun, busy: Boolean, markSent: (String) -> Unit, void: () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⁨${run.vendorName}⁩", style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Text(app.money(run.total), style = inter(15.sp, 700, Brand.navy))
        }
        Text(
            listOfNotNull(
                "${app.t("admin.payoutTo")} ${latin(run.iban ?: "—")}",
                run.fileReference?.let { app.t("admin.payoutInFile", "reference" to latin(it)) } ?: app.t("admin.payoutNotInFile"),
                run.preparedAt?.let { app.t("admin.payoutPreparedOn", "date" to shopDate(it, app.language)) },
            ).joinToString(" · "),
            style = inter(13.sp, 400, Brand.muted),
        )
        SentForm(fileTarget = false, busy = busy, submit = markSent)
        OutlineButton(app.t("admin.payoutCancel"), enabled = !busy, onClick = void)
    }
}

@Composable
private fun FileCard(file: BankFile, xmlReady: Boolean, busy: Boolean, download: (String) -> Unit, markSent: (String) -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${latin(file.reference)} · ${shopDate(file.createdAt, app.language)}", style = inter(14.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
            Text(app.money(file.total), style = inter(14.sp, 700, Brand.navy))
        }
        Text(app.t("admin.payoutFileCounts", "waiting" to file.waiting, "sent" to file.sent, "cancelled" to file.cancelled), style = inter(13.sp, 400, Brand.muted))
        if (file.waiting + file.sent > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(app.t("admin.payoutDownloadXml"), enabled = xmlReady && !busy) { download("pain001") }
                OutlineButton(app.t("admin.payoutDownloadCsv"), enabled = !busy) { download("csv") }
            }
        }
        if (file.waiting > 0) SentForm(fileTarget = true, busy = busy, submit = markSent)
    }
}

/** A bank's reference for a transfer, typed in before it is marked sent. */
@Composable
private fun SentForm(fileTarget: Boolean, busy: Boolean, submit: (String) -> Unit) {
    val app = LocalApp.current
    var reference by remember { mutableStateOf("") }
    // Pressed over an empty box: said under it, never greyed out.
    var unsaid by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(
            label = app.t("admin.payoutReference"), value = reference,
            onChange = { reference = it.take(app.reference.portal.maxBankReference); unsaid = false },
            ltr = true, problem = if (unsaid && reference.isBlank()) app.t("admin.payoutNeedReference") else null,
        )
        NavyButton(app.t(if (fileTarget) "admin.payoutMarkFileSent" else "admin.payoutMarkSent"), enabled = !busy) {
            val trimmed = reference.trim()
            if (trimmed.isEmpty()) { unsaid = true; return@NavyButton }
            submit(trimmed)
            reference = ""
            unsaid = false
        }
    }
}

/**
 * When each order's money comes to its seller, said the way the schedule
 * reads it (`PayoutWords.dueState`): no figure before the money exists.
 */
@Composable
internal fun DueSection(due: List<PayoutDue>?) {
    val app = LocalApp.current
    val rules = app.reference.portal
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(
            app.t("admin.payoutsDue"), Modifier,
            app.t("admin.payoutsDueNote", "cod" to rules.settlementCod, "cardMin" to rules.settlementCardMin, "cardMax" to rules.settlementCardMax),
        )
        when {
            due == null -> Skeleton(Modifier.fillMaxWidth().height(80.dp))
            due.isEmpty() -> Empty(app.t("admin.payoutsDueEmpty"))
            else -> Column(PortalCard) {
                due.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = Brand.cardLine)
                    val said = PayoutWords.dueState(row) { shopDate(it, app.language) }
                    val words = app.said(said.key, said.params).let { if (said.overdue) "${app.t("admin.payoutOverdue")} · $it" else it }
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(latin(row.reference), style = inter(13.sp, 600, Brand.navy))
                            Text("⁨${row.vendorName}⁩", style = inter(12.sp, 400, Brand.muted))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (PayoutWords.owedIsKnown(row)) Text(app.money(row.owed), style = inter(13.sp, 700, Brand.navy))
                            Text(
                                words,
                                style = inter(12.sp, if (said.loud) 700 else 400, when (said.tone) {
                                    "danger" -> Brand.danger; "navy" -> Brand.navy; "body" -> Brand.body; else -> Brand.muted
                                }),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A sent or sending payout, opened to show what it paid. */
@Composable
private fun HistoryCard(run: PayoutRun) {
    val app = LocalApp.current
    var open by remember(run.id) { mutableStateOf(false) }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = !open }
                .semantics { role = Role.Button; stateDescription = if (open) "open" else "closed" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("⁨${run.vendorName}⁩", style = inter(14.sp, 600, Brand.navy))
                (run.paidAt ?: run.preparedAt)?.let { Text(shopDate(it, app.language), style = inter(12.sp, 400, Brand.muted)) }
            }
            if (run.status == "prepared") StatusPill(app.t("admin.payoutBeingSent"), "navy")
            Text(app.money(run.total), style = inter(14.sp, 700, Brand.navy))
            Box { Text(if (open) "▴" else "▾", style = inter(13.sp, 600, Brand.muted)) }
        }
        if (open) {
            Text(
                listOfNotNull(run.bankReference?.let { "${app.t("admin.payoutReference")}: ${latin(it)}" } ?: app.t("admin.payoutBeingSent"), run.iban?.let { latin(it) }).joinToString(" · "),
                style = inter(12.sp, 400, Brand.muted),
            )
            run.lines.forEach { line ->
                Row {
                    Text(latin(line.reference), style = inter(12.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                    Text(app.money(line.amount), style = inter(12.sp, 600, Brand.navy))
                }
            }
        }
    }
}
