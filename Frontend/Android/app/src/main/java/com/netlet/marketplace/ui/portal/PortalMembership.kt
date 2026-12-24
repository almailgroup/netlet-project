package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AccountTyped
import com.netlet.marketplace.model.MembershipGrant
import com.netlet.marketplace.model.MembershipPage
import com.netlet.marketplace.model.MembershipReport
import com.netlet.marketplace.model.MembershipRules
import com.netlet.marketplace.model.MembershipTerms
import com.netlet.marketplace.net.MembershipDeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.ui.Answer
import com.netlet.marketplace.ui.pausedWords
import com.netlet.marketplace.ui.rememberOwn
import com.netlet.marketplace.ui.rememberOwnState
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * NetLet's membership desk — the web's `/admin/membership` and the iPhone's
 * `PortalMembershipView`: how many members, their orders and the delivery
 * NetLet carried for them; months granted to an account by its email or
 * Kuwaiti mobile; the free-delivery floor; what a month costs in points (0
 * takes it off sale); and every grant, searched on the server, Current or
 * All, each ended after a question.
 */
@Composable
fun PortalMembership(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.portal
    var report by rememberOwnState<MembershipReport?>("PortalMembership.report") { null }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var terms by rememberOwnState<MembershipTerms?>("PortalMembership.terms") { null }
    val grantsAnswer = rememberOwn("PortalMembership.grants") { Answer<MembershipPage>() }
    val grants = grantsAnswer.value.value
    var currentOnly by rememberOwnState("PortalMembership.currentOnly") { true }
    var page by rememberOwnState("PortalMembership.page") { 1 }
    var search by rememberOwnState("PortalMembership.search") { "" }
    var ending by remember { mutableStateOf<MembershipGrant?>(null) }
    var busy by remember { mutableStateOf(false) }

    val words by pausedWords(search) { page = 1 }
    suspend fun loadGrants() {
        grantsAnswer.ask(listOf(words, currentOnly, page)) { app.client.call(MembershipDeskApi.list, MembershipDeskApi.Query(currentOnly, words.ifEmpty { null }, page)) }
    }
    suspend fun load() {
        try {
            report = app.client.call(MembershipDeskApi.report)
            failure = null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (report == null) failure = error
        }
        try {
            terms = app.client.call(MembershipDeskApi.terms)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
        }
    }
    LaunchedEffect(app.language) { load() }
    LaunchedEffect(currentOnly, page, words) { loadGrants() }

    fun act(done: (suspend () -> String?), work: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                work()
                done()?.let { app.toast(it) }
                load()
                loadGrants()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                app.toast(app.t(error.asApiError().sayKey))
            } finally {
                busy = false
            }
        }
    }

    PortalFrame(go, app.t("membership.title"), app.t("membership.adminNoteWithPoints")) {
        item(key = "report") {
            val shown = report
            when {
                shown != null -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Figure(app.t("membership.reportMembers"), shown.members.toString(), Modifier.weight(1f))
                    Figure(app.t("membership.reportOrders"), shown.orders.toString(), Modifier.weight(1f))
                    Figure(app.t("membership.reportWaived"), app.money(shown.waived), Modifier.weight(1f))
                }
                failure != null -> LoadFailed(failure!!.asApiError()) { scope.launch { load() } }
                else -> Skeleton(Modifier.fillMaxWidth().height(80.dp))
            }
        }
        item(key = "grant") { GrantForm(rules.maxGrantMonths, rules.maxGrantNote, busy) { account, months, note, done ->
            act({ null }) {
                val granted = app.client.call(MembershipDeskApi.grant, MembershipDeskApi.Grant(account, months, note))
                app.toast(app.t("membership.granted", "until" to shopDate(granted.endsAt, app.language)))
                done()
            }
        } }
        terms?.let { current ->
            item(key = "terms") {
                TermsCard(current, busy) { floor -> act({ app.t("admin.saved") }) { app.client.call(MembershipDeskApi.setTerms, MembershipDeskApi.termsInput(floor)) } }
            }
            item(key = "points") {
                PointsCard(current, busy) { points -> act({ app.t("admin.saved") }) { app.client.call(MembershipDeskApi.setPointsPrice, MembershipDeskApi.PointsPrice(points.toString())) } }
            }
        }
        item(key = "grantsTitle") {
            Text(app.t("membership.grantsTitle"), style = inter(18.sp, 700, Brand.navy), modifier = Modifier.padding(top = 6.dp).semantics { heading() })
        }
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(label = app.t("membership.search"), value = search, onChange = { search = it.take(160) }, keyboard = KeyboardType.Email)
                Text(app.t("membership.searchHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        item(key = "views") {
            val counts = grants?.counts
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(counts?.let { "${app.t("membership.filterCurrent")} ${it.current}" } ?: app.t("membership.filterCurrent"), currentOnly) {
                    if (!currentOnly) { currentOnly = true; page = 1 }
                }
                Chip(counts?.let { "${app.t("support.filterAll")} ${it.all}" } ?: app.t("support.filterAll"), !currentOnly) {
                    if (currentOnly) { currentOnly = false; page = 1 }
                }
            }
        }
        grants?.let { list ->
            if (list.rows.isEmpty()) item(key = "none") {
                Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(app.t(if (search.isBlank()) "membership.none" else "membership.noMatch"), style = inter(15.sp, 500, Brand.body))
                }
            } else {
                items(list.rows, key = { it.id }) { row -> GrantRow(row, busy) { ending = row } }
                item(key = "pager") { Pager(list.page, list.pageSize, list.total) { page = it } }
            }
        }
        (grantsAnswer.value as? LoadState.Failed)?.let { item(key = "grantsFailed") { LoadFailed(it.error) { scope.launch { loadGrants() } } } }
    }

    ending?.let { row ->
        AlertDialog(
            onDismissRequest = { ending = null },
            title = { Text(app.t("membership.endTitle", "email" to latin(row.who)), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("membership.endBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton(onClick = {
                    ending = null
                    act({ app.t("membership.ended") }) { app.client.call(MembershipDeskApi.end, MembershipDeskApi.RowId(row.id)) }
                }) { Text(app.t("membership.end"), style = inter(15.sp, 700, Brand.danger)) }
            },
            dismissButton = { TextButton(onClick = { ending = null }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** One figure on the portal's surface. */
@Composable
private fun Figure(label: String, value: String, modifier: Modifier) {
    // Each the row's height, so a label that wraps never leaves its neighbours short.
    Column(PortalCard.then(modifier).fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = inter(20.sp, 700, Brand.navy))
        Text(label, style = inter(13.sp, 500, Brand.body))
    }
}

/** Months granted to an account by its email or mobile: the account's problem said under its box with Grant. */
@Composable
private fun GrantForm(maxMonths: Int, maxNote: Int, busy: Boolean, grant: (String, Int, String?, () -> Unit) -> Unit) {
    val app = LocalApp.current
    var account by remember { mutableStateOf("") }
    var months by remember { mutableStateOf(3.coerceAtMost(maxMonths)) }
    var note by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("membership.grantTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        Text(app.t("membership.grantNoteByPhone"), style = inter(13.sp, 400, Brand.muted))
        LabeledField(
            label = app.t("membership.account"),
            value = account,
            onChange = { account = it.take(254) },
            keyboard = KeyboardType.Email,
            ltr = true,
            problem = if (tried) AccountTyped.problem(account)?.let { app.t(it) } else null,
        )
        Text(app.t("membership.months"), style = inter(14.sp, 600, Brand.ink))
        MenuChoice(months.toString(), app.t("membership.months"), (1..maxMonths).map { it to it.toString() }) { months = it }
        LabeledField(label = app.t("membership.why"), value = note, onChange = { note = it.take(maxNote) })
        NavyButton(app.t("membership.grant"), Modifier.fillMaxWidth(), enabled = !busy) {
            tried = true
            if (AccountTyped.problem(account) != null) return@NavyButton
            grant(account.trim(), months, note.trim().ifEmpty { null }) {
                account = ""
                note = ""
                tried = false
            }
        }
    }
}

/** The free-delivery floor a member's order must reach; nothing is no floor. */
@Composable
private fun TermsCard(terms: MembershipTerms, busy: Boolean, save: (String?) -> Unit) {
    val app = LocalApp.current
    var floor by remember(terms.freeDeliveryOver) { mutableStateOf(terms.freeDeliveryOver.orEmpty()) }
    var tried by remember { mutableStateOf(false) }
    val wrong = MembershipRules.floorProblem(floor)
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("membership.termsTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(
            label = app.t("membership.freeOverLabel"),
            value = floor,
            onChange = { floor = it.take(16) },
            keyboard = KeyboardType.Decimal,
            ltr = true,
            placeholder = "0.000",
            problem = if (tried && wrong) app.t("offers.badAmount") else null,
        )
        Text(app.t("membership.freeOverHint"), style = inter(12.sp, 400, Brand.muted))
        OutlineButton(app.t("admin.save"), enabled = !busy) {
            tried = true
            if (wrong) return@OutlineButton
            save(MembershipRules.floorSent(floor))
        }
    }
}

/** What a month costs in NetLet points; 0 takes membership off sale. */
@Composable
private fun PointsCard(terms: MembershipTerms, busy: Boolean, save: (Int) -> Unit) {
    val app = LocalApp.current
    var typed by remember(terms.pointsPerMonth) { mutableStateOf(terms.pointsPerMonth?.toString().orEmpty()) }
    var tried by remember { mutableStateOf(false) }
    val points = MembershipRules.pointsPrice(typed)
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(app.t("membership.pointsPriceTitle"), style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        LabeledField(
            label = app.t("membership.pointsPriceLabel"),
            value = typed,
            onChange = { typed = it.take(12) },
            keyboard = KeyboardType.Number,
            ltr = true,
            placeholder = "0",
            problem = if (tried && points == null) app.t("membership.badPrice") else null,
        )
        Text(app.t("membership.pointsPriceHint"), style = inter(12.sp, 400, Brand.muted))
        OutlineButton(app.t("admin.save"), enabled = !busy) {
            tried = true
            save(points ?: return@OutlineButton)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrantRow(row: MembershipGrant, busy: Boolean, end: () -> Unit) {
    val app = LocalApp.current
    val state = row.state()
    // An account with a phone alone is named by its number; its name goes under it.
    val showsName = row.email.isNullOrEmpty() && row.phone != null && !row.name.isNullOrEmpty()
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (row.email.isNullOrEmpty()) row.who else latin(row.who), style = inter(15.sp, 700, Brand.navy))
            StatusPill(app.t(MembershipRules.stateKey(state)), when (state) { "active" -> "good"; "queued" -> "navy"; else -> "muted" })
        }
        if (showsName) Text("⁨${row.name}⁩", style = inter(13.sp, 400, Brand.body))
        Text(
            app.t("membership.span", "from" to shopDate(row.startsAt, app.language), "to" to shopDate(row.endsAt, app.language)),
            style = inter(12.sp, 400, Brand.muted),
        )
        row.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = inter(13.sp, 400, Brand.body)) }
        if (row.endable()) OutlineButton(app.t("membership.end"), Modifier.padding(top = 4.dp), enabled = !busy) { end() }
    }
}
