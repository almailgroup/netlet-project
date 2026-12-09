package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AffiliateDeskWords
import com.netlet.marketplace.model.AffiliatePage
import com.netlet.marketplace.model.AffiliateRow
import com.netlet.marketplace.model.PortalPage
import com.netlet.marketplace.net.AffiliateDeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.countText
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The affiliate programme's members — the web's `/admin/affiliates` and the
 * iPhone's `PortalAffiliatesView`: searched on the server after a pause by
 * name, email or code, narrowed by state with how many are in each, each
 * member with their code, where they share, what their links earned, and the
 * door — suspend, reinstate, or let in an application left from before
 * joining was instant.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortalAffiliates(go: Go, start: PortalPage.Affiliates) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf(start.view) }
    var search by remember { mutableStateOf(start.query.orEmpty()) }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<AffiliatePage>>(LoadState.Loading) }
    var busy by remember { mutableStateOf<Int?>(null) }
    val ceiling = AffiliateDeskWords.ceiling(app.reference.portal.maxAffiliatePercent)

    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(AffiliateDeskApi.list, AffiliateDeskApi.Query(page, view.ifEmpty { null }, search.trim().ifEmpty { null })))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(view, page, app.language) { load() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        if (state !is LoadState.Loaded) return@LaunchedEffect
        delay(300)
        if (page != 1) page = 1 else load()
    }

    fun update(row: AffiliateRow, status: String) {
        busy = row.id
        scope.launch {
            try {
                app.client.call(AffiliateDeskApi.update, AffiliateDeskApi.Update(row.id, status))
                app.toast(app.t("admin.affiliateSaved"))
                load()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(app.t(failure.asApiError().sayKey))
            } finally {
                busy = null
            }
        }
    }

    PortalFrame(go, app.t("admin.affiliates"), app.t("admin.affiliatesNote", "ceiling" to ceiling)) {
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LabeledField(label = app.t("admin.affiliatesSearch"), value = search, onChange = { search = it.take(160) }, keyboard = KeyboardType.Email)
                Text(app.t("admin.affiliatesSearchHint"), style = inter(12.sp, 400, Brand.muted))
            }
        }
        item(key = "views") {
            val counts = (state as? LoadState.Loaded)?.data?.counts
            // The choices wrap onto a second line, never scroll sideways: a cut-off chip reads as broken.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AffiliateDeskWords.views(counts, view).forEach { option ->
                    val word = app.t(if (option.isEmpty()) "admin.statusAll" else AffiliateDeskWords.statusKey(option))
                    val count = counts?.let { if (option.isEmpty()) it.values.sum() else it[option] ?: 0 }
                    Chip(if (count == null) word else "$word $count", view == option) {
                        if (view != option) { view = option; page = 1 }
                    }
                }
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.rows.isEmpty()) item(key = "none") {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            app.t(if (search.isBlank() && view.isEmpty()) "admin.affiliatesNone" else "admin.affiliatesNoMatch"),
                            style = inter(15.sp, 500, Brand.body),
                        )
                    }
                } else {
                    items(current.data.rows, key = { it.id }) { row -> AffiliateCard(row, busy != null) { update(row, it) } }
                    item(key = "pager") { Pager(current.data.page, current.data.pageSize, current.data.total) { page = it } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(3) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
    }
}

/**
 * A member earns NetLet points — the programme's share and each store's own
 * rate — so there is no rate here: who they are, what their links earned,
 * and the door.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AffiliateCard(row: AffiliateRow, busy: Boolean, move: (String) -> Unit) {
    val app = LocalApp.current
    Column(PortalCard.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("⁨${row.displayName}⁩", style = inter(16.sp, 700, Brand.navy))
            Text(latin(row.code), style = inter(13.sp, 500, Brand.muted))
            StatusPill(
                app.t(AffiliateDeskWords.statusKey(row.status)),
                when (row.status) { "active" -> "good"; "suspended" -> "danger"; else -> "warning" },
            )
        }
        Text(
            listOfNotNull(
                row.name?.takeIf { it.isNotBlank() }?.let { "⁨$it⁩" },
                row.contact?.let { if (row.email.isNullOrEmpty()) it else latin(it) },
                shopDate(row.createdAt, app.language),
            ).joinToString(" · "),
            style = inter(12.sp, 400, Brand.muted),
        )
        row.channel?.takeIf { it.isNotBlank() }?.let {
            Text("${app.t("affiliate.channel")}: ${latin(it)}", style = inter(13.sp, 400, Brand.body))
        }
        Text(
            app.t("admin.affiliateStats", "orders" to countText(row.paidOrders), "points" to countText(row.points)),
            style = inter(14.sp, 500, Brand.ink),
        )
        if (row.earned.fils != 0L) Text(app.t("admin.affiliateEarlier", "earned" to app.money(row.earned)), style = inter(13.sp, 400, Brand.body))
        if (row.status != "active") {
            NavyButton(app.t(if (row.status == "pending") "admin.affiliateApprove" else "admin.affiliateReinstate"), enabled = !busy) { move("active") }
        } else {
            OutlineButton(app.t("admin.affiliateSuspend"), enabled = !busy) { move("suspended") }
        }
    }
}
