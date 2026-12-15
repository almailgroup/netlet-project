package com.netlet.marketplace.ui.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.CommissionProposal
import com.netlet.marketplace.model.EditableProduct
import com.netlet.marketplace.model.EditorMoney
import com.netlet.marketplace.model.InvoiceWording
import com.netlet.marketplace.model.ProductDeletionCheck
import com.netlet.marketplace.model.ProductTax
import com.netlet.marketplace.model.StoreListRow
import com.netlet.marketplace.net.CommissionDeskApi
import com.netlet.marketplace.net.PortalApi
import com.netlet.marketplace.ui.components.LabeledField
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.TwoWaySwitch
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/*
 * The product editor's money and ownership sections — tax, affiliates, the
 * product's own rate or a store's proposal, the store it is in, and deleting
 * it — the iPhone's `ProductTaxSection`, `AffiliateSection`,
 * `CommissionSection`, `ProposeCommissionSection`, `StoreSection` and
 * `DeleteProductSheet`. Each saves on its own and asks again on the server.
 */

/** A product's tax (0087): read by every rank, changed by NetLet alone, its three marks as radio rows. */
@Composable
internal fun ProductTaxSection(productId: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<ProductTax?>(null) }
    var choice by remember { mutableStateOf("follow") }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(productId) {
        runCatching { app.client.call(PortalApi.productTax, PortalApi.RowIdInput(productId)) }
            .onSuccess { status = it; choice = it.choice ?: "follow" }
            .onFailure { if (it is CancellationException) throw it }
    }
    val tax = status
    if (tax == null) {
        Text(app.t("admin.loading"), style = inter(13.sp, 400, Brand.muted))
        return
    }
    val rate = InvoiceWording.rateLabel(tax.ratePercent)
    Text(
        when {
            tax.on && tax.taxed -> app.t("tax.editorTaxed", "rate" to rate)
            tax.on -> app.t("tax.editorNotTaxed")
            tax.taxed -> app.t("tax.editorOffTaxed", "rate" to rate)
            else -> app.t("tax.editorOffNotTaxed")
        },
        style = inter(14.sp, 600, Brand.navy),
    )
    Text(app.t(if (tax.choice == null) "tax.editorFollows" else "tax.editorMarked"), style = inter(13.sp, 400, Brand.muted))
    when {
        !tax.ready -> Text("⚠ " + app.t("tax.unavailable"), style = inter(13.sp, 500, Brand.accentInk))
        tax.mayChange -> {
            RadioRows(app.t("tax.choiceLabel"), ProductTax.CHOICES.map { it to app.t(ProductTax.label(it)) }, choice, enabled = !saving) { choice = it }
            NavyButton(app.t("admin.save"), enabled = !saving && choice != (tax.choice ?: "follow")) {
                saving = true
                scope.launch {
                    try {
                        val answer = app.client.call(PortalApi.setTax, PortalApi.TaxChoice(productId, choice))
                        status = answer
                        choice = answer.choice ?: "follow"
                        app.toast(app.t("tax.saved"))
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        app.toast(saveRefusal(app, failure))
                    } finally { saving = false }
                }
            }
        }
        else -> Text(app.t("tax.editorNetLetOnly"), style = inter(13.sp, 400, Brand.muted))
    }
}

/**
 * Offering this product to affiliates at a rate the store funds (3.7.1): on a
 * sale an affiliate's link brings, that share comes off what the store nets.
 * Off is the default — a store's margin is its own to spend.
 */
