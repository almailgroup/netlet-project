package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.model.CartInterest
import com.netlet.marketplace.model.CartInterestPage
import com.netlet.marketplace.model.CartInterestRules
import com.netlet.marketplace.model.PriceAsk
import com.netlet.marketplace.model.PriceAskPage
import com.netlet.marketplace.model.PriceRequest
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.home.Chip
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Price requests — the web's `/admin/offers` and the iPhone's
 * `PortalOffersView`: shoppers asking for a special price, each answered with
 * a price of the store's own or declined, and beside them the store's products
 * in signed-in shoppers' carts, naming nobody, each a cart the store may send
 * a price to. What is quoted is one shopper's alone and never advertised, so
 * it needs no discount permit. Whether the store takes requests at all is the
 * owner's switch.
 */
@Composable
fun PortalOffers(go: Go, startInCarts: Boolean) {
    val app = LocalApp.current
    var inCarts by remember { mutableStateOf(startInCarts) }
    PortalFrame(
        go,
        app.t("admin.offersTitle"),
        if (inCarts) app.t("admin.cartsNote", "days" to app.reference.rules.account.cartInterestDays, "offerDays" to app.reference.rules.account.offerWindowDays)
        else app.t("admin.offersNote"),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.t("admin.offersViewRequests"), !inCarts) { inCarts = false }
                Chip(app.t("admin.offersViewCarts"), inCarts) { inCarts = true }
            }
        }
        if (inCarts) cartInterest { inCarts = false } else priceRequests()
    }
}

/** The inbox: what shoppers asked, each pending one answered where it stands. */
private fun LazyListScope.priceRequests() {
    item(key = "requests") { RequestsInbox() }
}

@Composable
private fun RequestsInbox() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val vendorId = app.seller?.ownVendor
    var openOnly by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<PriceAskPage>>(LoadState.Loading) }
    var takes by remember { mutableStateOf<Boolean?>(null) }
    suspend fun load() {
        val term = search.trim()
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.askInbox, DeskApi.AskInbox(page = page, open = openOnly, query = term.ifEmpty { null })))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(openOnly, page, app.language) { load() }
    LaunchedEffect(search) {
        // A search waits for typing to pause, and starts again at the first page.
        delay(300)
        if (page != 1) page = 1 else load()
    }
    LaunchedEffect(vendorId) {
        if (vendorId != null) takes = runCatching { app.client.call(DeskApi.storeTakesAsks, DeskApi.VendorScope(vendorId)) }.getOrNull()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val current = takes
        // Whether the store takes requests at all is the owner's decision: their inbox is what it switches on.
        if (vendorId != null && current != null && app.sellerCan("vendor.editProfile", vendorId)) {
            Row(PortalCard.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.t("admin.offersStoreOpen"), style = inter(14.sp, 600, Brand.navy))
                    Text(app.t("admin.offersStoreOpenNote"), style = inter(12.sp, 400, Brand.muted))
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = current,
                    onCheckedChange = { next ->
                        takes = next
                        scope.launch {
                            try {
                                app.client.call(DeskApi.setStoreTakesAsks, DeskApi.StoreAccepts(vendorId, next))
                                app.toast(app.t("admin.saved"))
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                takes = current
                                app.toast(saveRefusal(app, failure))
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Brand.control),
                )
            }
        }
        LabeledField(label = app.t("admin.offersSearch"), value = search, onChange = { search = it })
        Text(app.t(if (vendorId == null) "admin.offersSearchHintNetlet" else "admin.offersSearchHint"), style = inter(13.sp, 400, Brand.muted))
        // Open and All, each with how many it holds over the words typed.
        val counts = (state as? LoadState.Loaded)?.data?.counts
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(app.t("admin.offersOpenOnly") + (counts?.let { " ${it.open}" } ?: ""), openOnly) { openOnly = true; page = 1 }
            Chip(app.t("admin.offersAll") + (counts?.let { " ${it.all}" } ?: ""), !openOnly) { openOnly = false; page = 1 }
        }
        when (val inbox = state) {
            is LoadState.Loaded -> {
                if (inbox.data.rows.isEmpty()) {
                    Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.t(if (search.isBlank()) "admin.offersEmpty" else "admin.offersNoMatch"), style = inter(15.sp, 500, Brand.body))
                    }
                } else {
                    inbox.data.rows.forEach { row -> AskCard(row, vendorId) { scope.launch { load() } } }
                    Pager(inbox.data.page, inbox.data.pageSize, inbox.data.total) { page = it }
                }
            }
            is LoadState.Failed -> LoadFailed(inbox.error) { scope.launch { load() } }
            else -> repeat(2) { Skeleton(Modifier.fillMaxWidth().height(140.dp)) }
        }
    }
}

