package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.FinanceReport
import com.netlet.marketplace.model.FinanceRow
import com.netlet.marketplace.model.FinanceTotals
import com.netlet.marketplace.model.PayoutDue
import com.netlet.marketplace.model.PendingCashOut
import com.netlet.marketplace.model.WeeklyPayouts
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.net.FinanceApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.displayNumber
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.account.shopMonth
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * What the orders froze, reported — the web's `/admin/finance` and the
 * iPhone's `PortalFinanceView`: net, NetLet's cut, what the sellers are owed
 * and what was refunded at the top; then by seller and by month, each with
 * every step (lines, sales, refunded, net, commission, owed) so a reader can
 * check the row; each seller's weeks; when each order's money comes; and the
 * cash-outs waiting, each marked paid behind a question. Nothing here
 * recomputes a rate.
 */
@Composable
fun PortalFinance(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<FinanceReport>>(LoadState.Loading) }
    var weekly by remember { mutableStateOf<WeeklyPayouts?>(null) }
    var due by remember { mutableStateOf<List<PayoutDue>?>(null) }
    var cashOuts by remember { mutableStateOf<List<PendingCashOut>?>(null) }
    var settling by remember { mutableStateOf<PendingCashOut?>(null) }
    var busy by remember { mutableStateOf(false) }
    suspend fun <T> quietly(read: suspend () -> T): T? = try { read() } catch (failure: Throwable) {
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        null
    }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(FinanceApi.report))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
        if (state !is LoadState.Loaded) return
        weekly = quietly { app.client.call(FinanceApi.weekly) } ?: weekly
        due = quietly { app.client.call(DeskApi.payoutsDue, DeskApi.PageOnly()) } ?: due ?: emptyList()
        cashOuts = quietly { app.client.call(FinanceApi.pendingCashOuts) } ?: cashOuts ?: emptyList()
    }
    LaunchedEffect(Unit) { load() }
    PortalFrame(go, app.t("admin.financeTitle"), app.t("admin.financeNote")) {
        when (val current = state) {
            is LoadState.Loaded -> {
                val report = current.data
                if (report.truncated) item(key = "truncated") {
                    Text(app.t("admin.financeTruncated"), style = inter(13.sp, 500, Brand.danger))
                }
                if (report.totals.paidLines == 0 && report.totals.refundedLines == 0) {
                    item(key = "empty") { Plain(app.t("admin.financeEmpty")) }
                } else {
                    item(key = "headline") { Headline(report.totals) }
                    if (report.vendors.isNotEmpty()) {
                        item(key = "sellersTitle") { Heading(app.t("admin.financeBySeller")) }
                        items(report.vendors, key = { "seller-${it.vendorId}-${it.vendorName}" }) { row -> FinanceCard("⁨${row.vendorName.orEmpty()}⁩", row) }
                    }
                    if (report.months.isNotEmpty()) {
                        item(key = "monthsTitle") { Heading(app.t("admin.financeByMonth"), app.t("admin.financeMonthNote")) }
                        items(report.months, key = { "month-${it.month}" }) { row -> FinanceCard(shopMonth(row.month.orEmpty(), app.language), row) }
                    }
                    item(key = "weeksTitle") { Heading(app.t("admin.payouts"), "${app.t("admin.payoutsNote")} ${app.t("admin.payoutWeekStarts")}") }
                    val weeks = weekly
                    when {
                        weeks == null -> item(key = "weeksLoading") { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
                        weeks.vendors.isEmpty() -> item(key = "weeksEmpty") { Plain(app.t("admin.payoutsEmpty")) }
                        else -> {
                            items(weeks.vendors, key = { "weeks-${it.vendorId}-${it.vendorName}" }) { seller -> WeeksCard(seller) }
                            item(key = "weeksTotal") {
                                Text("${app.t("admin.payoutTotalOwed")}: ${app.money(weeks.owed)}", style = inter(14.sp, 700, Brand.navy))
                            }
                        }
                    }
                    item(key = "due") { DueSection(due) }
                }
                item(key = "cashOutsTitle") { Heading(app.t("admin.cashOuts"), app.t("admin.cashOutsNote")) }
                val waiting = cashOuts
                when {
                    waiting == null -> item(key = "cashOutsLoading") { Skeleton(Modifier.fillMaxWidth().height(80.dp)) }
                    waiting.isEmpty() -> item(key = "cashOutsEmpty") { Plain(app.t("admin.cashOutsEmpty")) }
                    else -> items(waiting, key = { "cash-${it.id}" }) { row -> CashOutCard(row, busy) { settling = row } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(4) { Skeleton(Modifier.fillMaxWidth().height(110.dp)) }
        }
    }
    settling?.let { row ->
        val name = row.name?.takeIf(String::isNotBlank) ?: row.email ?: row.phone?.let(::displayNumber) ?: ""
        AlertDialog(
            onDismissRequest = { settling = null },
            title = { Text(app.t("admin.markPaidTitle", "amount" to app.money(row.value), "name" to "⁨$name⁩")) },
            text = { Text(app.t("admin.markPaidBody")) },
            confirmButton = {
                NavyButton(app.t("admin.markPaid"), enabled = !busy) {
                    settling = null
                    busy = true
                    scope.launch {
                        try {
                            app.client.call(FinanceApi.settleCashOut, FinanceApi.Entry(row.id))
                            app.toast(app.t("admin.markPaidDone"))
                            cashOuts = quietly { app.client.call(FinanceApi.pendingCashOuts) } ?: cashOuts
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            app.toast(saveRefusal(app, failure))
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            dismissButton = { OutlineButton(app.t("common.cancel")) { settling = null } },
        )
    }
}

@Composable
private fun Heading(title: String, note: String? = null) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = inter(17.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
        note?.let { Text(it, style = inter(13.sp, 400, Brand.muted)) }
    }
}

@Composable
private fun Plain(text: String) {
    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = inter(15.sp, 500, Brand.body))
    }
}

/** The four figures that open the page, two by two, each with the line that explains it. */
@Composable
private fun Headline(totals: FinanceTotals) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(
                app.t("admin.financeNet"), app.money(totals.net),
                app.t("admin.financeGrossLess", "gross" to app.money(totals.gross), "refunded" to app.money(totals.refunded)),
                Modifier.weight(1f),
            )
            Tile(app.t("admin.financeCommission"), app.money(totals.commission), totals.takeRate?.let { app.t("admin.financeTakeRate", "rate" to it) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(app.t("admin.financeVendorNet"), app.money(totals.vendorNet), app.t("admin.financeOwedNote"), Modifier.weight(1f))
            Tile(
                app.t("admin.financeRefunded"), app.money(totals.refunded),
                app.t("admin.financeLineCount", "paid" to totals.paidLines, "refunded" to totals.refundedLines),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Tile(label: String, value: String, note: String?, modifier: Modifier) {
    Column(PortalCard.then(modifier).heightIn(min = 110.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = inter(12.sp, 600, Brand.muted))
        // Never cut: a figure that does not fit wraps rather than hiding its digits behind an ellipsis.
        Text(value, style = inter(18.sp, 800, Brand.navy))
        note?.let { Text(it, style = inter(11.sp, 400, Brand.body)) }
    }
}

/** A row of the report: its name, then every step a reader needs to check it, three to a line. */
@Composable
private fun FinanceCard(title: String, row: FinanceRow) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = inter(15.sp, 700, Brand.navy))
        Figures(
            listOf(
                app.t("admin.financeLinesColumn") to "${row.paidLines + row.refundedLines}",
                app.t("admin.financeSales") to app.money(row.gross),
                app.t("admin.financeRefunded") to app.money(row.refunded),
                app.t("admin.financeNet") to app.money(row.net),
                app.t("admin.financeCommission") to app.money(row.commission),
                app.t("admin.financeOwed") to app.money(row.vendorNet),
            ),
        )
    }
}

/** Figures and their labels, three to a line: seven columns do not fit a phone. */
@Composable
private fun Figures(figures: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        figures.chunked(3).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { (label, value) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = inter(11.sp, 600, Brand.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(value, style = inter(13.sp, 700, Brand.navy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A seller's weeks, Sunday to Saturday, each with what it sold, gave back, paid NetLet and is owed. */
@Composable
private fun WeeksCard(seller: WeeklyPayouts.Seller) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⁨${seller.vendorName}⁩", style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(app.money(seller.owed), style = inter(14.sp, 700, Brand.navy))
        }
        seller.weeks.forEach { week ->
            HorizontalDivider(color = Brand.cardLine)
            Text("${app.t("admin.payoutWeekColumn")} ${shopDay(week.weekStart, app.language)}", style = inter(12.sp, 600, Brand.muted))
            Figures(
                listOf(
                    app.t("admin.financeLinesColumn") to "${week.lines}",
                    app.t("admin.financeSales") to app.money(week.gross),
                    app.t("admin.financeRefunded") to app.money(week.refunded),
                    app.t("admin.financeCommission") to app.money(week.commission),
                    app.t("admin.payoutOwed") to app.money(week.owed),
                ),
            )
        }
    }
}

/** A cash-out waiting: who, how much, from which pot and when it was asked for, and Mark paid. */
@Composable
private fun CashOutCard(row: PendingCashOut, busy: Boolean, settle: () -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                row.name?.takeIf(String::isNotBlank)?.let { Text("⁨$it⁩", style = inter(14.sp, 700, Brand.navy)) }
                (row.email?.let(::latin) ?: row.phone?.let(::displayNumber))?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
            }
            Spacer(Modifier.width(8.dp))
            Text(app.money(row.value), style = inter(15.sp, 700, Brand.navy))
        }
        Text(
            listOf(
                if (row.pot == "affiliate") app.t("admin.cashOutAffiliate") else app.t("rewards.balance", "points" to row.points),
                "${app.t("admin.cashOutRequested")} ${shopDate(row.requestedAt, app.language)}",
            ).joinToString(" · "),
            style = inter(12.sp, 400, Brand.body),
        )
        NavyButton(app.t("admin.markPaid"), enabled = !busy, onClick = settle)
    }
}

