package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.ListingChecks
import com.netlet.marketplace.model.StorePay
import com.netlet.marketplace.model.StorePaymentsView
import com.netlet.marketplace.net.DeskApi
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch

/**
 * The ways a store lets its shoppers pay — the web's `/admin/payment-methods`
 * and the iPhone's `PortalPaymentMethodsView`. Cash on delivery and its limit,
 * and the online ways (KNET, a card, Apple Pay) chosen for the day checkout
 * takes them, which it does not yet. A store keeps one way at least
 * (`StorePay.problem`, said with Save). An administrator belongs to no store,
 * so the page says each store's ways are on its own page.
 */
@Composable
fun PortalPaymentMethods(go: Go) {
    val app = LocalApp.current
    val actor = app.seller
    val vendorId = actor?.ownVendor
    PortalFrame(go, app.t("storePay.title"), if (vendorId == null) null else app.t("storePay.intro")) {
        if (actor != null && vendorId == null) {
            item(key = "elsewhere") { Text(app.t("storePay.adminElsewhere"), style = inter(14.sp, 400, Brand.body), modifier = PortalCard.padding(14.dp)) }
            return@PortalFrame
        }
        // Who is asking can arrive after the page opens: the store's ways are read once it is known.
        if (vendorId != null) item(key = "form") { StorePaymentsCard(vendorId, ownStore = true) }
    }
}

/**
 * A store's ways to pay as a card: on the store's own page for its owner
 * (`ownStore`, asked with no store named), and as a section of a store's page
 * for NetLet (asked and saved for that store).
 */
@Composable
internal fun StorePaymentsCard(vendorId: Int, ownStore: Boolean) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val scopeVendor = if (ownStore) null else vendorId
    var state by remember(vendorId) { mutableStateOf<LoadState<StorePaymentsView>>(LoadState.Loading) }
    var cod by remember(vendorId) { mutableStateOf(true) }
    var online by remember(vendorId) { mutableStateOf<List<String>>(emptyList()) }
    var ceiling by remember(vendorId) { mutableStateOf("") }
    var tried by remember(vendorId) { mutableStateOf(false) }
    var saving by remember(vendorId) { mutableStateOf(false) }
    fun adopt(view: StorePaymentsView) {
        state = LoadState.Loaded(view)
        cod = view.cod
        online = view.online
        ceiling = view.codCeiling.orEmpty()
        tried = false
    }
    suspend fun load() {
        try {
            adopt(app.client.call(DeskApi.storePayments, DeskApi.StorePaymentsScope(scopeVendor)))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            if (state !is LoadState.Loaded) state = LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(vendorId) { load() }
    val editable = app.sellerCan("vendor.payments", vendorId)
    when (val current = state) {
        is LoadState.Loaded -> {
            val view = current.data
            // The online ways as they would be saved: all three until 0093 is pasted.
            val onlineSaved = if (view.ready) StorePay.clean(online) else StorePay.ONLINE
            val none = StorePay.problem(cod, onlineSaved)
            val ceilingProblem = StorePay.ceilingProblem(cod, ceiling)
            val typedCeiling = ListingChecks.fold(ceiling).trim()
            val changed = cod != view.cod || (cod && typedCeiling.ifEmpty { null } != view.codCeiling) || (view.ready && StorePay.clean(online) != view.online)
            Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!ownStore) {
                    Text(app.t("storePay.title"), style = inter(16.sp, 700, Brand.navy), modifier = Modifier.semantics { heading() })
                    Text(app.t("storePay.intro"), style = inter(13.sp, 400, Brand.muted))
                }
                if (!view.ready) PayNotice(app.t("storePay.notOpen"))
                else if (!view.live) PayNotice(app.t("storePay.onlineSoon"))
                app.reference.rules.storePayments.methods.forEachIndexed { index, method ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                    val on = if (method == "cod") cod else method in onlineSaved
                    val locked = !editable || saving || (method != "cod" && !view.ready)
                    MethodRow(method, on, enabled = !locked) { next ->
                        if (method == "cod") cod = next
                        else online = StorePay.ONLINE.filter { if (it == method) next else it in online }
                    }
                }
                if (tried && none != null) Text(app.t(none), style = inter(13.sp, 600, Brand.danger))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.cardLine))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabeledField(
                        label = app.t("storePay.cashLimit"), value = ceiling, onChange = { ceiling = it },
                        keyboard = KeyboardType.Decimal, ltr = true, placeholder = "0.000", enabled = editable && cod && !saving,
                        problem = if (tried) ceilingProblem?.let { app.t(it) } else null,
                    )
                    Text(app.t("storePay.cashLimitHint"), style = inter(12.sp, 400, Brand.muted))
                }
                if (!cod && !view.live) PayNotice(app.t("storePay.cashOffWarning"), warning = true)
                if (editable) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        NavyButton(app.t(if (saving) "admin.saving" else "admin.save"), enabled = !saving && (changed || tried)) {
                            tried = true
                            if (none != null || ceilingProblem != null) return@NavyButton
                            saving = true
                            scope.launch {
                                try {
                                    val saved = app.client.call(DeskApi.setStorePayments, DeskApi.paymentsInput(scopeVendor, cod, if (cod) typedCeiling.ifEmpty { null } else null, onlineSaved))
                                    adopt(saved)
                                    app.toast(app.t("storePay.saved"))
                                } catch (failure: Throwable) {
                                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                                    app.toast(saveRefusal(app, failure))
                                } finally { saving = false }
                            }
                        }
                    }
                }
            }
        }
        is LoadState.Failed -> LoadFailed(current.error) { scope.launch { load() } }
        else -> Skeleton(Modifier.fillMaxWidth().height(320.dp))
    }
}

/** One way to pay: its name, what it means, and a switch the whole row turns. */
@Composable
private fun MethodRow(method: String, on: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    val app = LocalApp.current
    val hint = when (method) {
        "cod" -> "storePay.codHint"
        "knet" -> "storePay.knetHint"
        "card" -> "storePay.cardHint"
        else -> "storePay.applePayHint"
    }
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = change).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.t(StorePay.key(method)), style = inter(14.sp, 600, Brand.navy))
            Text(app.t(hint), style = inter(12.sp, 400, Brand.muted))
        }
        Spacer(Modifier.width(10.dp))
        // The row is the control; the switch only shows its state.
        Switch(checked = on, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
    }
}

@Composable
private fun PayNotice(text: String, warning: Boolean = false) {
    Text(
        text, style = inter(13.sp, 500, if (warning) Brand.warningInk else Brand.navy),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (warning) Brand.warningWash else Brand.tint).padding(10.dp),
    )
}