/** One request: what was asked, against what is listed, and — while it waits — the answer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskCard(row: PriceAsk, vendorId: Int?, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var price by remember(row.id) { mutableStateOf("") }
    var note by remember(row.id) { mutableStateOf("") }
    // Send pressed over no price: said under the box, where it would have greyed out.
    var unpriced by remember(row.id) { mutableStateOf(false) }
    var busy by remember(row.id) { mutableStateOf(false) }
    val noteMax = app.reference.rules.account.maxOfferNote
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
                app.toast(app.t("admin.saved"))
                changed()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { busy = false }
        }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text("⁨${row.productTitle}⁩", style = inter(15.sp, 700, Brand.navy), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            StatusPill(app.t(row.stateKey), row.tone)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(app.t(if (row.sentByStore) "admin.offersYouSent" else "admin.offersShopperAsked", "price" to app.money(row.askedPrice)), style = inter(13.sp, 600, Brand.navy))
            Text(app.t("admin.offersListed", "price" to app.money(row.listPrice)), style = inter(13.sp, 400, Brand.body))
            Text(app.t("admin.offersQuantity", "count" to row.quantity), style = inter(13.sp, 400, Brand.body))
            Text(shopDate(row.createdAt, app.language), style = inter(13.sp, 400, Brand.muted))
        }
        row.shopperNote?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = inter(14.sp, 400, Brand.ink), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Brand.tint).padding(10.dp))
        }
        if (row.state != "pending") row.offeredPrice?.let { Text(app.money(it), style = inter(14.sp, 700, Brand.success)) }
        if (row.state == "pending") {
            LabeledField(
                label = app.t("admin.offersAnswerPrice"), value = price, onChange = { price = it; unpriced = false },
                keyboard = KeyboardType.Decimal, ltr = true, placeholder = row.askedPrice.amount,
                problem = if (unpriced) app.t("admin.offersNeedPrice") else null,
            )
            LabeledField(label = "${app.t("admin.offersAnswerNote")} (${app.t("admin.optional")})", value = note, onChange = { note = it.take(noteMax) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                OutlineButton(app.t("admin.offersDecline"), enabled = !busy) {
                    act { app.client.call(DeskApi.declineAsk, DeskApi.AskDecline(row.id, note.trim().ifEmpty { null }, vendorId)) }
                }
                NavyButton(app.t("admin.offersSend"), enabled = !busy) {
                    // The price as the server's `amount` takes it: Arabic-Indic digits read as digits.
                    val amount = PriceRequest.typedAmount(price)
                    if (amount == null) { unpriced = true; return@NavyButton }
                    act { app.client.call(DeskApi.answerAsk, DeskApi.AskAnswer(row.id, amount, note.trim().ifEmpty { null }, vendorId)) }
                }
            }
        }
    }
}

/** The store's products in signed-in shoppers' carts, each a cart the store may send a price to. */
private fun LazyListScope.cartInterest(onRequests: () -> Unit) {
    item(key = "carts") { CartInterestList(onRequests) }
}

