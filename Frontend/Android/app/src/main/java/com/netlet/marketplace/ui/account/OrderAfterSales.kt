package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.OrderDetail
import com.netlet.marketplace.model.OrderLine
import com.netlet.marketplace.model.OrderSteps
import com.netlet.marketplace.model.ShopperReturn
import com.netlet.marketplace.net.AfterSalesApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch


/** A list inside a sentence, joined with the page's own comma (the web's `listText`). */
fun listText(app: AppModel, items: List<String>): String = items.joinToString(if (app.language == com.netlet.marketplace.core.Language.AR) "، " else ", ")

/** The four steps a parcel goes through, in order (`stepsForOrder`). */
/** The four steps a parcel goes through, as the server names them (`TRACK_STEPS`). */
val PARCEL_STEPS = listOf("placed", "preparing", "onTheWay", "delivered")

/**
 * Where a parcel is now, as a dictionary key. The server says "onTheWay" for a
 * parcel a driver has (`STEP_OF`'s shipped); it was read as "shipped" here, so a
 * parcel on its way was said to be delivered with its first step lit.
 */
fun stepKey(step: String): String = when (step) {
    "placed" -> "track.placed"
    "preparing" -> "track.preparing"
    "onTheWay", "shipped" -> "track.onTheWay"
    else -> "track.delivered"
}

/** Where a parcel is now, in words. */
fun stepWords(app: AppModel, step: String): String = app.t(stepKey(step))

/**
 * What the store says is still to come — the web's `usePromiseText`: only
 * facts are dated, the rest is the store's estimate.
 */
fun promiseWords(app: AppModel, parcel: OrderSteps.Parcel): String? {
    parcel.deliveredAt?.let { return app.t("track.deliveredOn", "date" to shopDate(it, app.language)) }
    val promise = parcel.promise ?: return null
    return when (promise.kind) {
        "madeToOrder" -> app.t("track.madeToOrder")
        "preorder" -> promise.at?.let { app.t("track.preorder", "date" to shopDate(it, app.language)) } ?: app.t("track.preorderOpen")
        "window" -> {
            val from = promise.from?.let { shopDate(it, app.language) } ?: return null
            val to = promise.to?.let { shopDate(it, app.language) } ?: return null
            when {
                promise.late -> app.t("track.late", "date" to to)
                from == to -> app.t("track.expectedOn", "date" to from)
                else -> app.t("track.expected", "from" to from, "to" to to)
            }
        }
        else -> null
    }
}

/** One parcel: where it is in large type, the store's estimate, and the four steps as one row. */
@Composable
fun ParcelTrack(parcel: OrderSteps.Parcel) {
    val app = LocalApp.current
    val at = PARCEL_STEPS.indexOf(parcel.step).coerceAtLeast(0)
    val delivered = parcel.step == "delivered"
    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        parcel.vendorName?.let { Text(app.t("track.from", "store" to it), style = inter(13.sp, 500, Brand.muted)) }
        Text(stepWords(app, parcel.step), style = inter(20.sp, 700, if (delivered) Brand.success else Brand.navy))
        promiseWords(app, parcel)?.let { Text(it, style = inter(14.sp, 400, if (parcel.promise?.late == true) Brand.accentInk else Brand.body)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PARCEL_STEPS.forEachIndexed { index, step ->
                val done = index < at || delivered
                val now = index == at && !delivered
                Box(
                    Modifier.size(if (now) 18.dp else 14.dp).clip(CircleShape)
                        .background(
                            when {
                                delivered -> Brand.success
                                done -> Brand.navy
                                now -> Brand.orange
                                else -> Brand.line
                            },
                        )
                        .semantics {
                            contentDescription = app.t(
                                when { done -> "track.stepDone"; now -> "track.stepNow"; else -> "track.stepNext" },
                                "step" to stepWords(app, step),
                            )
                        },
                )
                if (index < PARCEL_STEPS.lastIndex) Box(
                    Modifier.weight(1f).height(3.dp).padding(horizontal = 4.dp)
                        .background(if (index < at || delivered) (if (delivered) Brand.success else Brand.navy) else Brand.line),
                )
            }
        }
    }
}

/** Whether an item can go back, said under it: until when, or why not (`returnStateFor`'s reason). */
@Composable
fun LineReturnWindow(line: OrderLine) {
    val app = LocalApp.current
    val state = line.returnState ?: return
    if (state.returnable) {
        // Until when it can go back; the return itself is the bar's, once the item is chosen.
        if (state.closesAt != null && state.daysLeft != null) {
            Text(app.t("returns.openUntil", "date" to shopDate(state.closesAt, app.language), "days" to state.daysLeft), style = inter(12.sp, 400, Brand.body))
        }
    } else if (line.fulfilment == "delivered") {
        // Why an item that arrived cannot go back; an item still coming says where it is instead.
        state.reason?.let { Text(app.t(it), style = inter(12.sp, 400, Brand.muted)) }
    }
}