@Composable
internal fun AffiliateSection(product: EditableProduct, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var offered by remember(product) { mutableStateOf(product.affiliatePercent != null) }
    var rate by remember(product) { mutableStateOf(product.affiliatePercent.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    val ceiling = app.reference.portal.maxAffiliatePercent
    val ceilingText = if (ceiling == Math.rint(ceiling)) ceiling.toLong().toString() else ceiling.toString()
    val normalised = EditorMoney.storeAffiliateRate(rate, ceiling)
    val changed = if (offered) normalised != null && normalised != product.affiliatePercent else product.affiliatePercent != null
    Text(app.t("admin.productAffiliatesNote"), style = inter(13.sp, 400, Brand.muted))
    SwitchLine(app.t("admin.affiliateOffer"), offered, enabled = !saving) { offered = it }
    if (offered) {
        val bad = rate.isNotBlank() && normalised == null
        LabeledField(
            label = app.t("admin.affiliateStoreRate"), value = rate, onChange = { rate = it.take(6) },
            keyboard = KeyboardType.Decimal, placeholder = "5", ltr = true,
            problem = if (bad) app.t("affiliate.badRate") else null,
        )
        if (!bad) Text(app.t("admin.affiliateStoreRateHint", "ceiling" to ceilingText), style = inter(12.sp, 400, Brand.muted))
    }
    NavyButton(app.t("admin.save"), enabled = !saving && changed) {
        saving = true
        scope.launch {
            try {
                val answer = app.client.call(PortalApi.setAffiliate, PortalApi.affiliateInput(product.id, if (offered) normalised else null))
                app.toast(app.t(if (answer.percent != null) "admin.affiliateOffered" else "admin.affiliateWithdrawn"))
                saved()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { saving = false }
        }
    }
}

/**
 * The product's own rate, NetLet's (`vendor.setCommission`): a percentage
 * alone, on the owner's word. An empty box is no rate of its own; an explicit
 * zero is one. A fixed amount set before goes on Save, and it says so first.
 */
@Composable
internal fun CommissionSection(product: EditableProduct, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var percent by remember(product) { mutableStateOf(product.commissionPercent.orEmpty()) }
    var tried by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    Text(app.t("admin.productCommissionNote"), style = inter(13.sp, 400, Brand.muted))
    LabeledField(
        label = app.t("admin.commissionPercent"), value = percent, onChange = { percent = it.take(6) },
        keyboard = KeyboardType.Decimal, placeholder = "10", ltr = true,
        problem = if (tried) EditorMoney.productPercentProblem(percent)?.let { app.t(it) } else null,
    )
    Text(app.t("admin.commissionPercentHint"), style = inter(12.sp, 400, Brand.muted))
    product.commissionFixed?.let { Money.parse(it) }?.takeIf { it.fils > 0 }?.let { fixed ->
        Text(app.t("admin.commissionFixedGoes", "amount" to app.money(fixed)), style = inter(13.sp, 400, Brand.muted))
    }
    NavyButton(app.t("admin.save"), enabled = !saving) {
        if (EditorMoney.productPercentProblem(percent) != null) { tried = true; return@NavyButton }
        tried = false
        saving = true
        scope.launch {
            try {
                app.client.call(PortalApi.setCommission, PortalApi.commissionInput(product.id, percent))
                app.toast(app.t("admin.saved"))
                saved()
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                app.toast(saveRefusal(app, failure))
            } finally { saving = false }
        }
    }
}

/**
 * A store asking for a rate of its own (3.3.2), from the product it is about:
 * the open proposal with Withdraw, otherwise the last answer and a form — this
 * product or (an owner) the whole store, a percentage or an amount per sale,
 * and why. Nothing here changes a rate; NetLet's desk decides.
 */
@Composable
internal fun ProposeCommissionSection(product: EditableProduct, mayStoreWide: Boolean) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var proposals by remember { mutableStateOf<List<CommissionProposal>>(emptyList()) }
    var storeWide by remember { mutableStateOf(false) }
    var fixedAmount by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf<CommissionProposal?>(null) }
    suspend fun load() {
        runCatching { app.client.call(CommissionDeskApi.proposals, CommissionDeskApi.ProposalQuery(vendorId = product.vendorId)) }
            .onSuccess { proposals = it.rows }
            .onFailure { if (it is CancellationException) throw it }
    }
    LaunchedEffect(product.id) { load() }
    val mine = proposals.filter { if (storeWide) it.productId == null else it.productId == product.id }
    val figureProblem = EditorMoney.proposalProblem(if (fixedAmount) null else value, if (fixedAmount) value else null)
    Text(app.t("commission.proposeNote"), style = inter(13.sp, 400, Brand.muted))
    if (mayStoreWide) TwoWaySwitch(app.t("commission.scopeProduct"), app.t("commission.scopeStore"), storeWide) { storeWide = it }
    val open = mine.firstOrNull { it.status == "pending" }
    if (open != null) {
        val words = listOfNotNull(
            app.t("commission.waiting", "figure" to figure(app, open.percent, open.fixed)),
            open.reason?.takeIf { it.isNotBlank() }?.let { "“⁨$it⁩”" },
        ).joinToString(" ")
        Text(words, style = inter(13.sp, 500, Brand.warningInk), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.warningWash).padding(12.dp))
        OutlineButton(app.t("commission.withdraw"), enabled = !busy) { withdrawing = open }
    } else {
        mine.firstOrNull { it.status == "accepted" || it.status == "declined" }?.let { last ->
            val accepted = last.status == "accepted"
            val words = listOfNotNull(
                app.t(if (accepted) "commission.lastAccepted" else "commission.lastDeclined", "figure" to figure(app, last.percent, last.fixed)),
                last.decisionNote?.takeIf { it.isNotBlank() }?.let { "“⁨$it⁩”" },
            ).joinToString(" ")
            Text(words, style = inter(13.sp, 500, if (accepted) Brand.success else Brand.danger))
        }
        // Radio rows rather than a two-way pill: "A fixed amount per sale" wraps on a phone.
        RadioRows(null, listOf("percent" to app.t("sell.commissionKindPercent"), "fixed" to app.t("sell.commissionKindFixed")), if (fixedAmount) "fixed" else "percent", enabled = !busy) {
            fixedAmount = it == "fixed"
        }
        LabeledField(
            label = app.t(if (fixedAmount) "sell.commissionFixed" else "sell.commissionRate"), value = value, onChange = { value = it.take(14) },
            keyboard = KeyboardType.Decimal, placeholder = if (fixedAmount) "0.500" else "8", ltr = true,
            problem = if (value.isBlank() && !tried) null else figureProblem?.let { app.t(it) },
        )
        LabeledField(label = app.t("sell.commissionWhy"), value = reason, onChange = { reason = it.take(EditorMoney.MAX_REASON) })
        NavyButton(app.t("commission.send"), enabled = !busy) {
            tried = true
            if (figureProblem != null) return@NavyButton
            busy = true
            scope.launch {
                try {
                    app.client.call(PortalApi.propose, PortalApi.proposalInput(
                        product.vendorId, if (storeWide) null else product.id,
                        if (fixedAmount) null else value, if (fixedAmount) value else null, reason,
                    ))
                    app.toast(app.t("commission.proposed"))
                    value = ""; reason = ""; tried = false
                    load()
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { busy = false }
            }
        }
    }
    withdrawing?.let { proposal ->
        AskFirst(app.t("remove.proposalTitle"), app.t("remove.proposalBody"), app.t("commission.withdraw"), danger = true, onDismiss = { withdrawing = null }) {
            withdrawing = null
            busy = true
            scope.launch {
                try {
                    app.client.call(PortalApi.withdrawProposal, PortalApi.ProposalId(proposal.id))
                    app.toast(app.t("commission.withdrawn"))
                    load()
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { busy = false }
            }
        }
    }
}

/** The store a product is in, and handing it to another (administrators only); asks first, saying what goes with it. */
@Composable
internal fun StoreSection(product: EditableProduct, saved: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var stores by remember { mutableStateOf<List<StoreListRow>>(emptyList()) }
    var target by remember(product) { mutableStateOf<StoreListRow?>(null) }
    var asking by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { app.client.call(PortalApi.storeList, PortalApi.StoreQuery()) }
            .onSuccess { stores = it.rows }
            .onFailure { if (it is CancellationException) throw it }
    }
    fun named(row: StoreListRow) = "⁨" + (if (app.language.isRightToLeft) row.nameAr?.takeIf { it.isNotBlank() } ?: row.name else row.name) + "⁩"
    val current = stores.firstOrNull { it.id == product.vendorId }?.let(::named) ?: "#${product.vendorId}"
    val others = stores.filter { it.id != product.vendorId }
    Text(app.t("admin.sectionStoreNote"), style = inter(13.sp, 400, Brand.muted))
    Text(current, style = inter(15.sp, 700, Brand.navy))
    if (others.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(app.t("admin.moveTo"), style = inter(14.sp, 600, Brand.ink))
            MenuChoice(target?.let(::named) ?: "—", app.t("admin.moveTo"), others.map { it to named(it) }, Modifier.fillMaxWidth()) { target = it }
        }
        OutlineButton(app.t("admin.moveButton"), enabled = target != null && !moving) { asking = true }
    }
    val chosen = target
    if (asking && chosen != null) {
        AskFirst(
            app.t("admin.moveTitle", "title" to "⁨${product.title}⁩", "store" to named(chosen)),
            app.t("admin.moveBody", "from" to current, "store" to named(chosen)),
            app.t("admin.moveButton"), danger = false, onDismiss = { asking = false },
        ) {
            asking = false
            moving = true
            scope.launch {
                try {
                    val answer = app.client.call(PortalApi.move, PortalApi.MoveTo(product.id, chosen.id))
                    app.toast(app.t("admin.moved", "store" to "⁨${answer.to.name}⁩"))
                    if (answer.bundlesWithdrawn > 0) app.toast(app.t("admin.movedBundles", "count" to answer.bundlesWithdrawn.toString()))
                    target = null
                    saved()
                } catch (failure: Throwable) {
                    if (failure is CancellationException) throw failure
                    app.toast(saveRefusal(app, failure))
                } finally { moving = false }
            }
        }
    }
}

