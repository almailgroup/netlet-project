package com.netlet.marketplace.ui.checkout

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.SessionModel
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.PlacedOrder
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.account.AuthScreen
import com.netlet.marketplace.ui.account.SumRow
import com.netlet.marketplace.ui.account.displayNumber
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * Checkout confirms; it does not ask. Where it goes (the address book, with
 * Change and a new address), the driver's number when nothing has one, the
 * way to pay — cash on delivery, with KNET, a card and Apple Pay drawn as
 * coming — and what it comes to, then Place order, which asks once more and
 * sends the total the shopper was shown, so a price that moved meanwhile is
 * refused for them to see rather than charged.
 */
@Composable
fun CheckoutScreen(go: Go) {
    val app = LocalApp.current
    val context = LocalContext.current
    val whole = app.cart.cart
    // Only the lines this checkout takes: Buy now leaves the rest of the bag in it.
    val cart = whole?.forCheckout
    androidx.compose.runtime.DisposableEffect(Unit) {
        app.checkoutShowing = true
        onDispose { app.checkoutShowing = false }
    }
    // The address book and the address in use are the cart's too (`DeliveryModel`).
    val delivery = app.delivery
    val addresses = delivery.book
    val chosen = delivery.chosen
    var phone by remember { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var placing by remember { mutableStateOf(false) }
    var placed by remember { mutableStateOf<PlacedOrder?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val signedIn = app.session.state is SessionModel.State.SignedIn

    suspend fun loadBook() = delivery.refresh()
    LaunchedEffect(signedIn) { if (signedIn) loadBook() }

    placed?.let { order -> OrderPlacedScreen(order, onView = { go.order(order.reference, replaceCheckout = true) }, onShop = { go.tab(Tab.HOME) }); return }
    if (adding) {
        AddressForm(onBack = { adding = false }) { saved ->
            adding = false
            delivery.choose(saved.id)
            scope.launch { loadBook() }
        }
        return
    }
    Column(
        // Still at its ends, on the owner's word about checkout ("the contents
        // move around with your finger. It shouldn't move at all"): no stretch
        // when pulled past its top or its foot — it scrolls, and that is all.
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState(), overscrollEffect = null).statusBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackChevron { go.back() }
            Spacer(Modifier.width(12.dp))
            Text(app.t("checkout.confirmTitle"), style = inter(22.sp, 700, Brand.ink))
        }
        if (!signedIn) {
            Text(app.t("checkout.signInTitle"), style = inter(18.sp, 700, Brand.ink))
            Text(app.t("checkout.signInToOrder"), style = inter(14.sp, 400, Brand.body))
            Box(Modifier.clip(RoundedCornerShape(20.dp))) { AuthScreen() }
            return@Column
        }
        if (cart == null || cart.isEmpty) {
            Text(app.t("cart.empty"), style = inter(18.sp, 700, Brand.ink))
            Text(app.t("checkout.maybePlaced"), style = inter(14.sp, 400, Brand.body))
            NavyButton(app.t("account.myOrders"), Modifier.fillMaxWidth()) { go.orders() }
            return@Column
        }
        // What it comes to with the code, the card and the points.
        val bill = app.savings.bill(cart)
        // Where it goes.
        val book = addresses
        val inUse = delivery.inUse
        Column(Card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("checkout.deliveryDetails"), style = inter(16.sp, 700, Brand.ink))
            when {
                book is LoadState.Failed -> LoadFailed(book.error) { scope.launch { loadBook() } }
                book.value == null -> Skeleton(Modifier.fillMaxWidth().height(60.dp))
                inUse == null -> NavyButton(app.t("address.add"), Modifier.fillMaxWidth()) { adding = true }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(inUse.label, style = inter(15.sp, 700, Brand.navy))
                            inUse.addressLine?.let { Text(it, style = inter(14.sp, 400, Brand.body)) }
                            (inUse.contactPhone ?: app.session.user?.phone)?.takeIf { it.isNotBlank() }?.let { Text(displayNumber(it), style = inter(14.sp, 400, Brand.body)) }
                        }
                        OutlineButton(app.t("cart.change")) { choosing = true }
                    }
                }
            }
        }
        val needsPhone = inUse != null && inUse.contactPhone.isNullOrBlank() && app.session.user?.phone.isNullOrBlank()
        if (needsPhone) {
            LabeledField(app.t("checkout.driverPhone"), phone, { phone = it }, keyboard = KeyboardType.Phone, ltr = true)
            Text(app.t("checkout.driverPhoneNote"), style = inter(13.sp, 400, Brand.body))
        }
        // The code, the gift card and the points, right before the ways to pay (checkout's alone).
        BagSavings(cart, go)
        // How it is paid.
        Column(Card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(app.t("checkout.paymentMethod"), style = inter(16.sp, 700, Brand.ink))
            PayRow(app.t("checkout.payCod"), null, chosen = true)
            PayRow(app.t("storePay.method.knet"), app.t("checkout.paySoon"))
            PayRow(app.t("storePay.method.card"), app.t("checkout.paySoon"))
            PayRow(app.t("storePay.method.apple_pay"), app.t("checkout.paySoon"))
        }
        // What it comes to.
        Column(Card.alpha(if (app.cart.syncing) 0.5f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(app.t("checkout.itemsTitle", "count" to cart.itemCount), style = inter(16.sp, 700, Brand.ink))
            for (line in cart.items) {
                // What the shopper pays for this line: less its own code (0074).
                SumRow("${line.quantity} × ${line.title(app.language)}", app.money(line.finalTotal))
                if (line.code != null) {
                    Text(app.t("checkout.lineBefore", "amount" to app.money(line.lineTotal)), style = inter(12.sp, 400, Brand.muted), modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                // The product's own discount code, the width of the line under it.
                LineCodeRow(line)
            }
            if (whole?.leftOut == true) Text(app.t("checkout.leftInCart"), style = inter(13.sp, 400, Brand.muted))
            // The day and time asked of each store (0085), said as the shopper's
            // preference; a day no longer offered is said in red, and the order waits.
            if (cart.slotsReady == true) {
                for (store in cart.stores.orEmpty()) {
                    val name = cart.items.firstOrNull { it.vendor?.id == store.vendorId }?.vendor?.name(app.language) ?: continue
                    when {
                        store.slotGone -> Text(app.t("storeDelivery.slotGone"), style = inter(13.sp, 700, Brand.danger))
                        store.slotState == "kept" && store.slot != null -> Text(
                            "⁨$name⁩ · " + app.t("storeDelivery.preferred", "slot" to com.netlet.marketplace.ui.cart.SlotWords.slot(app, store.slot)),
                            style = inter(13.sp, 600, Brand.body),
                        )
                    }
                }
            }
            SumRow(app.t("cart.subtotal"), app.money(cart.subtotal))
            SumRow(app.t("cart.delivery"), if (cart.delivery.total.fils == 0L) app.t("cart.deliveryFree") else app.money(cart.delivery.total))
            // Each product's own code (0074), named, before anything is paid.
            for (line in cart.items) LineCodeSummaryRow(line)
            SumRow(cart.tax?.let { app.t("summary.tax", "rate" to "${it.ratePercent}%") } ?: app.t("summary.taxNone"), (cart.tax?.amount ?: com.netlet.marketplace.core.Money.ZERO).exact(app.language))
            // The order's code, then the points, then the gift card: the order writer's own order (`settle`).
            if (!bill.discount.isZero) SumRow(app.t("checkout.discountRow"), "−" + app.money(bill.discount), good = true)
            if (!bill.points.isZero) SumRow(app.t("checkout.pointsRow"), "−" + app.money(bill.points), good = true)
            if (!bill.giftCard.isZero) SumRow(app.t("checkout.giftCardRow"), "−" + app.money(bill.giftCard), good = true)
            SumRow(app.t("cart.total"), app.money(bill.payable), bold = true)
            // Read in another currency: the total in it, marked as the
            // estimate it is — the dinars above are what is collected.
            if (app.currency != com.netlet.marketplace.core.CurrencyTable.SHOP) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                    Text(app.price(bill.payable), style = inter(13.sp, 600, Brand.muted))
                    Text(app.t("currency.chargedNote"), style = inter(12.sp, 400, Brand.muted))
                }
            }
        }
        val blocker = when {
            inUse == null -> app.t("checkout.needAddressChoice")
            needsPhone && phone.filter(Char::isDigit).length < 8 -> app.t("checkout.needPhone")
            cart.slotGone -> app.t("checkout.slotGone")
            cart.codeProblem -> app.t("checkout.codeProblem")
            else -> null
        }
        problem?.let { Text(it, style = inter(14.sp, 500, Brand.danger)) }
        blocker?.let { Text(it, style = inter(14.sp, 500, Brand.body)) }
        NavyButton(app.t("checkout.placeOrder") + " · " + app.money(bill.payable), Modifier.fillMaxWidth(), enabled = !placing && !app.cart.syncing) {
            if (blocker != null) {
                if (inUse == null) adding = true else if (cart.slotGone) go.tab(com.netlet.marketplace.ui.Tab.CART)
                return@NavyButton
            }
            confirming = true
            // The order's sound made ready, so it strikes with the disc.
            OrderChime.prepare(context)
        }
        Spacer(Modifier.height(120.dp))
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(app.t("checkout.deliveryDetails"), style = inter(18.sp, 700, Brand.ink)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (address in addresses.value.orEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (address.id == chosen) Brand.tint else Brand.surface)
                                .clickable { delivery.choose(address.id); choosing = false }.padding(12.dp),
                        ) {
                            Text(address.label, style = inter(15.sp, 700, Brand.navy))
                            address.addressLine?.let { Text(it, style = inter(13.sp, 400, Brand.body)) }
                        }
                    }
                    Text(app.t("address.add"), style = inter(15.sp, 600, Brand.navy), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { choosing = false; adding = true }.padding(12.dp))
                }
            },
            confirmButton = { TextButton({ choosing = false }) { Text(app.t("common.close"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
    if (confirming) {
        val address = delivery.inUse
        AlertDialog(
            onDismissRequest = { if (!placing) confirming = false },
            title = { Text(app.t("checkout.confirmTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("checkout.confirmBody"), style = inter(14.sp, 400, Brand.body))
                    address?.let { Text(it.label + (it.addressLine?.let { line -> " · $line" } ?: ""), style = inter(14.sp, 500, Brand.ink)) }
                    Text(app.t("checkout.confirmCollected") + ": " + app.money(app.savings.bill(cart!!).payable), style = inter(15.sp, 700, Brand.ink))
                }
            },
            confirmButton = {
                TextButton(enabled = !placing, onClick = {
                    val current = app.cart.cart ?: return@TextButton
                    val target = address ?: return@TextButton
                    placing = true
                    problem = null
                    val taken = app.savings.orderFields(cart!!)
                    scope.launch {
                        try {
                            placed = app.client.call(
                                AccountApi.placeOrder,
                                AccountApi.PlaceOrder(
                                    cartId = current.id,
                                    paymentMethod = "cod",
                                    contactName = target.contactName ?: app.session.user?.name,
                                    contactPhone = target.contactPhone ?: app.session.user?.phone ?: phone.trim(),
                                    deliveryZoneId = target.governorate,
                                    addressNotes = target.addressNotes,
                                    addressParts = target.parts,
                                    addressLine = if (target.parts == null) target.addressLine else null,
                                    pin = target.pin,
                                    expectTotal = current.total.amount,
                                    giftClaims = app.heldGifts.all().map { AccountApi.HeldGift(it.token, it.productId) }.ifEmpty { null },
                                    skip = app.cart.skip.ifEmpty { null },
                                    usePoints = taken.usePoints,
                                    voucherCode = taken.voucherCode,
                                    giftCardCode = taken.giftCardCode,
                                ),
                            )
                            // The code, the card and the points went on this order.
                            app.savings.follow(null)
                        } catch (failure: Throwable) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            // A refusal is the server's word; anything else may have been placed, so it is never said as "not placed".
                            problem = if (failure is ApiError.Server && failure.status in 400..499) app.t(failure.sayKey) else app.t("checkout.unconfirmed")
                        } finally {
                            placing = false
                            confirming = false
                            // What was left in the bag is chosen again, for the next order.
                            if (placed != null && app.cart.skip.isNotEmpty()) app.cart.forgetChoice() else app.cart.restore()
                        }
                    }
                }) { Text(app.t("checkout.confirmPlace"), style = inter(15.sp, 700, Brand.navy)) }
            },
            dismissButton = { TextButton(enabled = !placing, onClick = { confirming = false }) { Text(app.t("checkout.confirmBack"), style = inter(15.sp, 600, Brand.body)) } },
            containerColor = Brand.surface,
        )
    }
}

private val Card: Modifier
    get() = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp)

@Composable
private fun PayRow(name: String, soon: String?, chosen: Boolean = false) {
    Row(Modifier.fillMaxWidth().alpha(if (soon != null) 0.6f else 1f), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).border(2.dp, if (chosen) Brand.navy else Brand.line, CircleShape).padding(4.dp).background(if (chosen) Brand.navyFill else androidx.compose.ui.graphics.Color.Transparent, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(name, style = inter(15.sp, if (chosen) 600 else 400, Brand.ink), modifier = Modifier.weight(1f))
        soon?.let { Text(it, style = inter(12.sp, 600, Brand.muted)) }
    }
}

