package com.netlet.marketplace.ui.product

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.PriceRequest
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.OffersApi
import com.netlet.marketplace.ui.LocalGo
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.account.MessageBox
import com.netlet.marketplace.ui.account.shopDate
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * "Ask for a better price" — the web's `PriceOfferPanel`, the iPhone's
 * `PriceRequestPanel`: drawn only where the seller takes requests on the
 * option chosen and NetLet has not switched the feature off. One line until
 * pressed; a request standing is drawn open, being something the shopper is
 * waiting on, with Withdraw. A guest is offered the sign-in.
 */
@Composable
fun PriceRequestPanel(variant: ProductVariant, embedded: Boolean = false, onSignIn: (() -> Unit)? = null) {
    val app = LocalApp.current
    val go = LocalGo.current
    val scope = rememberCoroutineScope()
    val variantId = variant.id.toIntOrNull()
    val signedIn = app.session.user != null
    var open by remember(variant.id) { mutableStateOf(false) }
    var held by remember(variant.id) { mutableStateOf<PriceRequest?>(null) }
    var expanded by remember(variant.id) { mutableStateOf(false) }

    suspend fun load() {
        if (variantId == null || variantId <= 0 || !app.isOn("priceOffers")) { open = false; return }
        open = runCatching { app.client.call(OffersApi.openOn, OffersApi.VariantIds(listOf(variantId))) }.getOrNull()?.contains(variantId) == true
        held = if (open && app.session.user != null) runCatching { app.client.call(OffersApi.mine, OffersApi.VariantId(variantId)) }.getOrNull() else null
    }
    LaunchedEffect(variant.id, signedIn, app.features) { load() }
    if (!open || variantId == null) return

    val standing = signedIn && held?.settled == false
    // Inside a bag line's own sheet: always open, with no heading or card of its own.
    if (embedded) {
        when {
            !signedIn -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(app.t("offers.signInFirst"), style = inter(14.sp, 700, Brand.ink))
                Text(app.t("offers.signInWhy"), style = inter(13.sp, 400, Brand.body))
                OutlineButton(app.t("header.signIn")) { onSignIn?.invoke() ?: go?.tab(Tab.PROFILE) }
            }
            standing -> StandingRequest(held!!) { scope.launch { load() } }
            else -> AskForm(variantId, variant, held) { scope.launch { load() } }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.surface)
            .border(1.dp, Brand.line, RoundedCornerShape(14.dp)).padding(14.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !standing) { expanded = !expanded }
                .semantics { role = Role.Button },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).background(Brand.tint, CircleShape), contentAlignment = Alignment.Center) {
                Text("✋", style = inter(16.sp, 400, Brand.navy))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.t("offers.heading"), style = inter(15.sp, 700, Brand.navy))
                if (!standing) Text(app.t("offers.note"), style = inter(12.sp, 400, Brand.muted))
            }
            if (!standing) Text("⌄", style = inter(18.sp, 600, Brand.muted), modifier = Modifier.rotate(if (expanded) 180f else 0f))
        }
        if (standing || expanded) {
            when {
                !signedIn -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(app.t("offers.signInFirst"), style = inter(14.sp, 700, Brand.ink))
                    Text(app.t("offers.signInWhy"), style = inter(13.sp, 400, Brand.body))
                    OutlineButton(app.t("header.signIn")) { go?.tab(Tab.PROFILE) }
                }
                standing -> StandingRequest(held!!) { scope.launch { load() } }
                else -> AskForm(variantId, variant, held) { scope.launch { load() } }
            }
        }
    }
}