/**
 * Deleting a product for good, on the card rather than in a dialog: what goes
 * with it, what stands in the way, and the product's name typed to confirm —
 * the list is a column of near-identical rows and the wrong one is one row away.
 */
@Composable
internal fun DeleteProductCard(product: EditableProduct, deleted: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<ProductDeletionCheck?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(opened) {
        if (!opened || check != null) return@LaunchedEffect
        failed = null
        runCatching { app.client.call(PortalApi.deletionCheck, PortalApi.RowIdInput(product.id)) }
            .onSuccess { check = it }
            .onFailure {
                if (it is CancellationException) throw it
                failed = saveRefusal(app, it).let { said -> if (said == app.t("admin.saveFailed")) app.t("admin.loadFailed") else said }
            }
    }
    Column(PortalCard.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(app.t("admin.deleteProduct"), style = inter(16.sp, 700, Brand.danger), modifier = Modifier.semantics { heading() })
        Text(app.t("admin.deleteSectionNote"), style = inter(13.sp, 400, Brand.body))
        if (!opened) {
            DangerButton(app.t("admin.deleteProduct")) { opened = true }
            return@Column
        }
        Text(app.t("admin.deleteTitle", "title" to "⁨${product.title}⁩"), style = inter(15.sp, 700, Brand.ink))
        Text(app.t("admin.deleteBody"), style = inter(13.sp, 400, Brand.body))
        val known = check
        when {
            known != null -> {
                if (known.goesWith.isNotEmpty()) {
                    Text(app.t("admin.deleteGoesWith"), style = inter(14.sp, 700, Brand.ink))
                    known.goesWith.forEach { (key, count) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(app.t(key), style = inter(14.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                            Text("⁦$count⁩", style = inter(14.sp, 600, Brand.ink))
                        }
                    }
                }
                if (known.openOrderLines > 0) Text(app.t("admin.deleteOpenOrders", "count" to known.openOrderLines.toString()), style = inter(13.sp, 400, Brand.body))
                if (known.blockers.isNotEmpty()) {
                    Text(app.t("admin.deleteBlockedHeading"), style = inter(14.sp, 700, Brand.danger))
                    known.blockers.forEach { Text(app.t(it), style = inter(13.sp, 400, Brand.body)) }
                    Text(app.t("admin.deleteUnpublishInstead"), style = inter(13.sp, 400, Brand.muted))
                } else {
                    val matches = ProductDeletionCheck.nameMatches(typed, product.title)
                    LabeledField(
                        label = app.t("admin.deleteTypeName"), value = typed, onChange = { typed = it.take(300) },
                        placeholder = product.title,
                        problem = if (tried && !matches) app.t("admin.deleteTypeName") else null,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        DangerButton(app.t(if (deleting) "admin.deleteDeleting" else "admin.deleteConfirm"), enabled = !deleting) {
                            tried = true
                            if (!matches) return@DangerButton
                            deleting = true
                            scope.launch {
                                try {
                                    val gone = app.client.call(PortalApi.delete, PortalApi.RowIdInput(product.id))
                                    app.toast(app.t("admin.deleted", "title" to "⁨${gone.title.ifBlank { product.title }}⁩"))
                                    deleted()
                                } catch (failure: Throwable) {
                                    if (failure is CancellationException) throw failure
                                    app.toast(saveRefusal(app, failure))
                                } finally { deleting = false }
                            }
                        }
                        OutlineButton(app.t("common.cancel"), enabled = !deleting) { opened = false; typed = ""; tried = false }
                    }
                }
            }
            failed != null -> Text(failed.orEmpty(), style = inter(14.sp, 500, Brand.danger))
            else -> Text(app.t("admin.deleteChecking"), style = inter(14.sp, 400, Brand.muted))
        }
    }
}

/** A switch whose whole row is its press, with its label beside it. */
@Composable
private fun SwitchLine(label: String, on: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = inter(14.sp, 600, Brand.ink), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Brand.control))
    }
}

/** One of several, as radio rows under a label: the tax marks, and a proposal's kind. */
@Composable
private fun RadioRows(label: String?, options: List<Pair<String, String>>, chosen: String, enabled: Boolean, choose: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        label?.let { Text(it, style = inter(13.sp, 600, Brand.navy)) }
        options.forEach { (value, words) ->
            val on = value == chosen
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                    .selectable(on, enabled = enabled, role = Role.RadioButton) { choose(value) }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (on) Brand.navy else Brand.muted, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(Brand.navy)) }
                Text(words, style = inter(14.sp, 600, Brand.navy), modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}
