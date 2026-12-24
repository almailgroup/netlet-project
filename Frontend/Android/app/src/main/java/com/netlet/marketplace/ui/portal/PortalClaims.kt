package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.ClaimLedgerRow
import com.netlet.marketplace.model.ClaimWords
import com.netlet.marketplace.model.DamageClaim
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Damage claims — the web's `/admin/claims` and the iPhone's
 * `PortalClaimsView`: parcels that arrived damaged, charged to the company
 * frozen as carrying them. One page for three parties: a store reads the
 * claims it or its shoppers filed, a delivery company answers the ones
 * against it, and NetLet decides — final, so it asks first. NetLet and a
 * company read what each company owes above the list.
 */
@Composable
fun PortalClaims(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var tab by rememberOwnState("PortalClaims.tab") { "open" }
    val stateAnswer = rememberOwn("PortalClaims.state") { Answer<List<DamageClaim>>() }
    var state by stateAnswer
    var ledger by rememberOwnState<List<ClaimLedgerRow>>("PortalClaims.ledger") { emptyList() }
    val seller = app.seller
    suspend fun load() {
        if (app.sellerCan("delivery.view")) {
            ledger = runCatching { app.client.call(DeskApi.claimLedger) }.getOrDefault(ledger)
        }
        stateAnswer.ask(listOf(tab, app.language, seller)) { app.client.call(DeskApi.damageClaims, DeskApi.ClaimFilter(tab)) }
    }
    // Who is asking can arrive after the page opens; the ledger is theirs to read only once known.
    LaunchedEffect(tab, app.language, seller) { load() }
    PortalFrame(go, app.t("admin.claims"), app.t("admin.claimsNote")) {
        if (ledger.isNotEmpty()) {
            item(key = "ledger") {
                Text(app.t("admin.claimsLedger"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
            }
            items(ledger, key = { "ledger-${it.courierId}" }) { row ->
                Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.courierName?.let { "⁨$it⁩" } ?: "—", style = inter(14.sp, 600, Brand.navy), modifier = Modifier.weight(1f))
                        Text(app.money(row.owed), style = inter(14.sp, 700, Brand.navy))
                    }
                    Text(
                        "${app.t("admin.claimsLedgerAccepted")}: ${row.accepted} · ${app.t("admin.claimsLedgerOpen")}: ${row.open} · ${app.t("admin.claimsLedgerRejected")}: ${row.rejected}",
                        style = inter(12.sp, 400, Brand.muted),
                    )
                }
            }
        }
        item(key = "tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("open", "accepted", "rejected").forEach { option ->
                    Chip(app.t(ClaimWords.status(option)), tab == option) { tab = option }
                }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val claims = current.data
                if (claims.isEmpty()) item(key = "empty") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t("admin.claimsNone"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    items(claims, key = { it.id }) { claim -> ClaimCard(claim) { scope.launch { load() } } }
                    // The desk reads the newest hundred and says so when it reached them.
                    val page = app.reference.portal.claimPage
                    if (claims.size >= page) item(key = "capped") {
                        Text(app.t("admin.claimsCapped", "count" to page), style = inter(13.sp, 400, Brand.muted))
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
        }
    }
}

