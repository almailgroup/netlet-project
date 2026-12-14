package com.netlet.marketplace.ui.product

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.model.StandingOrder
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.SubscriptionsApi
import com.netlet.marketplace.ui.LocalGo
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.account.shopDay
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset

/** Kuwait's day today: a standing order's first delivery is a Kuwaiti day, whatever zone the phone is in. */
internal fun kuwaitToday(): LocalDate = LocalDate.now(ZoneOffset.ofHours(3))

/**
 * Subscribe & Save — the web's `SubscribePanel`, the iPhone's: drawn where the
 * store offers standing orders on an option that can be bought now (not a
 * pre-order) and NetLet has the feature on. The subscriber's price and the
 * promise that a delivery is never charged above it without asking; opened,
 * how often, the first delivery (tomorrow to sixty days on, a Kuwaiti day)
 * and where it goes, and Subscribe at the price shown (`expectPrice`, so a
 * price that moved since is refused rather than promised unseen).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubscribePanel(product: Product, variant: ProductVariant, quantity: Int) {
    val app = LocalApp.current
    val go = LocalGo.current
    val scope = rememberCoroutineScope()
    val offer = product.subscription ?: return
    val percent = offer.savingPercent
    val unit = StandingOrder.subscriberPrice(variant.price, percent)
    val count = quantity.coerceIn(1, 20)
    var open by remember(variant.id) { mutableStateOf(false) }
    val intervals = app.reference.rules.account.subscriptionIntervals
    var interval by remember { mutableIntStateOf(if (2 in intervals) 2 else intervals.firstOrNull() ?: 1) }
    var daysAhead by remember { mutableIntStateOf(1) }
    var picking by remember { mutableStateOf(false) }
    var book by remember { mutableStateOf<LoadState<List<SavedAddress>>>(LoadState.Loading) }
    var addressId by remember { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }

    suspend fun readBook() {
        book = LoadState.Loading
        book = try { LoadState.Loaded(app.client.call(AccountApi.addresses)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(open) { if (open && book !is LoadState.Loaded) readBook() }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint.copy(alpha = 0.6f))
            .padding(14.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            if (percent > 0) app.t("subscribe.titleSave", "percent" to StandingOrder.percentText(percent)) else app.t("subscribe.title"),
            style = inter(15.sp, 800, Brand.navy),
        )
        Text(
            if (percent > 0) app.t("subscribe.priceSave", "price" to app.price(unit), "was" to app.price(variant.price))
            else app.t("subscribe.price", "price" to app.price(unit)),
            style = inter(14.sp, 400, Brand.ink),
        )
        Text(app.t("subscribe.promise", "price" to app.price(unit)), style = inter(12.sp, 400, Brand.muted))
        if (!open) {
            val signedIn = app.session.user != null
            OutlineButton(app.t(if (signedIn) "subscribe.start" else "subscribe.signIn")) {
                if (signedIn) open = true else go?.tab(Tab.PROFILE)
            }
            return@Column
        }
        Text(app.t("subscribe.every"), style = inter(14.sp, 600, Brand.ink))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (weeks in intervals) {
                Choice(
                    if (weeks == 1) app.t("subscribe.weekly") else app.t("subscribe.weeks", "count" to weeks),
                    chosen = weeks == interval,
                ) { interval = weeks }
            }
        }
        Text(app.t("subscribe.firstDelivery"), style = inter(14.sp, 600, Brand.ink))
        // The phone's own calendar, tomorrow to sixty days on, Kuwait's days whatever zone the phone is in.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(Brand.surface)
                .border(1.dp, Brand.line, RoundedCornerShape(12.dp)).clickable { picking = true }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                shopDay(kuwaitToday().plusDays(daysAhead.toLong()).toString(), app.language),
                style = inter(15.sp, 600, Brand.ink),
                modifier = Modifier.weight(1f),
            )
            Text(app.t("profile.change"), style = inter(14.sp, 700, Brand.navy))
        }
        if (picking) FirstDeliveryPicker(daysAhead, onDismiss = { picking = false }) { daysAhead = it; picking = false }
        when (val current = book) {
            is LoadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("delivery.loadFailed"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                Text(
                    app.t("home.refreshCatalog"),
                    style = inter(13.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { readBook() } }.padding(6.dp),
                )
            }
            is LoadState.Loaded -> if (current.data.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.t("subscribe.needAddress"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                    Text(
                        app.t("subscribe.addAddress"),
                        style = inter(13.sp, 700, Brand.navy),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { go?.addresses() }.padding(6.dp),
                    )
                }
            } else {
                Text(app.t("subscribe.deliverTo"), style = inter(14.sp, 600, Brand.ink))
                val chosenId = addressId ?: current.data.first().id
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (address in current.data) Choice("⁨${address.label}⁩", chosen = address.id == chosenId) { addressId = address.id }
                }
            }
            else -> Text("…", style = inter(13.sp, 400, Brand.muted))
        }
        Text(app.t("subscribe.summary", "count" to count, "total" to app.price(unit * count)), style = inter(13.sp, 600, Brand.ink))
        refusal?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NavyButton(app.t("subscribe.confirm"), enabled = !working) {
                val variantId = variant.id.toIntOrNull() ?: return@NavyButton
                // With no address the line above already says what is missing.
                val address = addressId ?: (book as? LoadState.Loaded)?.data?.firstOrNull()?.id ?: return@NavyButton
                if (working) return@NavyButton
                working = true
                refusal = null
                scope.launch {
                    try {
                        val started = app.client.call(
                            SubscriptionsApi.create,
                            SubscriptionsApi.Subscribe(variantId, count, interval, address, kuwaitToday().plusDays(daysAhead.toLong()).toString(), unit.amount),
                        )
                        app.toast(app.t("subscribe.done", "date" to shopDay(started.nextRunOn, app.language)))
                        open = false
                    } catch (failure: Throwable) {
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        refusal = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")
                    } finally {
                        working = false
                    }
                }
            }
            OutlineButton(app.t("subscribe.notNow")) { open = false; refusal = null }
        }
    }
}

/** The first delivery chosen on the phone's own calendar: only tomorrow to sixty days on can be picked. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun FirstDeliveryPicker(daysAhead: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val app = LocalApp.current
    val today = kuwaitToday()
    val dayMs = 86_400_000L
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = today.plusDays(daysAhead.toLong()).toEpochDay() * dayMs,
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val ahead = utcTimeMillis / dayMs - today.toEpochDay()
                return ahead in 1..60
            }
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton({
                val picked = state.selectedDateMillis?.let { (it / dayMs - today.toEpochDay()).toInt() }
                if (picked != null && picked in 1..60) onPick(picked) else onDismiss()
            }) { Text(app.t("cart.choose"), style = inter(15.sp, 600, Brand.navy)) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
    ) {
        androidx.compose.material3.DatePicker(state)
    }
}

/** A choice among a few, the shop's chip: navy once chosen. */
@Composable
internal fun Choice(label: String, chosen: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = inter(14.sp, 600, if (chosen) androidx.compose.ui.graphics.Color.White else Brand.navy),
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
            .background(if (chosen) Brand.navyFill else Brand.surface)
            .border(1.dp, if (chosen) Brand.navy else Brand.line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .semantics { role = Role.RadioButton; selected = chosen }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}