/** What was asked and where it stands; an agreed price says how long it lasts. */
@Composable
private fun StandingRequest(held: PriceRequest, reload: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var withdrawing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(priceRequestState(app, held), style = inter(14.sp, 700, Brand.navy))
        Text(priceRequestNote(app, held), style = inter(13.sp, 400, Brand.body))
        held.vendorNote?.takeIf { it.isNotBlank() }?.let {
            Text(app.t("offers.sellerSaid", "note" to "\u2068$it\u2069"), style = inter(13.sp, 400, Brand.body).copy(fontStyle = FontStyle.Italic))
        }
        OutlineButton(app.t("offers.withdraw"), enabled = !withdrawing) {
            if (withdrawing) return@OutlineButton
            withdrawing = true
            scope.launch {
                try {
                    app.client.call(OffersApi.withdraw, OffersApi.OfferId(held.id))
                    reload()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    app.toast(app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem"))
                } finally {
                    withdrawing = false
                }
            }
        }
    }
}

/** The price, how many and a note; an empty or unreadable price is said under its box with the press. */
@Composable
private fun AskForm(variantId: Int, variant: ProductVariant, held: PriceRequest?, reload: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var price by remember { mutableStateOf("") }
    var priceMissing by remember { mutableStateOf(false) }
    var quantity by remember { mutableIntStateOf(1) }
    var note by remember { mutableStateOf("") }
    var refusal by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val maxNote = app.reference.rules.account.maxOfferNote
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        held?.let { Text(app.t(PriceRequest.stateKey(it.state)), style = inter(13.sp, 600, Brand.muted)) }
        LabeledField(
            label = app.t("offers.yourPrice"),
            value = price,
            onChange = { price = it; priceMissing = false; refusal = null },
            keyboard = KeyboardType.Decimal,
            placeholder = variant.price.amount,
            problem = if (priceMissing) app.t("offers.priceNeeded") else null,
            ltr = true,
        )
        Text(app.t("offers.listPrice", "price" to app.money(variant.price)), style = inter(12.sp, 400, Brand.muted))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.t("offers.quantity"), style = inter(14.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
            Stepper(quantity, 999, floor = 1) { quantity = it.coerceIn(1, 999) }
        }
        // Held to the server's own ceiling as it is typed, the web's `maxLength`.
        MessageBox(app.t("offers.messageLabel"), note, { note = it.take(maxNote) }, null)
        refusal?.let { Text(it, style = inter(13.sp, 500, Brand.danger)) }
        NavyButton(app.t(if (sending) "offers.sending" else "offers.send"), Modifier.fillMaxWidth(), enabled = !sending) {
            if (sending) return@NavyButton
            val amount = PriceRequest.typedAmount(price)
            if (amount == null) { priceMissing = true; return@NavyButton }
            val trimmed = note.trim()
            sending = true
            scope.launch {
                try {
                    app.client.call(OffersApi.ask, OffersApi.Ask(variantId, amount, quantity, trimmed.ifEmpty { null }))
                    app.toast(app.t("offers.sent", "days" to app.reference.rules.account.askWindowDays))
                    price = ""
                    note = ""
                    reload()
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    refusal = app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem")
                } finally {
                    sending = false
                }
            }
        }
    }
}

/** "Pending", or the price the seller (or the store, unasked) answered with. */
fun priceRequestState(app: AppModel, row: PriceRequest): String {
    val offered = row.offeredPrice
    return if (row.state == "offered" && offered != null) {
        app.t(if (row.startedBy == "store") "offers.statusFromStore" else "offers.statusOffered", "price" to app.money(offered))
    } else app.t(PriceRequest.stateKey(row.state))
}

/** How long an agreed price stays good, or what was asked and until when the seller has to answer. */
fun priceRequestNote(app: AppModel, row: PriceRequest): String {
    if (row.state == "offered") {
        val left = PriceRequest.daysLeft(row.expiresAt) ?: return app.t("offers.statusOfferedToday")
        return if (left <= 1) app.t("offers.statusOfferedToday") else app.t("offers.statusOfferedNote", "days" to left)
    }
    return app.t(
        "offers.statusPendingNote",
        "price" to app.money(row.askedPrice),
        "date" to (row.expiresAt?.let { shopDate(it, app.language) } ?: "—"),
    )
}
