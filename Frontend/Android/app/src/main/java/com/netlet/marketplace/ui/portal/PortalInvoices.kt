package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.InvoiceListRow
import com.netlet.marketplace.model.InvoicePage
import com.netlet.marketplace.net.InvoiceApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Every invoice and credit note NetLet has issued — the web's
 * `/admin/invoices` and the iPhone's `PortalInvoicesView`: newest first, a
 * page at a time, found by its number or its order's reference on the
 * server when the search is pressed (never as it is typed), each row opening
 * the document. A credit note's total is taken away, in red.
 */
@Composable
fun PortalInvoices(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<InvoicePage>>(LoadState.Loading) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(InvoiceApi.list, InvoiceApi.Query(page, query.ifEmpty { null })))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(page, query) { load() }
    fun search() {
        page = 1
        query = typed.trim()
    }
    PortalFrame(go, app.t("admin.invoices"), app.t("admin.invoicesNote")) {
        item(key = "search") {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField(
                    label = app.t("admin.invoicesSearch"),
                    value = typed,
                    onChange = { typed = it.take(40) },
                    modifier = Modifier.weight(1f),
                    placeholder = "INV-2026-000001",
                    ltr = true,
                    onSearch = ::search,
                )
                SearchButton(app.t("admin.invoicesSearch"), ::search)
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val list = current.data
                if (list.rows.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (query.isEmpty()) "admin.invoicesNone" else "admin.invoicesNoMatch"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    items(list.rows, key = { it.number }) { row -> InvoiceRow(row) { go.invoice(row.number) } }
                    item(key = "pager") { Pager(list.page, list.pageSize, list.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(76.dp)) }
        }
    }
}

/** A magnifier the size of a thumb, beside the box it searches. */
@Composable
private fun SearchButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val stroke = 2.2.dp.toPx()
            val radius = size.width * 0.34f
            val centre = Offset(size.width * 0.42f, size.height * 0.42f)
            drawCircle(Brand.navy, radius, centre, style = Stroke(stroke))
            val reach = radius * 0.72f
            drawLine(Brand.navy, Offset(centre.x + reach, centre.y + reach), Offset(size.width * 0.94f, size.height * 0.94f), stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@Composable
private fun InvoiceRow(row: InvoiceListRow, open: () -> Unit) {
    val app = LocalApp.current
    Column(
        PortalCard.clickable(onClick = open).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(latin(row.number), style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Text(
                (if (row.isCredit) "−" else "") + app.money(row.total),
                style = inter(15.sp, 700, if (row.isCredit) Brand.danger else Brand.navy),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(app.t(if (row.isCredit) "invoice.creditNote" else "invoice.title"), if (row.isCredit) "preparing" else "shipped")
            Text("${latin(row.orderReference)} · ${shopDate(row.issuedAt, app.language)}", style = inter(12.sp, 400, Brand.muted))
        }
    }
}