/** One claim: who filed it against whom, the items and what they cost, the company's account, and the acts that come next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClaimCard(claim: DamageClaim, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val rules = app.reference.portal
    var response by remember(claim.id) { mutableStateOf(claim.courierResponse.orEmpty()) }
    var responseUnsaid by remember(claim.id) { mutableStateOf(false) }
    var award by remember(claim.id) { mutableStateOf(claim.claimedAmount.amount) }
    var awardProblem by remember(claim.id) { mutableStateOf<String?>(null) }
    var note by remember(claim.id) { mutableStateOf("") }
    var confirming by remember(claim.id) { mutableStateOf<String?>(null) }
    var busy by remember(claim.id) { mutableStateOf(false) }
    val days = app.reference.rules.orders.claimWindowDays
    fun refusal(failure: Throwable): String {
        val key = failure.asApiError().sayKey
        return app.t(if (key == "error.serverProblem") "admin.saveFailed" else key, "days" to days)
    }
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(listOfNotNull(latin(claim.reference), claim.vendorName?.let { "⁨$it⁩" }).joinToString(" · "), style = inter(14.sp, 700, Brand.navy))
                Text(
                    listOfNotNull(
                        app.t(ClaimWords.filedBy(claim.filedAs)),
                        claim.courierName?.let { app.t("admin.claimsAgainst", "company" to "⁨$it⁩") },
                        shopDate(claim.createdAt, app.language),
                    ).joinToString(" · "),
                    style = inter(12.sp, 400, Brand.muted),
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(ClaimWords.status(claim.status)), ClaimWords.tone(claim.status))
        }
        claim.lines.forEach { line ->
            Row {
                Text("⁨${line.productTitle}⁩", style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                Text(app.money(line.lineTotal), style = inter(13.sp, 400, Brand.muted))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("admin.claimsClaimed", "amount" to app.money(claim.claimedAmount)), style = inter(13.sp, 600, Brand.navy))
            claim.awardedAmount?.let { Text(app.t("admin.claimsAwarded", "amount" to app.money(it)), style = inter(13.sp, 600, Brand.success)) }
        }
        Text("⁨${claim.description}⁩", style = inter(14.sp, 400, Brand.ink))
        // The evidence is a picture somewhere else; it is shown here, and its address opens only when pressed.
        claim.evidenceUrl?.takeIf { it.startsWith("https://") }?.let { evidence ->
            RemotePhoto(evidence, app.t("admin.claimsEvidence"), Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(10.dp)))
            OutlineButton(app.t("admin.claimsEvidence")) { runCatching { uri.openUri(evidence) } }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PortalGround).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(app.t("admin.claimsResponse"), style = inter(12.sp, 600, Brand.muted))
            Text(
                claim.courierResponse?.let { "⁨$it⁩" } ?: app.t("admin.claimsNoResponse"),
                style = inter(13.sp, 400, if (claim.courierResponse == null) Brand.muted else Brand.ink),
            )
        }
        claim.decisionNote?.takeIf(String::isNotBlank)?.let { Text("⁨$it⁩", style = inter(13.sp, 400, Brand.body)) }
        if (claim.status == "open" && app.seller?.kind == "courier") {
            HorizontalDivider(color = Brand.cardLine)
            LabeledField(
                label = app.t("admin.claimsRespondLabel"), value = response,
                onChange = { response = it.take(rules.maxClaimResponse) },
                problem = if (responseUnsaid && response.isBlank()) app.t("admin.claimsNeedResponse") else null,
            )
            // Pressable always: an empty answer is said under its box rather than greying the button out.
            NavyButton(app.t("admin.claimsRespond"), enabled = !busy) {
                if (response.isBlank()) {
                    responseUnsaid = true
                    return@NavyButton
                }
                busy = true
                scope.launch {
                    try {
                        app.client.call(DeskApi.respondToClaim, DeskApi.ClaimResponse(claim.id, response))
                        app.toast(app.t("admin.claimsResponded"))
                        changed()
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        app.toast(refusal(failure))
                    } finally {
                        busy = false
                    }
                }
            }
        }
        if (claim.status == "open" && app.sellerCan("delivery.decideClaims")) {
            HorizontalDivider(color = Brand.cardLine)
            LabeledField(
                label = app.t("admin.claimsAwardLabel"), value = award,
                onChange = { award = it; awardProblem = null },
                keyboard = KeyboardType.Decimal, ltr = true, problem = awardProblem?.let { app.t(it) },
            )
            LabeledField(label = app.t("admin.claimsNoteLabel"), value = note, onChange = { note = it.take(500) })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton(app.t("admin.claimsReject"), enabled = !busy) { confirming = "rejected" }
                NavyButton(app.t("admin.claimsAccept"), enabled = !busy) {
                    // A figure the server would refuse is said under its box before anything is asked.
                    val (_, problem) = ClaimWords.award(award, claim.claimedAmount)
                    awardProblem = problem
                    if (problem == null) confirming = "accepted"
                }
            }
        }
    }
    val asked = confirming
    if (asked != null) {
        val (amount, _) = ClaimWords.award(award, claim.claimedAmount)
        val shown = amount?.let { com.netlet.marketplace.core.Money.parse(it) } ?: claim.claimedAmount
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = {
                Text(
                    if (asked == "accepted") app.t("admin.claimsConfirmAccept", "amount" to app.money(shown), "company" to (claim.courierName?.let { "⁨$it⁩" } ?: "—"))
                    else app.t("admin.claimsConfirmReject"),
                    style = inter(18.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() },
                )
            },
            text = { Text(app.t("admin.claimsConfirmBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({
                    confirming = null
                    busy = true
                    scope.launch {
                        try {
                            app.client.call(DeskApi.decideClaim, DeskApi.claimDecision(claim.id, asked, amount, note))
                            app.toast(app.t("admin.claimsDecided"))
                            changed()
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(refusal(failure))
                        } finally {
                            busy = false
                        }
                    }
                }) {
                    Text(app.t(if (asked == "accepted") "admin.claimsAcceptShort" else "admin.claimsReject"), style = inter(15.sp, 600, if (asked == "accepted") Brand.navy else Brand.danger))
                }
            },
            dismissButton = { TextButton({ confirming = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}
