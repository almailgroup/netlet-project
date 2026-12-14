package com.netlet.marketplace.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.app.asApiError
import com.netlet.marketplace.model.AutoPlan
import com.netlet.marketplace.model.AutoPlans
import com.netlet.marketplace.model.AutoSchedule
import com.netlet.marketplace.model.SavedAddress
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.AutoPurchaseApi
import com.netlet.marketplace.ui.BackChevron
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.TAB_BAR_ROOM
import com.netlet.marketplace.ui.components.LoadFailed
import com.netlet.marketplace.ui.components.NavyButton
import com.netlet.marketplace.ui.components.OutlineButton
import com.netlet.marketplace.ui.components.RemotePhoto
import com.netlet.marketplace.ui.components.Skeleton
import com.netlet.marketplace.ui.product.AutoWording
import com.netlet.marketplace.ui.product.Choice
import com.netlet.marketplace.ui.product.ChoiceRow
import com.netlet.marketplace.ui.product.KuwaitDayPicker
import com.netlet.marketplace.ui.product.Stepper
import com.netlet.marketplace.ui.product.kuwaitToday
import com.netlet.marketplace.ui.product.planTitle
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

/**
 * Auto purchase — the web's `AccountAutoPurchase` and the iPhone's
 * `AutoPurchasesView`: each plan, when it runs next and on what repeat, where
 * it goes and how it is paid (the account's default, never asked), what it
 * holds and what each item costs now against the price agreed — and whether
 * the next run would leave an item out and why. Pause, resume, skip, a new
 * time, another address and delete; delete and removing an item ask first.
 */
@Composable
fun AutoPurchasesScreen(go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LoadState<AutoPlans>>(LoadState.Loading) }
    suspend fun load() {
        state = try { LoadState.Loaded(app.client.call(AutoPurchaseApi.mine)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // A refresh that fails keeps the plans drawn; only a first read that fails is said.
            if (state is LoadState.Loaded) return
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
                    Text(app.t("auto.section"), style = inter(22.sp, 700, Brand.ink), modifier = Modifier.semantics { heading() })
                }
                Text(app.t("account.hint.auto"), style = inter(14.sp, 400, Brand.muted))
            }
        }
        when (val current = state) {
            is LoadState.Loaded -> {
                val answer = current.data
                when {
                    !answer.ready -> item { Text(app.t("auto.notOpen"), style = inter(14.sp, 400, Brand.muted), modifier = Card) }
                    answer.plans.isEmpty() -> item { Text(app.t("auto.none"), style = inter(14.sp, 400, Brand.muted), modifier = Card) }
                    else -> items(answer.plans, key = { it.id }) { plan ->
                        AutoPlanCard(plan, answer.payment, open = { go.product(it) }, order = { go.order(it) }) { scope.launch { load() } }
                    }
                }
            }
            is LoadState.Failed -> item { LoadFailed(current.error) { scope.launch { load() } } }
            else -> items(2) { Skeleton(Modifier.fillMaxWidth().height(180.dp)) }
        }
    }
}