/** A line's newest return (the server lists them newest first), never a withdrawn one. */
fun OrderDetail.latestReturn(lineId: Int): com.netlet.marketplace.model.OrderReturnRef? =
    returns.firstOrNull { it.orderItemId == lineId }?.takeIf { it.status != "cancelled" }

/**
 * Where an item's return stands (the iPhone's `OrderCarePanels` status): refund
 * or exchange, its state and whether a rule decided it, what happens next, the
 * refund or the replacement, a reason it was declined and the day it was asked;
 * and Withdraw while nobody has collected it, which the server asks again.
 */
@Composable
fun LineReturnStatus(detail: OrderDetail, line: OrderLine, onChanged: () -> Unit) {
    val app = LocalApp.current
    val request = detail.latestReturn(line.id) ?: return
    val scope = rememberCoroutineScope()
    var sending by remember(request.id) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val head = buildString {
            append(app.t(if (request.kind == "exchange") "returns.kindExchange" else "returns.kindRefund"))
            append(" · ")
            append(app.t(returnStatusKey(request.status)))
        }
        val auto = if (request.decidedBy == "auto" && request.status != "requested") " · " + app.t("returns.decidedAutomatically") else ""
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append(head)
                if (auto.isNotEmpty()) {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = Brand.muted, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal))
                    append(auto)
                    pop()
                }
            },
            style = inter(13.sp, 600, Brand.navy),
        )
        Text(returnNextWords(app, request), style = inter(13.sp, 400, Brand.body))
        if (request.mayWithdraw) {
            Box(
                Modifier.heightIn(min = 36.dp).clickable(enabled = !sending, role = Role.Button) {
                    sending = true
                    scope.launch {
                        try {
                            app.client.call(AfterSalesApi.cancelReturn, AfterSalesApi.ReturnId(request.id))
                            app.toast(app.t("returns.toastCancelled"))
                            onChanged()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(app.t(failure.asApiError().sayKey))
                        } finally {
                            sending = false
                        }
                    }
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(app.t("returns.withdraw"), style = inter(13.sp, 600, Brand.danger))
            }
        }
    }
}

/** A return's state as its message key (`returns.status…`). */
fun returnStatusKey(status: String): String = "returns.status" + status.replaceFirstChar { it.uppercase() }

/** The money refunded, or on its way, and what went back to the gift card and points. */
internal fun refundWords(app: AppModel, amount: com.netlet.marketplace.core.Money?, storedBack: com.netlet.marketplace.core.Money?, paid: Boolean, owed: String = "returns.refundDue", write: (com.netlet.marketplace.core.Money) -> String = { it.exact(app.language) }): String {
    val said = com.netlet.marketplace.model.RefundSaid.of(amount, storedBack)
    return listOfNotNull(
        said.cash?.let { app.t(if (paid) "returns.refundPaid" else owed, "amount" to write(it)) },
        said.stored?.let { app.t("returns.storedBack", "amount" to write(it)) },
    ).joinToString(" ")
}

/** What happens next, then why it was declined and the day it was asked, as the iPhone joins them. */
internal fun returnNextWords(app: AppModel, request: com.netlet.marketplace.model.OrderReturnRef): String {
    val parts = mutableListOf<String>()
    when (request.status) {
        "approved" -> parts += app.t("returns.nextApproved")
        "requested" -> parts += app.t("returns.nextRequested")
        "review" -> parts += app.t("returns.nextReview")
        "collected" -> parts += app.t("returns.nextCollected")
        "refunded" -> parts += refundWords(app, request.refundAmount, request.storedBack, request.refundPaidAt != null)
        "exchanged" -> request.replacementReference?.let { parts += app.t("returns.replacementSent") + " ⁦" + it + "⁩" }
    }
    request.declineReason?.takeIf { it.isNotBlank() }?.let { parts += if (app.isWord(it)) app.t(it) else it }
    request.createdAt?.let { parts += shopDate(it, app.language) }
    return parts.joinToString(" ")
}

