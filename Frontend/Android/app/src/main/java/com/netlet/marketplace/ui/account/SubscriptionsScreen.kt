package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.StandingOrder
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.SubscriptionsApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Subscribe & Save, the web's `AccountSubscriptions` and the iPhone's
 * `SubscriptionsView`: each standing order, how often and where, when it runs
 * next or why it is paused, and the price it will never go above. A price
 * that rose is accepted only as shown; Stop asks first. The account's row is
 * drawn only for somebody who has one.
 */
@Composable
fun SubscriptionsScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<List<StandingOrder>>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(SubscriptionsApi.mine)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { load() }
    LazyColumn(
        Modifier.fillMaxSize().background(Brand.ground),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BackChevron { go.back() }
                    Spacer(Modifier.width(12.dp))
                    Text(app.t("subscriptions.section"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                }
                Text(app.t("account.hint.subscriptions"), style = inter(14.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                if (current.data.isEmpty()) item { Text(app.t("subscriptions.none"), style = inter(14.sp, 400, Brand.muted), modifier = Card) }
                items(current.data, key = { it.id }) { order ->
                    StandingOrderCard(order, open = { order.productHandle?.let { go.product(it) } }) { scope.launch { load() } }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StandingOrderCard(order: StandingOrder, open: () -> Unit, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    val title = order.variantLabel?.let { "${order.productTitle} · $it" } ?: order.productTitle

    fun run(action: String, price: String? = null) {
        if (working) return
        working = true
        scope.launch {
            try {
                app.client.call(SubscriptionsApi.change, SubscriptionsApi.changeInput(order.id, action, price))
                app.toast(app.t("subscriptions.saved"))
                changed()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem"))
            } finally {
                working = false
            }
        }
    }

    Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemotePhoto(order.image, null, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val linked = order.productHandle != null && !order.cancelled
                Text(
                    "⁨$title⁩",
                    style = inter(15.sp, 700, if (linked) Brand.navy else Brand.ink),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = linked, onClick = open),
                )
                val every = if (order.intervalWeeks == 1) app.t("subscribe.weekly") else app.t("subscribe.weeks", "count" to order.intervalWeeks)
                val cadence = app.t("subscriptions.cadence", "count" to order.quantity, "every" to every)
                Text(order.addressLabel?.let { "$cadence · ⁨$it⁩" } ?: cadence, style = inter(13.sp, 400, Brand.body))
                Text(
                    app.t(order.statusKey, "date" to (order.nextRunOn?.let { shopDay(it, app.language) } ?: "—")),
                    style = inter(13.sp, 600, if (order.status == "paused") Brand.accentInk else Brand.ink),
                )
                if (!order.cancelled) {
                    Text(
                        order.priceNow?.let { app.t("subscriptions.prices", "now" to app.money(it), "ceiling" to app.money(order.priceCeiling)) }
                            ?: app.t("subscriptions.ceilingOnly", "ceiling" to app.money(order.priceCeiling)),
                        style = inter(12.sp, 400, Brand.muted),
                    )
                }
                order.lastRunOn?.let { last ->
                    when (order.lastOutcome) {
                        "outOfStock" -> Text(app.t("subscriptions.lastOutOfStock", "date" to shopDay(last, app.language)), style = inter(12.sp, 400, Brand.accentInk))
                        "placed" -> Text(app.t("subscriptions.lastPlaced", "date" to shopDay(last, app.language)), style = inter(12.sp, 400, Brand.muted))
                    }
                }
            }
        }
        val actions = order.actions
        if (actions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (action in actions) {
                    when (action) {
                        "acceptPrice" -> Action(app.t("subscriptions.acceptPrice", "price" to app.money(order.priceNow!!))) { run("acceptPrice", order.priceNow.amount) }
                        "skip" -> Action(app.t("subscriptions.skip")) { run("skip") }
                        "pause" -> Action(app.t("subscriptions.pause")) { run("pause") }
                        "resume" -> Action(app.t("subscriptions.resume")) { run("resume") }
                        "cancel" -> Action(app.t("subscriptions.stop"), danger = true) { stopping = true }
                    }
                }
            }
        }
    }
    if (stopping) {
        AlertDialog(
            onDismissRequest = { stopping = false },
            title = { Text(app.t("subscriptions.stopTitle", "product" to "⁨${order.productTitle}⁩"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("subscriptions.stopBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = { TextButton({ stopping = false; run("cancel") }) { Text(app.t("subscriptions.stop"), style = inter(15.sp, 600, Brand.danger)) } },
            dismissButton = { TextButton({ stopping = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

@Composable
private fun Action(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        style = inter(13.sp, 700, if (danger) Brand.danger else Brand.navy),
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
            .then(if (danger) Modifier.border(1.dp, Brand.line, RoundedCornerShape(50)) else Modifier.background(Brand.tint))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}