private enum class Editing { SCHEDULE, ADDRESS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoPlanCard(plan: AutoPlan, payment: String?, open: (String) -> Unit, order: (String) -> Unit, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    val title = planTitle(plan, app)
    val arabic = app.language.isRightToLeft

    fun change(action: AutoPurchaseApi.PlanChange, done: () -> Unit = {}) {
        if (working) return
        working = true
        scope.launch {
            try {
                app.client.call(AutoPurchaseApi.change, AutoPurchaseApi.planInput(plan.id, action))
                app.toast(app.t("auto.saved"))
                done()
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
        Row(verticalAlignment = Alignment.Top) {
            Text("⁨$title⁩", style = inter(16.sp, 800, Brand.ink), modifier = Modifier.weight(1f))
            Text(
                app.t("auto.status.${plan.status}"),
                style = inter(11.sp, 800, Brand.ink),
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(when (plan.status) { "active" -> Brand.successFill; "paused" -> Brand.accentWash; else -> Brand.tint })
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val cadence = app.t(AutoSchedule.repeatKey(plan.cadence))
            val next = plan.nextRunAt?.takeIf { plan.status == "active" }
            Text(next?.let { "$cadence · ${app.t("auto.next", "when" to AutoWording.slot(it, app.language))}" } ?: cadence, style = inter(13.sp, 400, Brand.body))
            Text(plan.address?.label?.let { "⁨$it⁩" } ?: app.t("auto.paused.noAddress"), style = inter(13.sp, 400, Brand.body))
            Text(
                payment?.let { app.t("auto.payWith", "method" to app.t(AutoWording.payment(it))) } ?: app.t("auto.paused.noPayment"),
                style = inter(13.sp, 400, Brand.body),
            )
        }
        if (plan.status == "paused") plan.pausedReason?.let {
            Text(app.t("auto.paused.$it"), style = inter(13.sp, 600, Brand.accentInk))
        }
        if (plan.status == "done") Text(app.t("auto.finished"), style = inter(13.sp, 600, Brand.muted))
        Text(app.t("auto.items"), style = inter(12.sp, 800, Brand.muted))
        Column {
            plan.items.forEachIndexed { index, item ->
                AutoPlanItemRow(item, lastOne = plan.items.size == 1, open = open, changed = changed)
                if (index < plan.items.lastIndex) HorizontalDivider(color = Brand.line)
            }
        }
        Text(app.t("auto.estimate", "total" to app.price(plan.estimate)), style = inter(13.sp, 800, Brand.ink))
        if (plan.runs.isNotEmpty()) {
            Text(app.t("auto.runs"), style = inter(12.sp, 800, Brand.muted))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (run in plan.runs) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(AutoWording.slot(run.dueAt, app.language), style = inter(12.sp, 400, Brand.muted))
                            val reference = run.orderReference
                            Text(
                                app.t("auto.run.${run.outcome}", "reference" to (reference?.let { "⁦$it⁩" } ?: "")),
                                style = inter(12.sp, 700, if (reference != null) Brand.navy else Brand.ink),
                                modifier = if (reference != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable { order(reference) } else Modifier,
                            )
                        }
                        for (entry in run.skipped) {
                            val reason = if (entry.reason in AutoSchedule.LEFT_OUT_REASONS) app.t("auto.short.${entry.reason}") else app.t(entry.reason)
                            Text(
                                app.t("auto.run.leftOut", "title" to "⁨${plan.leftOutTitle(entry, arabic)}⁩", "reason" to reason),
                                style = inter(12.sp, 400, Brand.muted),
                            )
                        }
                    }
                }
            }
        }
        when (editing) {
            Editing.SCHEDULE -> RescheduleForm(plan, working, onCancel = { editing = null }) { cadence, day, hour ->
                change(AutoPurchaseApi.PlanChange.Schedule(cadence, day, hour)) { editing = null }
            }
            Editing.ADDRESS -> AddressChoice(plan.address?.id, working, onCancel = { editing = null }) { addressId ->
                change(AutoPurchaseApi.PlanChange.Address(addressId)) { editing = null }
            }
            null -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plan.status == "active") {
                    PlanAction(app.t("auto.pause")) { change(AutoPurchaseApi.PlanChange.Pause) }
                    if (plan.cadence != "once") PlanAction(app.t("auto.skip")) { change(AutoPurchaseApi.PlanChange.Skip) }
                }
                if (plan.mayResume) PlanAction(app.t("auto.resume")) { change(AutoPurchaseApi.PlanChange.Resume) }
                PlanAction(app.t("auto.reschedule")) { editing = Editing.SCHEDULE }
                PlanAction(app.t("auto.changeAddress")) { editing = Editing.ADDRESS }
                PlanAction(app.t("auto.delete"), danger = true) { deleting = true }
            }
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(app.t("auto.deleteTitle", "plan" to "⁨$title⁩"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("auto.deleteBody"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({ deleting = false; change(AutoPurchaseApi.PlanChange.Delete) }) { Text(app.t("auto.delete"), style = inter(15.sp, 600, Brand.danger)) }
            },
            dismissButton = { TextButton({ deleting = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

@Composable
private fun AutoPlanItemRow(item: AutoPlan.Item, lastOne: Boolean, open: (String) -> Unit, changed: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rules = app.reference.rules.account
    var working by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    // Shown at once, sent at once; the server's answer then settles it.
    var shown by remember(item.id, item.quantity) { mutableIntStateOf(item.quantity) }
    val name = item.shownTitle(app.language.isRightToLeft)
    val title = item.variantLabel?.let { "$name · $it" } ?: name

    fun change(action: AutoPurchaseApi.ItemChange) {
        if (working) return
        working = true
        scope.launch {
            try {
                app.client.call(AutoPurchaseApi.changeItem, AutoPurchaseApi.itemInput(item.id, action))
                changed()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                shown = item.quantity
                app.toast(app.t((failure as? ApiError)?.sayKey ?: "error.serverProblem"))
            } finally {
                working = false
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RemotePhoto(item.image, null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val handle = item.productHandle
            Text(
                "⁨$title⁩",
                style = inter(14.sp, 700, if (handle != null) Brand.navy else Brand.ink),
                modifier = if (handle != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable { open(handle) } else Modifier,
            )
            val now = item.priceNow
            Text(
                if (now != null && now != item.priceCeiling) app.t("auto.priceLine", "price" to app.price(now), "ceiling" to app.price(item.priceCeiling))
                else app.t("auto.each", "price" to app.price(item.priceCeiling)),
                style = inter(12.sp, 400, Brand.muted),
            )
            item.leftOut?.let { Text(app.t("auto.why.$it"), style = inter(12.sp, 600, Brand.danger)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.semantics { contentDescription = app.t("auto.quantityOf", "name" to name) }) {
                    Stepper(shown, rules.maxAutoQuantity, floor = 1) { next ->
                        if (next == shown || working) return@Stepper
                        shown = next
                        change(AutoPurchaseApi.ItemChange.Quantity(next))
                    }
                }
                if (item.leftOut == "priceRose" && now != null) {
                    Text(
                        app.t("auto.acceptPrice", "price" to app.price(now)),
                        style = inter(13.sp, 700, androidx.compose.ui.graphics.Color.White),
                        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(Brand.navyFill)
                            .clickable(enabled = !working) { change(AutoPurchaseApi.ItemChange.AcceptPrice(now.amount)) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                if (!lastOne) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Brand.tint).clickable { removing = true }
                            .semantics { contentDescription = app.t("auto.remove", "name" to name) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", style = inter(16.sp, 600, Brand.navy))
                    }
                }
            }
        }
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(app.t("auto.removeTitle"), style = inter(18.sp, 700, Brand.ink)) },
            text = { Text(app.t("auto.removeBody", "name" to "⁨$name⁩"), style = inter(15.sp, 400, Brand.body)) },
            confirmButton = {
                TextButton({ removing = false; change(AutoPurchaseApi.ItemChange.Remove) }) {
                    Text(app.t("admin.remove"), style = inter(15.sp, 600, Brand.danger))
                }
            },
            dismissButton = { TextButton({ removing = false }) { Text(app.t("common.cancel"), style = inter(15.sp, 600, Brand.navy)) } },
            containerColor = Brand.surface,
        )
    }
}

/** A new hour, a new repeat, or both — and a finished one-off started again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RescheduleForm(plan: AutoPlan, working: Boolean, onCancel: () -> Unit, save: (String, String, Int) -> Unit) {
    val app = LocalApp.current
    val rules = app.reference.rules.account
    val start = remember(plan.id) {
        val ahead = plan.nextRunAt?.let { runCatching { Instant.parse(it) }.getOrNull() }?.takeIf { it.isAfter(Instant.now()) }
        ahead?.let { AutoSchedule.slotOf(it) } ?: AutoSchedule.suggested()
    }
    var cadence by remember(plan.id) { mutableStateOf(plan.cadence) }
    var day by remember(plan.id) { mutableStateOf(runCatching { LocalDate.parse(start.first) }.getOrElse { kuwaitToday() }) }
    var hour by remember(plan.id) { mutableIntStateOf(start.second) }
    var picking by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint.copy(alpha = 0.6f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.t("auto.reschedule"), style = inter(15.sp, 800, Brand.navy))
        Text(app.t("auto.day"), style = inter(14.sp, 600, Brand.ink))
        ChoiceRow(shopDay(day.toString(), app.language), app.t("auto.day")) { picking = true }
        if (picking) KuwaitDayPicker(day, onDismiss = { picking = false }) { day = it; picking = false; problem = null }
        Text(app.t("auto.time"), style = inter(14.sp, 600, Brand.ink))
        Box {
            ChoiceRow(AutoWording.hour(day.toString(), hour, app.language), app.t("auto.time")) { hours = true }
            DropdownMenu(expanded = hours, onDismissRequest = { hours = false }) {
                for (value in 0..23) {
                    DropdownMenuItem(
                        text = { Text(AutoWording.hour(day.toString(), value, app.language), style = inter(15.sp, if (value == hour) 700 else 400, Brand.ink)) },
                        onClick = { hour = value; hours = false; problem = null },
                    )
                }
            }
        }
        Text(app.t("auto.repeat"), style = inter(14.sp, 600, Brand.ink))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (value in rules.autoRepeats) Choice(app.t(AutoSchedule.repeatKey(value)), chosen = value == cadence) { cadence = value; problem = null }
        }
        problem?.let { Text(app.t(it), style = inter(13.sp, 600, Brand.danger)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NavyButton(app.t("auto.save"), enabled = !working) {
                val issue = AutoSchedule.problem(cadence, day.toString(), hour, rules = rules)
                if (issue != null) problem = issue else save(cadence, day.toString(), hour)
            }
            OutlineButton(app.t("common.cancel")) { onCancel() }
        }
    }
}

/** Another address from the book. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddressChoice(current: Int?, working: Boolean, onCancel: () -> Unit, save: (Int) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var book by remember { mutableStateOf<LoadState<List<SavedAddress>>>(LoadState.Loading) }
    suspend fun read() {
        book = LoadState.Loading
        book = try { LoadState.Loaded(app.client.call(AccountApi.addresses)) } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            LoadState.Failed(failure.asApiError())
        }
    }
    LaunchedEffect(Unit) { read() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.tint.copy(alpha = 0.6f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.t("auto.deliverTo"), style = inter(15.sp, 800, Brand.navy))
        when (val shown = book) {
            is LoadState.Loaded -> if (shown.data.isEmpty()) {
                Text(app.t("auto.needsAddress"), style = inter(13.sp, 400, Brand.body))
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (address in shown.data) {
                        Choice("⁨${address.label}⁩", chosen = address.id == current) { if (!working && address.id != current) save(address.id) }
                    }
                }
            }
            is LoadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.t("delivery.loadFailed"), style = inter(13.sp, 400, Brand.body), modifier = Modifier.weight(1f))
                Text(
                    app.t("home.refreshCatalog"),
                    style = inter(13.sp, 700, Brand.navy),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { read() } }.padding(6.dp),
                )
            }
            else -> Text("…", style = inter(13.sp, 400, Brand.muted))
        }
        OutlineButton(app.t("common.cancel")) { onCancel() }
    }
}

@Composable
private fun PlanAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        style = inter(13.sp, 700, if (danger) Brand.danger else Brand.navy),
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
            .then(if (danger) Modifier.border(1.dp, Brand.line, RoundedCornerShape(50)) else Modifier.background(Brand.tint))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}