/** Asking for a return: refund or exchange, why, and a note — said under its box with the press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReturnSheet(reference: String, line: OrderLine, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("refund") }
    var reason by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val reasonProblem = if (tried && reason == null) app.t("returns.needsReason") else null
    val noteProblem = if (tried && reason == "other" && note.isBlank()) app.t("returns.needsReason") else null
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(app.t("returns.start"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(line.productTitle, style = inter(14.sp, 500, Brand.body))
            Text(app.t("returns.whatInstead"), style = inter(15.sp, 700, Brand.ink))
            for (choice in listOf("refund", "exchange")) {
                Choice(app.t(if (choice == "refund") "returns.kindRefund" else "returns.kindExchange"), kind == choice) { kind = choice }
            }
            Text(app.t("returns.why"), style = inter(15.sp, 700, Brand.ink))
            for (choice in AfterSalesApi.REASONS) {
                Choice(app.t("returns.reason" + choice.replaceFirstChar { it.uppercase() }), reason == choice) { reason = choice }
            }
            reasonProblem?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
            LabeledField(app.t(if (reason == "other") "returns.noteRequired" else "returns.noteOptional"), note, { note = it }, problem = noteProblem)
            NavyButton(app.t("returns.submit"), Modifier.fillMaxWidth(), enabled = !busy) {
                tried = true
                val chosen = reason ?: return@NavyButton
                if (chosen == "other" && note.isBlank()) return@NavyButton
                busy = true
                scope.launch {
                    try {
                        val answer = app.client.call(AfterSalesApi.requestReturn, AfterSalesApi.AskReturn(reference, line.id, kind, chosen, note.trim().ifEmpty { null }))
                        app.toast(
                            app.t(
                                when (answer.status) {
                                    "approved" -> "returns.toastApproved"
                                    "declined" -> "returns.toastDeclined"
                                    else -> "returns.toastRequested"
                                },
                            ),
                        )
                        onDone()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { busy = false }
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, chosen: Boolean, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(chosen, role = Role.RadioButton, onClick = onChoose).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Brand.navy))
        Spacer(Modifier.width(10.dp))
        Text(label, style = inter(15.sp, 500, Brand.ink))
    }
}

/** Returns and refunds: every request across the shopper's orders, newest first, each with where it stands. */
@Composable
fun ReturnsScreen(go: Go) {
    val app = LocalApp.current
    val stateAnswer = rememberOwn("ReturnsScreen.state") { Answer<List<ShopperReturn>>() }
    var state by stateAnswer
    val scope = rememberCoroutineScope()
    suspend fun load() {
        stateAnswer.ask { app.client.call(AfterSalesApi.myReturns) }
    }
    LaunchedEffect(Unit) { load() }
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BackChevron { go.back() }
                Spacer(Modifier.width(12.dp))
                Text(app.t("orders.viewReturns"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item {
                    Column(Card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.t("returns.mineEmpty"), style = inter(17.sp, 700, Brand.ink))
                        Text(app.t("returns.mineEmptyNote"), style = inter(14.sp, 400, Brand.body))
                    }
                }
                items(current.data, key = { it.id }) { request -> ReturnRequestRow(request, go) }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
        }
    }
}

/** One return or refund asked for: the item, refund or exchange, where it stands and what is owed back. */
@Composable
internal fun ReturnRequestRow(request: ShopperReturn, go: Go) {
    val app = LocalApp.current
    Row(Card.clickable { go.order(request.orderReference) }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RemotePhoto(request.photo, null, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(request.productTitle, style = inter(15.sp, 600, Brand.ink), maxLines = 2)
            Text(app.t(if (request.kind == "exchange") "returns.kindExchange" else "returns.kindRefund"), style = inter(13.sp, 400, Brand.body))
            Text(app.t("returns.status" + request.status.replaceFirstChar { it.uppercase() }), style = inter(14.sp, 700, Brand.navy))
            if (request.refundAmount != null) {
                Text(refundWords(app, request.refundAmount, request.storedBack, request.refundPaidAt != null), style = inter(13.sp, 500, Brand.success))
            }
            request.declineReason?.let { Text(app.t(it), style = inter(13.sp, 400, Brand.danger)) }
            Text(request.orderReference, style = inter(12.sp, 400, Brand.muted))
        }
    }
}

