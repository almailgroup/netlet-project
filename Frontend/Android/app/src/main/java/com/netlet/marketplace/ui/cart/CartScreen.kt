package com.netlet.marketplace.ui.cart

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.CurrencyTable
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.CartItem
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The bag, drawn by store: each store's lines under "Sold by", then what it
 * all comes to — every figure the server's, the delivery said as Free in
 * green when it costs nothing, and the Tax line always there.
 */
@Composable
fun CartScreen(go: Go) {
    val app = LocalApp.current
    val model = app.cart
    val cart = model.cart
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().background(Brand.ground).verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = TAB_BAR_ROOM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(app.t("cart.title"), style = inter(24.sp, 700, Brand.ink), modifier = Modifier.weight(1f))
            if (cart != null && cart.itemCount > 0) Text(app.t("cart.itemCount", "count" to cart.itemCount), style = inter(14.sp, 500, Brand.muted))
        }
        when {
            model.unread && cart == null -> Message(app.t("cart.loadFailed"), app.t("common.loadFailedNote"), app.t("home.refreshCatalog")) { scope.launch { model.restore() } }
            cart == null || cart.isEmpty -> Message(app.t("cart.empty"), app.t("cart.emptyNote"), app.t("header.continueShopping")) { go.tab(Tab.HOME) }
            else -> {
                for ((store, lines) in groups(cart)) StoreCard(store, lines, go)
                Summary(cart, model.syncing)
                Text(app.t("cart.checkoutNote"), style = inter(13.sp, 400, Brand.body))
                // Checkout's words are navy on the brand orange (4.65:1), the shop's rule.
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Brand.orange).clickable(enabled = !model.syncing) { go.checkout() }.padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(app.t("cart.checkoutCount", "count" to cart.itemCount), style = inter(16.sp, 700, Brand.navy)) }
            }
        }
    }
}

/** The lines by store, in the order they first appear. */
private fun groups(cart: Cart): List<Pair<String?, List<CartItem>>> =
    cart.items.groupBy { it.vendor?.slug }.map { (_, lines) -> lines.first().vendor?.slug to lines }

@Composable
private fun StoreCard(slug: String?, lines: List<CartItem>, go: Go) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        lines.first().vendor?.let { vendor ->
            // "Sold by …" opens the store's page.
            Text(
                app.t("browse.soldBy", "name" to vendor.name(app.language)),
                style = inter(14.sp, 600, Brand.navy),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { go.store(vendor.slug) }
                    .semantics { role = androidx.compose.ui.semantics.Role.Button }.padding(vertical = 4.dp),
            )
        }
        for (line in lines) Line(line, go)
    }
}

@Composable
private fun Line(line: CartItem, go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var refusal by remember { mutableStateOf<String?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RemotePhoto(line.image?.url, null, Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).clickable { go.product(line.productHandle) })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line.title(app.language), style = inter(14.sp, 500, Brand.ink), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { go.product(line.productHandle) })
            line.variantLabel?.let { Text(it, style = inter(12.sp, 400, Brand.muted)) }
            Text(app.price(line.lineTotal), style = inter(15.sp, 700, Brand.ink))
            Stepper(line.quantity, (line.maxQuantity ?: 99).coerceAtLeast(line.quantity)) { next ->
                scope.launch {
                    val done = app.cart.setQuantity(line.lineId, next)
                    refusal = done.exceptionOrNull()?.let { app.t((it as? ApiError)?.sayKey ?: "error.serverProblem") }
                }
            }
            refusal?.let { Text(it, style = inter(12.sp, 500, Brand.danger)) }
        }
    }
}

@Composable
private fun Summary(cart: Cart, syncing: Boolean) {
    val app = LocalApp.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SummaryRow(app.t("cart.subtotal"), app.price(cart.subtotal))
        cart.codeDiscount?.takeIf { it.fils > 0 }?.let { SummaryRow(app.t("checkout.discountRow"), app.priceOff(it), free = true) }
        val delivery = cart.delivery.total
        SummaryRow(app.t("cart.delivery"), if (delivery.fils == 0L) app.t("cart.deliveryFree") else app.price(delivery), free = delivery.fils == 0L, faint = syncing)
        val tax = cart.tax
        SummaryRow(
            if (tax != null) app.t("summary.tax", "rate" to "${tax.ratePercent}%") else app.t("summary.taxNone"),
            // No tax is said as KWD 0.000, the summary's rule, never a bare "KWD 0".
            (tax?.amount ?: Money.ZERO).let { if (app.currency == CurrencyTable.SHOP) it.exact(app.language) else app.price(it) },
            faint = syncing,
        )
        Spacer(Modifier.size(2.dp))
        SummaryRow(app.t("cart.total"), app.price(cart.total), bold = true, faint = syncing)
        // Read in another currency, the cart still says what is paid: dinars.
        if (app.currency != CurrencyTable.SHOP) {
            Text(
                app.t("currency.paidInDinars", "amount" to cart.total.formatted(app.language)),
                style = inter(12.sp, 600, Brand.navy),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false, free: Boolean = false, faint: Boolean = false) {
    Row(Modifier.fillMaxWidth().alpha(if (faint) 0.5f else 1f)) {
        Text(label, style = inter(if (bold) 17.sp else 14.sp, if (bold) 700 else 400, Brand.body), modifier = Modifier.weight(1f))
        Text(value, style = inter(if (bold) 17.sp else 14.sp, if (bold) 700 else 500, if (free) Brand.success else Brand.ink))
    }
}

@Composable
private fun Message(title: String, note: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brand.surface).border(1.dp, Brand.cardLine, RoundedCornerShape(18.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = inter(18.sp, 700, Brand.ink), textAlign = TextAlign.Center)
        Text(note, style = inter(14.sp, 400, Brand.body), textAlign = TextAlign.Center)
        Spacer(Modifier.width(4.dp))
        NavyButton(action, onClick = onAction)
    }
}