@Composable
private fun CartInterestList(onRequests: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(1) }
    var state by remember { mutableStateOf<LoadState<CartInterestPage>>(LoadState.Loading) }
    suspend fun load() {
        state = try {
            LoadState.Loaded(app.client.call(DeskApi.cartInterest, DeskApi.CartPage(page)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state is LoadState.Loaded) state else LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(page, app.language) { load() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (val list = state) {
            is LoadState.Loaded -> when {
                // Before migration 0094 is pasted the list is closed, not broken.
                !list.data.ready -> Text(app.t("offers.storeClosed"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(14.dp))
                list.data.rows.isEmpty() -> Column(PortalCard.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(app.t("admin.cartsEmpty"), style = inter(15.sp, 500, Brand.body))
                }
                else -> {
                    list.data.rows.forEach { row -> CartInterestCard(row, onRequests) { scope.launch { load() } } }
                    Pager(list.data.page, list.data.pageSize, list.data.total) { page = it }
                }
            }
            is LoadState.Failed -> LoadFailed(list.error) { scope.launch { load() } }
            else -> repeat(2) { Skeleton(Modifier.fillMaxWidth().height(120.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CartInterestCard(row: CartInterest, onRequests: () -> Unit, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var price by remember(row.lineId) { mutableStateOf("") }
    var note by remember(row.lineId) { mutableStateOf("") }
    var problem by remember(row.lineId) { mutableStateOf(false) }
    var busy by remember(row.lineId) { mutableStateOf(false) }
    val noteMax = app.reference.rules.account.maxOfferNote
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            RemotePhoto(row.image, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("⁨${row.title(app.language == Language.AR)}⁩", style = inter(15.sp, 700, Brand.navy))
                row.variantLabel?.let { Text("⁨$it⁩", style = inter(13.sp, 400, Brand.body)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.t("admin.offersListed", "price" to app.money(row.listPrice)), style = inter(13.sp, 400, Brand.body))
                    Text(app.t("admin.cartsQuantity", "count" to row.quantity), style = inter(13.sp, 400, Brand.body))
                    Text(app.t("admin.cartsAdded", "date" to shopDate(row.addedAt, app.language)), style = inter(13.sp, 400, Brand.muted))
                }
            }
        }
        when (row.action) {
            "send" -> {
                LabeledField(
                    label = app.t("admin.cartsPrice"), value = price, onChange = { price = it; problem = false },
                    keyboard = KeyboardType.Decimal, ltr = true,
                    problem = if (problem) app.t("offers.storePriceRange") else null,
                )
                LabeledField(label = "${app.t("admin.offersAnswerNote")} (${app.t("admin.optional")})", value = note, onChange = { note = it.take(noteMax) })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    NavyButton(app.t("admin.cartsSend"), enabled = !busy) {
                        // Below the listed price and above nothing: said under the box, before anything is sent.
                        if (!CartInterestRules.acceptable(price, row.listPrice)) { problem = true; return@NavyButton }
                        busy = true
                        scope.launch {
                            try {
                                val amount = PriceRequest.typedAmount(price) ?: price.trim()
                                app.client.call(DeskApi.sendCartPrice, DeskApi.CartPriceSend(row.lineId, amount, note.trim().ifEmpty { null }, app.seller?.ownVendor))
                                app.toast(app.t("admin.cartsSent"))
                                changed()
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                app.toast(saveRefusal(app, failure))
                            } finally { busy = false }
                        }
                    }
                }
            }
            "answer" -> {
                // The shopper asked the store already: answered in Price requests, not with a second price on top.
                Text(app.t("offers.askedOpen"), style = inter(13.sp, 400, Brand.body))
                OutlineButton(app.t("admin.cartsOpenRequests"), onClick = onRequests)
            }
            else -> row.offer?.let { held ->
                held.price?.let { amount ->
                    Text(
                        app.t(
                            if (held.startedBy == "store") "admin.cartsHeldStore" else "admin.cartsHeldAnswer",
                            "price" to app.money(amount),
                            "date" to (held.expiresAt?.let { shopDate(it, app.language) } ?: "—"),
                        ),
                        style = inter(13.sp, 600, Brand.success),
                    )
                }
            }
        }
    }
}