/**
 * A warranty claim on one item (the iPhone's `WarrantySheet`): the store's own
 * warranty words, what stopped working — held to the server's rule
 * (`ClaimWording.problemIssue`) and said under its box with the press — and up
 * to four photos. The store answers with a repair, a replacement or a refund.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarrantySheet(reference: String, line: OrderLine, onClose: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.afterSales.warranty
    var problem by remember { mutableStateOf("") }
    val photos = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val uploading = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var tried by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val issue = com.netlet.marketplace.model.ClaimWording.problemIssue(problem, rules.minProblem, rules.maxProblem)
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Brand.surface, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(app.t("warranty.title"), style = inter(20.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
            Text(app.t("warranty.note"), style = inter(13.sp, 400, Brand.muted))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RemotePhoto(line.photo, null, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(line.productTitle, style = inter(14.sp, 600, Brand.ink), maxLines = 2)
                    line.variantLabel?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
                }
            }
            val terms = line.warrantyTerms?.takeIf { it.isNotBlank() }
            Text(
                if (terms != null) app.t("warranty.storeTerms") + " ⁨" + terms + "⁩" else app.t("warranty.noTerms"),
                style = inter(13.sp, 400, Brand.muted),
            )
            MessageBox(app.t("warranty.problem"), problem, { problem = it }, if (tried) issue?.let { app.t(it) } else null)
            ShopperPhotoStrip(photos, uploading, rules.maxPhotos, app.t("warranty.photos"), null)
            NavyButton(app.t("warranty.send"), Modifier.fillMaxWidth(), enabled = !busy && uploading.intValue == 0) {
                tried = true
                if (issue != null || busy) return@NavyButton
                busy = true
                scope.launch {
                    try {
                        app.client.call(AfterSalesApi.fileWarranty, AfterSalesApi.FileWarranty(reference, line.id, problem.trim(), photos.toList()))
                        app.toast(app.t("warranty.sent"))
                        onDone()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(app.t(failure.asApiError().sayKey))
                    } finally { busy = false }
                }
            }
        }
    }
}

/**
 * The warranty claims on this order, with where each stands (the iPhone's
 * `WarrantyClaimsList`): what was said and shown, the store's remedy and
 * words, when it was filed, and Withdraw while nobody has answered.
 */
@Composable
fun WarrantyClaimsList(detail: OrderDetail, onChanged: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var withdrawing by remember { mutableStateOf<Int?>(null) }
    if (detail.warranty.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("warranty.claims"), style = inter(17.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
        for (claim in detail.warranty) {
            val item = detail.lines.firstOrNull { it.id == claim.orderItemId }?.productTitle.orEmpty()
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.surface)
                    .border(1.dp, Brand.cardLine, RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(app.t("warranty.claimOn", "item" to "⁨$item⁩"), style = inter(14.sp, 700, Brand.navy), maxLines = 2, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    ClaimStagePill(claim.stage)
                }
                Text(claim.problem, style = inter(14.sp, 400, Brand.ink))
                if (claim.photos.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (photo in claim.photos) RemotePhoto(photo, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
                }
                claim.remedy?.let { Text(app.t(com.netlet.marketplace.model.ClaimWording.remedy(it)), style = inter(13.sp, 700, Brand.navy)) }
                claim.response?.takeIf { it.isNotBlank() }?.let { words ->
                    Text(
                        app.t("warranty.storeSaid") + " ⁨" + words + "⁩",
                        style = inter(13.sp, 400, Brand.ink),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.tint).padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Text(app.t("warranty.filedOn", "date" to shopDate(claim.createdAt, app.language)), style = inter(12.sp, 400, Brand.muted))
                if (claim.stage == "returning") Text(app.t("warranty.followReturn"), style = inter(12.sp, 400, Brand.muted))
                if (claim.mayWithdraw) Text(
                    app.t("warranty.withdraw"),
                    style = inter(13.sp, 700, Brand.danger),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = withdrawing == null) {
                        withdrawing = claim.id
                        scope.launch {
                            try {
                                app.client.call(AfterSalesApi.withdrawWarranty, AfterSalesApi.ClaimId(claim.id))
                                app.toast(app.t("warranty.withdrawn"))
                                onChanged()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(app.t(failure.asApiError().sayKey))
                            } finally { withdrawing = null }
                        }
                    }.semantics { role = Role.Button }.padding(vertical = 12.dp),
                )
            }
        }
    }
}

/** Where a claim stands, one word the shopper and the store both read. */
@Composable
private fun ClaimStagePill(stage: String) {
    val app = LocalApp.current
    val (fill, ink) = when (stage) {
        "done" -> Brand.successFill to Brand.success
        "declined" -> Brand.dangerWash to Brand.danger
        "withdrawn" -> Brand.wash to Brand.body
        "repairing", "returning" -> Brand.tint to Brand.navy
        else -> Brand.warningWash to Brand.warningInk
    }
    Text(
        app.t(com.netlet.marketplace.model.WarrantyWords.stage(stage)),
        style = inter(12.sp, 600, ink),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(fill).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
